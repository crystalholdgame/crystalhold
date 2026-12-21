import Foundation
import StoreKit

/// In-app purchases with StoreKit 2, mirroring the Android BillingManager:
/// non-consumables (heroes, heroes_pack) and consumable gem packs.
/// Gems are stored until the game collects them (takeGems), so nothing is lost if the page reloads.
/// The game is told with window.__onStore(false, "", fresh) and window.__onGems().
final class StoreManager {
    private let js: (String) -> Void
    private let defaults = UserDefaults.standard
    private var products: [String: Product] = [:]
    private var prices: [String: String] = [:]
    private var updates: Task<Void, Never>?
    private let lock = NSLock()

    private(set) var owned: Set<String>
    private var pendingGems: Int {
        get { defaults.integer(forKey: "pending_gems") }
        set { defaults.set(newValue, forKey: "pending_gems") }
    }

    init(js: @escaping (String) -> Void) {
        self.js = js
        owned = Set(UserDefaults.standard.stringArray(forKey: "owned") ?? [])
        updates = Task.detached { [weak self] in
            for await result in Transaction.updates { await self?.handle(result, fresh: true) }
        }
        Task { await loadProducts(); await refreshOwned() }
    }

    deinit { updates?.cancel() }

    // MARK: state for the game
    func stateJSON() -> String {
        lock.lock(); defer { lock.unlock() }
        let o: [String: Any] = [
            "prices": jsonString(prices),
            "owned": jsonString(Array(owned)),
            "gems": pendingGems,
        ]
        return jsonString(o)
    }

    func notifyGame(fresh: Bool) {
        DispatchQueue.main.async { [self] in
            js("window.__iosSet&&__iosSet(\(stateJSON()))")
            js("window.__onStore&&__onStore(false,'',\(fresh))")
        }
    }

    func tookGems(_ n: Int) {
        lock.lock(); pendingGems = max(0, pendingGems - n); lock.unlock()
    }

    func refresh() { Task { await refreshOwned() } }

    func restore() {
        Task {
            try? await AppStore.sync()
            await refreshOwned()
            notifyGame(fresh: true)
        }
    }

    // MARK: products
    private func loadProducts() async {
        let ids = Config.nonConsumables + Array(Config.gemPacks.keys)
        guard let list = try? await Product.products(for: ids) else { return }
        lock.lock()
        for p in list { products[p.id] = p; prices[p.id] = p.displayPrice }
        lock.unlock()
        notifyGame(fresh: false)
    }

    func buy(_ id: String) {
        Task {
            if products[id] == nil { await loadProducts() }
            guard let p = products[id] else { return }
            do {
                let result = try await p.purchase()
                if case .success(let verification) = result { await handle(verification, fresh: true) }
            } catch { }
        }
    }

    private func handle(_ result: VerificationResult<Transaction>, fresh: Bool) async {
        guard case .verified(let t) = result else { return }
        if t.revocationDate != nil { await refreshOwned(); await t.finish(); return }
        if let gems = Config.gemPacks[t.productID] {
            let key = "gem_tx_\(t.id)"
            if !defaults.bool(forKey: key) {
                defaults.set(true, forKey: key)
                lock.lock(); pendingGems += gems * max(1, t.purchasedQuantity); lock.unlock()
                DispatchQueue.main.async { [self] in
                    js("window.__iosSet&&__iosSet({gems:\(pendingGems)})")
                    js("window.__onGems&&__onGems()")
                }
            }
        } else {
            lock.lock()
            owned.insert(t.productID)
            save()
            lock.unlock()
            notifyGame(fresh: fresh)
        }
        await t.finish()
    }

    private func refreshOwned() async {
        var now = Set<String>()
        for await r in Transaction.currentEntitlements {
            if case .verified(let t) = r, t.revocationDate == nil, Config.gemPacks[t.productID] == nil { now.insert(t.productID) }
        }
        // Unfinished gem purchases (e.g. app closed during the purchase).
        for await r in Transaction.unfinished { await handle(r, fresh: false) }
        lock.lock()
        owned = now
        save()
        lock.unlock()
        notifyGame(fresh: false)
    }

    private func save() {
        defaults.set(Array(owned), forKey: "owned")
    }

    private func jsonString(_ o: Any) -> String {
        guard let d = try? JSONSerialization.data(withJSONObject: o), let s = String(data: d, encoding: .utf8) else { return "{}" }
        return s
    }
}

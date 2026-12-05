import Foundation
import FirebaseCore
import FirebaseAuth
import FirebaseAppCheck
import FirebaseAnalytics

/// Gives the game's ranking code (lb.js) its Firebase tokens, like Leaderboard.java on Android.
/// The answer goes back as window.__lbTok(id, uid, idToken, appCheckToken).
final class LeaderboardBridge {
    private let js: (String) -> Void
    init(js: @escaping (String) -> Void) { self.js = js }

    private var ready: Bool { FirebaseApp.app() != nil }

    func tokens(_ cbId: String) {
        let id = Self.safe(cbId)
        guard ready else { reply(id, "", "", ""); return }
        let withUser: (User) -> Void = { [weak self] user in
            user.getIDToken { idToken, _ in
                guard let idToken = idToken else { self?.reply(id, "", "", ""); return }
                AppCheck.appCheck().token(forcingRefresh: false) { t, _ in
                    self?.reply(id, user.uid, idToken, t?.token ?? "")
                }
            }
        }
        if let u = Auth.auth().currentUser {
            withUser(u)
        } else {
            Auth.auth().signInAnonymously { [weak self] res, _ in
                if let u = res?.user { withUser(u) } else { self?.reply(id, "", "", "") }
            }
        }
    }

    func log(_ name: String, json: String) {
        guard ready, !name.isEmpty, name != "undefined" else { return }
        var params: [String: Any]? = nil
        if let d = json.data(using: .utf8), let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any], !o.isEmpty {
            params = o
        }
        Analytics.logEvent(String(name.prefix(40)), parameters: params)
    }

    /// Country for the ranking flag (the device's region setting; iOS no longer exposes the carrier country).
    static var country: String {
        var code = ""
        if #available(iOS 16, *) { code = Locale.current.region?.identifier ?? "" }
        else { code = Locale.current.regionCode ?? "" }
        let c = code.uppercased()
        return c.count == 2 ? c : ""
    }

    private func reply(_ id: String, _ uid: String, _ tok: String, _ ac: String) {
        js("window.__lbTok&&__lbTok('\(id)','\(Self.safe(uid))','\(Self.safe(tok))','\(Self.safe(ac))')")
    }

    /// Tokens are base64url / JWT text; anything else is dropped so the JavaScript string stays valid.
    private static func safe(_ s: String) -> String {
        String(s.unicodeScalars.filter { ($0.value >= 48 && $0.value <= 57) || ($0.value >= 65 && $0.value <= 90) || ($0.value >= 97 && $0.value <= 122) || $0 == "." || $0 == "_" || $0 == "-" })
    }
}

import UIKit
import WebKit
import UniformTypeIdentifiers
import StoreKit

/// Hosts the game (the same www folder as the Android app) in a full-screen WKWebView.
/// Files are served from the app bundle through a custom URL scheme so that localStorage,
/// fetch and WebGL behave like on a normal https page.
final class GameViewController: UIViewController, WKScriptMessageHandler, WKNavigationDelegate {
    static let scheme = "crystalhold"
    private var web: WKWebView!
    private(set) var ads: AdsManager!
    private(set) var store: StoreManager!
    private var lb: LeaderboardBridge!
    private var loaded = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(red: 0x15 / 255, green: 0x10 / 255, blue: 0x0B / 255, alpha: 1)

        let cfg = WKWebViewConfiguration()
        cfg.setURLSchemeHandler(BundleSchemeHandler(), forURLScheme: Self.scheme)
        cfg.allowsInlineMediaPlayback = true
        cfg.mediaTypesRequiringUserActionForPlayback = []
        cfg.websiteDataStore = .default()
        let uc = WKUserContentController()
        uc.addUserScript(WKUserScript(source: Self.bridgeJS, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        uc.add(WeakHandler(self), name: "app")
        cfg.userContentController = uc

        web = WKWebView(frame: view.bounds, configuration: cfg)
        web.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        web.isOpaque = false
        web.backgroundColor = view.backgroundColor
        web.scrollView.isScrollEnabled = false
        web.scrollView.bounces = false
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.navigationDelegate = self
        if #available(iOS 16.4, *) { web.isInspectable = false }
        view.addSubview(web)

        lb = LeaderboardBridge(js: { [weak self] in self?.js($0) })
        store = StoreManager(js: { [weak self] in self?.js($0) })
        ads = AdsManager(host: self, js: { [weak self] in self?.js($0) }, adFree: { [weak self] in self?.store.adFree ?? false })

        web.load(URLRequest(url: URL(string: "\(Self.scheme)://app/www/index.html")!))

        NotificationCenter.default.addObserver(self, selector: #selector(willResign), name: UIApplication.willResignActiveNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(didBecomeActive), name: UIApplication.didBecomeActiveNotification, object: nil)
    }

    /// Test runs in CI pass -ciLevel: no ad/consent screens, and a level starts by itself.
    #if DEBUG
    private let ciRun = ProcessInfo.processInfo.arguments.contains("-ciLevel")
    #else
    private let ciRun = false  // never in App Store builds
    #endif

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if !ciRun { ads.start() }
    }

    override var prefersStatusBarHidden: Bool { true }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
    override var preferredScreenEdgesDeferringSystemGestures: UIRectEdge { .all }
    override var supportedInterfaceOrientations: UIInterfaceOrientationMask { .landscape }

    @objc private func willResign() { js("window.__appPause&&window.__appPause()") }
    @objc private func didBecomeActive() { store.refresh() }

    func js(_ code: String) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self, self.loaded else { return }
            self.web.evaluateJavaScript(code, completionHandler: nil)
        }
    }

    /// Pushes the store state the game reads synchronously (prices, owned items, pending gems).
    func pushState() {
        js("window.__iosSet&&__iosSet(\(store.stateJSON(privacy: ads.privacyRequired)))")
        js("window.__iosSet&&__iosSet({country:'\(LeaderboardBridge.country)'})")
    }

    // MARK: navigation
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        loaded = true
        pushState()
        store.notifyGame(fresh: false)
        if ciRun {
            DispatchQueue.main.asyncAfter(deadline: .now() + 6) { [weak self] in
                self?.js("try{document.querySelectorAll('.diffask').forEach(function(d){d.remove()});S.seenTut=true;startLevel(4);}catch(e){document.title='ERR '+e}")
            }
        }
    }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url else { return decisionHandler(.cancel) }
        if url.scheme == Self.scheme || url.scheme == "about" || url.scheme == "data" || url.scheme == "blob" {
            return decisionHandler(.allow)
        }
        if action.navigationType == .linkActivated || action.targetFrame == nil {
            UIApplication.shared.open(url)
            return decisionHandler(.cancel)
        }
        decisionHandler(.allow)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        loaded = false
        webView.reload()
    }

    // MARK: bridge
    func userContentController(_ uc: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any], let m = body["m"] as? String else { return }
        let a = body["a"]
        switch m {
        case "rewarded": ads.showRewarded(tag: (a as? String) ?? "")
        case "interstitial": ads.showInterstitial()
        case "gameMuted": ads.gameMuted = (a as? Bool) ?? false
        case "buy": if let id = a as? String { store.buy(id) }
        case "restore": store.restore()
        case "tookGems": store.tookGems((a as? NSNumber)?.intValue ?? 0)
        case "privacyOptions": ads.showPrivacyOptions()
        case "lbTokens": lb.tokens((a as? String) ?? "")
        case "log":
            if let o = a as? [String: Any] { lb.log((o["n"] as? String) ?? "", json: (o["j"] as? String) ?? "") }
        case "review":
            if let scene = view.window?.windowScene { SKStoreReviewController.requestReview(in: scene) }
        case "haptic":
            let ms = (a as? NSNumber)?.intValue ?? 40
            let g = UIImpactFeedbackGenerator(style: ms >= 80 ? .heavy : .medium)
            g.impactOccurred()
        default: break
        }
    }

    /// window.AndroidApp for iOS: same method names as the Android bridge, so the game code is unchanged.
    /// Values the game reads synchronously are cached here and refreshed by the app with __iosSet.
    static let bridgeJS = """
    (function(){
      var S={country:'',adFree:false,price:'',prices:'{}',owned:'[]',gems:0,privacy:false};
      function post(m,a){try{window.webkit.messageHandlers.app.postMessage({m:m,a:(a===undefined?null:a)});}catch(e){}}
      window.__IOS=true;
      window.__iosSet=function(o){for(var k in o)S[k]=o[k];};
      window.AndroidApp={
        isAdFree:function(){return !!S.adFree;},
        removeAdsPrice:function(){return S.price||'';},
        rewarded:function(t){post('rewarded',String(t));},
        interstitial:function(){post('interstitial');},
        gameMuted:function(m){post('gameMuted',!!m);},
        buyRemoveAds:function(){post('buy','remove_ads');},
        buy:function(id){post('buy',String(id));},
        prices:function(){return S.prices||'{}';},
        owned:function(){return S.owned||'[]';},
        takeGems:function(){var n=S.gems|0;if(n>0){S.gems=0;post('tookGems',n);}return n;},
        privacyRequired:function(){return !!S.privacy;},
        privacyOptions:function(){post('privacyOptions');},
        logEvent:function(n,j){post('log',{n:String(n),j:String(j||'')});},
        lbTokens:function(id){post('lbTokens',String(id));},
        country:function(){return S.country||'';},
        restore:function(){post('restore');},
        requestReview:function(){post('review');}
      };
      try{Object.defineProperty(navigator,'vibrate',{value:function(ms){post('haptic',(ms|0)||40);return true;},configurable:true});}catch(e){}
      var st=document.createElement('style');st.textContent='*{-webkit-touch-callout:none;-webkit-user-select:none;}';
      document.addEventListener('DOMContentLoaded',function(){document.head.appendChild(st);});
    })();
    """
}

/// Avoids a retain cycle between WKUserContentController and the view controller.
private final class WeakHandler: NSObject, WKScriptMessageHandler {
    weak var target: WKScriptMessageHandler?
    init(_ t: WKScriptMessageHandler) { target = t }
    func userContentController(_ uc: WKUserContentController, didReceive message: WKScriptMessage) {
        target?.userContentController(uc, didReceive: message)
    }
}

/// Serves files from the app bundle for crystalhold://app/<path>.
private final class BundleSchemeHandler: NSObject, WKURLSchemeHandler {
    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url, let root = Bundle.main.resourceURL else {
            task.didFailWithError(URLError(.badURL)); return
        }
        var path = url.path.removingPercentEncoding ?? url.path
        if path.hasSuffix("/") { path += "index.html" }
        let file = root.appendingPathComponent(String(path.drop(while: { $0 == "/" })))
        guard file.standardized.path.hasPrefix(root.standardized.path),
              let data = try? Data(contentsOf: file) else {
            let r = HTTPURLResponse(url: url, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil)!
            task.didReceive(r); task.didReceive(Data()); task.didFinish(); return
        }
        let mime = UTType(filenameExtension: file.pathExtension)?.preferredMIMEType ?? "application/octet-stream"
        let headers = ["Content-Type": mime, "Content-Length": "\(data.count)", "Access-Control-Allow-Origin": "*", "Cache-Control": "no-cache"]
        let r = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: headers)!
        task.didReceive(r)
        task.didReceive(data)
        task.didFinish()
    }

    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {}
}

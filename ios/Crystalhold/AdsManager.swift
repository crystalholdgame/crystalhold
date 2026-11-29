import UIKit
import AVFoundation
import AppTrackingTransparency
import GoogleMobileAds
import UserMessagingPlatform

/// Rewarded + interstitial ads (Google AdMob), with Google's consent form (EU) and Apple's tracking prompt.
/// The game is told with window.__onRewarded(tag, ok) and window.__onInterDone().
final class AdsManager: NSObject, FullScreenContentDelegate {
    private weak var host: UIViewController?
    private let js: (String) -> Void
    private let adFree: () -> Bool
    private var rewarded: RewardedAd?
    private var interstitial: InterstitialAd?
    private var loadingRewarded = false, loadingInterstitial = false
    private var started = false, sdkReady = false
    private var rewardTag = "", earned = false, showingRewarded = false
    var gameMuted = false
    private(set) var privacyRequired = false

    init(host: UIViewController, js: @escaping (String) -> Void, adFree: @escaping () -> Bool) {
        self.host = host
        self.js = js
        self.adFree = adFree
    }

    func start() {
        guard !started else { return }
        started = true
        let params = RequestParameters()
        ConsentInformation.shared.requestConsentInfoUpdate(with: params) { [weak self] _ in
            guard let self = self, let vc = self.host else { return }
            ConsentForm.loadAndPresentIfRequired(from: vc) { [weak self] _ in
                guard let self = self else { return }
                self.privacyRequired = ConsentInformation.shared.privacyOptionsRequirementStatus == .required
                self.askTrackingThenStart()
            }
        }
        // Ads may already be allowed from an earlier launch.
        if ConsentInformation.shared.canRequestAds { askTrackingThenStart() }
    }

    private func askTrackingThenStart() {
        guard ConsentInformation.shared.canRequestAds, !sdkReady else { return }
        let begin = { [weak self] in
            guard let self = self, !self.sdkReady else { return }
            self.sdkReady = true
            MobileAds.shared.start { [weak self] _ in
                DispatchQueue.main.async {
                    self?.loadRewarded()
                    self?.loadInterstitial()
                    self?.js("window.renderStoreBtns&&renderStoreBtns()")
                }
            }
        }
        if #available(iOS 14.5, *), ATTrackingManager.trackingAuthorizationStatus == .notDetermined {
            ATTrackingManager.requestTrackingAuthorization { _ in DispatchQueue.main.async { begin() } }
        } else {
            begin()
        }
    }

    private func loadRewarded() {
        guard sdkReady, rewarded == nil, !loadingRewarded else { return }
        loadingRewarded = true
        RewardedAd.load(with: Config.rewardedUnit, request: Request()) { [weak self] ad, err in
            guard let self = self else { return }
            self.loadingRewarded = false
            if let ad = ad { ad.fullScreenContentDelegate = self; self.rewarded = ad }
            else { DispatchQueue.main.asyncAfter(deadline: .now() + 30) { self.loadRewarded() } }
        }
    }

    private func loadInterstitial() {
        guard sdkReady, !adFree(), interstitial == nil, !loadingInterstitial else { return }
        loadingInterstitial = true
        InterstitialAd.load(with: Config.interstitialUnit, request: Request()) { [weak self] ad, err in
            guard let self = self else { return }
            self.loadingInterstitial = false
            if let ad = ad { ad.fullScreenContentDelegate = self; self.interstitial = ad }
            else { DispatchQueue.main.asyncAfter(deadline: .now() + 60) { self.loadInterstitial() } }
        }
    }

    func showRewarded(tag: String) {
        DispatchQueue.main.async { [self] in
            guard let ad = rewarded, let vc = host else {
                reportReward(tag, false); loadRewarded(); return
            }
            rewarded = nil
            rewardTag = tag; earned = false; showingRewarded = true
            ad.present(from: vc) { [weak self] in self?.earned = true }
        }
    }

    func showInterstitial() {
        DispatchQueue.main.async { [self] in
            guard !adFree(), let ad = interstitial, let vc = host else {
                js("window.__onInterDone&&__onInterDone()"); loadInterstitial(); return
            }
            interstitial = nil
            showingRewarded = false
            ad.present(from: vc)
        }
    }

    private func reportReward(_ tag: String, _ ok: Bool) {
        let safe = tag.replacingOccurrences(of: "'", with: "").replacingOccurrences(of: "\\", with: "")
        js("window.__onRewarded&&__onRewarded('\(safe)',\(ok))")
    }

    private func finished() {
        if showingRewarded { reportReward(rewardTag, earned); showingRewarded = false; loadRewarded() }
        else { js("window.__onInterDone&&__onInterDone()"); loadInterstitial() }
        // Give the audio back: other apps (Spotify etc.) are told they may resume their music.
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        try? AVAudioSession.sharedInstance().setCategory(.ambient, mode: .default, options: [.mixWithOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    func adDidDismissFullScreenContent(_ ad: FullScreenPresentingAd) { finished() }

    func ad(_ ad: FullScreenPresentingAd, didFailToPresentFullScreenContentWithError error: Error) {
        if showingRewarded { earned = false }
        finished()
    }

    func showPrivacyOptions() {
        DispatchQueue.main.async { [self] in
            guard let vc = host else { return }
            ConsentForm.presentPrivacyOptionsForm(from: vc) { _ in }
        }
    }
}

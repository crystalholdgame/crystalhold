import Foundation

/// Ad unit ids for the iOS app (AdMob app ca-app-pub-4109864973183823~1754476812).
/// Debug builds use Google's public TEST ids so developer taps never count as invalid traffic.
enum Config {
    #if DEBUG
    static let rewardedUnit = "ca-app-pub-3940256099942544/1712485313"
    #else
    static let rewardedUnit = "ca-app-pub-4109864973183823/4046819420"
    #endif
    /// Not used since 1.8.0 (no ads between levels); kept on the test id.
    static let interstitialUnit = "ca-app-pub-3940256099942544/4411468910"

    /// Same product ids as on Google Play, created again in App Store Connect.
    static let nonConsumables = ["remove_ads", "hero_archer", "hero_ice", "hero_fire", "hero_thunder", "hero_laser",
                                 "hero_dragon", "hero_wolfm", "hero_hoop", "hero_goal", "heroes_pack"]
    static let gemPacks: [String: Int] = ["gems_s": 100, "gems_m": 300, "gems_l": 700, "gems_xl": 1600]
}

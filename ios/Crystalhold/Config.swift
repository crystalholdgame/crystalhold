import Foundation

/// Product ids for the iOS app.
enum Config {
    /// Same product ids as on Google Play, created again in App Store Connect.
    static let nonConsumables = ["hero_archer", "hero_ice", "hero_fire", "hero_thunder", "hero_laser",
                                 "hero_dragon", "hero_wolfm", "hero_hoop", "hero_goal", "heroes_pack"]
    static let gemPacks: [String: Int] = ["gems_s": 100, "gems_m": 300, "gems_l": 700, "gems_xl": 1600]
}

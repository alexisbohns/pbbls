import SwiftUI

/// A voice machine's look (spec "The skin contract"): it draws a snapshot and
/// sends intents, nothing else. No state machine, no timers, no `Task`, no
/// audio. The host owns the clock, the scaling, VoiceOver and the haptics.
protocol VoiceMachineSkin: View {
    init(snapshot: VoiceMachineSnapshot, reduceMotion: Bool, send: @escaping (VoiceMachineIntent) -> Void)
    /// A stable slug, e.g. "magneto".
    static var id: String { get }
    /// The natural size in points; every drawn key is at least 44 × 44 at this size.
    static var size: CGSize { get }
}

enum VoiceMachineSkins {
    /// The skin every host draws until a picker exists.
    static var `default`: any VoiceMachineSkin.Type { MagnetoSkin.self }
}

import Foundation

/// The stone ceremony's haptic score (#1691): the events each act plays, as pure arithmetic
/// so the tests can assert them without hardware. `hapticsOn` is the user's preference; a
/// quiet valence plays nothing either way.
enum StoneCeremonyScore {
    private static func event(_ at: Double, _ intensity: Float, _ sharpness: Float) -> IntroHapticEvent {
        IntroHapticEvent(at: at, tick: IntroTick(intensity: intensity, sharpness: sharpness))
    }

    // MARK: Act 1

    /// Act 1, from the first frame: the thud and its echo.
    static func act1(_ t: StoneCeremonyTimeline, hapticsOn: Bool) -> [IntroHapticEvent] {
        guard hapticsOn, !t.quiet else { return [] }
        guard t.mode == .full else { return [event(t.contact, 0.50, 0.40)] }

        let thudIntensity = [Float(0.55), 0.75, 0.95][index(of: t.size)]
        let thudSharpness: Float
        switch t.polarity {
        case .lowlight: thudSharpness = 0.25
        case .neutral: thudSharpness = 0.45
        case .highlight: thudSharpness = 0.80
        }
        return [
            event(t.contact, thudIntensity, thudSharpness),
            event(t.contact + 0.070, thudIntensity * 0.35, thudSharpness - 0.10)
        ]
    }

    // MARK: Act 2

    /// Act 2, from Continue: the tap on the button, and the stone landing on its day.
    static func act2(_ t: StoneCeremonyTimeline, hapticsOn: Bool) -> [IntroHapticEvent] {
        guard hapticsOn, !t.quiet else { return [] }
        let tap = event(0, 0.30, 0.45)
        guard t.mode == .full else { return [tap] }
        return [tap, event(t.landing, [Float(0.45), 0.55, 0.65][index(of: t.size)], 0.50)]
    }

    // MARK: Helpers

    private static func index(of size: ValenceSizeGroup) -> Int {
        switch size {
        case .small: return 0
        case .medium: return 1
        case .large: return 2
        }
    }
}

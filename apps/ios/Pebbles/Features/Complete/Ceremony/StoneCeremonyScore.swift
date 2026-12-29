import Foundation

/// One continuous vibration: `strength` is sampled evenly over its life, 0 to 1.
struct StoneCeremonyGrain: Equatable, Sendable {
    let at: TimeInterval
    let lasts: TimeInterval
    let strength: [Float]
}

/// The stone ceremony's haptic score (#1691): the events each act plays, as pure arithmetic
/// so the tests can assert them without hardware. `hapticsOn` is the user's preference; a
/// quiet valence plays nothing either way.
enum StoneCeremonyScore {
    /// The tool in the stone, at its full pace.
    static let grainStrength: Float = 0.22

    private static func event(_ at: Double, _ intensity: Float, _ sharpness: Float) -> IntroHapticEvent {
        IntroHapticEvent(at: at, tick: IntroTick(intensity: intensity, sharpness: sharpness))
    }

    // MARK: Act 1

    /// Act 1, from the first frame: the thud and its echo; then the birth's touches, one as each stroke
    /// starts and one when the sign is cut, and what gives way in the break.
    static func act1(_ t: StoneCeremonyTimeline, clock: StoneBirthClock? = nil,
                     hapticsOn: Bool) -> [IntroHapticEvent] {
        guard hapticsOn, !t.quiet else { return [] }
        guard t.mode == .full else { return [event(t.contact, 0.50, 0.40)] }

        let thudIntensity = [Float(0.55), 0.75, 0.95][index(of: t.size)]
        let thudSharpness: Float
        switch t.polarity {
        case .lowlight: thudSharpness = 0.25
        case .neutral: thudSharpness = 0.45
        case .highlight: thudSharpness = 0.80
        }
        let landing = [
            event(t.contact, thudIntensity, thudSharpness),
            event(t.contact + 0.070, thudIntensity * 0.35, thudSharpness - 0.10)
        ]
        guard t.birth != nil, let clock else { return landing }
        let shocks = clock.shocks.enumerated().map { index, at in
            index == 0 ? event(t.contact + at, 0.60, 0.70) : event(t.contact + at, 0.20, 0.40)
        }
        var touches: [IntroHapticEvent] = []
        if !clock.strokes.isEmpty {
            touches = clock.strokes.map { event(t.contact + $0.at, 0.12, 0.85) }
            touches.append(event(t.contact + clock.closes + 0.12, 0.45, 0.60))
        }
        return apart(landing + (shocks + touches).sorted { $0.at < $1.at })
    }

    /// The tool from its first touch to its last, felt under everything else. It lightens where the
    /// tool slows, and never stops.
    static func grain(_ t: StoneCeremonyTimeline, clock: StoneBirthClock?, hapticsOn: Bool) -> StoneCeremonyGrain? {
        guard hapticsOn, !t.quiet, t.birth != nil, let clock, clock.closes > clock.begins,
              clock.pressure.count > 1 else { return nil }
        return StoneCeremonyGrain(at: t.contact + clock.begins, lasts: clock.closes - clock.begins,
                                  strength: clock.pressure.map { Float(min($0 * $0, 1)) })
    }

    /// Two events closer than the floor blur into one: the lighter is dropped.
    private static func apart(_ events: [IntroHapticEvent]) -> [IntroHapticEvent] {
        events.reduce(into: []) { kept, next in
            guard let last = kept.last, next.at - last.at < IntroHaptics.floor else { return kept.append(next) }
            if next.tick.intensity > last.tick.intensity { kept[kept.count - 1] = next }
        }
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

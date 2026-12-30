import Foundation

/// The stone ceremony's haptic score (#1691, #1939): what each act makes the hand feel, as pure
/// arithmetic so the tests can assert it without hardware. What is seen is felt, whatever the
/// moment: a hard one weighs as much as a good one. The birth's own part comes from the package.
enum StoneCeremonyScore {
    static let silence = StoneBirthFeel(taps: [], hums: [])

    /// An image of the birth is asked for, drawn, then shown: about two frames.
    static let imageDelay = 0.03

    private static func tap(_ at: Double, _ force: Float, _ edge: Float) -> StoneBirthFeel.Tap {
        StoneBirthFeel.Tap(at: at, force: force, edge: edge)
    }

    /// Act 1, from the first frame: the stone meets the ground with its weight, then its birth.
    static func act1(_ t: StoneCeremonyTimeline, feel: StoneBirthFeel? = nil, hapticsOn: Bool) -> StoneBirthFeel {
        guard hapticsOn else { return silence }
        guard t.mode == .full else { return StoneBirthFeel(taps: [tap(t.contact, 0.50, 0.40)], hums: []) }

        let force = [Float(0.80), 0.90, 1.00][index(of: t.size)]
        let edge: Float
        switch t.polarity {
        case .lowlight: edge = 0.25
        case .neutral: edge = 0.45
        case .highlight: edge = 0.80
        }
        let landing = [tap(t.contact, force, edge), tap(t.contact + 0.070, force * 0.45, edge - 0.10)]
        let weight = StoneBirthFeel.Hum(at: t.contact, lasts: 0.16, force: [force * 0.8, force * 0.3, 0], edge: 0.10)
        let begins = t.contact + imageDelay
        let born = t.birth == nil ? silence : feel ?? silence
        return StoneBirthFeel(
            taps: landing + born.taps.map { tap(begins + $0.at, $0.force, $0.edge) },
            hums: [weight] + born.hums.map {
                StoneBirthFeel.Hum(at: begins + $0.at, lasts: $0.lasts, force: $0.force, edge: $0.edge)
            })
    }

    /// Act 2, from Continue: the tap on the button, and the stone landing on its day.
    static func act2(_ t: StoneCeremonyTimeline, hapticsOn: Bool) -> StoneBirthFeel {
        guard hapticsOn else { return silence }
        let press = tap(0, 0.45, 0.45)
        guard t.mode == .full else { return StoneBirthFeel(taps: [press], hums: []) }
        let force = [Float(0.70), 0.80, 0.90][index(of: t.size)]
        return StoneBirthFeel(taps: [press, tap(t.landing, force, 0.50)], hums: [])
    }

    /// The stone is finished at once: one blow for all the tool had left to do.
    static func skip(hapticsOn: Bool) -> StoneBirthFeel {
        hapticsOn ? StoneBirthFeel(taps: [tap(0, 0.80, 0.45)], hums: []) : silence
    }

    private static func index(of size: ValenceSizeGroup) -> Int {
        switch size {
        case .small: return 0
        case .medium: return 1
        case .large: return 2
        }
    }
}

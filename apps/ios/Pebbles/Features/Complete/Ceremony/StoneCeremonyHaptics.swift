import CoreHaptics
import Foundation
import os

/// What the ceremony's driver asks of the haptics; the tests stand in a spy.
@MainActor
protocol StoneCeremonyHapticPlaying: AnyObject {
    /// Starts the engine early, so the first event is not late.
    func prepare()
    /// Plays `score` from `begin`, the instant the frames count from.
    func play(_ score: StoneBirthFeel, startingAt begin: Date)
    func stop()
}

/// The stone ceremony's haptics (#1691): an act's taps as one Core Haptics pattern, and each hum as
/// its own under them, all on the engine's clock, so every one keeps its exact time. Its own engine,
/// like `IntroHaptics`: no hardware, or an engine that fails, plays nothing; the visuals still play.
/// One act sounds at a time.
@MainActor
final class StoneCeremonyHaptics: StoneCeremonyHapticPlaying {
    static let shared = StoneCeremonyHaptics()

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "ceremony")
    private var engine: CHHapticEngine?
    private var players: [CHHapticAdvancedPatternPlayer] = []

    init() {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics else { return }
        do {
            let engine = try CHHapticEngine()
            engine.isAutoShutdownEnabled = true
            // The engine stops on backgrounding and route changes; restart it lazily, as `IntroHaptics` does.
            let logger = logger
            engine.resetHandler = { @Sendable [weak engine] in
                do {
                    try engine?.start()
                } catch {
                    logger.error("ceremony haptic restart failed: \(error.localizedDescription, privacy: .public)")
                }
            }
            self.engine = engine
        } catch {
            logger.error("ceremony haptic engine init failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    func prepare() {
        guard let engine, HapticsPreference.isOn() else { return }
        do {
            try engine.start()
        } catch {
            logger.error("ceremony haptic engine start failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    func play(_ score: StoneBirthFeel, startingAt begin: Date) {
        guard let engine, HapticsPreference.isOn(), !score.isEmpty else { return }
        stop()
        do {
            try engine.start()
            // A cold engine takes about a tenth of a second. The score does not wait for it: what is
            // still to come keeps its time, and what is due plays at once.
            let zero = max(begin, .now).addingTimeInterval(Self.makingPlayers)
            let score = score.from(zero.timeIntervalSince(begin))
            // A hum on its own: its curve would weaken every event of a pattern they share.
            let patterns = (score.taps.isEmpty ? [] : [try Self.pattern(score.taps)])
                + (try score.hums.map { try Self.pattern($0) })
            players = try patterns.map { try engine.makeAdvancedPlayer(with: $0) }
            let start = engine.currentTime + max(0, zero.timeIntervalSinceNow)
            for player in players { try player.start(atTime: start) }
        } catch {
            logger.error("ceremony haptic play failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    /// Longer than it takes to make an act's players once the engine runs (5 ms on an iPhone 15).
    private static let makingPlayers = 0.010

    func stop() {
        let playing = players
        players = []
        for player in playing {
            do {
                try player.stop(atTime: CHHapticTimeImmediate)
            } catch {
                logger.warning("ceremony haptic stop failed: \(error.localizedDescription, privacy: .public)")
            }
        }
    }

    nonisolated static func pattern(_ taps: [StoneBirthFeel.Tap]) throws -> CHHapticPattern {
        let events = taps.map { tap in
            CHHapticEvent(eventType: .hapticTransient, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: tap.force),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: tap.edge)
            ], relativeTime: tap.at)
        }
        return try CHHapticPattern(events: events, parameters: [])
    }

    /// The most points Core Haptics takes in one curve.
    private nonisolated static let curvePoints = 16

    nonisolated static func pattern(_ hum: StoneBirthFeel.Hum) throws -> CHHapticPattern {
        // At full force: the curve alone says how much of it is felt.
        let event = CHHapticEvent(eventType: .hapticContinuous, parameters: [
            CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
            CHHapticEventParameter(parameterID: .hapticSharpness, value: hum.edge)
        ], relativeTime: hum.at, duration: hum.lasts)
        let step = hum.lasts / Double(hum.force.count - 1)
        // Each curve starts on the last point of the one before.
        let curves = stride(from: 0, to: hum.force.count - 1, by: curvePoints - 1).map { first in
            let points = hum.force[first..<min(first + curvePoints, hum.force.count)]
            return CHHapticParameterCurve(
                parameterID: .hapticIntensityControl,
                controlPoints: points.enumerated().map {
                    CHHapticParameterCurve.ControlPoint(relativeTime: Double($0.offset) * step, value: $0.element)
                },
                relativeTime: hum.at + Double(first) * step)
        }
        return try CHHapticPattern(events: [event], parameterCurves: curves)
    }
}

import CoreHaptics
import Foundation
import os

/// What the ceremony's driver asks of the haptics; the tests stand in a spy.
@MainActor
protocol StoneCeremonyHapticPlaying: AnyObject {
    /// Starts the engine early, so the first event is not late.
    func prepare()
    /// Plays `events` as one pattern and `grain` under them, from `begin`, the instant the frames start.
    func play(_ events: [IntroHapticEvent], grain: StoneCeremonyGrain?, startingAt begin: Date)
    func stop()
}

/// The stone ceremony's haptics (#1691): an act as one Core Haptics pattern of transients, so the
/// events keep their exact times. Its own engine, like `IntroHaptics`: no hardware, or an engine
/// that fails, plays nothing; the visuals still play. One act sounds at a time.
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

    func play(_ events: [IntroHapticEvent], grain: StoneCeremonyGrain?, startingAt begin: Date) {
        guard let engine, HapticsPreference.isOn(), !events.isEmpty else { return }
        stop()
        do {
            try engine.start()
            // The grain on its own: its curve would weaken every event of a pattern they share.
            let patterns = [try Self.pattern(events)] + (try grain.map { [try Self.pattern($0)] } ?? [])
            players = try patterns.map { try engine.makeAdvancedPlayer(with: $0) }
            // Timed after the engine's start and the players' making, so a cold start can't put the
            // events behind the frames.
            let start = engine.currentTime + max(0, begin.timeIntervalSinceNow)
            for player in players { try player.start(atTime: start) }
        } catch {
            logger.error("ceremony haptic play failed: \(error.localizedDescription, privacy: .public)")
        }
    }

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

    nonisolated static func pattern(_ events: [IntroHapticEvent]) throws -> CHHapticPattern {
        let hapticEvents = events.map { event in
            CHHapticEvent(eventType: .hapticTransient, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: event.tick.intensity),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: event.tick.sharpness)
            ], relativeTime: event.at)
        }
        return try CHHapticPattern(events: hapticEvents, parameters: [])
    }

    /// The most points Core Haptics takes in one curve.
    private nonisolated static let curvePoints = 16

    nonisolated static func pattern(_ grain: StoneCeremonyGrain) throws -> CHHapticPattern {
        let event = CHHapticEvent(eventType: .hapticContinuous, parameters: [
            CHHapticEventParameter(parameterID: .hapticIntensity, value: StoneCeremonyScore.grainStrength),
            CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.50)
        ], relativeTime: grain.at, duration: grain.lasts)
        let step = grain.lasts / Double(grain.strength.count - 1)
        // Each curve starts on the last point of the one before.
        let curves = stride(from: 0, to: grain.strength.count - 1, by: curvePoints - 1).map { first in
            let points = grain.strength[first..<min(first + curvePoints, grain.strength.count)]
            return CHHapticParameterCurve(
                parameterID: .hapticIntensityControl,
                controlPoints: points.enumerated().map {
                    CHHapticParameterCurve.ControlPoint(relativeTime: Double($0.offset) * step, value: $0.element)
                },
                relativeTime: grain.at + Double(first) * step)
        }
        return try CHHapticPattern(events: [event], parameterCurves: curves)
    }
}

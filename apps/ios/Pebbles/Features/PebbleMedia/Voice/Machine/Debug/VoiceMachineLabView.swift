#if DEBUG
import os
import SwiftUI

/// Settings → Developer → Voice machine: the host on a fake driver, to look at
/// every phase of the default skin and press its keys without a microphone.
/// A key moves the fake to the phase the real machine would reach.
struct VoiceMachineLabView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var phase: VoiceMachineSnapshot.Phase = .empty
    @State private var seconds: Double = 20
    @State private var isNight = false

    private static let takeSeconds: TimeInterval = 42
    private static let capSeconds = TimeInterval(VoiceLimits.maxMs / 1000)
    private static let phases: [(VoiceMachineSnapshot.Phase, String)] = [
        (.empty, "empty"), (.recording, "recording"), (.recorded, "recorded"), (.playing, "playing"),
        (.paused, "paused"), (.finished, "finished"), (.loading, "loading"), (.unavailable, "unavailable"),
        (.denied, "denied"), (.uploading, "uploading"), (.uploadFailed, "uploadFailed")
    ]
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-machine-lab")

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    VoiceMachineHost(snapshot: { _ in snapshot }, send: receive)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, Spacing.lg)
                        .environment(\.colorScheme, isNight ? .dark : .light)
                        .listRowBackground(isNight ? Color.pebbles.inverseSurface : Color.pebbles.surface)
                }
                Section {
                    Picker(selection: $phase) {
                        ForEach(Self.phases, id: \.1) { Text(verbatim: $0.1).tag($0.0) }
                    } label: { Text(verbatim: "Phase") }
                    VStack(alignment: .leading) {
                        Text(verbatim: "Time \(Int(seconds)) s")
                        Slider(value: $seconds, in: 0...Self.capSeconds)
                    }
                    Toggle(isOn: $isNight) { Text(verbatim: "Night") }
                }
            }
            .navigationTitle(Text(verbatim: "Voice machine"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { dismiss() } label: { Text(verbatim: "Close") }
                }
            }
        }
    }

    private var snapshot: VoiceMachineSnapshot {
        let allowed = VoiceMachinePhaseLogic.allowed(phase)
        let recording = phase == .recording
        let hasTake = ![.empty, .recording, .denied].contains(phase)
        let duration = recording ? seconds : (hasTake ? Self.takeSeconds : 0)
        let elapsed = recording ? seconds : min(seconds, duration)
        return VoiceMachineSnapshot(
            phase: phase,
            elapsed: elapsed,
            duration: duration,
            remaining: recording ? Self.capSeconds - seconds : duration - elapsed,
            level: 0,
            canRecord: allowed.contains(.record),
            canPlay: allowed.contains(.play),
            canStop: allowed.contains(.stop),
            canRedo: allowed.contains(.redo),
            date: nil,
            secondsLeft: recording ? Int((Self.capSeconds - seconds).rounded(.up)) : 0,
            isNearCap: recording && Self.capSeconds - seconds <= 5
        )
    }

    private func receive(_ intent: VoiceMachineIntent) {
        logger.debug("""
            intent \(String(describing: intent), privacy: .public) in \(String(describing: phase), privacy: .public)
            """)
        switch intent {
        case .record: phase = .recording
        case .stop: phase = .recorded
        case .play: phase = .playing
        case .pause: phase = .paused
        case .redo: phase = .empty
        case .retryUpload: phase = .uploading
        }
    }
}
#endif

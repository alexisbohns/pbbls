import SwiftUI

/// Draws the default voice machine skin and does everything a skin must not:
/// the display-linked clock, fitting the width, VoiceOver and haptics.
///
/// The clock runs only while the tape moves (recording or playing). The skin is
/// scaled down to the offered width, never up and never below 0.9; narrower than
/// that, the host keeps 0.9 and the caller scrolls sideways.
struct VoiceMachineHost: View {
    typealias SnapshotProvider = @MainActor (ContinuousClock.Instant) -> VoiceMachineSnapshot
    typealias Sender = @MainActor (VoiceMachineIntent) -> Void

    private let snapshotAt: SnapshotProvider
    private let send: Sender

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var isMoving = false

    static let minimumScale: CGFloat = 0.9

    init(model: VoiceMachineModel) {
        self.init(snapshot: { model.snapshot(now: $0) }, send: { model.send($0) })
    }

    /// A driver other than the model: the Debug lab and the reference renders.
    init(snapshot: @escaping SnapshotProvider, send: @escaping Sender) {
        self.snapshotAt = snapshot
        self.send = send
    }

    var body: some View {
        let size = VoiceMachineSkins.default.size
        TimelineView(.animation(paused: !isMoving)) { _ in
            let snapshot = snapshotAt(.now)
            GeometryReader { proxy in
                Self.skin(VoiceMachineSkins.default, snapshot: snapshot, reduceMotion: reduceMotion) { intent in
                    accept(intent, in: snapshot)
                }
                .frame(width: size.width, height: size.height)
                .scaleEffect(Self.scale(forWidth: proxy.size.width, natural: size.width), anchor: .topLeading)
                .accessibilityHidden(true)
            }
            .aspectRatio(size.width / size.height, contentMode: .fit)
            .frame(minWidth: size.width * Self.minimumScale, maxWidth: size.width)
            .overlay { accessibilityKeys(snapshot) }
            .onChange(of: Self.moves(snapshot.phase), initial: true) { _, moving in
                isMoving = moving
            }
        }
    }

    private static func skin<S: VoiceMachineSkin>(
        _ type: S.Type, snapshot: VoiceMachineSnapshot, reduceMotion: Bool,
        send: @escaping (VoiceMachineIntent) -> Void
    ) -> AnyView {
        AnyView(S(snapshot: snapshot, reduceMotion: reduceMotion, send: send))
    }

    private func accept(_ intent: VoiceMachineIntent, in snapshot: VoiceMachineSnapshot) {
        guard Self.actions(for: snapshot).contains(intent) else { return }
        TapHaptics.play(.advance)
        send(intent)
    }

    // MARK: - Accessibility

    /// One element per action the machine takes now; the drawn keys are hidden.
    private func accessibilityKeys(_ snapshot: VoiceMachineSnapshot) -> some View {
        HStack(spacing: 0) {
            ForEach(Self.actions(for: snapshot), id: \.self) { intent in
                Color.clear
                    .accessibilityElement()
                    .accessibilityLabel(Self.label(intent))
                    .accessibilityValue(Text("\(Self.spokenTimeLeft(snapshot)) left"))
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { accept(intent, in: snapshot) }
            }
        }
        .allowsHitTesting(false)
    }

    // MARK: - Rules

    /// What the phase allows and the context permits, in the keys' order.
    static func actions(for snapshot: VoiceMachineSnapshot) -> [VoiceMachineIntent] {
        let allowed = VoiceMachinePhaseLogic.allowed(snapshot.phase)
        let order: [VoiceMachineIntent] = [.record, .stop, .play, .pause, .redo, .retryUpload]
        return order.filter { intent in
            guard allowed.contains(intent) else { return false }
            switch intent {
            case .record: return snapshot.canRecord
            case .stop: return snapshot.canStop
            case .play: return snapshot.canPlay
            case .redo: return snapshot.canRedo
            case .pause, .retryUpload: return true
            }
        }
    }

    static func label(_ intent: VoiceMachineIntent) -> Text {
        switch intent {
        case .record: return Text("Record")
        case .stop: return Text("Stop")
        case .play: return Text("Play")
        case .pause: return Text("Pause")
        case .redo: return Text("Record again")
        case .retryUpload: return Text("Retry upload")
        }
    }

    /// The minute before a take, the time to the cap while recording, the time
    /// to the end otherwise; spoken by the system formatter.
    static func spokenTimeLeft(_ snapshot: VoiceMachineSnapshot) -> String {
        let seconds: Int
        if snapshot.phase == .recording {
            seconds = Int((snapshot.remaining - 1e-9).rounded(.up))
        } else if snapshot.duration <= 0 {
            seconds = VoiceLimits.maxMs / 1000
        } else {
            seconds = Int((snapshot.duration - snapshot.elapsed).rounded())
        }
        return VoiceTimeFormat.spoken(ms: max(seconds, 0) * 1000)
    }

    static func moves(_ phase: VoiceMachineSnapshot.Phase) -> Bool {
        phase == .recording || phase == .playing
    }

    static func scale(forWidth width: CGFloat, natural: CGFloat) -> CGFloat {
        guard natural > 0 else { return 1 }
        return min(max(width / natural, minimumScale), 1)
    }
}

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
        // Read here, not only inside the timeline: Observation re-evaluates the host when the model
        // changes while the clock is paused, so a phase change at rest reaches the skin and starts the clock.
        let resting = snapshotAt(.now)
        let paused = !Self.moves(resting.phase)
        TimelineView(.animation(paused: paused)) { _ in
            let snapshot = Self.frameSnapshot(resting: resting, now: .now, provider: snapshotAt)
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

    /// One element per action the machine takes now; the drawn keys are hidden. An element is keyed by its
    /// key slot, not its intent, so VoiceOver focus stays on a key when its action changes (record to stop,
    /// play to pause).
    private func accessibilityKeys(_ snapshot: VoiceMachineSnapshot) -> some View {
        HStack(spacing: 0) {
            ForEach(Self.keys(for: snapshot)) { key in
                let intent = key.intent
                Color.clear
                    .accessibilityElement()
                    .accessibilityLabel(Self.label(intent))
                    .accessibilityValue(Text(verbatim: Self.value(for: intent, in: snapshot) ?? ""))
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { accept(intent, in: snapshot) }
            }
        }
        .allowsHitTesting(false)
    }

    // MARK: - Rules

    /// The snapshot a frame draws: the one the host read at rest, or a fresh
    /// one at `now` while the tape moves. At rest the provider is not read twice.
    static func frameSnapshot(
        resting: VoiceMachineSnapshot, now: ContinuousClock.Instant, provider: SnapshotProvider
    ) -> VoiceMachineSnapshot {
        moves(resting.phase) ? provider(now) : resting
    }

    /// What the phase allows and the context permits, in the drawn order:
    /// record or stop, play or pause, then redo. Retry is not here: the sheet chrome's button is its one control.
    static func actions(for snapshot: VoiceMachineSnapshot) -> [VoiceMachineIntent] {
        let allowed = VoiceMachinePhaseLogic.allowed(snapshot.phase)
        let order: [VoiceMachineIntent] = [.record, .stop, .play, .pause, .redo]
        return order.filter { intent in
            guard allowed.contains(intent) else { return false }
            switch intent {
            case .record: return snapshot.canRecord
            case .stop: return snapshot.canStop
            case .play: return snapshot.canPlay
            case .redo: return snapshot.canRedo
            case .pause: return true
            case .retryUpload: return false
            }
        }
    }

    /// The drawn key an action belongs to. One slot, one VoiceOver element, whichever of its actions is on offer.
    enum KeySlot: Hashable {
        case recordOrStop, playOrPause, redo
    }

    /// An action in the slot it is offered through; the slot is its identity.
    struct Key: Identifiable, Equatable {
        let slot: KeySlot
        let intent: VoiceMachineIntent
        var id: KeySlot { slot }
    }

    /// `actions(for:)`, each in its slot.
    static func keys(for snapshot: VoiceMachineSnapshot) -> [Key] {
        actions(for: snapshot).compactMap { intent in
            slot(of: intent).map { Key(slot: $0, intent: intent) }
        }
    }

    static func slot(of intent: VoiceMachineIntent) -> KeySlot? {
        switch intent {
        case .record, .stop: return .recordOrStop
        case .play, .pause: return .playOrPause
        case .redo: return .redo
        case .retryUpload: return nil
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

    /// The time an element describes, or nil: stop while recording reads the
    /// time left; play and pause read the time into the take over its length;
    /// record, redo and retry carry no value.
    static func value(for intent: VoiceMachineIntent, in snapshot: VoiceMachineSnapshot) -> String? {
        switch intent {
        case .stop where snapshot.phase == .recording:
            return String(localized: "\(VoiceTimeFormat.spoken(ms: snapshot.secondsLeft * 1000)) left")
        case .play, .pause:
            guard snapshot.duration > 0 else { return nil }
            let total = max(1, Int(snapshot.duration.rounded()))
            let into = min(max(Int(snapshot.elapsed.rounded(.down)), 0), total)
            let played = VoiceTimeFormat.spoken(ms: into * 1000)
            let length = VoiceTimeFormat.spoken(ms: total * 1000)
            return String(localized: "\(played) of \(length)")
        default:
            return nil
        }
    }

    static func moves(_ phase: VoiceMachineSnapshot.Phase) -> Bool {
        phase == .recording || phase == .playing
    }

    static func scale(forWidth width: CGFloat, natural: CGFloat) -> CGFloat {
        guard natural > 0 else { return 1 }
        return min(max(width / natural, minimumScale), 1)
    }
}

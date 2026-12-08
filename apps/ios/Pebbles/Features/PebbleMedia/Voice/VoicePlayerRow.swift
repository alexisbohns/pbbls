import SwiftUI

/// A moment's voice note as a row (#1728): play or pause, `m:ss / m:ss`, a
/// draggable progress line, and, where the owner allows, record again, remove
/// and retry. Follows the record flow's photo row (`RecordMomentStep.photoRow`)
/// for metrics and states. Detail screens pass no closures and get a plain
/// player.
///
/// Calling rules: the row never loads the player (the owner decides when, and
/// never on appear) and never plays by itself. A tap on play while the player
/// is still `.idle` calls `onFirstPlay`; the owner loads the voice and then
/// toggles. Any other tap on play toggles the player. Redo and remove each ask
/// for confirmation first, since a recording cannot be recovered, and call
/// `onRedo` / `onRemove` only once it is given. A nil closure hides its control.
struct VoicePlayerRow: View {
    let voice: FormVoice
    let player: VoicePlayer
    /// Play was tapped while the player is `.idle`: load the voice, then toggle.
    let onFirstPlay: () -> Void
    let onRedo: (() -> Void)?
    let onRemove: (() -> Void)?
    let onRetry: (() -> Void)?

    @State private var isRedoConfirmPresented = false
    @State private var isRemoveConfirmPresented = false

    init(
        voice: FormVoice,
        player: VoicePlayer,
        onFirstPlay: @escaping () -> Void,
        onRedo: (() -> Void)? = nil,
        onRemove: (() -> Void)? = nil,
        onRetry: (() -> Void)? = nil
    ) {
        self.voice = voice
        self.player = player
        self.onFirstPlay = onFirstPlay
        self.onRedo = onRedo
        self.onRemove = onRemove
        self.onRetry = onRetry
    }

    private var durationMs: Int {
        switch voice {
        case .existing(let note): note.durationMs
        case .pending(let attached): attached.durationMs
        }
    }

    private var upload: AttachedVoice.UploadState? {
        if case .pending(let attached) = voice { attached.state } else { nil }
    }

    var body: some View {
        VoicePlayerRowContent(
            upload: upload,
            playerState: player.state,
            progress: player.progress,
            durationMs: durationMs,
            onPlay: play,
            onSeek: { player.seek(to: $0) },
            onRedo: onRedo == nil ? nil : { isRedoConfirmPresented = true },
            onRemove: onRemove == nil ? nil : { isRemoveConfirmPresented = true },
            onRetry: onRetry
        )
        .confirmationDialog(
            "Record again? The current voice will be replaced.",
            isPresented: $isRedoConfirmPresented,
            titleVisibility: .visible
        ) {
            Button("Record again", role: .destructive) { onRedo?() }
            Button("Cancel", role: .cancel) {}
        }
        .confirmationDialog(
            "Remove this voice? It can't be recovered.",
            isPresented: $isRemoveConfirmPresented,
            titleVisibility: .visible
        ) {
            Button("Remove", role: .destructive) { onRemove?() }
            Button("Cancel", role: .cancel) {}
        }
    }

    private func play() {
        if player.state == .idle {
            onFirstPlay()
        } else {
            player.toggle()
        }
    }
}

/// The row drawn from plain values, so a preview or a reference render can show
/// any state without a player.
struct VoicePlayerRowContent: View {
    /// The upload state of a pending voice; nil for a saved one.
    let upload: AttachedVoice.UploadState?
    let playerState: VoicePlayer.State
    /// 0 to 1.
    let progress: Double
    let durationMs: Int
    let onPlay: () -> Void
    /// A fraction of the voice, 0 to 1.
    let onSeek: (Double) -> Void
    let onRedo: (() -> Void)?
    let onRemove: (() -> Void)?
    let onRetry: (() -> Void)?
    /// False in the reference renders: the wait arc then stands still at a fixed angle.
    var animatesSpinner = true

    /// The play glyph's side: the photo row's 44 pt hit target.
    @ScaledMetric(relativeTo: .body) private var playSide: CGFloat = 44

    private var isUploading: Bool { upload == .uploading }
    private var hasFailed: Bool { upload == .failed }
    private var canSeek: Bool { [.ready, .playing, .paused].contains(playerState) }

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            HStack(spacing: Spacing.md) {
                leading
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    label
                    if !isUploading && !hasFailed {
                        VoiceProgressLine(progress: progress, isEnabled: canSeek, onSeek: onSeek)
                            .accessibilityLabel("Voice position")
                            .accessibilityValue(Text(verbatim: spokenPosition))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                trailing
            }
            if playerState == .unavailable {
                Text("This voice can't be played right now.")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    // MARK: - Pieces

    @ViewBuilder
    private var leading: some View {
        if isUploading || playerState == .loading {
            VoiceSpinner(animated: animatesSpinner).frame(width: playSide, height: playSide)
        } else if hasFailed {
            PbblsGlyphView(.waveform, size: 24, style: AnyShapeStyle(Color.pebbles.onSurfaceVariant))
                .frame(width: playSide, height: playSide)
        } else {
            Button(action: onPlay) {
                PbblsGlyphView(playerState == .playing ? .stopCircle : .playCircle, size: 40,
                               style: AnyShapeStyle(Color.pebbles.primary))
                    .frame(width: playSide, height: playSide)
            }
            .buttonStyle(.plain)
            .disabled(playerState == .unavailable)
            .opacity(playerState == .unavailable ? 0.38 : 1)
            .accessibilityLabel(playerState == .playing ? "Pause voice" : "Play voice")
        }
    }

    @ViewBuilder
    private var label: some View {
        if isUploading {
            Text("Uploading…").pebblesFont(.subhead).foregroundStyle(Color.pebbles.onSurfaceVariant)
        } else if hasFailed {
            Text("Upload failed").pebblesFont(.subhead).foregroundStyle(Color.pebbles.error)
        } else {
            Text(verbatim: "\(VoiceTimeFormat.clock(ms: elapsedMs)) / \(VoiceTimeFormat.clock(ms: durationMs))")
                .pebblesFont(.subhead)
                .monospacedDigit()
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .accessibilityHidden(true)
        }
    }

    @ViewBuilder
    private var trailing: some View {
        if hasFailed, let onRetry {
            Button("Retry", action: onRetry)
                .pebblesFont(.subhead)
                .foregroundStyle(Color.pebbles.primary)
                .frame(minWidth: 44, minHeight: 44)
        }
        if let onRedo {
            Button(action: onRedo) {
                PbblsGlyphView(.againBackward, .row, style: AnyShapeStyle(Color.pebbles.onSurfaceVariant))
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Record again")
        }
        if let onRemove {
            Button(action: onRemove) {
                Image(systemName: "xmark")
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Remove voice")
        }
    }

    private var elapsedMs: Int {
        VoiceTimeFormat.elapsedMs(progress: progress, durationMs: durationMs)
    }

    /// "21 seconds of 42 seconds", for the progress line.
    private var spokenPosition: String {
        String(localized: "\(VoiceTimeFormat.spoken(ms: elapsedMs)) of \(VoiceTimeFormat.spoken(ms: durationMs))")
    }
}

/// The wait indicator in the play slot: the photo row's 270 degree arc, turning
/// slowly when `animated` (still under Reduce Motion, and still in the reference
/// renders). A `ProgressView` is UIKit-backed and cannot be drawn by them.
private struct VoiceSpinner: View {
    let animated: Bool
    @State private var angle = -90.0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Circle().trim(from: 0, to: 0.75)
            .stroke(Color.pebbles.primary, style: StrokeStyle(lineWidth: 3, lineCap: .round))
            .frame(width: 28, height: 28)
            .rotationEffect(.degrees(angle))
            .onAppear {
                guard animated, !reduceMotion else { return }
                withAnimation(.linear(duration: 1).repeatForever(autoreverses: false)) { angle = 270 }
            }
    }
}

/// A capsule track with a filled portion, drawn with tokens; a tap or a drag
/// seeks. No waveform.
private struct VoiceProgressLine: View {
    let progress: Double
    let isEnabled: Bool
    let onSeek: (Double) -> Void

    private static let thickness: CGFloat = 6
    /// The touch target around the 6 pt line.
    private static let hitHeight: CGFloat = 28

    var body: some View {
        GeometryReader { proxy in
            let width = proxy.size.width
            ZStack(alignment: .leading) {
                Capsule().fill(Color.pebbles.surfaceContainerHighest)
                Capsule()
                    .fill(isEnabled ? Color.pebbles.primary : Color.pebbles.onSurfaceVariant.opacity(0.38))
                    .frame(width: width * min(max(progress, 0), 1))
            }
            .frame(height: Self.thickness)
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            // A tap seeks; a drag seeks only while it runs sideways. Simultaneous
            // and with a small minimum distance, so a vertical swipe that starts
            // on the line still scrolls the page or dismisses the sheet.
            .simultaneousGesture(
                SpatialTapGesture().onEnded { value in
                    guard isEnabled, let fraction = VoiceSeekLogic.fraction(x: value.location.x, width: width)
                    else { return }
                    onSeek(fraction)
                }
            )
            .simultaneousGesture(
                DragGesture(minimumDistance: 8).onChanged { value in
                    guard isEnabled, VoiceSeekLogic.isHorizontal(translation: value.translation),
                          let fraction = VoiceSeekLogic.fraction(x: value.location.x, width: width)
                    else { return }
                    onSeek(fraction)
                }
            )
        }
        .frame(height: Self.hitHeight)
        .accessibilityElement()
        .accessibilityAdjustableAction { direction in
            guard isEnabled else { return }
            switch direction {
            case .increment: onSeek(min(progress + 0.1, 1))
            case .decrement: onSeek(max(progress - 0.1, 0))
            @unknown default: break
            }
        }
    }
}

#Preview("Ready") {
    VoicePlayerRowContent(upload: nil, playerState: .ready, progress: 0.5, durationMs: 42_000,
                          onPlay: {}, onSeek: { _ in }, onRedo: {}, onRemove: {}, onRetry: nil)
        .padding()
        .background(Color.pebbles.surface)
}

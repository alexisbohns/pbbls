import SwiftUI

/// The voice machine in a sheet, for listening (#1735): what a `VoiceChip`
/// opens. The machine has no record key here; redo, remove and retry exist only
/// where the owner gives a closure, and the machine's own redo key is dead
/// without one (the read-only moment page).
///
/// Calling rules: the sheet never loads the player (`onFirstPlay` does, as the
/// old row's did) and stops it however the sheet goes away. Redo and remove each
/// ask first, since a recording cannot be recovered, then dismiss the sheet; the
/// presenter calls `onRedo` / `onRemove` once the sheet has finished closing. A nil
/// closure hides its control. A failed upload is shown here, under the machine,
/// with its Retry; the machine only blocks its keys.
struct VoiceListeningSheet: View {
    @State private var model: VoiceListeningSheetModel
    /// The content column's measured height; the detent follows it so Remove is never below the fold.
    @State private var contentHeight = VoiceSheetDetent.initialContentHeight
    private let voice: FormVoice
    private let onRedo: (() -> Void)?
    private let onRemove: (() -> Void)?
    private let onRetry: (() -> Void)?
    @Environment(\.dismiss) private var dismiss

    init(
        voice: FormVoice,
        player: VoicePlayer,
        date: Date?,
        onFirstPlay: @escaping () -> Void,
        onRedo: (() -> Void)? = nil,
        onRemove: (() -> Void)? = nil,
        onRetry: (() -> Void)? = nil
    ) {
        self.voice = voice
        self.onRedo = onRedo
        self.onRemove = onRemove
        self.onRetry = onRetry
        _model = State(initialValue: VoiceListeningSheetModel(
            voice: voice, player: player, date: date, allowsRedo: onRedo != nil,
            onFirstPlay: onFirstPlay, onRetry: onRetry
        ))
    }

    var body: some View {
        NavigationStack {
            VoiceListeningContent(
                upload: model.upload,
                isUnavailable: model.player.state == .unavailable,
                isLoading: model.player.state == .loading,
                onRetry: onRetry,
                onRemove: onRemove == nil ? nil : { model.requestRemove() },
                machine: { VoiceMachineHost(model: model.machine) }
            )
            .onPreferenceChange(VoiceSheetContentHeightKey.self) { height in
                if height > 0 { contentHeight = height }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    PebbleToolbarButton("Done") { dismiss() }
                }
            }
        }
        .presentationDetents(VoiceSheetDetent.detents(forContentHeight: contentHeight))
        .presentationDragIndicator(.visible)
        .pebblesScreen()
        .confirmationDialog(
            "Record again? The current voice will be replaced.",
            isPresented: $model.asksToRedo,
            titleVisibility: .visible
        ) {
            Button("Record again", role: .destructive) {
                dismiss()
                onRedo?()
            }
            Button("Cancel", role: .cancel) {}
        }
        .confirmationDialog(
            "Remove this voice? It can't be recovered.",
            isPresented: $model.asksToRemove,
            titleVisibility: .visible
        ) {
            Button("Remove", role: .destructive) {
                dismiss()
                onRemove?()
            }
            Button("Cancel", role: .cancel) {}
        }
        .onChange(of: voice) { _, new in model.update(voice: new) }
        .onDisappear { model.didDismiss() }
    }
}

/// The sheet's body drawn from plain values and a machine view, so a preview or
/// a reference render can show any state without a player.
struct VoiceListeningContent<Machine: View>: View {
    /// The upload state of a pending voice; nil for a saved one.
    let upload: AttachedVoice.UploadState?
    /// The voice could not be loaded or played.
    var isUnavailable = false
    /// The voice is being fetched: the keys are dead until it ends.
    var isLoading = false
    let onRetry: (() -> Void)?
    let onRemove: (() -> Void)?
    /// The reference render cannot draw a `ScrollView`; the app always scrolls
    /// (at accessibility sizes the status and the buttons outgrow the detent).
    var scrolls = true
    @ViewBuilder let machine: () -> Machine

    var body: some View {
        if scrolls {
            GeometryReader { proxy in
                ScrollView {
                    column
                        .reportsVoiceSheetContentHeight()
                        .frame(minHeight: proxy.size.height, alignment: .top)
                }
                .scrollBounceBehavior(.basedOnSize)
            }
        } else {
            column.frame(maxHeight: .infinity, alignment: .top)
        }
    }

    private var column: some View {
        VStack(spacing: Spacing.lg) {
            machineRow
            status
            if isUnavailable {
                Text("This voice can't be played right now.")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, Spacing.lg)
            }
            if let onRemove {
                Button(action: onRemove) { Text("Remove voice") }
                    .pebblesFont(.subheadEmphasized)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .frame(minWidth: 44, minHeight: 44)
            }
        }
        .padding(.top, Spacing.md)
        .padding(.bottom, Spacing.lg)
        .frame(maxWidth: .infinity)
    }

    /// The machine at its natural size, scaled down to the width and no further
    /// than the host allows; narrower than that, it scrolls sideways.
    @ViewBuilder
    private var machineRow: some View {
        if scrolls {
            ViewThatFits(in: .horizontal) {
                machine()
                ScrollView(.horizontal) { machine() }
                    .scrollIndicators(.hidden)
            }
        } else {
            machine()
        }
    }

    /// Under the machine: where the upload stands, and Retry when it failed.
    @ViewBuilder
    private var status: some View {
        switch upload {
        case .uploading:
            Text("Uploading…")
                .pebblesFont(.subhead)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
        case .failed:
            VStack(spacing: Spacing.md) {
                Text("Upload failed")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.error)
                if let onRetry {
                    Button(action: onRetry) { Text("Retry") }
                        .buttonStyle(PebblesTonalButtonStyle())
                }
            }
            .padding(.horizontal, Spacing.lg)
        case .uploaded, nil:
            if isLoading {
                Text("Loading")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
            }
        }
    }
}

// MARK: - Presenting

extension View {
    /// Presents the listening sheet for `voice` while `isPresented`. A redo
    /// asked in the sheet runs `onRedo` once the sheet has finished dismissing,
    /// so the recorder sheet the caller opens never races it. The sheet closes
    /// by itself if the voice goes away.
    func voiceListeningSheet(
        isPresented: Binding<Bool>,
        voice: FormVoice?,
        player: VoicePlayer?,
        date: Date? = nil,
        onFirstPlay: @escaping () -> Void,
        onRedo: (() -> Void)? = nil,
        onRemove: (() -> Void)? = nil,
        onRetry: (() -> Void)? = nil
    ) -> some View {
        modifier(VoiceListeningPresenter(
            isPresented: isPresented, voice: voice, player: player, date: date,
            onFirstPlay: onFirstPlay, onRedo: onRedo, onRemove: onRemove, onRetry: onRetry
        ))
    }
}

private struct VoiceListeningPresenter: ViewModifier {
    @Binding var isPresented: Bool
    let voice: FormVoice?
    let player: VoicePlayer?
    let date: Date?
    let onFirstPlay: () -> Void
    let onRedo: (() -> Void)?
    let onRemove: (() -> Void)?
    let onRetry: (() -> Void)?

    /// A redo or a remove confirmed in the sheet: run the caller's once the sheet is gone.
    @State private var followUp = VoiceListeningFollowUp()

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: $isPresented, onDismiss: dismissed) {
                if let voice, let player {
                    VoiceListeningSheet(
                        voice: voice, player: player, date: date, onFirstPlay: onFirstPlay,
                        onRedo: onRedo == nil ? nil : { followUp.ask(.redo) },
                        onRemove: onRemove == nil ? nil : { followUp.ask(.remove) },
                        onRetry: onRetry
                    )
                }
            }
            .onChange(of: voice == nil) { _, gone in
                if gone { isPresented = false }
            }
    }

    private func dismissed() {
        switch followUp.take() {
        case .redo: onRedo?()
        case .remove: onRemove?()
        case nil: break
        }
    }
}

#if DEBUG
#Preview("Saved") {
    VoiceListeningContent(upload: nil, onRetry: nil, onRemove: {},
        machine: { Color.clear.frame(width: 340, height: 226) })
        .background(Color.pebbles.surface)
}

#Preview("Failed") {
    VoiceListeningContent(upload: .failed, onRetry: {}, onRemove: {},
        machine: { Color.clear.frame(width: 340, height: 226) })
        .background(Color.pebbles.surface)
}
#endif

import SwiftUI

/// The photo as the moment page draws it.
struct RecordPagePhoto {
    var snap: FormSnap?
    /// The photo itself, whole; nil for a restored one, read from Storage by its path.
    var image: UIImage?
    var storagePath: String?
    /// A pick or a shot is being read, before there is a snap for it.
    var isComing = false
    /// The kept source of the pick, which a restored photo does not have.
    var canCrop = false
    var canRemove = false

    var isShown: Bool { snap != nil || isComing }
}

/// Everything the moment page asks of its flow.
struct RecordPageActions {
    var camera: () -> Void = {}
    var library: () -> Void = {}
    var crop: () -> Void = {}
    var retryPhoto: () -> Void = {}
    var removePhoto: () -> Void = {}
    /// Opens the recorder: "Add a voice", and "Record again" on the machine.
    var record: () -> Void = {}
    var playVoice: () -> Void = {}
    var removeVoice: () -> Void = {}
    var retryVoice: () -> Void = {}
    var keep: () -> Void = {}
}

/// The moment page (F3): the photo, a name, when, a few words, a voice, then who
/// sees it and one button. While someone types, the photo shrinks beside the
/// name and the faces fold into one line over the keyboard (F11).
struct RecordMomentStep: View {
    let model: CaptureFlowModel
    let choice: AudienceChoice
    let photo: RecordPagePhoto
    let voice: FormVoice?
    let player: VoicePlayer
    /// The photo or the voice is not ready to be kept.
    let blockedMessage: String?
    /// The last pick could not be read. What the page holds can still be kept.
    var pickError: String?
    let actions: RecordPageActions
    /// Reference renders only: ImageRenderer draws no ScrollView content (see
    /// `MomentFieldFocus`).
    var isStill = false
    var stillFocus: MomentField?

    @State private var listensToVoice = false
    @FocusState private var focus: MomentField?
    @Environment(\.dynamicTypeSize) private var typeSize

    private var fieldFocus: MomentFieldFocus {
        MomentFieldFocus(binding: $focus, isStill: isStill, stillFocus: stillFocus)
    }
    private var isTyping: Bool { fieldFocus.current != nil }

    var body: some View {
        Group {
            if isStill {
                Color.clear.overlay(alignment: .top) { page.fixedSize(horizontal: false, vertical: true) }.clipped()
            } else {
                ScrollView { page }
                    .scrollBounceBehavior(.basedOnSize)
                    .scrollDismissesKeyboard(.interactively)
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) { bar }
        .animation(.snappy(duration: 0.25), value: isTyping)
        .onAppear {
            if !photo.isShown, voice == nil { focus = .name }
        }
    }

    private var page: some View {
        VStack(alignment: .leading, spacing: Spacing.lg) {
            photoAndName
            whenRow
            MomentWordsField(text: model.draft.description, focus: fieldFocus) { model.setDescription($0) }
            voiceRow
            // At the largest sizes the row would leave the page no room.
            if typeSize.isAccessibilitySize, !isTyping { WhoSeesIt(choice: choice) }
        }
        .disabled(model.isSaving)
        .padding(.horizontal, Spacing.lg)
        .padding(.top, Spacing.xs)
        .padding(.bottom, Spacing.lg)
    }

    // MARK: - The bar

    private var bar: some View {
        RecordBottomBar {
            VStack(spacing: Spacing.sm) {
                messages
                if isTyping {
                    FoldedFacesBar(choice: choice, onUnfold: closeKeyboard) { keepButton }
                } else {
                    if !typeSize.isAccessibilitySize { WhoSeesIt(choice: choice) }
                    keepButton
                    if choice.pick.level != .secret { staysYours }
                }
            }
            .disabled(model.isSaving)
        }
    }

    /// What keeps the moment from being kept, or how the last try ended.
    @ViewBuilder
    private var messages: some View {
        if model.saveError != nil || pickError != nil {
            // Both: an unread pick never hides that the moment was not kept.
            if let error = model.saveError { message(Text(verbatim: error), color: Color.pebbles.error) }
            if let pickError { message(Text(verbatim: pickError), color: Color.pebbles.error) }
        } else if let blockedMessage {
            message(Text(verbatim: blockedMessage), color: Color.pebbles.onSurfaceVariant)
        } else if model.hasSomethingEntered, !model.canSave {
            message(Text("Add a name or a photo first."), color: Color.pebbles.onSurfaceVariant)
        }
    }

    private func message(_ text: Text, color: Color) -> some View {
        text
            .pebblesFont(.subheadEmphasized)
            .foregroundStyle(color)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var canKeep: Bool { model.canSave && blockedMessage == nil }

    /// The photo waits for its first answer, and no question opens while
    /// someone types: the button says so, and closes the keyboard on it.
    private var asksAboutPhoto: Bool { isTyping && choice.photoIsDue }

    private var keepTitle: String {
        asksAboutPhoto ? String(localized: "And the photo?") : choice.words.keep
    }

    private var keepButton: some View {
        Button {
            closeKeyboard()
            if !asksAboutPhoto { actions.keep() }
        } label: {
            Text(verbatim: keepTitle)
                .multilineTextAlignment(.center)
                .lineLimit(3)
                .minimumScaleFactor(0.75)
                .padding(.horizontal, Spacing.md)
        }
        .buttonStyle(PebblesPrimaryButtonStyle(isLoading: model.isSaving))
        // While it saves only a wheel is drawn, which has no name.
        .accessibilityLabel(Text(verbatim: keepTitle))
        .disabled(asksAboutPhoto ? false : !canKeep || !choice.isReady)
    }

    private var staysYours: some View {
        VStack(spacing: Spacing.xs) {
            if choice.pick.level == .public { Text("Anyone with the link").bold() }
            Text("Your pebble, voices and cards stay yours.")
        }
        .pebblesFont(.subhead)
        .foregroundStyle(Color.pebbles.onSurfaceVariant)
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity)
    }

    private func closeKeyboard() { focus = nil }

    // MARK: - Photo and name

    /// One layout whose direction changes, so the name keeps its focus.
    private var photoAndName: some View {
        let isBeside = isTyping && photo.isShown
        let layout = isBeside
            ? AnyLayout(HStackLayout(alignment: .top, spacing: Spacing.sm))
            : AnyLayout(VStackLayout(alignment: .leading, spacing: Spacing.lg))
        return layout {
            if photo.isShown {
                RecordPhotoFrame(photo: photo, isSmall: isBeside, isShared: choice.pick.level != .secret,
                                 actions: actions)
            } else {
                addPhoto
            }
            MomentNameField(
                text: model.draft.name, focus: fieldFocus, isLabelled: !isBeside, minHeight: isBeside ? 72 : 54,
                onEdit: { model.setName($0) }, onReturn: { focus = .words })
        }
    }

    @ViewBuilder
    private var addPhoto: some View {
        let label = Label { Text("Add a photo") } icon: { PbblsGlyphView(.camera, size: 20, relativeTo: .subheadline) }
            .pebblesFont(.subheadEmphasized)
            .foregroundStyle(Color.pebbles.primary)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        if CameraPicker.isAvailable {
            Menu {
                Button("Take a photo", action: actions.camera)
                Button("Choose from library", action: actions.library)
            } label: { label }
        } else {
            Button(action: actions.library) { label }.buttonStyle(.plain)
        }
    }

    // MARK: - When

    private var whenRow: some View {
        VStack(alignment: .leading, spacing: Spacing.xs + 3) {
            if !isTyping { MomentFieldLabel(text: "WHEN") }
            RecordWhenChip(
                happenedAt: Binding(get: { model.draft.happenedAt }, set: { model.setHappenedAt($0) }),
                source: model.whenSource
            )
        }
    }

    // MARK: - Voice

    /// The voice chip once there is a voice, opening the machine in a sheet; the
    /// "Add a voice" row while there is none. The sheet hangs off the container,
    /// which is always there, so it closes with the voice.
    private var voiceRow: some View {
        Group {
            if let voice {
                VoiceChip(durationMs: voice.durationMs, date: nil, upload: voice.uploadState) {
                    closeKeyboard()
                    listensToVoice = true
                }
            } else {
                Button {
                    closeKeyboard()
                    actions.record()
                } label: {
                    Label { Text("Add a voice") } icon: {
                        PbblsGlyphView(.microphone, size: 20, relativeTo: .subheadline)
                    }
                    .pebblesFont(.subheadEmphasized)
                    .foregroundStyle(Color.pebbles.primary)
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .voiceListeningSheet(
            isPresented: $listensToVoice, voice: voice, player: player,
            onFirstPlay: actions.playVoice,
            onRedo: actions.record, onRemove: actions.removeVoice, onRetry: actions.retryVoice
        )
    }
}

/// The photo across the page, with what can be done to it, or small beside the
/// name while someone types.
struct RecordPhotoFrame: View {
    let photo: RecordPagePhoto
    let isSmall: Bool
    let isShared: Bool
    let actions: RecordPageActions

    var body: some View {
        Color.pebbles.surfaceContainerHigh
            .overlay { picture.allowsHitTesting(false) }
            .frame(maxWidth: isSmall ? 72 : .infinity)
            .frame(height: isSmall ? 72 : isShared ? 150 : 184)
            .overlay { if photo.isComing || photo.snap?.uploadState == .uploading { uploading } }
            .clipShape(RoundedRectangle(cornerRadius: isSmall ? 12 : 16, style: .continuous))
            .overlay(alignment: .topTrailing) { if !isSmall, photo.canRemove { remove } }
            .overlay(alignment: .bottomLeading) { if !isSmall, photo.snap?.uploadState == .failed { failed } }
            .overlay(alignment: .bottomTrailing) { if !isSmall, photo.canCrop { crop } }
            .accessibilityElement(children: .contain)
            .accessibilityLabel(Text("Photo"))
    }

    @ViewBuilder
    private var picture: some View {
        if let image = photo.image {
            Image(uiImage: image).resizable().scaledToFill()
        } else if let path = photo.storagePath {
            SnapImageView(storagePath: path, contentMode: .fill)
        }
    }

    private var uploading: some View {
        ProgressView()
            .tint(Color.pebbles.onSurface)
            .padding(Spacing.sm)
            .background(Circle().fill(Color.pebbles.surfaceContainerLowest.opacity(0.85)))
            .accessibilityLabel(Text("Uploading…"))
    }

    private var remove: some View {
        Button(action: actions.removePhoto) {
            Image(systemName: "xmark")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(Color.pebbles.onSurface)
                .dynamicTypeSize(.large)
                .frame(width: 32, height: 32)
                .background(Circle().fill(Color.pebbles.surfaceContainerLowest))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(Spacing.xs)
        .accessibilityLabel("Remove photo")
    }

    private var crop: some View {
        Button("Crop", action: actions.crop).buttonStyle(PhotoPillStyle())
            .padding(Spacing.sm)
    }

    private var failed: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            Text("Upload failed")
                .pebblesFont(.subheadEmphasized)
                .foregroundStyle(Color.pebbles.error)
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.xs)
                .background(Capsule().fill(Color.pebbles.surfaceContainerLowest))
            Button("Retry", action: actions.retryPhoto).buttonStyle(PhotoPillStyle())
        }
        .padding(Spacing.sm)
    }
}

private struct PhotoPillStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .pebblesFont(.subhead)
            .foregroundStyle(Color.pebbles.onSurface)
            .padding(.horizontal, Spacing.lg)
            .frame(minHeight: 44)
            .background(Capsule().fill(Color.pebbles.surfaceContainerLowest))
            .opacity(configuration.isPressed ? 0.85 : 1)
    }
}

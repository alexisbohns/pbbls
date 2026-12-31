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
    /// The bridge until the kept page exists (part 4), and goes with it.
    var keepAndMakePebble: () -> Void = {}
}

/// The moment page (F3): the photo, a name, when, a few words, a voice, then who
/// sees it and one button. While someone types, the photo shrinks beside the
/// name and the faces fold into one line over the keyboard (F11).
struct RecordMomentStep: View {
    enum Field { case name, words }

    let model: CaptureFlowModel
    let choice: AudienceChoice
    let photo: RecordPagePhoto
    let voice: FormVoice?
    let player: VoicePlayer
    /// The photo or the voice is not ready to be kept.
    let blockedMessage: String?
    /// The last pick could not be read. What the page holds can still be kept.
    var pickError: String?
    /// The save in flight was started by the bridge's second button.
    var isMakingPebble = false
    let actions: RecordPageActions
    /// Reference renders only: ImageRenderer draws neither ScrollView content
    /// nor TextFields, so a still page draws each field's text as a `Text`.
    var isStill = false
    var stillFocus: Field?

    /// The fields own their text so the clamp can write back into them: a
    /// computed `Binding` that truncates in its setter leaves the extra
    /// characters on screen (see `RecordNameStep`).
    @State private var name = ""
    @State private var words = ""
    @State private var listensToVoice = false
    @FocusState private var focus: Field?
    @Environment(\.dynamicTypeSize) private var typeSize

    /// The counter fades in once this many characters are left.
    private static let countdownFrom = 40

    private var focused: Field? { isStill ? stillFocus : focus }
    private var isTyping: Bool { focused != nil }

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
            name = model.draft.name
            words = model.draft.description
            if !photo.isShown, voice == nil { focus = .name }
        }
    }

    private var page: some View {
        VStack(alignment: .leading, spacing: Spacing.lg) {
            photoAndName
            whenRow
            wordsField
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
                    if choice.offersPebble { makePebbleButton }
                    if choice.pick.level != .secret { staysYours }
                }
            }
            .disabled(model.isSaving)
        }
    }

    /// What keeps the moment from being kept, or how the last try ended.
    @ViewBuilder
    private var messages: some View {
        if let error = pickError ?? model.saveError {
            message(Text(verbatim: error), color: Color.pebbles.error)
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

    private var keepButton: some View {
        Button {
            closeKeyboard()
            if !asksAboutPhoto { actions.keep() }
        } label: {
            Text(verbatim: asksAboutPhoto ? String(localized: "And the photo?") : choice.words.keep)
                .multilineTextAlignment(.center)
                .lineLimit(3)
                .minimumScaleFactor(0.75)
                .padding(.horizontal, Spacing.md)
        }
        .buttonStyle(PebblesPrimaryButtonStyle(isLoading: model.isSaving && !isMakingPebble))
        .disabled(asksAboutPhoto ? false : !canKeep || !choice.isReady)
    }

    private var makePebbleButton: some View {
        Button(action: actions.keepAndMakePebble) {
            Group {
                if model.isSaving, isMakingPebble {
                    ProgressView().tint(Color.pebbles.primary)
                } else {
                    Text("Save & make it a pebble").pebblesFont(.bodyEmphasized)
                        .multilineTextAlignment(.center)
                }
            }
            .foregroundStyle(Color.pebbles.primary)
            .frame(maxWidth: .infinity, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!canKeep || !choice.isReady)
        .opacity(canKeep && choice.isReady ? 1 : 0.4)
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
            field(isBeside ? nil : "NAME", focusedOn: .name, minHeight: isBeside ? 72 : 54) { nameInput }
        }
    }

    @ViewBuilder
    private var nameInput: some View {
        let placeholder: LocalizedStringResource = "What do you call it?"
        // The hand is for what is written: at rest the question is in the page's own voice.
        let font: PebblesFont = name.isEmpty && focused != .name ? .body : .nameInputHand
        if isStill {
            stillText(model.draft.name, placeholder: placeholder)
                .pebblesFont(model.draft.name.isEmpty && focused != .name ? .body : .nameInputHand)
        } else {
            TextField(String(localized: placeholder), text: $name, axis: .vertical)
                .lineLimit(1...2)
                .pebblesFont(font)
                .focused($focus, equals: .name)
                .submitLabel(.next)
                .onChange(of: name) { _, value in
                    // A vertical field takes Return as a new line: it is "next" here.
                    if value.contains(where: \.isNewline) {
                        name = value.filter { !$0.isNewline }
                        focus = .words
                        return
                    }
                    let clamped = String(value.prefix(CaptureFlowModel.nameLimit))
                    if clamped != value { name = clamped }
                    model.setName(clamped)
                }
                .onChange(of: model.draft.name) { _, value in if value != name { name = value } }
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

    // MARK: - When, words

    @ViewBuilder
    private var whenRow: some View {
        VStack(alignment: .leading, spacing: Spacing.xs + 3) {
            if !isTyping { label("WHEN") }
            RecordWhenChip(
                happenedAt: Binding(get: { model.draft.happenedAt }, set: { model.setHappenedAt($0) }),
                source: model.whenSource
            )
        }
    }

    private var wordsRemaining: Int { max(0, CaptureFlowModel.descriptionLimit - words.count) }

    private var wordsField: some View {
        VStack(alignment: .trailing, spacing: Spacing.xs) {
            field("A FEW WORDS", focusedOn: .words, minHeight: 76) {
                if isStill {
                    stillText(model.draft.description, placeholder: "What happened?").pebblesFont(.body)
                } else {
                    TextField("What happened?", text: $words, axis: .vertical)
                        .lineLimit(focus == .words ? 5...8 : 2...6)
                        .pebblesFont(.body)
                        .focused($focus, equals: .words)
                        .onChange(of: words) { _, value in
                            let clamped = String(value.prefix(CaptureFlowModel.descriptionLimit))
                            if clamped != value { words = clamped }
                            model.setDescription(clamped)
                        }
                        .onChange(of: model.draft.description) { _, value in if value != words { words = value } }
                }
            }
            if wordsRemaining <= Self.countdownFrom {
                Text(verbatim: "\(wordsRemaining)")
                    .pebblesFont(.captionEmphasized)
                    .monospacedDigit()
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .accessibilityLabel(Text("\(wordsRemaining) characters left"))
            }
        }
    }

    /// The text a field holds, or its placeholder in the placeholder colour.
    @ViewBuilder
    private func stillText(_ text: String, placeholder: LocalizedStringResource) -> some View {
        if text.isEmpty {
            Text(placeholder).foregroundStyle(Color.pebbles.onSurfaceVariant)
        } else {
            Text(verbatim: text)
        }
    }

    private func label(_ text: LocalizedStringResource) -> some View {
        Text(text).pebblesFont(.meta).foregroundStyle(Color.pebbles.onSurfaceVariant)
    }

    private func field<Content: View>(_ title: LocalizedStringResource?, focusedOn field: Field, minHeight: CGFloat,
                                      @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: Spacing.xs + 3) {
            if let title { label(title) }
            content()
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.sm)
                .frame(maxWidth: .infinity, minHeight: minHeight, alignment: field == .name ? .leading : .topLeading)
                .background(shape.fill(Color.pebbles.surfaceContainerLow))
                .overlay(shape.strokeBorder(Color.pebbles.primary, lineWidth: focused == field ? 2 : 0))
                .contentShape(Rectangle())
                .onTapGesture { focus = field }
        }
    }

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: 12, style: .continuous) }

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
private struct RecordPhotoFrame: View {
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

import SwiftUI

/// The quick moment's sheet body (D13): the when chip centred on top, the
/// name as a bare field, then "Add a photo" and "Add a note". The sheet's
/// toolbar carries Cancel and Save; this view only edits the draft.
struct QuickMomentForm: View {
    let model: CaptureFlowModel
    let snap: FormSnap?
    let blockedMessage: String?
    /// The onboarding hand-off's prompt replaces the name's placeholder.
    let prompt: LocalizedStringResource?
    let onCamera: () -> Void
    let onLibrary: () -> Void
    let onRetry: () -> Void
    let onRemovePhoto: () -> Void

    /// The fields own their text so the clamp can write back into them (see
    /// `RecordMomentStep`).
    @State private var name: String
    @State private var words: String
    @State private var showsNote: Bool
    @FocusState private var focus: Field?

    private enum Field { case name, words }

    /// The note's counter fades in once this many characters are left.
    private static let countdownFrom = 40

    private var wordsRemaining: Int { max(0, CaptureFlowModel.descriptionLimit - words.count) }

    init(model: CaptureFlowModel, snap: FormSnap?, blockedMessage: String?, prompt: LocalizedStringResource?,
         onCamera: @escaping () -> Void, onLibrary: @escaping () -> Void,
         onRetry: @escaping () -> Void, onRemovePhoto: @escaping () -> Void) {
        self.model = model
        self.snap = snap
        self.blockedMessage = blockedMessage
        self.prompt = prompt
        self.onCamera = onCamera
        self.onLibrary = onLibrary
        self.onRetry = onRetry
        self.onRemovePhoto = onRemovePhoto
        _name = State(initialValue: model.draft.name)
        _words = State(initialValue: model.draft.description)
        _showsNote = State(initialValue: !model.draft.description.isEmpty)
    }

    private var hasPhoto: Bool {
        if case .pending = snap { return true }
        return false
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Spacing.lg) {
                RecordWhenChip(
                    happenedAt: Binding(get: { model.draft.happenedAt }, set: { model.setHappenedAt($0) }),
                    source: model.whenSource
                )
                .frame(maxWidth: .infinity)

                TextField(text: $name, axis: .vertical) {
                    Text(prompt ?? "What happened?")
                }
                .lineLimit(1...3)
                .pebblesFont(.nameInputHand)
                .foregroundStyle(Color.pebbles.onSurface)
                .focused($focus, equals: .name)
                .submitLabel(.done)
                .onChange(of: name) { _, value in
                    // The field wraps (vertical axis), so Return would insert a line
                    // break: a name is one line, and Return closes the keyboard.
                    let oneLine = value.replacingOccurrences(of: "\n", with: "")
                    if oneLine != value { focus = nil }
                    let clamped = String(oneLine.prefix(CaptureFlowModel.nameLimit))
                    if clamped != value { name = clamped }
                    model.setName(clamped)
                }
                .onChange(of: model.draft.name) { _, value in if value != name { name = value } }

                if showsNote {
                    VStack(alignment: .trailing, spacing: Spacing.xs) {
                        TextField("A few words", text: $words, axis: .vertical)
                            .lineLimit(2...8)
                            .pebblesFont(.body)
                            .foregroundStyle(Color.pebbles.onSurface)
                            .focused($focus, equals: .words)
                            .onChange(of: words) { _, value in
                                let clamped = String(value.prefix(CaptureFlowModel.descriptionLimit))
                                if clamped != value { words = clamped }
                                model.setDescription(clamped)
                            }
                            .onChange(of: model.draft.description) { _, value in if value != words { words = value } }
                        wordsCounter
                    }
                }

                if case .pending(let attached) = snap {
                    photoRow(attached)
                }

                if !hasPhoto || !showsNote {
                    HStack(spacing: Spacing.sm) {
                        if !hasPhoto {
                            Menu {
                                Button("Take a photo", action: onCamera)
                                Button("Choose from library", action: onLibrary)
                            } label: {
                                pill("Add a photo", glyph: .camera)
                            }
                        }
                        if !showsNote {
                            Button {
                                showsNote = true
                                focus = .words
                            } label: {
                                pill("Add a note", glyph: .pencilWrite)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if let blockedMessage {
                    Text(verbatim: blockedMessage)
                        .pebblesFont(.subhead)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                }
                if let error = model.saveError {
                    Text(verbatim: error)
                        .pebblesFont(.callout)
                        .foregroundStyle(Color.pebbles.error)
                }
            }
            .padding(.horizontal, Spacing.lg)
            .padding(.top, Spacing.sm)
            .padding(.bottom, Spacing.xl)
        }
        .scrollDismissesKeyboard(.interactively)
        .onAppear { focus = .name }
    }

    /// As on the full flow's page (`RecordMomentStep`): out of the way until
    /// the end is in sight, then the characters left.
    private var wordsCounter: some View {
        Text(verbatim: "\(wordsRemaining)")
            .pebblesFont(.captionEmphasized)
            .monospacedDigit()
            .foregroundStyle(wordsRemaining == 0 ? Color.pebbles.error : Color.pebbles.onSurfaceVariant)
            .opacity(wordsRemaining <= Self.countdownFrom ? 1 : 0)
            .animation(.easeOut(duration: 0.2), value: wordsRemaining <= Self.countdownFrom)
            .accessibilityHidden(wordsRemaining > Self.countdownFrom)
            .accessibilityLabel(Text("\(wordsRemaining) characters left"))
    }

    private func pill(_ label: LocalizedStringResource, glyph: PbblsGlyph) -> some View {
        HStack(spacing: Spacing.xs + 2) {
            PbblsGlyphView(glyph, size: 16, relativeTo: .subheadline,
                           style: AnyShapeStyle(Color.pebbles.onSecondaryContainer))
            Text(label)
                .pebblesFont(.subheadEmphasized)
                .foregroundStyle(Color.pebbles.onSecondaryContainer)
                .lineLimit(1)
        }
        .padding(.horizontal, Spacing.md)
        .frame(height: 36)
        .background(Capsule().fill(Color.pebbles.secondaryContainer))
        .contentShape(Capsule())
    }

    /// The attached photo: thumbnail, upload state, Retry when it failed, ✕.
    private func photoRow(_ attached: AttachedSnap) -> some View {
        HStack(spacing: Spacing.md) {
            ZStack {
                Color.pebbles.surfaceContainerLow
                if let image = UIImage(data: attached.localThumb) {
                    Image(uiImage: image).resizable().scaledToFill()
                }
                if attached.state == .uploading {
                    ProgressView().tint(Color.pebbles.onPrimary)
                }
            }
            .frame(width: 56, height: 56)
            .clipShape(RoundedRectangle(cornerRadius: Spacing.md, style: .continuous))
            .accessibilityHidden(true)

            Group {
                switch attached.state {
                case .uploading: Text("Uploading…").foregroundStyle(Color.pebbles.onSurfaceVariant)
                case .uploaded: Text("Ready").foregroundStyle(Color.pebbles.onSurfaceVariant)
                case .failed: Text("Upload failed").foregroundStyle(Color.pebbles.error)
                }
            }
            .pebblesFont(.subhead)

            Spacer(minLength: 0)
            if attached.state == .failed {
                Button("Retry", action: onRetry).pebblesFont(.subhead)
            }
            Button(action: onRemovePhoto) {
                Image(systemName: "xmark")
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Remove photo")
        }
    }
}

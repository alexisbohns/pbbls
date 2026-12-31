import SwiftUI

/// Naming the photos just kept, one at a time (F6). Optional: Skip, or Finish
/// later. The page stays from photo to photo. Over the keyboard the name field
/// lies on the card, at rest in its own box: it moves, it is never replaced.
///
/// Two fields take turns, one photo each. The keyboard goes from one to the
/// other without closing, and a correction it still holds lands in the field
/// that is done with, not on the next photo.
struct BatchNamingPage: View {
    let model: BatchModel
    let naming: BatchModel.Naming
    /// Reference renders only: the field someone types in, without a keyboard.
    var stillFocus: MomentField?

    @FocusState private var focus: MomentField?
    /// Which of the two name fields the keyboard is on.
    @FocusState private var nameTurn: Int?
    @Namespace private var places
    @State private var picture: UIImage?
    /// What the bars and the keyboard leave.
    @State private var room: CGFloat = 0
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private enum Place { case card, box }

    /// Over the keyboard, only what is typed stays: the name, or the words.
    private var typing: MomentField? { stillFocus ?? (nameTurn != nil ? .name : focus) }
    /// The name field of the photo on screen.
    private var turn: Int { naming.at % 2 }
    private var item: BatchItem? { model.items.first { $0.id == naming.id } }
    private var isLast: Bool { naming.at + 1 == naming.ids.count }

    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollViewReader { proxy in
                ScrollView {
                    content
                        .id(Self.top)
                        .contentShape(Rectangle())
                        // A touch beside the field, or a pull down, leads back to the words.
                        .onTapGesture(perform: closeKeyboard)
                }
                .scrollBounceBehavior(typing == nil ? .basedOnSize : .always)
                .scrollDismissesKeyboard(.interactively)
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { room = $0 }
                .onChange(of: naming.id) { proxy.scrollTo(Self.top, anchor: .top) }
            }
            RecordBottomBar { bar }
        }
        .accessibilityAction(.escape, closeKeyboard)
        .animation(reduceMotion ? nil : .snappy(duration: 0.25), value: typing)
        .task(id: naming.id) { picture = model.picture(of: naming.id) }
        .onChange(of: naming.id) {
            AccessibilityNotification.Announcement(String(localized: position)).post()
        }
    }

    private static let top = "top"

    private var position: LocalizedStringResource { "\(naming.at + 1) of \(naming.ids.count)" }

    private var header: some View {
        HStack(spacing: Spacing.sm) {
            Button(action: model.finishLater) {
                Text("Finish later")
                    .pebblesFont(.subheadEmphasized)
                    .foregroundStyle(Color.pebbles.onSurface)
                    .padding(.horizontal, Spacing.lg)
                    .frame(minHeight: 44)
                    .background(Capsule().fill(Color.pebbles.surfaceContainerLowest))
                    .shadow(color: Color.pebbles.scrim.opacity(0.1), radius: 3, y: 1)
            }
            .buttonStyle(.plain)
            Spacer(minLength: 0)
            Text(position)
                .pebblesFont(.bodyEmphasized)
                .monospacedDigit()
                .foregroundStyle(Color.pebbles.onSurface)
                .accessibilityLabel(Text("Name your photos:") + Text(verbatim: " ") + Text(position))
                .accessibilityAddTraits(.isHeader)
        }
        .padding(.horizontal, Spacing.lg)
        .padding(.vertical, Spacing.xs + 2)
    }

    private func next() {
        let isTyping = typing != nil
        model.next()
        if isTyping { nameTheNext() }
    }

    private func skip() {
        let isTyping = typing != nil
        model.skip()
        if isTyping { nameTheNext() }
    }

    /// The keyboard stays up, on the name of the photo now shown.
    private func nameTheNext() {
        guard let naming = model.naming else { return }
        nameTurn = naming.at % 2
    }

    private func closeKeyboard() {
        nameTurn = nil
        focus = nil
    }

    // MARK: - The photo and its fields

    private var content: some View {
        VStack(alignment: .leading, spacing: Spacing.lg) {
            card
                .padding(.horizontal, Spacing.xl)
                .padding(.top, typing == nil ? Spacing.md : Spacing.xs)
                .padding(.bottom, typing == nil ? Spacing.sm : 0)
            if typing == nil { nameBox }
            if typing != .name {
                MomentWordsField(text: model.draft.words, focus: MomentFieldFocus(binding: $focus),
                                 placeholder: "Optional") { model.edit(words: $0) }
                    .id(naming.id)
            }
        }
        .overlay(alignment: .topLeading) { nameField }
        .padding(.horizontal, Spacing.lg)
        .padding(.top, Spacing.xs)
        .padding(.bottom, Spacing.lg)
    }

    private var photoHeight: CGFloat {
        switch typing {
        case .name: min(max(room - 150, 64), 210)
        // A small screen keeps its height for the words.
        case .words: room < 320 ? 0 : 64
        case nil: min(max(room - 360, 120), 215)
        }
    }

    private var card: some View {
        VStack(alignment: .leading, spacing: 0) {
            Color.pebbles.surfaceContainerHigh
                .frame(height: photoHeight)
                .overlay {
                    if let image = picture ?? model.thumbs[naming.id] {
                        Image(uiImage: image).resizable().scaledToFill()
                    }
                }
                .clipped()
                .accessibilityElement()
                .accessibilityLabel(Text("The photo to name"))
                .accessibilityAddTraits(.isImage)
            nameSlot
                .opacity(typing == nil ? 1 : 0)
                .matchedGeometryEffect(id: Place.card, in: places)
                .padding(.top, Spacing.sm)
                // The field reads it out.
                .accessibilityHidden(true)
            Text(verbatim: item.map { BatchWhen.dayAndTime($0.happenedAt) } ?? "")
                .spineType(.batchTime)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
        }
        .padding(Spacing.md + 2)
        .background { sheets }
    }

    /// As many sheets under it as photos left, two at most.
    private var sheets: some View {
        ZStack {
            if typing == nil {
                if naming.at + 2 < naming.ids.count { sheet.rotationEffect(.degrees(2.2)) }
                if !isLast { sheet.rotationEffect(.degrees(-2.2)) }
            }
            sheet
        }
        .accessibilityHidden(true)
    }

    private var sheet: some View {
        // Lighter than its ground, by night too.
        Rectangle()
            .fill(colorScheme == .dark ? Color.pebbles.surfaceContainerHigh : Color.pebbles.surfaceContainerLowest)
            .shadow(color: Color.pebbles.scrim.opacity(0.14), radius: 4, y: 2)
    }

    /// The name as the field sets it, so whatever holds the field has its height.
    private var nameSlot: some View {
        Text(verbatim: model.draft.name.isEmpty ? " " : model.draft.name)
            .spineType(.batchNameInput)
            .foregroundStyle(Color.pebbles.onSurface)
            .lineLimit(2)
            .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
    }

    private var nameBox: some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        return VStack(alignment: .leading, spacing: Spacing.xs + 3) {
            MomentFieldLabel(text: "NAME").accessibilityHidden(true)
            nameSlot
                .opacity(0)
                .matchedGeometryEffect(id: Place.box, in: places)
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.sm)
                .background(shape.fill(Color.pebbles.surfaceContainerLow))
                .contentShape(Rectangle())
                .onTapGesture { nameTurn = turn }
                .accessibilityHidden(true)
        }
    }

    private var nameField: some View {
        ZStack(alignment: .leading) {
            ForEach(0..<2, id: \.self) { field in
                BatchNameField(photo: field == turn ? naming.id : nil, text: model.draft.name,
                               onEdit: { model.edit(name: $0) }, onReturn: next)
                    .focused($nameTurn, equals: field)
                    .onSubmit {
                        // The Return of a real keyboard ends the text and lets the keyboard go.
                        next()
                        nameTheNext()
                    }
                    .opacity(field == turn ? 1 : 0)
                    .allowsHitTesting(field == turn)
                    .accessibilityHidden(field != turn)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .matchedGeometryEffect(id: typing == nil ? Place.box : .card, in: places, isSource: false)
    }

    // MARK: - The bar

    @ViewBuilder
    private var bar: some View {
        if typing != nil {
            HStack(spacing: Spacing.md) {
                // At the largest text the keyboard leaves no room for it; the page says it at rest.
                if typeSize.isAccessibilitySize { Spacer(minLength: 0) } else { BatchLockLine(text: "audience.secret") }
                if typing == .words {
                    // Return is a new line here: Next must stay in sight.
                    Button(action: next) { Text("Next").padding(.horizontal, Spacing.xl) }
                        .buttonStyle(PebblesPrimaryButtonStyle())
                        .fixedSize()
                } else {
                    skipButton.fixedSize()
                }
            }
        } else {
            let layout = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(spacing: Spacing.sm)) : AnyLayout(HStackLayout(spacing: Spacing.sm))
            VStack(spacing: Spacing.md) {
                BatchLockLine(text: "Already kept, only for you")
                layout {
                    // Beside Next it takes its words' width; under it, the whole line.
                    skipButton.fixedSize(horizontal: !typeSize.isAccessibilitySize, vertical: true)
                    Button(action: next) { Text("Next") }
                        .buttonStyle(PebblesPrimaryButtonStyle())
                }
            }
        }
    }

    private var skipButton: some View {
        Button(action: skip) {
            Text("batch.skip")
                .pebblesFont(.bodyEmphasized)
                .foregroundStyle(Color.pebbles.primary)
                .padding(.horizontal, Spacing.md)
                .frame(maxWidth: .infinity, minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// The name of one photo. What is typed carries the photo it was typed on: the
/// field changes photo under the finger, and a late change must not name the next one.
private struct BatchNameField: View {
    /// Nil while it is the other field's turn.
    let photo: UUID?
    let text: String
    let onEdit: (String) -> Void
    let onReturn: () -> Void

    private struct Typed: Equatable {
        var photo: UUID?
        var text = ""
    }

    @State private var typed: Typed

    init(photo: UUID?, text: String, onEdit: @escaping (String) -> Void, onReturn: @escaping () -> Void) {
        self.photo = photo
        self.text = text
        self.onEdit = onEdit
        self.onReturn = onReturn
        _typed = State(initialValue: Typed(photo: photo, text: photo == nil ? "" : text))
    }

    var body: some View {
        // Vertical: Return comes as a new line and does not close the keyboard.
        TextField(String(localized: "What do you call it?"), text: Binding(get: { typed.text }, set: take),
                  axis: .vertical)
            .lineLimit(1...2)
            .spineType(.batchNameInput)
            .foregroundStyle(Color.pebbles.onSurface)
            .tint(Color.pebbles.primary)
            .submitLabel(.next)
            .accessibilityLabel(Text("Name"))
            .onChange(of: typed) { _, new in
                let line = Self.line(new.text)
                if line != new.text { typed.text = line }
            }
            .onChange(of: photo) { typed = Typed(photo: photo, text: photo == nil ? "" : text) }
            .onChange(of: text) {
                if photo != nil, typed.photo == photo, typed.text != text { typed.text = text }
            }
    }

    private static func line(_ text: String) -> String {
        String(text.filter { !$0.isNewline }.prefix(CaptureFlowModel.nameLimit))
    }

    /// At once, not on the next pass: Return can come with the last letters, and saves what is there.
    private func take(_ new: String) {
        typed.text = new
        guard photo != nil, typed.photo == photo else { return }
        let line = Self.line(new)
        if line != text { onEdit(line) }
        // Return ends the text; a line pasted in the middle of one does not.
        if new.last?.isNewline == true { onReturn() }
    }
}

import SwiftUI

/// The two texts of a moment, on every page that writes them.
enum MomentField: Hashable { case name, words }

/// The page's focus, and how a reference render says it: ImageRenderer draws
/// no TextField, so a still page draws each text as a `Text`.
struct MomentFieldFocus {
    let binding: FocusState<MomentField?>.Binding
    var isStill = false
    var stillFocus: MomentField?

    var current: MomentField? { isStill ? stillFocus : binding.wrappedValue }
}

struct MomentNameField: View {
    /// What the page holds.
    let text: String
    let focus: MomentFieldFocus
    var isLabelled = true
    var minHeight: CGFloat = 54
    var submitLabel = SubmitLabel.next
    let onEdit: (String) -> Void
    let onReturn: () -> Void

    /// The field owns its text so the clamp can write back into it: a computed
    /// `Binding` that truncates in its setter leaves the extra characters on
    /// screen (see `RecordNameStep`).
    @State private var typed = ""

    var body: some View {
        MomentFieldBox(title: isLabelled ? "NAME" : nil, field: .name, focus: focus, minHeight: minHeight) { input }
            .onAppear { typed = text }
    }

    @ViewBuilder
    private var input: some View {
        let placeholder: LocalizedStringResource = "What do you call it?"
        // The hand is for what is written: at rest the question is in the page's own voice.
        if focus.isStill {
            MomentStillText(text: text, placeholder: placeholder)
                .pebblesFont(text.isEmpty && focus.current != .name ? .body : .nameInputHand)
        } else {
            TextField(String(localized: placeholder), text: $typed, axis: .vertical)
                .lineLimit(1...2)
                .pebblesFont(typed.isEmpty && focus.current != .name ? .body : .nameInputHand)
                .focused(focus.binding, equals: .name)
                .submitLabel(submitLabel)
                .onChange(of: typed) { _, value in
                    // The page's own text, a longer one from another device included, is not an edit.
                    guard value != text else { return }
                    // A vertical field takes Return as a new line: here it is a way on.
                    if value.contains(where: \.isNewline) {
                        typed = value.filter { !$0.isNewline }
                        onReturn()
                        return
                    }
                    let clamped = String(value.prefix(CaptureFlowModel.nameLimit))
                    if clamped != value { typed = clamped }
                    onEdit(clamped)
                }
                .onChange(of: text) { _, value in if value != typed { typed = value } }
        }
    }
}

struct MomentWordsField: View {
    let text: String
    let focus: MomentFieldFocus
    var placeholder: LocalizedStringResource = "What happened?"
    let onEdit: (String) -> Void

    @State private var typed = ""

    /// The counter fades in once this many characters are left.
    private static let countdownFrom = 40

    private var remaining: Int {
        max(0, CaptureFlowModel.descriptionLimit - (focus.isStill ? text : typed).count)
    }

    var body: some View {
        VStack(alignment: .trailing, spacing: Spacing.xs) {
            MomentFieldBox(title: "A FEW WORDS", field: .words, focus: focus, minHeight: 76) { input }
            if remaining <= Self.countdownFrom {
                Text(verbatim: "\(remaining)")
                    .pebblesFont(.captionEmphasized)
                    .monospacedDigit()
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .accessibilityLabel(Text("\(remaining) characters left"))
            }
        }
        .onAppear { typed = text }
    }

    @ViewBuilder
    private var input: some View {
        if focus.isStill {
            MomentStillText(text: text, placeholder: placeholder).pebblesFont(.body)
        } else {
            TextField(String(localized: placeholder), text: $typed, axis: .vertical)
                .lineLimit(focus.current == .words ? 5...8 : 2...6)
                .pebblesFont(.body)
                .focused(focus.binding, equals: .words)
                .onChange(of: typed) { _, value in
                    guard value != text else { return }
                    let clamped = String(value.prefix(CaptureFlowModel.descriptionLimit))
                    if clamped != value { typed = clamped }
                    onEdit(clamped)
                }
                .onChange(of: text) { _, value in if value != typed { typed = value } }
        }
    }
}

/// A field's title over it, small.
struct MomentFieldLabel: View {
    let text: LocalizedStringResource

    var body: some View {
        Text(text).pebblesFont(.meta).foregroundStyle(Color.pebbles.onSurfaceVariant)
    }
}

/// The text a field holds, or its placeholder in the placeholder colour.
private struct MomentStillText: View {
    let text: String
    let placeholder: LocalizedStringResource

    var body: some View {
        if text.isEmpty {
            Text(placeholder).foregroundStyle(Color.pebbles.onSurfaceVariant)
        } else {
            Text(verbatim: text)
        }
    }
}

private struct MomentFieldBox<Content: View>: View {
    let title: LocalizedStringResource?
    let field: MomentField
    let focus: MomentFieldFocus
    let minHeight: CGFloat
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.xs + 3) {
            if let title { MomentFieldLabel(text: title) }
            content()
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.sm)
                .frame(maxWidth: .infinity, minHeight: minHeight, alignment: field == .name ? .leading : .topLeading)
                .background(shape.fill(Color.pebbles.surfaceContainerLow))
                .overlay(shape.strokeBorder(Color.pebbles.primary, lineWidth: focus.current == field ? 2 : 0))
                .contentShape(Rectangle())
                .onTapGesture { focus.binding.wrappedValue = field }
        }
    }

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: 12, style: .continuous) }
}

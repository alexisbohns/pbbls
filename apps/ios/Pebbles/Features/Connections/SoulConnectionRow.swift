import SwiftUI

/// Which connection this person is, on their page (F16): the question, or the
/// link and its undo. Private to the owner. Absent without connections.
struct SoulConnectionRow: View {
    let model: SoulConnectionModel
    let name: String
    let onChoose: () -> Void

    var body: some View {
        if model.showsRow {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                HStack(spacing: Spacing.xs) {
                    Button(action: onChoose) { label }
                        .buttonStyle(.plain)
                    if let linked = model.linked { undo(linked) }
                }
                .padding(.leading, Spacing.md)
                .padding(.trailing, model.linked == nil ? Spacing.md : Spacing.xs)
                .background(RoundedRectangle(cornerRadius: Spacing.lg, style: .continuous)
                    .fill(Color.pebbles.surfaceContainerLow))
                .disabled(model.isSaving)
                if let error = model.unlinkError {
                    Text(verbatim: error)
                        .pebblesFont(.subhead)
                        .foregroundStyle(Color.pebbles.error)
                }
                if model.linked != nil { SoulLinkNote(name: name) }
            }
            .padding(.horizontal)
            .padding(.bottom, Spacing.sm)
        }
    }

    private var label: some View {
        HStack(spacing: Spacing.sm) {
            PbblsGlyphView(.link, .row, style: AnyShapeStyle(Color.pebbles.primary))
                .accessibilityHidden(true)
            if let linked = model.linked {
                Text("Connection: \(Text(verbatim: linked.displayName).bold())")
                    .foregroundStyle(Color.pebbles.onSurface)
                Spacer(minLength: 0)
            } else {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Is \(name) one of your connections?")
                        .foregroundStyle(Color.pebbles.onSurface)
                    Text("Choose which one")
                        .pebblesFont(.subhead)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .accessibilityHidden(true)
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.vertical, Spacing.sm)
        .frame(minHeight: 52)
        .contentShape(Rectangle())
    }

    private func undo(_ linked: Connection) -> some View {
        Button {
            Task {
                await model.unlink()
                if model.linked == nil { TapHaptics.play(.selection) }
            }
        } label: {
            Group {
                if model.isSaving {
                    ProgressView()
                } else {
                    Text("soul.link.undo").pebblesFont(.subheadEmphasized)
                }
            }
            .foregroundStyle(Color.pebbles.primary)
            .padding(.horizontal, Spacing.sm)
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("Undo the link with \(linked.displayName)"))
    }
}

/// What the link does not do, said wherever it is made or shown.
struct SoulLinkNote: View {
    let name: String

    var body: some View {
        Text("This link is yours. \(name) will never know, and nothing is shared.")
            .pebblesFont(.subhead)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
    }
}

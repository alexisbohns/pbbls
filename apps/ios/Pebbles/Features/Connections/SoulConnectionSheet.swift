import SwiftUI

/// Which connection this person is (F16): one is picked, and nothing is written before Link.
struct SoulConnectionSheet: View {
    let model: SoulConnectionModel
    let name: String

    @Environment(\.dismiss) private var dismiss
    @State private var isInviting = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    line(Text("Which connection is \(name)?")
                        .pebblesFont(.title)
                        .foregroundStyle(Color.pebbles.onSurface))
                    .accessibilityAddTraits(.isHeader)
                }
                if let error = model.linkError {
                    Section {
                        line(Text(verbatim: error).pebblesFont(.subhead).foregroundStyle(Color.pebbles.error))
                    }
                }
                Section {
                    ForEach(Array(model.connections.enumerated()), id: \.element.id) { index, connection in
                        row(connection)
                            .pebblesListRow(position: pebblesRowPosition(index: index, count: model.connections.count))
                    }
                }
                Section { invite.pebblesListRow(position: .only) }
                Section { line(SoulLinkNote(name: name)) }
            }
            .pebblesList()
            .disabled(model.isSaving)
            // Spelled out: a bare literal picks the `String` overload, which shows the key.
            .pebblesToolbarTitle(LocalizedStringKey("soul.link.action"))
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    PebbleToolbarButton("Cancel") { dismiss() }.disabled(model.isSaving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    if model.isSaving {
                        ProgressView()
                    } else {
                        PebbleToolbarButton("soul.link.action") { Task { await link() } }.disabled(!model.canLink)
                    }
                }
            }
            .pebblesScreen()
        }
        .interactiveDismissDisabled(model.isSaving)
        .sheet(isPresented: $isInviting, onDismiss: { Task { await model.load() } }, content: { InviteSheet() })
    }

    private func link() async {
        guard await model.link() else { return }
        TapHaptics.play(.selection)
        dismiss()
    }

    private func line(_ content: some View) -> some View {
        content
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
    }

    private func row(_ connection: Connection) -> some View {
        let other = model.taken(connection)
        let isPicked = model.pickedId == connection.id
        return Button {
            TapHaptics.play(.selection)
            model.pick(connection)
        } label: {
            HStack(spacing: Spacing.sm) {
                PeerGlyphView(glyph: connection.peer.glyph, side: 32)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: connection.displayName).foregroundStyle(Color.pebbles.onSurface)
                    detail(connection, takenBy: other)
                        .pebblesFont(.subhead)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                }
                Spacer(minLength: 0)
                if isPicked {
                    PbblsGlyphView(.checkCircle, style: AnyShapeStyle(Color.pebbles.primary))
                        .accessibilityHidden(true)
                }
            }
            .opacity(other == nil ? 1 : 0.6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(other != nil)
        .accessibilityAddTraits(isPicked ? .isSelected : [])
    }

    private func detail(_ connection: Connection, takenBy other: SoulLink?) -> Text {
        if let other { return Text("Already matched with \(other.name)") }
        return Text("Connected since \(connection.connectedAt, format: .dateTime.day().month(.wide).year())")
    }

    private var invite: some View {
        Button { isInviting = true } label: {
            HStack(spacing: Spacing.sm) {
                PbblsGlyphView(.plusCircle, .row, style: AnyShapeStyle(Color.pebbles.primary))
                    .frame(width: 32)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Not on Pebbles yet").foregroundStyle(Color.pebbles.onSurface)
                    Text("Send an invite, then link")
                        .pebblesFont(.subhead)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

import SwiftUI

/// A connection's page (#1851): who they are, and the moments they share with
/// me. Pushed from the Circle list. Nothing here notifies or marks as new.
struct ConnectionDetailView: View {
    let connectionId: UUID

    @Environment(ConnectionsService.self) private var connections
    @State private var model: ConnectionDetailModel
    @State private var reporting: SharedMoment?

    init(connectionId: UUID) {
        self.connectionId = connectionId
        _model = State(initialValue: ConnectionDetailModel(connectionId: connectionId))
    }

    private var peer: ConnectionPeer? { model.connection?.peer }

    var body: some View {
        content
            .pebblesToolbarTitle(model.connection.map { $0.peer.displayName ?? String(localized: "Someone") } ?? "")
            .pebblesScreen()
            .task { if model.phase != .loaded { await load() } }
            .sheet(item: $reporting) { moment in
                ReportSheet(target: .moment(moment.id))
            }
    }

    @ViewBuilder
    private var content: some View {
        switch model.phase {
        case .loading:
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        case .gone:
            ContentUnavailableView {
                Label { Text("This connection doesn't exist anymore.") } icon: { PbblsGlyphView(.people, .hero) }
            }
        case .failed:
            ContentUnavailableView {
                Label("Couldn't load these moments", systemImage: "person.2.slash")
            } actions: {
                Button("Try again") { Task { await load() } }
            }
        case .loaded:
            ConnectionMomentsList(model: model, onReport: { reporting = $0 },
                                  onLoadMore: { Task { await model.loadMore(page: page) } })
                .refreshable { await load() }
        }
    }

    private func load() async {
        await model.load(connections: connections.list, page: page)
    }

    private func page(after last: SharedMoment?) async throws -> SharedMomentsPage {
        try await connections.sharedMoments(connectionId: connectionId, after: last)
    }
}

/// The loaded page, on its own so the references draw it without a network.
struct ConnectionMomentsList: View {
    let model: ConnectionDetailModel
    let onReport: (SharedMoment) -> Void
    let onLoadMore: () -> Void

    var body: some View {
        List {
            if let connection = model.connection {
                header(connection)
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
            }
            Section {
                if model.moments.isEmpty {
                    Text("No shared moments yet. The ones they share will show up here.")
                        .pebblesFont(.subhead)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                        .pebblesListRow(position: .only)
                } else {
                    ForEach(Array(model.moments.enumerated()), id: \.element.id) { index, moment in
                        SharedMomentRow(moment: moment, ownerName: model.connection?.peer.displayName,
                                        onReport: { onReport(moment) })
                            .pebblesListRow(position: pebblesRowPosition(index: index, count: model.moments.count))
                    }
                }
            } header: {
                Text("Moments they share with you").pebblesSectionHeader()
            }
            if model.hasMore { more }
        }
        .pebblesList()
    }

    private func header(_ connection: Connection) -> some View {
        HStack(spacing: Spacing.md) {
            PeerGlyphView(glyph: connection.peer.glyph, side: 40)
            Text("Connected \(connection.connectedAt, format: .relative(presentation: .named))")
                .pebblesFont(.meta)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
        }
        .accessibilityElement(children: .combine)
    }

    private var more: some View {
        VStack(spacing: Spacing.xs) {
            if model.moreFailed {
                Text("Couldn't load more moments. Please try again.")
                    .pebblesFont(.meta)
                    .foregroundStyle(Color.pebbles.error)
            }
            Button(action: onLoadMore) {
                if model.isLoadingMore { ProgressView() } else { Text("Load more") }
            }
            .buttonStyle(.plain)
            .pebblesFont(.subheadEmphasized)
            .foregroundStyle(Color.pebbles.primary)
            .frame(minHeight: 44)
            .disabled(model.isLoadingMore)
        }
        .frame(maxWidth: .infinity)
        .listRowBackground(Color.clear)
        .listRowSeparator(.hidden)
    }
}

/// A connected person's glyph, or the person mark when they carved none.
struct PeerGlyphView: View {
    let glyph: PeerGlyph?
    let side: CGFloat

    var body: some View {
        Group {
            if let glyph {
                GlyphThumbnail(strokes: glyph.strokes, side: side - 4, strokeColor: Color.pebbles.primary)
            } else {
                PbblsGlyphView(.person, .row, style: AnyShapeStyle(Color.pebbles.onSurfaceVariant))
            }
        }
        .frame(width: side, height: side)
        .accessibilityHidden(true)
    }
}

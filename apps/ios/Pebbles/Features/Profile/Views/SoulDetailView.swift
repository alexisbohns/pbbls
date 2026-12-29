import SwiftUI
import os

/// Pushed detail view for a single soul.
///
/// - Compact header: 56pt glyph thumbnail + name + pebble count.
/// - Under it: which of the caller's connections this person is (F16).
/// - Below the header: moments whose pebble carries this soul
///   (`MomentsService.moments(taggedWithSoul:)`).
/// - Edit toolbar action presents `EditSoulSheet`. The sheet receives the
///   already-fetched `SoulWithGlyph` so its glyph row renders immediately
///   without a second fetch.
struct SoulDetailView: View {
    let onChanged: () -> Void

    @Environment(SupabaseService.self) private var supabase
    @Environment(CompleteDraftStore.self) private var completeDrafts
    @Environment(HeldCardHostModel.self) private var heldCard
    @Environment(MomentsRevision.self) private var revision
    @Environment(ConnectionsService.self) private var connections

    @State private var soulWithGlyph: SoulWithGlyph
    @State private var moments: [MomentSummary] = []
    @State private var isLoading = true
    @State private var reloadTask: Task<Void, Never>?
    @State private var loadError: String?
    @State private var isPresentingEdit = false
    /// Which connection this person is (F16); nil until the first read starts.
    @State private var connection: SoulConnectionModel?
    @State private var isChoosingConnection = false
    @State private var pendingDeletion: MomentDeleteTarget?
    @State private var deleteError: String?
    /// Ignores a second delete confirmed while the first is still running.
    @State private var isDeleting = false

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "profile.soul.detail")

    init(initial: SoulWithGlyph, onChanged: @escaping () -> Void) {
        self.onChanged = onChanged
        self._soulWithGlyph = State(initialValue: initial)
    }

    var body: some View {
        content
            .pebblesToolbarTitle(soulWithGlyph.name)
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    PebbleToolbarButton("Edit") {
                        isPresentingEdit = true
                    }
                }
            }
            .task { await load() }
            .task { await loadConnection() }
            // A change made outside this list (a restored held card, another tab) reloads it (#1146).
            .onChange(of: revision.value) {
                guard revision.changedOutside(.people) else { return }
                // Quietly: the list stays on screen, and a newer reload cancels this one.
                reloadTask?.cancel()
                reloadTask = Task { await load(quietly: true) }
            }
            .sheet(isPresented: $isPresentingEdit) {
                EditSoulSheet(original: soulWithGlyph, onSaved: {
                    Task { await reloadSoul() }
                    onChanged()
                })
            }
            .sheet(isPresented: $isChoosingConnection) {
                if let connection {
                    SoulConnectionSheet(model: connection, name: soulWithGlyph.name)
                }
            }
            .momentDeleteDialog(target: $pendingDeletion) { target, option in
                Task { await delete(option, on: target) }
            }
            .alert(
                "Couldn't delete",
                isPresented: Binding(
                    get: { deleteError != nil },
                    set: { if !$0 { deleteError = nil } }
                ),
                presenting: deleteError
            ) { _ in
                Button("OK", role: .cancel) { deleteError = nil }
            } message: { message in
                Text(message)
            }
            .pebblesScreen()
    }

    private var header: some View {
        HStack(spacing: 12) {
            GlyphView(case: .default, strokes: soulWithGlyph.glyph.strokes, side: 56)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(soulWithGlyph.name)
                    .pebblesFont(.bodyLeadHand)
                Text("^[\(moments.count) pebbles](inflect: true)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
    }

    @ViewBuilder
    private var content: some View {
        if isLoading {
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let loadError {
            ContentUnavailableView(
                "Couldn't load pebbles",
                systemImage: "exclamationmark.triangle",
                description: Text(loadError)
            )
        } else {
            VStack(spacing: 0) {
                header
                if let connection {
                    SoulConnectionRow(model: connection, name: soulWithGlyph.name) {
                        connection.startPicking(name: soulWithGlyph.name)
                        isChoosingConnection = true
                    }
                }
                if moments.isEmpty {
                    ContentUnavailableView {
                        Label { Text("No pebbles yet") } icon: { PbblsGlyphView(.hourglassEnd, .hero) }
                    } description: {
                        Text("Pebbles you tag with this soul will appear here.")
                    }
                    .frame(maxHeight: .infinity)
                } else {
                    List {
                        ForEach(Array(moments.enumerated()), id: \.element.id) { index, moment in
                            PebbleRow(
                                moment: moment,
                                onTap: { open(moment) },
                                onDelete: { pendingDeletion = MomentDeleteTarget(summary: moment) }
                            )
                            .pebblesListRow(position: pebblesRowPosition(index: index, count: moments.count))
                        }
                    }
                    .pebblesList()
                }
            }
        }
    }

    private func loadConnection() async {
        let model = connection ?? SoulConnectionModel(soulId: soulWithGlyph.id,
                                                      store: SoulConnectionStore(service: connections))
        connection = model
        await model.load()
    }

    private func reloadSoul() async {
        do {
            let refreshed: SoulWithGlyph = try await supabase.client
                .from("souls")
                .select("id, name, glyph_id, glyphs(id, name, strokes, view_box)")
                .eq("id", value: soulWithGlyph.id)
                .single()
                .execute()
                .value
            self.soulWithGlyph = refreshed
        } catch {
            logger.error("soul reload failed: \(error.localizedDescription, privacy: .private)")
            // Leave stale state; next navigation will refresh.
        }
    }

    /// R9: a row opens the held card, not the edit form; no seed, so no flight (#1146).
    private func open(_ moment: MomentSummary) {
        heldCard.open(HeldCardRequest(momentId: moment.id, origin: .people, onChanged: {
            Task { await load() }
            onChanged()
        }))
    }

    /// `quietly` keeps the loaded list on screen while a fresh one is fetched;
    /// a cancelled fetch (a newer reload) changes nothing.
    private func load(quietly: Bool = false) async {
        if !quietly { isLoading = true }
        loadError = nil
        do {
            let fresh = try await MomentsService(client: supabase.client)
                .moments(taggedWithSoul: soulWithGlyph.id)
            guard !Task.isCancelled else { return }
            self.moments = fresh
        } catch {
            guard !Task.isCancelled else { return }
            logger.error("soul moments fetch failed: \(error.localizedDescription, privacy: .private)")
            self.loadError = "Something went wrong. Please try again."
        }
        if !quietly { self.isLoading = false }
    }

    /// Either delete drops the row: the list only carries moments with a
    /// pebble tagged here, so a reload after `delete_pebble` leaves it out.
    private func delete(_ option: MomentDeleteOption, on target: MomentDeleteTarget) async {
        guard !isDeleting else { return }
        isDeleting = true
        defer { isDeleting = false }
        do {
            try await MomentDeletion.perform(
                option, on: target, client: supabase.client, drafts: completeDrafts
            )
            revision.bump(from: .people)
            await load()
            onChanged()
        } catch {
            logger.error("delete failed: \(error.localizedDescription, privacy: .private)")
            deleteError = String(localized: "Something went wrong. Please try again.")
        }
    }
}

#Preview {
    NavigationStack {
        SoulDetailView(
            initial: SoulWithGlyph(
                id: UUID(),
                name: "Preview Soul",
                glyphId: SystemGlyph.default,
                glyph: Glyph(
                    id: SystemGlyph.default,
                    name: nil,
                    strokes: [],
                    viewBox: "0 0 200 200",
                    userId: nil
                ),
                pebblesCount: 0
            ),
            onChanged: {}
        )
        .environment(SupabaseService())
        .environment(CompleteDraftStore())
        .environment(MomentsRevision())
        .environment(HeldCardHostModel())
        .environment(ConnectionsService(supabase: SupabaseService()))
    }
}

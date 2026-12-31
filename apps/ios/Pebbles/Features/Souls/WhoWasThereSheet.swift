import SwiftUI
import os

/// "Who was there?" on a kept moment (F14): the souls chooser, whose Done waits
/// for `set_moment_souls`. On a moment with a pebble it then says what the write
/// earned and runs `check_achievements`, as an edit does.
struct WhoWasThereSheet: View {
    let detail: MomentDetail
    /// Who the moment holds now, people noted elsewhere included; an unchanged
    /// choice closes the sheet without it.
    let onSaved: ([MomentDetail.SoulRef]) -> Void
    /// A write failed, perhaps only its answer: `detail` may be behind.
    let onUnsure: () -> Void
    /// The moment was deleted meanwhile. The sheet closes by itself.
    let onGone: () -> Void
    /// Those this Done noted, in the order chosen, after `onSaved`.
    var onAdded: ([UUID]) -> Void = { _ in }

    @Environment(SupabaseService.self) private var supabase
    @Environment(ReferenceDataService.self) private var refs
    @Environment(KarmaNotificationService.self) private var karma
    @Environment(AchievementsService.self) private var achievements
    @Environment(CompleteDraftStore.self) private var completeDrafts
    @Environment(ConnectionsService.self) private var connections

    /// Built in `.task`, where the environment is.
    @State private var model: WhoWasThereModel?
    /// "Is Inès also your connection?" (F16).
    @State private var linking: SoulLinking?

    /// Who the moment held just before the last write, with the names this phone may not have.
    @State private var readPeople: [MomentDetail.SoulRef] = []

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "who-was-there")

    private var people: [UUID] { detail.people.map(\.id) }

    var body: some View {
        SoulChooserSheet(title: "Who was there?", currentSelection: people, allowsSkip: false,
                         detents: [.medium, .large], isConfirming: model?.isSaving ?? false,
                         confirmError: model?.saveError, gone: model?.goneSouls ?? [], linking: linking, onConfirm: confirm)
            .task {
                guard model == nil else { return }
                let model = WhoWasThereModel(momentId: detail.id, saved: people, read: read, write: save, reloadSouls: {
                    await refs.refreshSouls() ? refs.souls.map(\.id) : nil
                })
                model.forget = forget
                self.model = model
                linking = makeLinking()
                await linking?.load()
            }
    }

    private func makeLinking() -> SoulLinking? {
        guard let owner = supabase.session?.user.id else { return nil }
        let declines = LinkDeclineStore()
        return SoulLinking(before: people, store: SoulConnectionStore(service: connections), declines: .init(
            isDeclined: { declines.isDeclined($0, $1, ownerId: owner) },
            decline: { declines.decline($0, $1, ownerId: owner) }))
    }

    private func read(_ momentId: UUID) async throws -> [UUID] {
        readPeople = try await MomentsService(client: supabase.client).people(momentId: momentId)
        return readPeople.map(\.id)
    }

    private func confirm(_ ids: [UUID]) async -> Bool {
        guard let model else { return false }
        model.selection = ids
        let isDone = await model.done()
        if model.momentIsGone {
            onGone()
            return true
        }
        guard isDone else {
            if model.isUnsure { onUnsure() }
            return false
        }
        if let written = model.written { settle(written) }
        return true
    }

    private func save(_ momentId: UUID, _ ids: [UUID]) async throws {
        let service = MomentsService(client: supabase.client)
        let before = await karmaTotal(service)
        try await service.setSouls(momentId: momentId, soulIds: ids)
        if let before, let after = await karmaTotal(service) {
            karma.notifyEarned(amount: after - before, reason: .pebbleEnriched)
        }
    }

    /// The moment holds `written`, by this Done or by one whose answer was lost.
    private func settle(_ written: [UUID]) {
        if detail.pebble != nil { achievements.fireCheck() }
        onSaved(MomentPeople.named(
            written, in: readPeople + detail.people + refs.souls.map { .init(id: $0.id, name: $0.name) }))
        if let added = model?.added, !added.isEmpty { onAdded(added) }
    }

    /// An unfinished pebble must not bring back someone just taken off. Those this
    /// choice never saw stay in it until they are saved.
    private func forget(_ people: Set<UUID>) {
        guard let owner = supabase.session?.user.id else { return }
        completeDrafts.forgetPeople(people, momentId: detail.id, ownerId: owner)
    }

    /// What the moment's pebble has earned; nil when there is nothing to
    /// announce or the read failed.
    private func karmaTotal(_ service: MomentsService) async -> Int? {
        guard let pebbleId = detail.karmaPebbleId else { return nil }
        do {
            return try await service.karmaTotal(refId: pebbleId)
        } catch {
            logger.warning("karma read failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }
}

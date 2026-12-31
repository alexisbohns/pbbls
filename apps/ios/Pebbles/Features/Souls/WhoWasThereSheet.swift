import SwiftUI
import os

/// "Who was there?" on a kept moment (F14): the souls chooser, whose Done waits
/// for `set_moment_souls`. On a moment with a pebble it then says what the write
/// earned and runs `check_achievements`, as an edit does.
struct WhoWasThereSheet: View {
    let detail: MomentDetail
    /// The set was written, and this is it; an unchanged one closes the sheet without it.
    let onSaved: ([UUID]) -> Void
    /// A write failed, perhaps only its answer: the moment may hold either set, and
    /// `detail` can no longer be trusted once the sheet closes.
    let onUnsure: () -> Void
    /// The moment was deleted meanwhile. The sheet closes by itself.
    let onGone: () -> Void

    @Environment(SupabaseService.self) private var supabase
    @Environment(ReferenceDataService.self) private var refs
    @Environment(KarmaNotificationService.self) private var karma
    @Environment(AchievementsService.self) private var achievements
    @Environment(CompleteDraftStore.self) private var completeDrafts

    /// Built in `.task`, where the environment is.
    @State private var model: WhoWasThereModel?

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "who-was-there")

    private var people: [UUID] { detail.people.map(\.id) }

    var body: some View {
        SoulChooserSheet(title: "Who was there?", currentSelection: people, allowsSkip: false,
                         detents: [.medium, .large], isConfirming: model?.isSaving ?? false,
                         confirmError: model?.saveError, onConfirm: confirm)
            .task {
                guard model == nil else { return }
                model = WhoWasThereModel(momentId: detail.id, saved: people, write: save, reloadSouls: {
                    await refs.refreshSouls() ? refs.souls.map(\.id) : nil
                })
            }
    }

    private func confirm(_ ids: [UUID]) async -> Bool {
        guard let model else { return false }
        model.selection = ids
        let isDone = await model.done()
        if model.momentIsGone { onGone() } else if model.isUnsure { onUnsure() }
        return isDone || model.momentIsGone
    }

    private func save(_ momentId: UUID, _ ids: [UUID]) async throws {
        let service = MomentsService(client: supabase.client)
        let before = await karmaTotal(service)
        try await service.setSouls(momentId: momentId, soulIds: ids)
        if let before, let after = await karmaTotal(service) {
            karma.notifyEarned(amount: after - before, reason: .pebbleEnriched)
        }
        if detail.pebble != nil { achievements.fireCheck() }
        // An unfinished pebble must not bring back someone just removed. Those
        // this choice never saw stay in it until they are saved (F23).
        if let owner = supabase.session?.user.id {
            completeDrafts.forgetPeople(Set(people + ids), momentId: momentId, ownerId: owner)
        }
        onSaved(ids)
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

import Foundation
import Observation
import os

/// The card picker's state, shared by the Complete flow's card phase and the
/// held card's "Change card" (plan Decisions 6, 7 and 13).
///
/// The row offers `MomentObjects.allowed(for:)`, so a model the moment does not
/// meet is never selectable. `drawn` is the slug the picker opened on (the
/// saved proposal, or the resolved stored model): keeping it saves nothing,
/// and a change is one `complete_pebble` call carrying only `moment_id` and
/// `skin`. The choice never enters `CompleteDraft` or its autosave.
@Observable
@MainActor
final class CardChoiceModel {

    enum Phase: Equatable { case choosing, saving, failed, done }

    let momentId: UUID
    private(set) var snapshot: MomentObjectSnapshot
    /// Slugs of the models the snapshot meets, in registry order, `classic` last.
    private(set) var options: [String]
    private(set) var selection: String
    private(set) var phase: Phase = .choosing
    /// What the moment draws as stored: the opening slug, then the last saved one.
    private(set) var drawn: String
    /// True after a failed save: it may have landed with its reply lost, so
    /// what is stored is unknown and the next confirm sends whatever is selected.
    private var storedUnknown = false

    @ObservationIgnored private let save: (CompletePebblePayload) async throws -> Void
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "card-choice")

    init(momentId: UUID, snapshot: MomentObjectSnapshot, drawn: String,
         save: @escaping (CompletePebblePayload) async throws -> Void) {
        self.momentId = momentId
        self.snapshot = snapshot
        self.options = Self.slugs(for: snapshot)
        self.drawn = drawn
        self.selection = drawn
        self.save = save
    }

    var needsSave: Bool { storedUnknown || selection != drawn }

    /// Ignored for a model the moment does not meet, while a save runs, and
    /// once the choice is done (the host is leaving).
    func select(_ slug: String) {
        guard phase != .saving, phase != .done, options.contains(slug) else { return }
        selection = slug
        if phase == .failed { phase = .choosing }
    }

    /// VoiceOver's adjustable row: moves the selection, stopping at the ends.
    func step(by offset: Int) {
        guard !options.isEmpty else { return }
        let current = options.firstIndex(of: selection) ?? 0
        let target = min(max(current + offset, 0), options.count - 1)
        select(options[target])
    }

    /// New content (words saved from the ceremony): the row follows it, and
    /// the selection stays when the moment still meets it. Otherwise it returns
    /// to what the Path now draws for the stored model, `resolve(drawn)`: the
    /// stored model while it is met, else the new content's proposal. `drawn`
    /// follows, so keeping it saves nothing (Decision 6).
    func replaceSnapshot(_ snapshot: MomentObjectSnapshot) {
        self.snapshot = snapshot
        options = Self.slugs(for: snapshot)
        guard !options.contains(selection) else { return }
        drawn = MomentObjects.resolve(drawn, for: snapshot).slug
        selection = drawn
    }

    /// Saves a changed choice, or any choice after a failed save; true when the caller may leave.
    ///
    /// False is not an error signal: it is also what a confirm returns while a
    /// save is in flight (no second call, `phase` stays `.saving`). Hosts read
    /// `phase`, not the result: they show the error line on `.failed`, disable
    /// the button on `.saving`, and leave when `phase` reaches `.done`, which
    /// they observe, so a dropped result (a torn-down view's task) still lands.
    func confirm() async -> Bool {
        guard phase != .saving else { return false }
        guard needsSave else {
            phase = .done
            return true
        }
        let slug = selection
        var payload = CompletePebblePayload(momentId: momentId)
        payload.skin = slug
        phase = .saving
        do {
            try await save(payload)
            drawn = slug
            storedUnknown = false
            phase = .done
            return true
        } catch {
            logger.error("card choice save failed: \(error.localizedDescription, privacy: .private)")
            storedUnknown = true
            phase = .failed
            return false
        }
    }

    private static func slugs(for snapshot: MomentObjectSnapshot) -> [String] {
        MomentObjects.allowed(for: snapshot).map { $0.slug }
    }
}

/// One choice per moment: the held card presents its "Change card" sheet by item.
extension CardChoiceModel: Identifiable {
    nonisolated var id: UUID { momentId }
}

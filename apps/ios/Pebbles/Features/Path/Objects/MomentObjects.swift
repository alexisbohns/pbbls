import OSLog
import SwiftUI

/// The registry of moment objects: every model this build can draw, and the
/// one a stored slug resolves to. Readers are tolerant: for a pebble, no slug,
/// one this build does not know, or a model whose needs the content no longer
/// meets draws the proposal for the content (no domains), without saving it;
/// only a stored `classic` draws `classic` (decision log 2026-12-17).
enum MomentObjects {
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "moment-objects")

    /// Every model, in registry order: the order `resolve` searches and the
    /// lab lists them in. Not the picker's order (stack 3 sets that).
    static let all: [any MomentObject.Type] = [ClassicObject.self, InstantObject.self, OldPrintObject.self,
                                                 TagObject.self, TelegramObject.self, CassetteObject.self]

    /// The snapshot is built for every slug but `classic`: the proposal and the
    /// needs are read on it. A stored `classic` resolves without building one.
    static func resolve(_ slug: String?, for snapshot: @autoclosure () -> MomentObjectSnapshot)
        -> any MomentObject.Type {
        resolve(slug, for: snapshot(), among: all)
    }

    /// `resolve` over a given list of models, so tests can register stubs. The
    /// proposal is always a registered model (`proposal(for:domainSlugs:)`).
    static func resolve(_ slug: String?, for snapshot: @autoclosure () -> MomentObjectSnapshot,
                        among models: [any MomentObject.Type]) -> any MomentObject.Type {
        if slug == ClassicObject.slug { return ClassicObject.self }
        let snapshot = snapshot()
        // A bare moment's object and its flight come with the Path stack (stack 4).
        guard snapshot.hasPebble else { return ClassicObject.self }
        if let slug, let type = models.first(where: { $0.slug == slug }), type.needs.met(by: snapshot) {
            return type
        }
        return proposal(for: snapshot, domainSlugs: [])
    }

    /// Whether the Path draws this moment as an object (`SpineCard`) rather
    /// than its text line, `SpineEntry`: a moment with a photo, or one whose
    /// resolved model is not `classic` (`classic` draws a photo-less moment
    /// only on the opened page). For a pebble that is every moment but a
    /// stored `classic` with no photo; a moment with no pebble draws as today.
    /// The one rule for the Path's slot, its anchor, and whether the held card
    /// flies from it (`CardFlight`), so they never disagree.
    static func drawsObject(_ moment: MomentSummary) -> Bool {
        drawsObject(moment, among: all)
    }

    /// `drawsObject` over a given list of models, so tests can register stubs.
    static func drawsObject(_ moment: MomentSummary, among models: [any MomentObject.Type]) -> Bool {
        if moment.firstSnapPath != nil { return true }
        // A bare moment's object and its flight come with the Path stack (stack 4).
        guard moment.pebble != nil else { return false }
        return resolve(moment.pebble?.skin, for: MomentObjectSnapshot(summary: moment, ratio: nil),
                       among: models) != ClassicObject.self
    }

    /// The grains the moments' models draw: the union of `grains` over every
    /// moment's resolved model, proposals included. Empty for a Path of stored
    /// `classic` cards and bare moments, so it makes no tile (`ObjectGrain.prewarm`).
    static func grains(for moments: [MomentSummary]) -> Set<ObjectGrain> {
        grains(for: moments, among: all)
    }

    /// `grains` over a given list of models, so tests can register stubs.
    static func grains(for moments: [MomentSummary], among models: [any MomentObject.Type]) -> Set<ObjectGrain> {
        var kinds = Set<ObjectGrain>()
        for moment in moments {
            guard let pebble = moment.pebble, pebble.skin != ClassicObject.slug else { continue }
            let model = resolve(pebble.skin, for: MomentObjectSnapshot(summary: moment, ratio: nil), among: models)
            kinds.formUnion(model.grains)
        }
        return kinds
    }

    /// The registered model for a slug, or nil for one this build does not know.
    static func registered(_ slug: String) -> (any MomentObject.Type)? {
        all.first { $0.slug == slug }
    }

    /// The model the app proposes for this content (`MomentObjectProposal`).
    /// Domains are known only at completion; read paths pass an empty set.
    static func proposal(for snapshot: MomentObjectSnapshot, domainSlugs: Set<String>) -> any MomentObject.Type {
        let slug = MomentObjectProposal.slug(for: snapshot, domainSlugs: domainSlugs)
        guard let type = registered(slug) else {
            logger.fault("proposal \(slug, privacy: .public) is not registered; drawing classic")
            return ClassicObject.self
        }
        return type
    }

    /// The models the picker offers: those whose needs the snapshot meets, in
    /// registry order, `classic` last (so a user can go back to today's card).
    static func allowed(for snapshot: MomentObjectSnapshot) -> [any MomentObject.Type] {
        let met = all.filter { $0.needs.met(by: snapshot) }
        let others = met.filter { $0.slug != ClassicObject.slug }
        return others + met.filter { $0.slug == ClassicObject.slug }
    }

    /// A resolved model drawn as a view, for hosts that hold it as `any MomentObject.Type`.
    @MainActor
    static func view(_ type: any MomentObject.Type, snapshot: MomentObjectSnapshot, width: CGFloat,
                     context: MomentObjectContext) -> AnyView {
        draw(type, snapshot: snapshot, width: width, context: context)
    }

    @MainActor
    private static func draw<M: MomentObject>(_ type: M.Type, snapshot: MomentObjectSnapshot, width: CGFloat,
                                              context: MomentObjectContext) -> AnyView {
        AnyView(M(snapshot: snapshot, width: width, context: context))
    }
}

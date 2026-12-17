import SwiftUI

/// The registry of moment objects: every model this build can draw, and the
/// one a stored slug resolves to. Readers are tolerant: no slug, or one this
/// build does not know, draws `classic`.
enum MomentObjects {
    /// Every model, in registry order: the order `resolve` searches and the
    /// lab lists them in. Not the picker's order (stack 3 sets that).
    static let all: [any MomentObject.Type] = [ClassicObject.self, InstantObject.self, OldPrintObject.self,
                                                 TagObject.self, TelegramObject.self, CassetteObject.self]

    /// The snapshot is only built when the slug names a model other than
    /// `classic` (its needs are checked on it): a nil, `classic` or unknown
    /// slug resolves without building one, so today's moments cost nothing.
    static func resolve(_ slug: String?, for snapshot: @autoclosure () -> MomentObjectSnapshot)
        -> any MomentObject.Type {
        resolve(slug, for: snapshot(), among: all)
    }

    /// `resolve` over a given list of models, so tests can register stubs.
    static func resolve(_ slug: String?, for snapshot: @autoclosure () -> MomentObjectSnapshot,
                        among models: [any MomentObject.Type]) -> any MomentObject.Type {
        guard let slug, slug != ClassicObject.slug,
              let type = models.first(where: { $0.slug == slug }) else { return ClassicObject.self }
        // Stack 3 replaces this fallback with the proposal.
        return type.needs.met(by: snapshot()) ? type : ClassicObject.self
    }

    /// Whether the Path draws this moment as an object (`SpineCard`) rather
    /// than its text line, `SpineEntry`: a moment with a photo, or one whose
    /// resolved model is not `classic` (`classic` draws a photo-less moment
    /// only on the opened page). The one rule for the Path's slot, its anchor,
    /// and whether the held card flies from it (`CardFlight`), so they never
    /// disagree.
    static func drawsObject(_ moment: MomentSummary) -> Bool {
        drawsObject(moment, among: all)
    }

    /// `drawsObject` over a given list of models, so tests can register stubs.
    static func drawsObject(_ moment: MomentSummary, among models: [any MomentObject.Type]) -> Bool {
        if moment.firstSnapPath != nil { return true }
        return resolve(moment.pebble?.skin, for: MomentObjectSnapshot(summary: moment, ratio: nil),
                       among: models) != ClassicObject.self
    }

    /// The grains the moments' models draw: the union of `grains` over every
    /// moment whose skin resolves to a model other than `classic`. Empty for a
    /// Path of today's cards, so the Path makes no tile (`ObjectGrain.prewarm`).
    static func grains(for moments: [MomentSummary]) -> Set<ObjectGrain> {
        grains(for: moments, among: all)
    }

    /// `grains` over a given list of models, so tests can register stubs.
    static func grains(for moments: [MomentSummary], among models: [any MomentObject.Type]) -> Set<ObjectGrain> {
        var kinds = Set<ObjectGrain>()
        for moment in moments {
            guard let slug = moment.pebble?.skin, slug != ClassicObject.slug else { continue }
            let model = resolve(slug, for: MomentObjectSnapshot(summary: moment, ratio: nil), among: models)
            kinds.formUnion(model.grains)
        }
        return kinds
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

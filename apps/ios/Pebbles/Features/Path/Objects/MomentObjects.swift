import SwiftUI

/// The registry of moment objects: every model this build can draw, and the
/// one a stored slug resolves to. Readers are tolerant: no slug, or one this
/// build does not know, draws `classic`.
enum MomentObjects {
    static let all: [any MomentObject.Type] = [ClassicObject.self]

    static func resolve(_ slug: String?, for snapshot: MomentObjectSnapshot) -> any MomentObject.Type {
        guard let slug, let type = all.first(where: { $0.slug == slug }) else { return ClassicObject.self }
        // Stack 3 replaces this fallback with the proposal.
        return type.needs.met(by: snapshot) ? type : ClassicObject.self
    }

    /// A resolved model drawn as a view, for hosts that hold it as `any MomentObject.Type`.
    static func view(_ type: any MomentObject.Type, snapshot: MomentObjectSnapshot, width: CGFloat,
                     context: MomentObjectContext) -> AnyView {
        draw(type, snapshot: snapshot, width: width, context: context)
    }

    private static func draw<M: MomentObject>(_ type: M.Type, snapshot: MomentObjectSnapshot, width: CGFloat,
                                              context: MomentObjectContext) -> AnyView {
        AnyView(M(snapshot: snapshot, width: width, context: context))
    }
}

import Foundation

/// The held card's ⋮ (#1146 D3): stack A2's rule, so the items go through the
/// shared `PebblesMenu` and Delete is in `Color.pebbles.error` (orange, never
/// red). The shared list draws a rule between rows, the divider before Delete
/// included (decision 5). The card adds no menu of its own. Share comes first,
/// for a public moment only, then who can see it.
enum HeldCardMenu {
    // swiftlint:disable:next function_parameter_count
    static func items(hasPebble: Bool, shareURL: URL?, share: @escaping (URL) -> Void,
                      whoCanSee: @escaping () -> Void,
                      editMoment: @escaping () -> Void, editPebble: @escaping () -> Void,
                      changeCard: @escaping () -> Void, delete: @escaping () -> Void) -> [PebblesMenuItem] {
        var items: [PebblesMenuItem] = []
        // A public moment's link; the page presents the share sheet for it.
        if let shareURL {
            items.append(PebblesMenuItem(title: "Share", icon: .uploadBox, action: { share(shareURL) }))
        }
        items.append(PebblesMenuItem(title: "Who can see it", icon: .abstractKey, action: whoCanSee))
        items.append(PebblesMenuItem(title: "Edit moment", icon: .drawDotted, action: editMoment))
        if hasPebble {
            items.append(PebblesMenuItem(title: "Edit pebble", icon: .pebbleRound, action: editPebble))
            // Moment objects Decision 12; a bare moment has no pebble to store a skin on.
            items.append(PebblesMenuItem(title: "Change card", icon: .postcard, action: changeCard))
        }
        items.append(.delete(delete))
        return items
    }
}

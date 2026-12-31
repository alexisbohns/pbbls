import Foundation

/// Who a moment is for, as the row of faces holds it: the level, and the
/// connections picked, in the order they were picked.
struct FacePick: Equatable {
    var level: MomentAudience
    /// Empty at every level but `people`.
    var people: [UUID]

    static let me = FacePick(level: .secret, people: [])

    /// A tap on a person's face. From any other level it picks them alone, and
    /// the last one removed gives Me.
    func tapping(person: UUID) -> FacePick {
        var picked = level == .people ? people : []
        if let index = picked.firstIndex(of: person) { picked.remove(at: index) } else { picked.append(person) }
        return picked.isEmpty ? .me : FacePick(level: .people, people: picked)
    }

    /// Me, Connections and Public replace what was picked.
    func choosing(_ level: MomentAudience) -> FacePick {
        FacePick(level: level, people: level == .people ? people : [])
    }
}

/// One face of the row.
enum Face: Equatable {
    case me(on: Bool), person(UUID, on: Bool), stack([UUID], more: Int), other
    case connections(on: Bool), everyone(on: Bool)
}

/// Who is drawn on the row, who is lit, and who is suggested. The rules of
/// `apps/web/lib/sharing/faces.ts`.
enum FaceRules {
    /// Suggested people drawn on the row, and picked ones before they stack.
    private static let rowPeople = 2

    /// `connections` is nil while they are not known, or when their read failed.
    static func faces(pick: FacePick, connections: [UUID]?, suggested: [UUID]) -> [Face] {
        func isKnown(_ id: UUID) -> Bool { connections?.contains(id) ?? false }
        let picked = pick.level == .people ? pick.people.filter { connections == nil || isKnown($0) } : []

        // `people` with nobody left is read by nobody: Me.
        var row: [Face] = [.me(on: pick.level == .secret || (pick.level == .people && picked.isEmpty))]
        if picked.count > rowPeople {
            let (shown, more) = upToFour(picked)
            row.append(.stack(shown, more: more))
        } else {
            row += personFaces(picked: picked, suggested: suggested.filter(isKnown)) + [.other]
        }
        // With no connection there is nothing to offer, unless it is the level in force.
        if connections?.isEmpty != true || pick.level == .connections {
            row.append(.connections(on: pick.level == .connections))
        }
        return row + [.everyone(on: pick.level == .public)]
    }

    /// The people in the folded line over the keyboard.
    static func folded(_ pick: FacePick) -> (ids: [UUID], more: Int) {
        let picked = pick.level == .people ? pick.people : []
        let ids = picked.count > 3 ? Array(picked.prefix(rowPeople)) : picked
        return (ids, picked.count - ids.count)
    }

    /// Who to suggest: the server's order, or the newest connections when it
    /// could not say. `connections` comes newest first.
    static func suggestions(server: [UUID]?, connections: [UUID]) -> [UUID] {
        guard let server else { return connections }
        return server.filter(connections.contains)
    }

    /// Past four, three and a count.
    static func upToFour<Item>(_ items: [Item]) -> (shown: [Item], more: Int) {
        let shown = items.count > 4 ? Array(items.prefix(3)) : items
        return (shown, items.count - shown.count)
    }

    /// One or two hexagons. A picked person is always drawn; a suggested one
    /// keeps their place when picked, so the faces do not swap under a finger.
    private static func personFaces(picked: [UUID], suggested: [UUID]) -> [Face] {
        let top = suggested.prefix(rowPeople)
        var room = rowPeople - picked.count
        let kept = top.filter { id in
            if picked.contains(id) { return true }
            room -= 1
            return room >= 0
        }
        return (picked.filter { !top.contains($0) } + kept).map { .person($0, on: picked.contains($0)) }
    }
}

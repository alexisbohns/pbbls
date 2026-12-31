import Foundation
import SwiftUI
import Testing
@testable import Pebbles

/// The cases of `apps/web/lib/sharing/faces.test.ts`.
@Suite("The row of faces")
struct FaceRulesTests {
    private static let names = ["lea", "tom", "ines", "max", "noa", "sam", "zoe", "eli"]
    private static let ids = Dictionary(uniqueKeysWithValues: names.map { ($0, UUID()) })

    private func ids(_ names: [String]) -> [UUID] { names.compactMap { Self.ids[$0] } }
    private func name(_ id: UUID) -> String { Self.ids.first { $0.value == id }?.key ?? "?" }

    /// The row as words: `+` is a lit face.
    private func row(_ pick: FacePick, _ connections: [String]? = names,
                     _ suggested: [String] = ["lea", "tom", "ines"]) -> [String] {
        FaceRules.faces(pick: pick, connections: connections.map(ids), suggested: ids(suggested)).map { face in
            switch face {
            case .me(let isOn): return isOn ? "me+" : "me"
            case .person(let id, let isOn): return name(id) + (isOn ? "+" : "")
            case .stack(let ids, let more): return "stack \(ids.map(name).joined(separator: ",")) +\(more)"
            case .other: return "other"
            case .connections(let isOn): return isOn ? "connections+" : "connections"
            case .everyone(let isOn): return isOn ? "public+" : "public"
            }
        }
    }

    private func people(_ names: [String]) -> FacePick { FacePick(level: .people, people: ids(names)) }

    @Test("Me at the start, with two suggested people")
    func start() {
        #expect(FacePick.me == FacePick(level: .secret, people: []))
        #expect(row(.me) == ["me+", "lea", "tom", "other", "connections", "public"])
    }

    @Test("no connection: no person, no clover, and Other stays")
    func noConnection() {
        #expect(row(.me, [], []) == ["me+", "other", "public"])
    }

    @Test("connections not known: the clover stays, and so does who is picked")
    func unknownConnections() {
        #expect(row(.me, nil, []) == ["me+", "other", "connections", "public"])
        #expect(row(people(["ines"]), nil) == ["me", "ines+", "other", "connections", "public"])
    }

    @Test("a picked person is drawn, suggested or not, and the others keep their places")
    func pickedIsDrawn() {
        #expect(row(people(["ines"]), Self.names, ["lea", "tom"])
            == ["me", "ines+", "lea", "other", "connections", "public"])
        #expect(row(people(["tom"])) == ["me", "lea", "tom+", "other", "connections", "public"])
        #expect(row(people(["tom", "lea"])) == ["me", "lea+", "tom+", "other", "connections", "public"])
        #expect(row(people(["tom", "ines"])) == ["me", "ines+", "tom+", "other", "connections", "public"])
        #expect(row(people(["ines", "lea"]), Self.names, ["lea", "tom"])
            == ["me", "ines+", "lea+", "other", "connections", "public"])
    }

    @Test("three and four picked draw in full, five draw three and two more", arguments: [
        (3, "stack lea,tom,ines +0"), (4, "stack lea,tom,ines,max +0"),
        (5, "stack lea,tom,ines +2"), (8, "stack lea,tom,ines +5")
    ])
    func stack(count: Int, expected: String) {
        #expect(row(people(Array(Self.names.prefix(count)))) == ["me", expected, "connections", "public"])
    }

    @Test("someone who is no longer a connection is not drawn")
    func gone() {
        #expect(row(.me, ["tom"]) == ["me+", "tom", "other", "connections", "public"])
        #expect(row(people(["lea"]), ["tom"]) == ["me+", "tom", "other", "connections", "public"])
    }

    @Test("Connections and Public light no person")
    func levels() {
        let connections = FacePick(level: .connections, people: [])
        #expect(row(connections) == ["me", "lea", "tom", "other", "connections+", "public"])
        #expect(row(FacePick(level: .public, people: ids(["ines"])))
            == ["me", "lea", "tom", "other", "connections", "public+"])
        #expect(row(connections, [], []) == ["me", "other", "connections+", "public"])
    }

    @Test("people add up, and the last one removed gives Me")
    func tapping() {
        let lea = ids(["lea"])[0], tom = ids(["tom"])[0]
        let one = FacePick.me.tapping(person: lea)
        #expect(one == people(["lea"]))
        #expect(one.tapping(person: tom) == people(["lea", "tom"]))
        #expect(one.tapping(person: tom).tapping(person: lea) == people(["tom"]))
        #expect(one.tapping(person: lea) == .me)
    }

    @Test("Me, Connections and Public replace, and a person tapped from there is picked alone",
          arguments: [MomentAudience.secret, .connections, .public])
    func replacing(level: MomentAudience) {
        let replaced = people(["lea", "tom"]).choosing(level)
        #expect(replaced == FacePick(level: level, people: []))
        #expect(replaced.tapping(person: ids(["ines"])[0]) == people(["ines"]))
        // Picked before the level changed: not lit, so not brought back.
        #expect(FacePick(level: level, people: ids(["tom"])).tapping(person: ids(["lea"])[0]) == people(["lea"]))
    }

    @Test("folded: three in full, four draw two and two more")
    func folded() {
        func check(_ count: Int, _ shown: Int, _ more: Int) {
            let folded = FaceRules.folded(people(Array(Self.names.prefix(count))))
            #expect(folded.ids == ids(Array(Self.names.prefix(shown))))
            #expect(folded.more == more)
        }
        check(1, 1, 0)
        check(2, 2, 0)
        check(3, 3, 0)
        check(4, 2, 2)
        check(8, 2, 6)
        #expect(FaceRules.folded(FacePick(level: .connections, people: ids(["lea"]))).ids.isEmpty)
    }

    @Test("a failed suggestion read gives the newest connections; an answer loses who is gone")
    func suggestions() {
        let connections = ids(["noa", "lea", "tom"])
        #expect(FaceRules.suggestions(server: nil, connections: connections) == connections)
        #expect(FaceRules.suggestions(server: ids(["tom", "zoe", "lea"]), connections: connections)
            == ids(["tom", "lea"]))
    }

    @Test("the four outlines fill their 52 point box", arguments: FaceShape.allCases)
    func outlines(outline: FaceShape) {
        let box = outline.path(in: CGRect(x: 0, y: 0, width: 52, height: 52)).boundingRect
        #expect(box.minX >= 0 && box.minY >= 0 && box.maxX <= 52 && box.maxY <= 52)
        #expect(box.width > 40 && box.height > 40)
        #expect(outline.path(in: CGRect(x: 10, y: 10, width: 104, height: 104)).boundingRect.width > 80)
    }

    @Test("three faces a line from the size where their names would be cut")
    func columns() {
        for hasStack in [false, true] {
            #expect(FacesRow.columns(for: .large, hasStack: hasStack) == nil)
            #expect(FacesRow.columns(for: .xLarge, hasStack: hasStack) == nil)
            #expect(FacesRow.columns(for: .accessibility5, hasStack: hasStack) == 3)
        }
        #expect(FacesRow.columns(for: .xxLarge, hasStack: false) == 3)
        // A stack takes three by itself: Me stays beside it.
        #expect(FacesRow.columns(for: .xxxLarge, hasStack: true) == 4)
    }
}

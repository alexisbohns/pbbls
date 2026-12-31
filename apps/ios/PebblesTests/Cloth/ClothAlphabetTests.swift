import Foundation
import JavaScriptCore
import Testing
@testable import Pebbles

/// The widths the app keeps of the alphabet of thread, held to the script that sews it.
@Suite("Cloth alphabet")
struct ClothAlphabetTests {
    private let context: JSContext

    init() throws {
        let url = try #require(Bundle.main.url(forResource: "cloth", withExtension: "js"))
        context = try #require(JSContext())
        context.evaluateScript(try String(contentsOf: url, encoding: .utf8))
    }

    private func scriptWidth(_ name: String, size: Double) throws -> Double? {
        let value = try #require(context.objectForKeyedSubscript("clothNameWidth")?.call(withArguments: [name, size]))
        #expect(context.exception == nil)
        return value.isNull ? nil : value.toDouble()
    }

    @Test("a name is as wide for the app as for the script", arguments: [
        "Elio", "Grand-Maman", "Zoé", "Zoe\u{301}", "Øystein", "D'Arcy", "D’Arcy", "Łukasz", "Anne\u{2011}Lise",
        "AVATAR", "Tåve", "Nguyễn Thị", "Αλέξης", "Юлия", "\"Jo\"/Ana", " ", ""
    ])
    func sameWidth(name: String) throws {
        for size in [ClothAlphabet.size, 25.5] {
            let mine = try #require(ClothAlphabet.width(name, size: size), "\(name) has no width")
            let theirs = try #require(try scriptWidth(name, size: size), "\(name) has none in the script")
            #expect(abs(mine - theirs) < 1e-9, "\(name): \(mine), and \(theirs) in the script")
        }
    }

    @Test("a name with a sign the engine lacks has no width at all", arguments: ["李", "Zoé 李", "محمد", "Ana 🌸"])
    func missingSign(name: String) throws {
        #expect(ClothAlphabet.width(name, size: ClothAlphabet.size) == nil)
        #expect(try scriptWidth(name, size: ClothAlphabet.size) == nil)
    }

    @Test("letters that lean towards each other stand closer")
    func kerning() throws {
        let alone = try ["A", "V"].map { try #require(ClothAlphabet.width($0, size: 100)) }
        let apart = alone.reduce(ClothAlphabet.spacing, +)
        #expect(try #require(ClothAlphabet.width("AV", size: 100)) < apart - 1)
    }
}

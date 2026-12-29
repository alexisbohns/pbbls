import Foundation
import Testing
@testable import Pebbles

@Suite("Stone script")
struct StoneScriptTests {

    private func bundled() throws -> StoneScript { try StoneScript(bundle: .main) }

    @Test("the bundled script gives the golden numbers")
    func goldenNumbers() throws {
        let script = try bundled()
        let table = try StoneLayoutTable()
        let stones = try StoneGolden.stones()
        try #require(stones.count == 63)
        for (index, stone) in stones.enumerated() {
            let want = stone.expected
            let plan = try script.plan(StoneJob(inputs: stone.inputs, density: 3, night: stone.night))
            let bytes = try script.pass("matter")
            #expect(plan.material == want["material"] as? String, "stone \(index)")
            #expect(try script.material(stone.inputs) == plan.material, "stone \(index)")
            #expect(plan.leanOffset == table.offset(of: "uTilt"))

            func check(_ name: String, _ values: [Double]) throws {
                let found = try table.read(name, count: values.count, from: bytes)
                for (value, expected) in zip(found, values) {
                    #expect(abs(value - Float(expected)) <= 1e-5, "stone \(index) \(name): \(value) ≠ \(expected)")
                }
            }
            func number(_ key: String) throws -> Double { try #require(want[key] as? Double) }
            func list(_ key: String) throws -> [Double] { try #require(want[key] as? [Double]) }
            func rows(_ key: String) throws -> [[Double]] { try #require(want[key] as? [[Double]]) }

            for key in ["uSeed", "uSize", "uPol", "uEmo", "uGw", "uGs"] { try check(key, [number(key)]) }
            for key in ["uWeight", "uHalf", "uGbox"] { try check(key, list(key)) }
            try check("uPlaneN", [Double(rows("planes").count)])
            try check("uDataN", [Double(rows("data").count)])
            try check("uPlanes", rows("planes").flatMap { $0 })
            try check("uData", rows("data").flatMap { $0 })
            try check("uPx", [number("px")])
        }
    }

    @Test("a material depends on valence and families alone, and an unknown family is as none")
    func materialOfAKind() throws {
        let script = try bundled()
        let tree = [GlyphStroke(d: "M100,30 L100,170", width: 6)]
        let lists = [["joy"], ["anger"], ["joy", "anger"], ["sadness", "fear"], []]
        for positiveness in -1...1 {
            for intensity in 1...3 {
                for families in lists {
                    let pebble = StoneInputs(positiveness: positiveness, intensity: intensity, families: families,
                                             strokes: tree, pebbleId: UUID(), displayed: 150)
                    let kind = StoneInputs.kind(positiveness: positiveness, intensity: intensity, families: families)
                    #expect(try script.material(kind) == script.material(pebble))
                }
                let unknown = StoneInputs.kind(positiveness: positiveness, intensity: intensity,
                                               families: [StoneInputs.unloadedFamily])
                let none = StoneInputs.kind(positiveness: positiveness, intensity: intensity, families: [])
                #expect(try script.material(unknown) == script.material(none))
            }
        }
    }

    @Test("the fields unpack to nine shapes of 256² cells")
    func fieldsHaveTheirLength() throws {
        #expect(try StoneFields.load(from: .main).count == 9 * 2 * 8 + 9 * 4 * 256 * 256)
    }

    @Test("a fields file that is not whole is refused")
    func truncatedFields() throws {
        let url = try #require(Bundle.main.url(forResource: "fields-v2", withExtension: "bin"))
        let whole = try Data(contentsOf: url)
        #expect(throws: StoneEngineError.self) { try StoneFields.unpack(whole.prefix(whole.count / 2)) }
        #expect(throws: StoneEngineError.self) { try StoneFields.unpack(Data(repeating: 0, count: 40)) }
    }

    @Test("the bundled version is the package's")
    func versionMatches() throws {
        let url = try #require(Bundle.main.url(forResource: "version", withExtension: "json"))
        let version = try JSONDecoder().decode([String: String].self, from: Data(contentsOf: url))
        let source = try String(contentsOf: StoneGolden.url("src/version.ts"), encoding: .utf8)
        let engine = try #require(version["engine"])
        #expect(source.contains("ENGINE_VERSION = \"\(engine)\""))
    }

    @Test("the pebble's id is written in lower case, as the database does")
    func lowercasedId() throws {
        let inputs = try #require(try StoneGolden.stones().first).inputs
        let text = try #require(String(bytes: try JSONEncoder().encode(inputs), encoding: .utf8))
        #expect(text.contains(inputs.pebbleId.uuidString.lowercased()))
        #expect(!text.contains(inputs.pebbleId.uuidString))
    }

    @Test("an exception of the script is an error with its message, and the next call works")
    func exceptions() throws {
        let script = try bundled()
        let inputs = try #require(try StoneGolden.stones().first).inputs
        do {
            _ = try script.plan(StoneJob(inputs: inputs, density: 0, night: false))
            Issue.record("a density of 0 was accepted")
        } catch StoneEngineError.script(let message) {
            #expect(message.contains("density"))
        }
        _ = try script.plan(StoneJob(inputs: inputs, density: 2, night: false))
        #expect(try !script.pass("light").isEmpty)
    }
}

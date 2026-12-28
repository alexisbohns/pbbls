import Foundation
import Testing
@testable import Pebbles

@Suite("Stone picture key")
struct StonePictureKeyTests {

    @Test("every input gives another name")
    func changesWithEachInput() {
        let strokes = [GlyphStroke(d: "M0,0 L10,10", width: 6)]
        let jobs = [
            StoneSamples.job(strokes: strokes),
            StoneSamples.job(2, strokes: strokes),
            StoneSamples.job(positiveness: -1, strokes: strokes),
            StoneSamples.job(intensity: 3, strokes: strokes),
            StoneSamples.job(families: ["fear"], strokes: strokes),
            StoneSamples.job(families: ["joy", "fear"], strokes: strokes),
            StoneSamples.job(families: ["fear", "joy"], strokes: strokes),
            StoneSamples.job(),
            StoneSamples.job(strokes: []),
            StoneSamples.job(strokes: [GlyphStroke(d: "M0,0 L10,11", width: 6)]),
            StoneSamples.job(strokes: [GlyphStroke(d: "M0,0 L10,10", width: 5)]),
            StoneSamples.job(strokes: strokes, displayed: 57),
            StoneSamples.job(strokes: strokes, density: 2),
            StoneSamples.job(strokes: strokes, night: true)
        ]
        #expect(Set(jobs.map(StonePictureKey.name)).count == jobs.count)
    }

    @Test("the same job gives the same name, whatever the case of its id")
    func letterCaseOfTheId() throws {
        func job(_ id: String) throws -> StoneJob {
            let json = """
            {"positiveness":1,"intensity":2,"families":["joy"],"pebbleId":"\(id)","displayed":56}
            """
            let inputs = try JSONDecoder().decode(StoneInputs.self, from: Data(json.utf8))
            return StoneJob(inputs: inputs, density: 3, night: false)
        }
        let id = "9a3f0c1e-7b2d-4e8a-b0f1-23456789abcd"
        let lower = try job(id)
        let name = try #require(StonePictureKey.name(lower))
        let upper = try job(id.uppercased())
        #expect(StonePictureKey.name(upper) == name)
        #expect(name.count == 64)
        #expect(name.allSatisfy { $0.isHexDigit })
    }

    @Test("the version is the engine's, with the app's revision")
    func version() throws {
        let url = try #require(Bundle.main.url(forResource: "version", withExtension: "json"))
        let file = try JSONDecoder().decode([String: String].self, from: Data(contentsOf: url))
        let engine = try #require(file["engine"])
        #expect(StonePictureKey.version(in: .main) == "\(engine).1")
    }
}

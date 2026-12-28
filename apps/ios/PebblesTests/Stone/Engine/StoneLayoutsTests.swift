import Foundation
import Metal
import Testing
@testable import Pebbles

@Suite("Stone layouts ahead", .serialized, .timeLimit(.minutes(1)))
struct StoneLayoutsTests {
    private static let materials = Array(StoneGolden.materialRows.keys).sorted()

    private func jobs() throws -> [StoneJob] {
        try Self.materials.map { StoneJob(inputs: try StoneGolden.inputs(of: $0), density: 3, night: false) }
    }

    private func bytes(_ sheet: StoneSheet) -> [Data?] {
        [sheet.field, sheet.sign?.uniforms, sheet.sign?.segments, sheet.matter, sheet.geometry, sheet.light]
            + sheet.probes
    }

    @Test("a stone laid out ahead has the very bytes of one laid out in its turn")
    func sameSheets() async throws {
        let layouts = StoneLayouts(bundle: .main)
        defer { layouts.close() }
        let jobs = try jobs()
        layouts.took(StoneLayouts.slow)
        layouts.expect(jobs)
        try await until { layouts.isIdle }

        let script = try StoneScript(bundle: .main)
        for job in jobs {
            let ahead = try #require(await layouts.take(job))
            #expect(bytes(ahead) == bytes(try script.sheet(job)))
        }
        #expect(layouts.held == 0)
    }

    @Test("quick layouts start no helper, and a stone nobody began is left to the engine")
    func quickOnesStartNothing() async throws {
        let layouts = StoneLayouts(bundle: .main)
        defer { layouts.close() }
        let job = try #require(try jobs().first)
        layouts.took(.milliseconds(19))
        layouts.expect([job])
        #expect(!layouts.hasStarted)
        #expect(await layouts.take(job) == nil)
        // Taken by the engine: no helper picks it up afterwards.
        layouts.took(StoneLayouts.slow)
        #expect(layouts.isIdle)
    }

    @Test("what is no longer expected is dropped")
    func forgetsTheGone() async throws {
        let layouts = StoneLayouts(bundle: .main)
        defer { layouts.close() }
        let jobs = try jobs()
        layouts.took(StoneLayouts.slow)
        layouts.expect(Array(jobs.prefix(4)))
        try await until { layouts.isIdle }
        #expect(layouts.held == 4)

        layouts.expect([])
        #expect(layouts.held == 0)
        #expect(await layouts.take(jobs[0]) == nil)
    }

    @Test("closing answers who waits, and starts nothing more")
    func closes() async throws {
        let layouts = StoneLayouts(bundle: .main)
        let jobs = try jobs()
        layouts.took(StoneLayouts.slow)
        layouts.expect(jobs)
        async let waited = layouts.take(jobs[0])
        layouts.close()
        _ = await waited
        layouts.took(StoneLayouts.slow)
        layouts.expect(jobs)
        #expect(!layouts.hasStarted && layouts.isIdle)
        #expect(await layouts.take(jobs[1]) == nil)
    }

    @Test("a sheet laid out ahead gives the same picture, its drawing held by the painter or not",
          .enabled(if: MTLCreateSystemDefaultDevice() != nil))
    func samePictures() async throws {
        let (plain, helped) = (try await StoneEngine.open(), try await StoneEngine.open())
        defer {
            plain.close()
            helped.close()
        }
        let job = StoneJob(inputs: try StoneGolden.inputs(of: "malachite"), density: 3, night: false)
        let expected = try #require(try await plain.paint(job).dataProvider?.data) as Data
        helped.layoutsAhead.took(StoneLayouts.slow)
        for _ in 0..<2 {
            helped.expect([job])
            try await until { helped.layoutsAhead.isIdle }
            #expect(helped.layoutsAhead.held == 1)
            let picture = try #require(try await helped.paint(job).dataProvider?.data) as Data
            #expect(picture == expected)
        }
    }
}

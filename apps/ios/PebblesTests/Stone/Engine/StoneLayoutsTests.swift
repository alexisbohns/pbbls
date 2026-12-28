import Foundation
import Metal
import os
import Testing
@testable import Pebbles

private struct WeakScript {
    struct Box {
        weak var script: StoneScript?

        init(_ script: StoneScript) { self.script = script }
    }

    var all: [Box] = []
}

/// Two helpers whose layouts, made by a real script, each end when the test says.
private final class HeldLayouts: @unchecked Sendable {
    private struct Broken: Error {}

    let layouts: StoneLayouts
    /// One a stone, so that no helper takes what was meant for the other.
    private let gates = (0..<10).map { _ in DispatchSemaphore(value: 0) }
    private let made: OSAllocatedUnfairLock<WeakScript>
    private let begun = OSAllocatedUnfairLock(initialState: [UUID]())

    init(opens: Bool = true, broken: UUID? = nil) {
        let (gates, begun) = (gates, begun)
        let made = OSAllocatedUnfairLock<WeakScript>(uncheckedState: WeakScript())
        self.made = made
        layouts = StoneLayouts(helpers: 2) {
            guard opens else { throw Broken() }
            let script = try StoneScript(bundle: .main)
            made.withLockUnchecked { $0.all.append(WeakScript.Box(script)) }
            return { job, holdsShape in
                begun.withLock { $0.append(job.inputs.pebbleId) }
                gates[Int(job.inputs.pebbleId.uuid.15)].wait()
                if job.inputs.pebbleId == broken { throw Broken() }
                return try script.sheet(job, holdsShape: holdsShape)
            }
        }
        layouts.took(StoneLayouts.slow)
    }

    /// The stones the helpers began, by number.
    var numbers: [Int] { begun.withLock { $0.map { Int($0.uuid.15) } } }

    func release(_ numbers: Int...) { numbers.forEach { gates[$0].signal() } }

    func releaseAll() { for gate in gates { for _ in 0..<5 { gate.signal() } } }

    /// The scripts of the helpers that something still holds.
    var scripts: Int { made.withLockUnchecked { $0.all.filter { $0.script != nil }.count } }

    /// The helpers' threads must not stay held after the test.
    func end() {
        layouts.close()
        releaseAll()
    }
}

@Suite("Stone layouts ahead", .serialized, .timeLimit(.minutes(1)))
struct StoneLayoutsTests {
    private static let materials = Array(StoneGolden.materialRows.keys).sorted()

    private func golden() throws -> [StoneJob] {
        try Self.materials.map { StoneJob(inputs: try StoneGolden.inputs(of: $0), density: 3, night: false) }
    }

    private func stones(_ numbers: Int...) -> [StoneJob] { numbers.map { StoneSamples.job($0) } }

    private func bytes(_ sheet: StoneSheet) -> [Data?] {
        [sheet.sign?.uniforms, sheet.sign?.segments, sheet.matter, sheet.geometry, sheet.light] + sheet.probes
    }

    // MARK: - The same stone

    @Test("a stone laid out ahead has the very bytes of one laid out in its turn")
    func sameSheets() async throws {
        let layouts = StoneLayouts(bundle: .main)
        defer { layouts.close() }
        let jobs = try golden()
        layouts.took(StoneLayouts.slow)
        #expect(await layouts.take(StoneSamples.job(), next: jobs) == nil)
        try await until { layouts.isIdle }

        let script = try StoneScript(bundle: .main)
        for (index, job) in jobs.enumerated() {
            let ahead = try #require(await layouts.take(job, next: Array(jobs[(index + 1)...])))
            let own = try script.sheet(job)
            #expect(bytes(ahead) == bytes(own))
            #expect(ahead.field == own.field)
        }
        #expect(layouts.held == 0)
    }

    @Test("a list drawn with helpers gives the same pictures", .enabled(if: MTLCreateSystemDefaultDevice() != nil))
    func samePictures() async throws {
        let (plain, helped) = (try await StoneEngine.open(), try await StoneEngine.open())
        defer {
            plain.close()
            helped.close()
        }
        // Twice round, so that drawings and outlines are held the second time.
        let jobs = try golden() + golden()
        helped.layoutsAhead.took(StoneLayouts.slow)
        var ahead = 0
        for (index, job) in jobs.enumerated() {
            let next = Array(jobs[(index + 1)...].prefix(6))
            // Given time, the helpers have this one.
            try await until { helped.layoutsAhead.isIdle }
            ahead += helped.layoutsAhead.held > 0 ? 1 : 0
            let expected = try #require(try await plain.paint(job).dataProvider?.data) as Data
            let picture = try #require(try await helped.paint(job, next: next).dataProvider?.data) as Data
            #expect(picture == expected, "stone \(index)")
        }
        #expect(ahead == jobs.count - 1)
    }

    // MARK: - The head start

    @Test("a sheet that is ready is given, though its stone is no longer among those to come")
    func readyIsGiven() async throws {
        let held = HeldLayouts()
        defer { held.end() }
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(2, 3, 4))
        try await until { held.numbers.count == 2 }
        held.release(2, 3)
        try await until { held.layouts.held == 2 && held.numbers.count == 3 }

        #expect(await held.layouts.take(StoneSamples.job(2), next: stones(3, 4)) != nil)
        #expect(await held.layouts.take(StoneSamples.job(3), next: stones(4)) != nil)
        #expect(held.numbers.sorted() == [2, 3, 4])
    }

    @Test("a stone under way is waited for, by one asker only")
    func waitsForTheRunning() async throws {
        let held = HeldLayouts()
        defer { held.end() }
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(2))
        try await until { held.numbers == [2] }
        async let sheet = held.layouts.take(StoneSamples.job(2), next: [])
        try await until { held.layouts.isAwaited }

        #expect(await held.layouts.take(StoneSamples.job(2), next: []) == nil)
        held.release(2)
        #expect(await sheet != nil)
    }

    @Test("quick layouts start no helper, and a stone nobody began is left to the engine")
    func quickOnesStartNothing() async {
        let layouts = StoneLayouts(bundle: .main)
        defer { layouts.close() }
        layouts.took(.milliseconds(49))
        #expect(await layouts.take(StoneSamples.job(1), next: stones(2)) == nil)
        #expect(!layouts.hasStarted)
        #expect(await layouts.take(StoneSamples.job(2), next: []) == nil)
        // Taken by the engine: no helper picks it up afterwards.
        layouts.took(StoneLayouts.slow)
        #expect(layouts.isIdle)
    }

    // MARK: - What goes

    @Test("closing frees the scripts of the helpers at rest")
    func closingFrees() async throws {
        let held = HeldLayouts()
        defer { held.end() }
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(2, 3))
        held.release(2, 3)
        try await until { held.layouts.isIdle }
        #expect(held.scripts == 2)

        held.layouts.close()
        try await until { held.scripts == 0 }
    }

    @Test("what is no longer to come is dropped, unless it is said again before it ends")
    func forgetsTheGone() async throws {
        let held = HeldLayouts()
        defer { held.end() }
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(2, 3))
        try await until { held.numbers.count == 2 }
        held.layouts.expectNothing()
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(3))
        held.release(2, 3)
        try await until { held.layouts.isIdle }

        #expect(held.layouts.held == 1)
        #expect(await held.layouts.take(StoneSamples.job(3), next: []) != nil)
        #expect(await held.layouts.take(StoneSamples.job(2), next: []) == nil)
        #expect(held.numbers.count == 2)
    }

    @Test("a stone that a helper cannot lay out is left to the engine, and not tried again")
    func failuresGiveNothing() async throws {
        let broken = StoneSamples.job(2)
        let held = HeldLayouts(broken: broken.inputs.pebbleId)
        defer { held.end() }
        held.releaseAll()
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(2, 3))
        try await until { held.layouts.isIdle }
        _ = await held.layouts.take(StoneSamples.job(9), next: stones(2, 3))
        try await until { held.layouts.isIdle }

        #expect(held.numbers.filter { $0 == 2 }.count == 1)
        #expect(await held.layouts.take(broken, next: stones(3)) == nil)
        #expect(await held.layouts.take(StoneSamples.job(3), next: []) != nil)
    }

    @Test("helpers that cannot open leave everything to the engine")
    func cannotOpen() async throws {
        let held = HeldLayouts(opens: false)
        defer { held.end() }
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(2, 3, 4, 5))
        for number in 2...5 {
            #expect(await held.layouts.take(StoneSamples.job(number), next: []) == nil)
        }
        #expect(held.numbers.isEmpty)
    }

    @Test("closing answers who waits, and starts nothing more")
    func closes() async throws {
        let held = HeldLayouts()
        defer { held.end() }
        _ = await held.layouts.take(StoneSamples.job(1), next: stones(2, 3, 4))
        try await until { held.numbers.count == 2 }
        async let waited = held.layouts.take(StoneSamples.job(2), next: stones(3, 4))
        try await until { held.layouts.isAwaited }

        held.layouts.close()
        #expect(await waited == nil)
        held.release(2, 3)
        // Each script goes with the layout it was at.
        try await until { held.scripts == 0 }
        held.layouts.took(StoneLayouts.slow)
        #expect(await held.layouts.take(StoneSamples.job(3), next: stones(4)) == nil)
        try await Task.sleep(for: .milliseconds(100))
        #expect(!held.layouts.hasStarted && held.layouts.held == 0 && held.numbers.count == 2)
    }
}

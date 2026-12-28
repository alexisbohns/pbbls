import Foundation
import Testing
@testable import Pebbles

@Suite("Stone ceremony gate", .timeLimit(.minutes(1)))
@MainActor
struct StoneCeremonyGateTests {

    private let stone = SuccessStone(pebbleId: UUID(), valence: .highlightMedium, glyph: nil, families: ["joy"])

    private func job(_ inputs: StoneInputs) -> StoneJob { StoneJob(inputs: inputs, density: 3, night: false) }

    /// The gate's answer, once it has one.
    private final class Answer { var value: Bool? }

    private func open(_ gate: StoneCeremonyGate, _ bench: PicturesBench) -> (task: Task<Void, Never>, answer: Answer) {
        let answer = Answer()
        let task = Task { [stone] in
            answer.value = await gate.open(for: stone, pictures: bench.pictures, density: 3, night: false)
        }
        return (task, answer)
    }

    @Test("the clock starts as soon as the hero is drawn")
    func heroWaitsThenStarts() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let gate = StoneCeremonyGate()
        let (_, answer) = open(gate, bench)
        try await until { bench.painter.painted.count == 1 }
        #expect(answer.value == nil)
        #expect(bench.painter.painted.first == job(stone.hero))

        bench.painter.releasePaint()
        try await until { answer.value != nil }

        #expect(answer.value == true)
        // The limit never fired: the drawing did it.
        #expect(bench.pictures.look(job(stone.hero)).isReady)

        // The landing was asked for with it, before the start.
        bench.painter.releaseAllPaints()
        try await bench.ready(job(stone.landing))
    }

    @Test("a hero that does not come is waited for 1.5 s at most")
    func startsAtTheLimit() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let gate = StoneCeremonyGate()
        let (_, answer) = open(gate, bench)
        try await until { bench.sleeper.pending.contains(.milliseconds(1500)) }
        #expect(answer.value == nil)

        bench.sleeper.fire(StoneCeremonyGate.limit)
        try await until { answer.value != nil }

        #expect(answer.value == true)
        // Still asked for, so the picture that comes later is shown.
        bench.painter.releaseAllPaints()
        try await bench.ready(job(stone.hero))
    }

    @Test("a stone that cannot be drawn does not hold the ceremony back")
    func startsWhenTheStoneFails() async throws {
        let bench = PicturesBench()
        bench.painter.failPaints([StoneEngineError.script("no")])
        let (_, answer) = open(StoneCeremonyGate(), bench)

        try await until { answer.value != nil }

        #expect(answer.value == true)
    }

    @Test("it starts once")
    func startsOnce() async throws {
        let bench = PicturesBench()
        let gate = StoneCeremonyGate()

        #expect(await gate.open(for: stone, pictures: bench.pictures, density: 3, night: false))
        #expect(await gate.open(for: stone, pictures: bench.pictures, density: 3, night: false) == false)
    }

    @Test("a step left while it waits starts nothing, asks for nothing, and can be entered again")
    func leavesCleanly() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let gate = StoneCeremonyGate()
        let (task, answer) = open(gate, bench)
        try await until { bench.painter.painted.count == 1 }

        task.cancel()
        try await until { answer.value != nil }

        #expect(answer.value == false)
        #expect(bench.pictures.slotCount == 0)
        bench.painter.releaseAllPaints()
        #expect(await gate.open(for: stone, pictures: bench.pictures, density: 3, night: false))
    }

    @Test("nothing starts once the flow is closing")
    func closingStartsNothing() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let gate = StoneCeremonyGate()
        let (_, answer) = open(gate, bench)
        try await until { bench.painter.painted.count == 1 }

        gate.close()
        bench.painter.releaseAllPaints()
        bench.sleeper.fire(StoneCeremonyGate.limit)
        try await until { answer.value != nil }

        #expect(answer.value == false)
        #expect(bench.pictures.slotCount == 0)
    }
}

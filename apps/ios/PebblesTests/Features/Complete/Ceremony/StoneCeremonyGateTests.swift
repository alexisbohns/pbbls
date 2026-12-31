import Foundation
import SwiftUI
import Testing
@testable import Pebbles

@Suite("Stone ceremony gate", .timeLimit(.minutes(1)))
@MainActor
struct StoneCeremonyGateTests {

    private let stone = SuccessStone(pebbleId: UUID(), valence: .highlightMedium, glyph: nil, families: ["joy"])

    private func job(_ inputs: StoneInputs) -> StoneJob { StoneJob(inputs: inputs, density: 3, night: false) }

    /// The gate's answer, once it has one.
    private final class Answer { var value: Bool? }

    private func open(_ gate: StoneCeremonyGate, _ bench: PicturesBench,
                      birth: StoneBirthPlayer? = nil) -> (task: Task<Void, Never>, answer: Answer) {
        let answer = Answer()
        let task = Task { [stone] in
            answer.value = await gate.open(for: stone, pictures: bench.pictures, density: 3, night: false,
                                           birth: birth)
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
        // Both are read at once: the landing is drawn first if its read ends first.
        if bench.painter.painted.first == job(stone.landing) {
            bench.painter.releasePaint()
            try await until { bench.painter.painted.count == 2 }
        }
        #expect(answer.value == nil)
        #expect(bench.painter.painted.last == job(stone.hero))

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

    @Test("an app that is not active starts nothing, and starts once on return")
    func waitsForTheAppToBeActive() async throws {
        let bench = PicturesBench()
        let gate = StoneCeremonyGate()
        gate.setActive(false)
        let (_, answer) = open(gate, bench)
        // The hero is drawn, and still nothing starts.
        try await bench.ready(job(stone.hero))
        #expect(answer.value == nil)
        #expect(bench.sleeper.pending.contains(StoneCeremonyGate.limit) == false)

        gate.setActive(true)
        try await until { answer.value != nil }

        #expect(answer.value == true)
        gate.setActive(false)
        gate.setActive(true)
        #expect(await gate.open(for: stone, pictures: bench.pictures, density: 3, night: false) == false)
    }

    @Test("time away is not counted against the limit")
    func theLimitStopsWhileAway() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let gate = StoneCeremonyGate()
        let (_, answer) = open(gate, bench)
        try await until { bench.sleeper.pending.contains(StoneCeremonyGate.limit) }

        gate.setActive(false)
        try await until { !bench.sleeper.pending.contains(StoneCeremonyGate.limit) }
        bench.sleeper.fire(StoneCeremonyGate.limit)
        #expect(answer.value == nil)

        gate.setActive(true)
        try await until { bench.sleeper.pending.contains(StoneCeremonyGate.limit) }
        #expect(answer.value == nil)
        bench.sleeper.fire(StoneCeremonyGate.limit)
        try await until { answer.value != nil }

        #expect(answer.value == true)
        bench.painter.releaseAllPaints()
    }

    @Test("a step left while the app is away starts nothing")
    func leftWhileAway() async throws {
        let bench = PicturesBench()
        let gate = StoneCeremonyGate()
        gate.setActive(false)
        let (task, answer) = open(gate, bench)
        try await bench.ready(job(stone.hero))

        task.cancel()
        try await until { answer.value != nil }

        #expect(answer.value == false)
        #expect(bench.pictures.slotCount == 0)
    }

    // MARK: - A birth

    @Test("the clock starts once the birth has its first image")
    func gateWaitsForTheBirth() async throws {
        let bench = PicturesBench()
        bench.painter.holdLights()
        let birth = StoneBirthPlayer()
        let (_, answer) = open(StoneCeremonyGate(), bench, birth: birth)
        try await until { bench.painter.born.count == 1 }
        #expect(bench.painter.born.first == job(stone.hero) && bench.pictures.look(job(stone.hero)).isReady)
        #expect(answer.value == nil)

        bench.painter.releaseLights()
        try await until { answer.value != nil }

        #expect(answer.value == true && birth.isShowing && birth.image != nil)
    }

    @Test("a birth that is late never joins")
    func tooLate() async throws {
        let bench = PicturesBench()
        bench.painter.holdLights()
        let birth = StoneBirthPlayer()
        let (_, answer) = open(StoneCeremonyGate(), bench, birth: birth)
        try await until { bench.painter.born.count == 1 && bench.sleeper.pending.contains(.seconds(3)) }

        bench.sleeper.fire(StoneCeremonyGate.birthLimit)
        try await until { answer.value != nil }
        #expect(answer.value == true && !birth.isShowing)

        bench.painter.releaseLights()
        try await until { bench.painter.birthCloses == 1 }
        #expect(!birth.isShowing && birth.image == nil && !birth.isLost)
    }

    @Test("a stone with no picture to end on is not born")
    func noPictureNoBirth() async throws {
        let bench = PicturesBench()
        bench.painter.failPaints([StoneEngineError.script("no"), StoneEngineError.script("no")])
        let birth = StoneBirthPlayer()
        let (_, answer) = open(StoneCeremonyGate(), bench, birth: birth)
        try await until { answer.value != nil }
        #expect(answer.value == true && bench.painter.born.isEmpty && !birth.isShowing)
    }

    @Test("an app left while the birth opens has it on return")
    func birthAfterTimeAway() async throws {
        let bench = PicturesBench()
        bench.painter.holdLights()
        let birth = StoneBirthPlayer()
        let gate = StoneCeremonyGate()
        let (_, answer) = open(gate, bench, birth: birth)
        try await until { bench.painter.born.count == 1 }
        gate.setActive(false)
        bench.painter.releaseLights()
        try await until { bench.painter.birthCloses == 1 }
        #expect(answer.value == nil)
        gate.setActive(true)
        try await until { answer.value != nil }
        #expect(birth.isShowing)
    }

    @Test("a step mounted while the flow is closing asks for no hero")
    func mountedWhileClosing() async throws {
        let pebble = UUID()
        var draft = CompleteDraft()
        draft.valence = .highlightMedium
        func step(closing: Bool, pebble: UUID) -> some View {
            let supabase = SupabaseService()
            return CompleteRicherStep(
                momentId: UUID(), name: nil, happenedAt: nil,
                result: CompletionResult(pebbleId: pebble, karmaDelta: nil, glyph: nil, seen: .init(sharing: .onlyMe)),
                draft: draft, isClosing: closing, hasWords: false, onExit: {}, onRecordAnother: {}, onEdited: {})
                .environment(supabase)
                .environment(ReferenceDataService(client: supabase.client))
                .environment(EmotionPaletteService(client: supabase.client))
                .environment(ConnectionsService(supabase: supabase))
        }
        // The gate alone asks for the hero: the column shows the landing stone only.
        let asked = { (pebble: UUID) in
            StonePictures.shared.askedPebbles(at: StoneCeremonyLayout.heroSize(.medium)).contains(pebble)
        }

        let open = UUID()
        let screen = try StoneScreen(step(closing: false, pebble: open))
        try await until { asked(open) }
        screen.show(step(closing: true, pebble: pebble).id(pebble))
        try await Task.sleep(for: .milliseconds(500))

        #expect(!asked(pebble))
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

extension StonePictures {
    /// The pebbles asked for now at that size's longest side.
    fileprivate func askedPebbles(at size: CGSize) -> Set<UUID> {
        let displayed = StoneInputs.displayed(in: size)
        return Set(slots.keys.filter { $0.job.inputs.displayed == displayed }.map(\.job.inputs.pebbleId))
    }
}

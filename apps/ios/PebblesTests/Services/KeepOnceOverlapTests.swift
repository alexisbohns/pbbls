import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("Kept once — two saves at once")
struct KeepOnceOverlapTests: KeepFixtures {
    private let server = FakeMomentServer()

    /// Holds every save open until the test lets them go.
    @MainActor
    private final class Held {
        private var waiting: [CheckedContinuation<Void, Never>] = []
        private var isOpen = false
        var isHolding: Bool { !waiting.isEmpty }
        func wait() async {
            guard !isOpen else { return }
            await withCheckedContinuation { waiting.append($0) }
        }
        func open() {
            isOpen = true
            waiting.forEach { $0.resume() }
            waiting = []
        }
    }

    private func heldStore(_ held: Held) -> KeepStore {
        var store = server.store
        let save = store.save
        store.save = { payload in
            await held.wait()
            return try await save(payload)
        }
        return store
    }

    /// Enough turns of the main actor for a second save to have been sent.
    private func settle() async {
        for _ in 0..<20 { await Task.yield() }
    }

    @Test("the same save asked twice at once is one save, with one answer")
    func twoTapsAreOneSave() async throws {
        let held = Held()
        let keep = KeepOnce(store: heldStore(held))
        let coffee = payload("Coffee")

        let first = Task { try await keep.save(coffee) }
        while !held.isHolding { await Task.yield() }
        let second = Task { try await keep.save(coffee) }
        await settle()
        held.open()

        #expect(try await first.value == second.value)
        #expect(server.saves == [coffee])
        #expect(server.moments.count == 1)
    }

    @Test("a second tap shares a lost answer too, and the next save is one moment")
    func twoTapsShareAFailure() async throws {
        server.faults = [.lostAnswer]
        let held = Held()
        let keep = KeepOnce(store: heldStore(held))
        let coffee = payload("Coffee")

        let first = Task { await failure(keep, coffee) }
        while !held.isHolding { await Task.yield() }
        let second = Task { await failure(keep, coffee) }
        await settle()
        held.open()

        #expect(await first.value == .unanswered)
        #expect(await second.value == .unanswered)
        #expect(server.saves.count == 1)
        _ = try await keep.save(coffee)
        #expect(server.moments.count == 1)
    }

    @Test("other words while a save is in flight are turned away, never dropped in silence")
    func otherWordsMeanwhileAreTurnedAway() async throws {
        let held = Held()
        let keep = KeepOnce(store: heldStore(held))
        let coffee = payload("Coffee")

        let first = Task { try await keep.save(coffee) }
        while !held.isHolding { await Task.yield() }
        let second = Task { () -> Bool in
            do {
                _ = try await keep.save(payload("Tea"))
                return false
            } catch { return error is KeepOnce.StillSaving }
        }
        await settle()
        held.open()

        #expect(await second.value)
        _ = try await first.value
        #expect(server.saves == [coffee])
    }
}

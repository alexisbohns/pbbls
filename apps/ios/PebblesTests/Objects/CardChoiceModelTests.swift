import Foundation
import Testing
@testable import Pebbles

/// The card choice (plan Decisions 6 and 7): the picker offers the models the
/// moment meets, keeping the drawn model saves nothing, a change is one
/// `{moment_id, skin}` call, and a confirm in flight is never repeated.
@Suite("Card choice model")
@MainActor
struct CardChoiceModelTests {

    struct SaveFailure: Error {}

    /// A fake `complete_pebble` that records payloads, can throw once, and can
    /// hold a save open until the test releases it.
    @MainActor
    final class SaveRecorder {
        private(set) var payloads: [CompletePebblePayload] = []
        var failNext = false
        var holdsSave = false
        private var release: CheckedContinuation<Void, Never>?
        private var heldWaiter: CheckedContinuation<Void, Never>?

        func save(_ payload: CompletePebblePayload) async throws {
            payloads.append(payload)
            if failNext {
                failNext = false
                throw SaveFailure()
            }
            if holdsSave {
                await withCheckedContinuation { continuation in
                    release = continuation
                    heldWaiter?.resume()
                    heldWaiter = nil
                }
            }
        }

        /// Returns once a save is held open.
        func waitUntilHeld() async {
            if release != nil { return }
            await withCheckedContinuation { heldWaiter = $0 }
        }

        func releaseSave() {
            release?.resume()
            release = nil
        }
    }

    private static let date = Date(timeIntervalSince1970: 1_791_000_000)
    private let momentId = UUID()

    private static func snapshot(photo: Bool, words: Bool) -> MomentObjectSnapshot {
        let summary = MomentSummary(
            id: UUID(), name: "A moment", happenedAt: date, createdAt: date,
            firstSnapPath: photo ? "owner/moment/photo.jpg" : nil,
            pebble: MomentSummary.PebbleSummary(id: UUID(), intensity: 2, positiveness: 1, visibility: .private,
                                                emotion: nil, glyph: nil, souls: []),
            hasVoice: false, excerpt: words ? "A few words." : nil)
        return MomentObjectSnapshot(summary: summary, ratio: photo ? 1.5 : nil)
    }

    private func model(_ recorder: SaveRecorder, photo: Bool = false, words: Bool = false,
                       drawn: String = "tag") -> CardChoiceModel {
        CardChoiceModel(momentId: momentId, snapshot: Self.snapshot(photo: photo, words: words), drawn: drawn,
                        save: { try await recorder.save($0) })
    }

    @Test("the picker opens on the drawn model")
    func startsOnDrawn() {
        let model = model(SaveRecorder())
        #expect(model.selection == "tag")
        #expect(model.phase == .choosing)
        #expect(model.needsSave == false)
    }

    @Test("keeping the drawn model saves nothing")
    func keepSavesNothing() async {
        let recorder = SaveRecorder()
        let model = model(recorder)
        #expect(await model.confirm())
        #expect(recorder.payloads.isEmpty)
        #expect(model.phase == .done)
    }

    @Test("a change is one call carrying only moment_id and skin")
    func changeSavesSkinOnly() async {
        let recorder = SaveRecorder()
        let model = model(recorder, words: true, drawn: "telegram")
        model.select("tag")
        #expect(model.needsSave)
        #expect(await model.confirm())
        var expected = CompletePebblePayload(momentId: momentId)
        expected.skin = "tag"
        #expect(recorder.payloads == [expected])
        #expect(model.phase == .done)
    }

    @Test("a failed save keeps the screen and the choice, and retries")
    func failureKeepsScreen() async {
        let recorder = SaveRecorder()
        recorder.failNext = true
        let model = model(recorder, words: true, drawn: "telegram")
        model.select("tag")
        #expect(await model.confirm() == false)
        #expect(model.phase == .failed)
        #expect(model.selection == "tag")
        #expect(await model.confirm())
        #expect(model.phase == .done)
        #expect(recorder.payloads.count == 2)
    }

    @Test("a save whose reply is lost may have landed, so going back to the first card sends it")
    func lostReplyThenBackToDrawn() async {
        let recorder = SaveRecorder()
        recorder.failNext = true
        let model = model(recorder, words: true, drawn: "telegram")
        model.select("tag")
        #expect(await model.confirm() == false)
        model.select("telegram")
        #expect(await model.confirm())
        #expect(recorder.payloads.map(\.skin) == ["tag", "telegram"])
        #expect(model.phase == .done)
        #expect(model.needsSave == false)
    }

    @Test("a confirm while one is in flight makes no second call")
    func confirmIsSingleFlight() async {
        let recorder = SaveRecorder()
        recorder.holdsSave = true
        let model = model(recorder, words: true, drawn: "telegram")
        model.select("tag")
        let first = Task { await model.confirm() }
        await recorder.waitUntilHeld()
        #expect(model.phase == .saving)
        #expect(await model.confirm() == false)
        model.select("classic")
        #expect(model.selection == "tag")
        recorder.releaseSave()
        #expect(await first.value)
        #expect(recorder.payloads.count == 1)
        #expect(model.phase == .done)
    }

    @Test("a confirm during a save is not a failure, and the phase reaches done when the save lands")
    func secondConfirmIsNotAFailure() async {
        let recorder = SaveRecorder()
        recorder.holdsSave = true
        let model = model(recorder, words: true, drawn: "telegram")
        model.select("tag")
        let first = Task { await model.confirm() }
        await recorder.waitUntilHeld()
        _ = await model.confirm()
        #expect(model.phase == .saving)
        #expect(recorder.payloads.count == 1)
        recorder.releaseSave()
        _ = await first.value
        #expect(model.phase == .done)
        #expect(recorder.payloads.count == 1)
    }

    @Test("a model the moment does not meet cannot be selected")
    func selectIgnoresDisallowed() {
        let model = model(SaveRecorder())
        model.select("instant")
        #expect(model.selection == "tag")
        #expect(!model.options.contains("instant"))
    }

    @Test("the row offers the met models, classic last")
    func optionsFollowAllowed() {
        let model = model(SaveRecorder(), photo: true, drawn: "instant")
        #expect(model.options == MomentObjects.allowed(for: model.snapshot).map { $0.slug })
        #expect(model.options.last == "classic")
    }

    @Test("adjusting steps through the row and stops at its ends")
    func stepClamps() {
        let model = model(SaveRecorder())
        #expect(model.options.first == "tag")
        model.step(by: -1)
        #expect(model.selection == "tag")
        model.step(by: 1)
        #expect(model.selection == model.options[1])
        model.step(by: 10)
        #expect(model.selection == model.options.last)
    }

    @Test("words read later offer telegram and keep the selection")
    func replaceSnapshotAddsTelegram() {
        let model = model(SaveRecorder())
        #expect(!model.options.contains("telegram"))
        model.replaceSnapshot(Self.snapshot(photo: false, words: true))
        #expect(model.options.contains("telegram"))
        #expect(model.selection == "tag")
    }

    @Test("a selection the new content no longer meets falls back to the drawn model")
    func replaceSnapshotDropsUnmetSelection() {
        let model = model(SaveRecorder(), words: true, drawn: "tag")
        model.select("telegram")
        model.replaceSnapshot(Self.snapshot(photo: false, words: false))
        #expect(model.selection == "tag")
    }

    @Test("a stored model the new content no longer meets falls to what the Path draws, and keeping it saves nothing")
    func replaceSnapshotFollowsThePath() async {
        let recorder = SaveRecorder()
        let model = model(recorder, photo: true, words: true, drawn: "instant")
        model.replaceSnapshot(Self.snapshot(photo: false, words: true))
        #expect(model.selection == "telegram")
        #expect(model.selection == MomentObjects.resolve("instant", for: model.snapshot).slug)
        #expect(model.needsSave == false)
        #expect(await model.confirm())
        #expect(recorder.payloads.isEmpty)
    }

    @Test("a tap after the choice is done changes nothing")
    func selectIgnoredWhenDone() async {
        let model = model(SaveRecorder(), words: true, drawn: "telegram")
        #expect(await model.confirm())
        model.select("tag")
        #expect(model.selection == "telegram")
    }
}

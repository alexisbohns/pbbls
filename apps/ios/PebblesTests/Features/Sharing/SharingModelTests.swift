import Foundation
import Supabase
import Testing
@testable import Pebbles

@Suite("Sharing model")
@MainActor
struct SharingModelTests {
    private struct Refused: LocalizedError { let errorDescription: String? }

    private final class Recorder {
        var writes: [MomentSharing] = []
        var usualWrites: [Bool] = []
        var failure: String?
        /// The server's own refusal; `failure` alone is an answer that never came.
        var refusal: String?
        var people: [Connection] = []
    }

    private func model(_ sharing: String = SharingFixtures.secret, name: String = #""Coffee""#,
                       description: String = "null", snaps: Bool = true, usual: Bool? = nil,
                       usualFails: Bool = false, recorder: Recorder = Recorder()) async throws -> SharingModel {
        let detail = try SharingFixtures.moment(name: name, description: description, snaps: snaps, sharing: sharing)
        let model = SharingModel(detail: detail, store: SharingStore(
            connections: { recorder.people },
            usualPhotoAnswer: {
                if usualFails { throw Refused(errorDescription: "offline") }
                return usual
            },
            setAudience: { _, choice in
                if let slug = recorder.refusal { throw PostgrestError(code: "P0002", message: slug) }
                if let failure = recorder.failure { throw Refused(errorDescription: failure) }
                recorder.writes.append(choice)
            },
            setUsualPhotoAnswer: { recorder.usualWrites.append($0) }))
        await model.load()
        return model
    }

    @Test("a new choice starts on Only you, with nothing to save")
    func start() async throws {
        let model = try await model()
        #expect(model.level == .secret)
        #expect(!model.canSave)
        #expect(!model.asksPhoto)
    }

    @Test("the first time, the photo has no answer and must get one; the pick is remembered")
    func firstPhoto() async throws {
        let recorder = Recorder()
        let model = try await model(recorder: recorder)
        model.choose(.connections)
        #expect(model.asksPhoto && model.photo.mustPick && model.photo.value == nil)
        #expect(model.photo.setsUsual && !model.canSave)
        model.photo.pick(false)
        #expect(model.canSave)
        #expect(await model.save() == MomentSharing(level: .connections))
        #expect(recorder.usualWrites == [false])
    }

    @Test("after that the usual answer is preselected, and changing it once does not change it",
          arguments: [true, false])
    func usualPhoto(usual: Bool) async throws {
        let recorder = Recorder()
        let model = try await model(usual: usual, recorder: recorder)
        model.choose(.connections)
        #expect(!model.photo.mustPick && model.photo.value == usual)
        #expect(!model.photo.setsUsual && model.canSave)
        model.photo.pick(!usual)
        #expect(await model.save()?.photosShared == !usual)
        #expect(recorder.usualWrites.isEmpty)
    }

    @Test("an unreadable usual answer asks, and overwrites nothing")
    func unreadableUsual() async throws {
        let recorder = Recorder()
        let model = try await model(usualFails: true, recorder: recorder)
        model.choose(.connections)
        #expect(model.photo.mustPick && !model.photo.setsUsual)
        model.photo.pick(true)
        #expect(await model.save()?.photosShared == true)
        #expect(recorder.usualWrites.isEmpty)
    }

    @Test("a moment already shared with people keeps its own photo answer")
    func currentAnswer() async throws {
        let recorder = Recorder()
        recorder.people = [SharingFixtures.connection(SharingFixtures.namedConnection, "Léa")]
        let model = try await model(SharingFixtures.toOnePerson, usual: false, recorder: recorder)
        #expect(model.photo.value == true && !model.photo.mustPick)
        #expect(!model.canSave)
        #expect(model.summary == "Léa")
    }

    @Test("some people needs somebody; someone no longer connected is dropped")
    func people() async throws {
        let recorder = Recorder()
        let tom = SharingFixtures.connection(UUID(), "Tom")
        recorder.people = [tom]
        let model = try await model(SharingFixtures.toOnePerson, snaps: false, recorder: recorder)
        #expect(model.needsPeople && !model.canSave)
        model.toggle(tom.id)
        #expect(model.canSave)
        #expect(await model.save() == MomentSharing(level: .people, connectionIds: [tom.id]))
        model.toggle(tom.id)
        #expect(model.needsPeople)
    }

    @Test("by link, the photo is asked about like at the other levels", arguments: [true, false])
    func byLink(shares: Bool) async throws {
        let model = try await model()
        model.choose(.public)
        #expect(model.asksPhoto && model.photo.mustPick && !model.canSave)
        model.photo.pick(shares)
        #expect(await model.save() == MomentSharing(level: .public, photosShared: shares))
    }

    @Test("a moment that is only a photo says when nothing would show")
    func onlyAPhoto() async throws {
        let model = try await model(name: "null")
        #expect(!model.showsNothing)
        model.choose(.connections)
        #expect(!model.showsNothing)
        model.photo.pick(false)
        #expect(model.showsNothing)
        model.photo.pick(true)
        #expect(!model.showsNothing)
        model.choose(.public)
        #expect(!model.showsNothing)
        model.photo.pick(false)
        #expect(model.showsNothing)
    }

    @Test("after a lost answer it never says that nothing changed, and the first choice can be saved again")
    func lostAnswer() async throws {
        let unsure = String(localized: "Your moment is kept, but we couldn't check who can see it.")
        let recorder = Recorder()
        recorder.failure = "offline"
        let model = try await model(snaps: false, recorder: recorder)
        model.choose(.connections)
        #expect(await model.save() == nil)
        #expect(model.saveError == unsure && model.unanswered?.level == .connections)
        // Refused now, but the first one may have landed.
        recorder.refusal = "not_authorized"
        #expect(await model.save() == nil)
        #expect(model.saveError == unsure)
        // Back to only you: the server may not be there.
        recorder.refusal = nil
        recorder.failure = nil
        model.choose(.secret)
        #expect(model.canSave)
        #expect(await model.save() == .onlyMe)
        #expect(model.unanswered == nil && !model.canSave)
    }

    @Test("a refusal says that nothing changed; a deleted moment is gone")
    func refused() async throws {
        let recorder = Recorder()
        recorder.refusal = "not_authorized"
        let model = try await model(snaps: false, recorder: recorder)
        model.choose(.connections)
        #expect(await model.save() == nil)
        #expect(model.saveError == String(localized: "Couldn't change who can see it. Nothing changed, try again."))
        #expect(!model.isGone)
        recorder.refusal = "moment_not_found"
        #expect(await model.save() == nil)
        #expect(model.isGone)
    }

    @Test("a failed save keeps the choice, says so, and can be tried again")
    func retry() async throws {
        let recorder = Recorder()
        recorder.failure = "connection_not_found"
        let model = try await model(snaps: false, recorder: recorder)
        model.choose(.connections)
        #expect(await model.save() == nil)
        #expect(model.saveError != nil && model.level == .connections && model.canSave)
        recorder.failure = nil
        #expect(await model.save() != nil)
        #expect(model.saveError == nil && recorder.writes.count == 1)
    }

    @Test("opened for one person: they join those chosen, and nothing is saved before Save")
    func picked() async throws {
        let tom = SharingFixtures.connection(UUID(), "Tom")
        let lea = SharingFixtures.connection(SharingFixtures.namedConnection, "Léa")
        func opened(_ sharing: String) throws -> SharingModel {
            SharingModel(detail: try SharingFixtures.moment(sharing: sharing), picked: tom.id, store: SharingStore(
                connections: { [tom, lea] }, usualPhotoAnswer: { nil }, setAudience: { _, _ in },
                setUsualPhotoAnswer: { _ in }))
        }
        let atMe = try opened(SharingFixtures.secret)
        await atMe.load()
        #expect(atMe.level == .people && atMe.selectedIds == [tom.id])
        #expect(atMe.asksPhoto && !atMe.canSave, "the photo waits for its answer")
        let atPeople = try opened(SharingFixtures.toOnePerson)
        #expect(atPeople.selectedIds == [tom.id, lea.id] && atPeople.photo.value == true)
        for level in ["connections", "public"] {
            let wider = try opened(#","audience":"\#(level)","photos_shared":true"#)
            #expect(wider.level.rawValue == level && wider.selectedIds.isEmpty && !wider.canSave)
        }
    }
}

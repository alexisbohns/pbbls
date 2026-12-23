import Foundation
import Testing
@testable import Pebbles

@Suite("Shared moments")
struct SharedMomentTests {
    @Test func theCapturedPayloadDecodes() throws {
        let page = try SharedMomentFixtures.page()
        #expect(page.moments.map(\.name) == ["Coffee", nil, "No words"])
        #expect(page.moments.map(\.description) == ["The first one outside since October.", "No name, just words.", nil])
        #expect(page.moments.map(\.isSharedWithYou) == [true, false, false])
        #expect(page.moments.map(\.photos.count) == [1, 0, 0])
        #expect(page.moments[0].happenedAt == ISO8601Flexible.parse("2026-12-20T09:12:00Z"))
        #expect(!page.hasMore)
    }

    @Test func onlySomeoneElsesPhotoIsCredited() throws {
        let photos = try #require(try SharedMomentFixtures.page(SharedMomentFixtures.withGuestPhoto).moments.first).photos
        #expect(photos.map { $0.credit(owner: "Tom") } == [nil, "Léa"])
    }

    @Test func anItemThisBuildCannotReadIsDroppedNotFatal() throws {
        let json = #"[{"id":"nope"},{"id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8","happened_at":"2026-12-18T07:30:00Z","shared_as":"later"}]"#
        let page = try SharedMomentFixtures.page(Data(json.utf8))
        #expect(page.moments.count == 1)
        #expect(page.moments.first?.isSharedWithYou == false)
    }

    @Test func aFullPageHasMoreEvenWhenAnItemWasDropped() throws {
        let items = Array(repeating: #"{"id":"nope"}"#, count: SharedMomentsPage.size).joined(separator: ",")
        #expect(try SharedMomentFixtures.page(Data("[\(items)]".utf8)).hasMore)
    }

    @Test func theCursorIsTheLastItemAtWholeSeconds() throws {
        let last = try #require(try SharedMomentFixtures.page().moments.last)
        let id = try #require(UUID(uuidString: "57D15E67-AFEF-43F7-B467-E823AA2E8084"))
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        func json(_ last: SharedMoment?) throws -> String {
            String(bytes: try encoder.encode(SharedMomentsParams(connectionId: id, after: last)), encoding: .utf8) ?? ""
        }
        #expect(try json(nil) == #"{"p_connection_id":"57d15e67-afef-43f7-b467-e823aa2e8084","p_limit":30}"#)
        #expect(try json(last) == #"{"p_before":"2026-12-18T07:30:00Z","p_before_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8","#
            + #""p_connection_id":"57d15e67-afef-43f7-b467-e823aa2e8084","p_limit":30}"#)
    }

    @Test func someoneElsesPhotoIsSignedForFiveMinutesAtMost() {
        #expect(SharedPhotoLoader.urlTTL <= 300)
        #expect(SharedPhotoLoader.thumbPath("a/b") == "a/b/thumb.jpg")
    }
}

@Suite("Connection page") @MainActor
struct ConnectionDetailModelTests {
    private struct Stub: LocalizedError {
        let errorDescription: String?
    }

    private let id = UUID()

    private func loaded(hasMore: Bool = false) async throws -> ConnectionDetailModel {
        let model = ConnectionDetailModel(connectionId: id)
        let first = try SharedMomentFixtures.page()
        await model.load(connections: { [SharedMomentFixtures.connection(id)] },
                         page: { _ in SharedMomentsPage(moments: first.moments, hasMore: hasMore) })
        return model
    }

    @Test func itLoadsThePersonAndTheirMoments() async throws {
        let model = try await loaded()
        #expect(model.phase == .loaded)
        #expect(model.connection?.peer.displayName == "Tom")
        #expect(model.moments.count == 3)
    }

    @Test func aConnectionNotInTheListIsGone() async {
        let model = ConnectionDetailModel(connectionId: id)
        await model.load(connections: { [] }, page: { _ in SharedMomentsPage(moments: [], hasMore: false) })
        #expect(model.phase == .gone)
    }

    @Test func notFoundIsGoneAndAnythingElseFailed() async {
        for (message, phase) in [("not_found", ConnectionDetailModel.Phase.gone), ("offline", .failed)] {
            let model = ConnectionDetailModel(connectionId: id)
            await model.load(connections: { [SharedMomentFixtures.connection(id)] },
                             page: { _ in throw Stub(errorDescription: message) })
            #expect(model.phase == phase)
        }
    }

    @Test func theNextPageAsksAfterTheLastItemAndNeverRepeatsOne() async throws {
        let model = try await loaded(hasMore: true)
        let shown = model.moments
        var asked: SharedMoment?
        await model.loadMore { last in
            asked = last
            return SharedMomentsPage(moments: [shown[2]], hasMore: false)
        }
        #expect(asked == shown.last)
        #expect(model.moments == shown)
        #expect(!model.hasMore)
    }

    @Test func aFailedNextPageKeepsTheListAndCanBeAskedAgain() async throws {
        let model = try await loaded(hasMore: true)
        await model.loadMore { _ in throw Stub(errorDescription: "offline") }
        #expect(model.moreFailed)
        #expect(model.hasMore)
        #expect(model.moments.count == 3)
        #expect(model.phase == .loaded)
    }

    @Test func aFailedRefreshKeepsWhatIsShown() async throws {
        let model = try await loaded()
        await model.load(connections: { throw Stub(errorDescription: "offline") },
                         page: { _ in SharedMomentsPage(moments: [], hasMore: false) })
        #expect(model.phase == .loaded)
        #expect(model.moments.count == 3)
    }
}

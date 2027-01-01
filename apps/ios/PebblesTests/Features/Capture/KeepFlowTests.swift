import Foundation
import Testing
@testable import Pebbles

/// One button, two calls: the save, then who sees it.
@Suite("Keeping a moment, then showing it")
@MainActor
struct KeepFlowTests: KeepFixtures {
    private let lea = UUID(), tom = UUID()

    private func people(_ ids: UUID...) -> MomentSharing {
        MomentSharing(level: .people, connectionIds: Set(ids))
    }

    @Test("Me sends one save and no audience call")
    func me() async throws {
        let server = FakeMomentServer()
        let outcome = await server.flow().keep(payload(), sharing: .onlyMe)
        #expect(outcome == .kept(try #require(server.moments.first?.id)))
        #expect(server.saves.count == 1)
        #expect(server.shares.isEmpty)
    }

    @Test("Léa sends the save, then one audience call")
    func onePerson() async throws {
        let server = FakeMomentServer()
        server.connections = [lea]
        let outcome = await server.flow().keep(payload(), sharing: people(lea))
        let id = try #require(server.moments.first?.id)
        #expect(outcome == .kept(id))
        #expect(server.saves.count == 1 && server.shares.count == 1)
        let share = try #require(server.shares.first)
        #expect(try Self.body(SetMomentAudienceParams(momentId: share.id, sharing: share.sharing))
            == Self.sorted("""
            {"p_audience":"people","p_connection_ids":["\(lea.uuidString.lowercased())"],\
            "p_moment_id":"\(id.uuidString.lowercased())","p_share_photos":false}
            """))
    }

    @Test("a refused save sends no audience, and says why")
    func refusedSave() async {
        let server = FakeMomentServer()
        server.faults = [.refused("moment_empty")]
        let outcome = await server.flow().keep(payload(), sharing: people(lea))
        #expect(outcome == .refused(MomentWriteError.momentEmpty.userMessage))
        #expect(server.shares.isEmpty)
    }

    @Test("a save without an answer shares nothing, and the next one keeps it once")
    func unansweredSave() async throws {
        let server = FakeMomentServer()
        server.connections = [lea]
        server.faults = [.lostAnswer]
        let flow = server.flow()
        #expect(await flow.keep(payload(), sharing: people(lea)) == .unanswered)
        #expect(server.shares.isEmpty)
        let outcome = await flow.keep(payload(), sharing: people(lea))
        #expect(outcome == .kept(try #require(server.moments.first?.id)))
        #expect(server.moments.count == 1 && server.shares.count == 1)
    }

    @Test("a refused share: kept, with the sharing it still needs; Retry never saves again")
    func refusedShare() async throws {
        let server = FakeMomentServer()
        server.connections = [lea]
        server.shareFaults = [.refused("not_authorized")]
        let flow = server.flow()
        let outcome = await flow.keep(payload(), sharing: people(lea))
        let id = try #require(server.moments.first?.id)
        #expect(outcome == .keptShareRefused(id, people(lea)))
        #expect(await server.sharer().share(id, people(lea)) == .kept(id))
        #expect(server.saves.count == 1 && server.shares.count == 2)
    }

    @Test("keep pressed again after a failed share only shares")
    func keepAfterKept() async throws {
        let server = FakeMomentServer()
        server.connections = [lea]
        server.shareFaults = [.refused("not_authorized")]
        let flow = server.flow()
        _ = await flow.keep(payload(), sharing: people(lea))
        #expect(await flow.keep(payload(), sharing: people(lea)) == .kept(try #require(server.moments.first?.id)))
        #expect(server.saves.count == 1)
    }

    @Test("a share without an answer is not taken for a refusal")
    func unansweredShare() async throws {
        let server = FakeMomentServer()
        server.connections = [lea]
        server.shareFaults = [.lostAnswer]
        let outcome = await server.flow().keep(payload(), sharing: people(lea))
        #expect(outcome == .keptShareUnchecked(try #require(server.moments.first?.id), people(lea)))
        #expect(server.shares.count == 1)
    }

    /// The other presses come from inside the first one's two calls, so they
    /// always find it running: two tasks started together may run in turn.
    @Test("presses while the first still runs send one save and one share")
    func twoPresses() async {
        let id = UUID()
        var saves = 0, shares = 0
        var others: [KeepOutcome?] = []
        var pressAgain: () async -> Void = {}
        let flow = KeepFlow(store: KeepFlow.Store(
            save: { _ in
                saves += 1
                if saves == 1 { await pressAgain() }
                return id
            },
            share: { _, _ in
                shares += 1
                if shares == 1 { await pressAgain() }
            },
            connections: { [] }))
        pressAgain = { others.append(await flow.keep(payload(), sharing: people(lea))) }
        #expect(await flow.keep(payload(), sharing: people(lea)) == .kept(id))
        #expect(others == [nil, nil])
        #expect(saves == 1 && shares == 1)
    }

    @Test("a save that did not start, because another still runs, is no lost answer")
    func stillSaving() async {
        let flow = KeepFlow(store: KeepFlow.Store(
            save: { _ in throw KeepOnce.StillSaving() }, share: { _, _ in }, connections: { [] }))
        #expect(await flow.keep(payload(), sharing: .onlyMe) == nil)
    }

    // MARK: - Kept, before anyone sees it

    @Test("kept is said once, before the share is sent, whatever becomes of the share",
          arguments: [nil, .refused("not_authorized"), .lostAnswer, .neverArrived] as [FakeMomentServer.Fault?])
    func keptBeforeShare(fault: FakeMomentServer.Fault?) async {
        let server = FakeMomentServer()
        server.connections = [lea]
        server.shareFaults = [fault]
        var order: [String] = []
        server.onShare = { order.append("share") }
        let flow = server.flow()
        _ = await flow.keep(payload(), sharing: people(lea)) { order.append("kept") }
        #expect(order == ["kept", "share"])
        _ = await flow.keep(payload(), sharing: people(lea)) { order.append("kept") }
        #expect(order == ["kept", "share", "share"])
    }

    @Test("kept is said at Me too, and never for a save that failed or was not answered")
    func keptOnlyWhenKept() async {
        let server = FakeMomentServer()
        server.faults = [.refused("moment_empty"), .lostAnswer]
        var kept = 0
        let flow = server.flow()
        _ = await flow.keep(payload(), sharing: .onlyMe) { kept += 1 }
        _ = await flow.keep(payload(), sharing: .onlyMe) { kept += 1 }
        #expect(kept == 0)
        _ = await flow.keep(payload(), sharing: .onlyMe) { kept += 1 }
        #expect(kept == 1)
    }

    /// The app is killed while the share is on its way: the moment is kept, so
    /// its page may not come back, as a second moment or as new words on a
    /// moment Léa already sees.
    @Test("a kill during the share leaves no draft, even with an edit still waiting to be written")
    func killDuringShare() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("keep-flow-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: dir) }
        let drafts = CaptureDraftStore(directory: dir), owner = UUID()
        var draft = CaptureDraft()
        draft.name = "Swim"
        let page = CaptureDraftSnapshot.Saved(draft: draft, hasEditedDate: false, snap: nil)
        drafts.save(page, ownerId: owner)
        let autosaver = CaptureDraftAutosaver(store: drafts, debounce: .milliseconds(20), ownerId: { owner })
        autosaver.enabled = true
        autosaver.schedule(page)

        let server = FakeMomentServer()
        server.connections = [lea]
        var onDisk: CaptureDraftSnapshot.Saved?? = .none
        server.onShare = { onDisk = .some(drafts.load(ownerId: owner)) }
        _ = await server.flow().keep(payload(snap: snap()), sharing: people(lea)) { autosaver.clear() }
        #expect(try #require(onDisk) == nil)
        autosaver.schedule(page)
        try await Task.sleep(for: .milliseconds(80))
        #expect(drafts.load(ownerId: owner) == nil)
    }

    @Test("a moment deleted before it could be shared is gone, not refused")
    func deletedBeforeTheShare() async throws {
        let server = FakeMomentServer()
        server.connections = [lea]
        server.shareFaults = [.refused("moment_not_found")]
        let outcome = await server.flow().keep(payload(), sharing: people(lea))
        #expect(outcome == .gone(try #require(server.moments.first?.id)))
    }

    // MARK: - Someone gone

    @Test("a refusal says that someone left, only when someone did and someone stays")
    func saysWhoLeft() {
        let id = UUID(), both = people(lea, tom)
        #expect(KeepOutcome.keptShareRefused(id, people(tom)).lostSomeone(from: both))
        #expect(!KeepOutcome.keptShareRefused(id, both).lostSomeone(from: both))
        // "Nobody you picked is still connected with you" says it already.
        #expect(!KeepOutcome.keptShareRefused(id, .onlyMe).lostSomeone(from: both))
        #expect(!KeepOutcome.keptShareUnchecked(id, both).lostSomeone(from: both))
    }

    @Test("someone gone leaves the pick, which is never widened nor sent by itself")
    func personGone() async throws {
        let server = FakeMomentServer()
        server.connections = [tom]
        let flow = server.flow()
        let asked = MomentSharing(level: .people, connectionIds: [lea, tom], photosShared: true)
        let outcome = await flow.keep(payload(), sharing: asked)
        let id = try #require(server.moments.first?.id)
        let left = MomentSharing(level: .people, connectionIds: [tom], photosShared: true)
        #expect(outcome == .keptShareRefused(id, left))
        #expect(server.shares.count == 1)
        #expect(await server.sharer().share(id, left) == .kept(id))
        #expect(server.shares.last?.sharing == left)
    }

    @Test("nobody left leaves Me, and Me is never sent")
    func nobodyLeft() async throws {
        let server = FakeMomentServer()
        let outcome = await server.flow().keep(payload(), sharing: people(lea))
        #expect(outcome == .keptShareRefused(try #require(server.moments.first?.id), .onlyMe))
        #expect(server.shares.count == 1)
    }

    @Test("when the connections cannot be read, the pick stays as asked")
    func connectionsUnread() async throws {
        let server = FakeMomentServer()
        server.readsFail = true
        let outcome = await server.flow().keep(payload(), sharing: people(lea))
        #expect(outcome == .keptShareRefused(try #require(server.moments.first?.id), people(lea)))
    }

    // MARK: - The bodies, the literals of `apps/web/lib/data/moment-payloads.test.ts`

    private static let snapId = UUID(uuidString: "D49168B5-B97A-4888-A787-43EC65BB416A")!
    private static let voiceId = UUID(uuidString: "02886352-41ED-44FD-85D9-4211EEFAFFA3")!

    private static func sorted(_ literal: String) throws -> String {
        let object = try JSONSerialization.jsonObject(with: Data(literal.utf8))
        return String(decoding: try JSONSerialization.data(withJSONObject: object, options: .sortedKeys), as: UTF8.self)
    }

    private static func body(_ value: some Encodable) throws -> String {
        try sorted(String(decoding: JSONEncoder().encode(value), as: UTF8.self))
    }

    /// What reaches the wire for this draft, through the flow.
    private func sent(name: String, words: String = "", at date: String, snap: FormSnap? = nil,
                      voice: SaveMomentPayload.Voice? = nil,
                      user: String = "907E7D76-00D3-4E53-82A3-4849BF0A9614") async throws -> String {
        var draft = CaptureDraft()
        draft.name = name
        draft.description = words
        draft.happenedAt = try #require(ISO8601Flexible.parse(date))
        var payload = SaveMomentPayload(capture: draft, formSnap: snap, userId: try #require(UUID(uuidString: user)))
        payload.voice = voice
        let server = FakeMomentServer()
        _ = await server.flow().keep(payload, sharing: .onlyMe)
        return try Self.body(try #require(server.saves.first))
    }

    @Test("a name and a date, nothing else")
    func nameBody() async throws {
        #expect(try await sent(name: "  Coffee ", at: "2026-10-12T08:30:00.789Z")
            == Self.sorted(#"{"name":"Coffee","happened_at":"2026-10-12T08:30:00Z"}"#))
    }

    @Test("a photo without a name")
    func photoBody() async throws {
        let snap = FormSnap.pending(AttachedSnap(id: Self.snapId, localThumb: Data(), state: .uploaded))
        // swiftlint:disable line_length
        #expect(try await sent(name: "   ", at: "2026-10-11T19:04:51.000Z", snap: snap) == Self.sorted(
            #"{"happened_at":"2026-10-11T19:04:51Z","snaps":[{"id":"d49168b5-b97a-4888-a787-43ec65bb416a","storage_path":"907e7d76-00d3-4e53-82a3-4849bf0a9614/d49168b5-b97a-4888-a787-43ec65bb416a","sort_order":0}]}"#))
        // swiftlint:enable line_length
    }

    @Test("the words trimmed, blank ones left out")
    func wordsBody() async throws {
        #expect(try await sent(name: "Swim", words: "  By the canal\n", at: "2026-10-12T08:30:00.000Z")
            == Self.sorted(#"{"name":"Swim","description":"By the canal","happened_at":"2026-10-12T08:30:00Z"}"#))
        #expect(try await sent(name: "Swim", words: " \n ", at: "2026-10-12T08:30:00.000Z")
            == Self.sorted(#"{"name":"Swim","happened_at":"2026-10-12T08:30:00Z"}"#))
    }

    @Test("the second is truncated, never rounded")
    func truncatedBody() async throws {
        #expect(try await sent(name: "Late", at: "2026-10-06T17:42:09.999Z")
            == Self.sorted(#"{"name":"Late","happened_at":"2026-10-06T17:42:09Z"}"#))
    }

    @Test("a voice alone")
    func voiceBody() async throws {
        let user = "6F7265EA-320E-4231-B94C-1F3F37BDF18C"
        let voice = SaveMomentPayload.Voice(
            id: Self.voiceId, storagePath: VoicePath.make(userId: try #require(UUID(uuidString: user)),
                                                          voiceId: Self.voiceId), durationMs: 42_000)
        // swiftlint:disable line_length
        #expect(try await sent(name: "", at: "2026-10-12T08:30:00.900Z", voice: voice, user: user) == Self.sorted(
            #"{"happened_at":"2026-10-12T08:30:00Z","voice":{"id":"02886352-41ed-44fd-85d9-4211eefaffa3","storage_path":"6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a","duration_ms":42000}}"#))
        // swiftlint:enable line_length
    }
}

import Foundation
import Testing
@testable import Pebbles

/// A moment's voice note on the wire (#1728): `v_moments_full.voice` is an
/// object or JSON null, `path_moments.has_voice` a boolean, and the
/// `save_moment` payload sets it with `voice` or removes it with
/// `remove_voice`. The bodies are the ones the linked project really sent.
@Suite("Voice note decoding and payload")
struct VoiceNoteDecodingTests {

    private func details(_ data: Data) throws -> [MomentDetail] {
        try JSONDecoder().decode([MomentDetail].self, from: data)
    }

    private func object(_ payload: SaveMomentPayload) throws -> [String: Any] {
        let data = try JSONEncoder().encode(payload)
        return try #require(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    // swiftlint:disable line_length
    /// A `v_moments_full` row whose `voice` member is `voiceMember` verbatim, or absent when nil.
    private func row(voice voiceMember: String?) -> Data {
        let tail = voiceMember.map { #","voice":\#($0)"# } ?? ""
        return Data(#"""
        {"id":"1ef1025f-74da-4e82-939f-0edcbc94636b","user_id":"6f7265ea-320e-4231-b94c-1f3f37bdf18c","name":"Quiet morning","description":null,"happened_at":"2026-12-08T07:00:00+00:00","hidden_at":null,"created_at":"2026-12-08T00:36:37.14683+00:00","updated_at":"2026-12-08T00:36:37.14683+00:00","snaps":[],"pebble":null\#(tail)}
        """#.utf8)
    }
    // swiftlint:enable line_length

    @Test("the limits are one second to one minute")
    func limits() {
        #expect(VoiceLimits.minMs == 1_000)
        #expect(VoiceLimits.maxMs == 60_000)
    }

    @Test("a captured voiced moment decodes its voice note")
    func decodesCapturedVoice() throws {
        let detail = try #require(try details(MomentFixtures.Captured.detailVoiced).first)
        let voice = try #require(detail.voice)
        #expect(voice.durationMs == 42_000)
        #expect(voice.id == UUID(uuidString: "02886352-41ed-44fd-85d9-4211eefaffa3"))
        #expect(voice.storagePath
            == "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a")
        #expect(detail.name == "Voice note on the train")
    }

    @Test("a captured moment with \"voice\": null has no voice note")
    func explicitNullVoiceIsNil() throws {
        let detail = try #require(try details(MomentFixtures.Captured.detailVoiceNull).first)
        #expect(detail.voice == nil)
        #expect(detail.name == "Quiet morning")
        let body = try #require(String(data: MomentFixtures.Captured.detailVoiceNull, encoding: .utf8))
        #expect(body.contains(#""voice":null"#))
    }

    @Test("a row from before the column existed has no voice note")
    func missingVoiceKeyIsNil() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: row(voice: nil))
        #expect(detail.voice == nil)
    }

    @Test("a malformed voice never fails the moment")
    func malformedVoiceDoesNotFailTheMoment() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: row(voice: #"{"id": "nope"}"#))
        #expect(detail.voice == nil)
        #expect(detail.name == "Quiet morning")
    }

    @Test("path_moments: has_voice is read per row")
    func capturedPathRows() throws {
        let rows = try JSONDecoder().decode([MomentSummary].self, from: MomentFixtures.Captured.pathMomentsVoice)
        #expect(rows.map(\.hasVoice) == [true, false])
    }

    @Test("a path_moments row without has_voice is not voiced")
    func summaryWithoutHasVoiceIsFalse() throws {
        let rows = try JSONDecoder().decode([MomentSummary].self, from: MomentFixtures.pathMoments)
        #expect(!rows.isEmpty)
        #expect(rows.allSatisfy { !$0.hasVoice })
    }

    @Test("a summary built from a voiced detail is voiced")
    func summaryFromDetail() throws {
        let voiced = try #require(try details(MomentFixtures.Captured.detailVoiced).first)
        let quiet = try #require(try details(MomentFixtures.Captured.detailVoiceNull).first)
        #expect(MomentSummary(detail: voiced).hasVoice)
        #expect(!MomentSummary(detail: quiet).hasVoice)
    }

    @Test("a payload without a voice omits both voice keys")
    func payloadOmitsVoiceKeysWhenNil() throws {
        var payload = SaveMomentPayload()
        payload.name = "Quiet morning"
        let json = try object(payload)
        #expect(json["voice"] == nil)
        #expect(json["remove_voice"] == nil)
    }

    @Test("a payload voice carries id, storage_path and duration_ms")
    func payloadEncodesVoice() throws {
        var payload = SaveMomentPayload()
        payload.voice = .init(
            id: UUID(uuidString: "02886352-41ED-44FD-85D9-4211EEFAFFA3")!,
            storagePath: "u/v/voice.m4a",
            durationMs: 42_000)
        let json = try object(payload)
        let voice = try #require(json["voice"] as? [String: Any])
        #expect(voice["id"] as? String == "02886352-41ed-44fd-85d9-4211eefaffa3")
        #expect(voice["storage_path"] as? String == "u/v/voice.m4a")
        #expect(voice["duration_ms"] as? Int == 42_000)
        #expect(json["remove_voice"] == nil)
    }

    @Test("removeVoice is sent as remove_voice: true")
    func payloadEncodesRemoveVoice() throws {
        var payload = SaveMomentPayload()
        payload.removeVoice = true
        let json = try object(payload)
        #expect(json["remove_voice"] as? Bool == true)
        #expect(json["voice"] == nil)
    }
}

import Foundation
import Testing
@testable import Pebbles

/// Payloads captured from the project (`v_moments_full`, 2026-12-24).
enum SharingFixtures {
    static let namedConnection = UUID(uuidString: "57d15e67-afef-43f7-b467-e823aa2e8084")!

    // swiftlint:disable line_length
    static func moment(name: String = #""Coffee""#,
                       description: String = #""The first one outside since October.""#,
                       snaps: Bool = true, sharing: String) throws -> MomentDetail {
        let snap = #"{"id": "1a323105-71a8-4881-93c1-66f23055ff85", "sort_order": 0, "storage_path": "a9935fa5-4e61-4071-89a2-29c4fd719db1/1a323105-71a8-4881-93c1-66f23055ff85"}"#
        let json = """
        {"id":"af4ea67d-b8f8-42dd-895b-97fef75d6afc","user_id":"a9935fa5-4e61-4071-89a2-29c4fd719db1","name":\(name),"description":\(description),"happened_at":"2026-12-20T09:12:00+00:00","hidden_at":null,"created_at":"2026-12-23T23:18:56.028983+00:00","updated_at":"2026-12-23T23:18:56.111117+00:00","snaps":[\(snaps ? snap : "")],"pebble":null,"voice":null\(sharing)}
        """
        return try JSONDecoder().decode(MomentDetail.self, from: Data(json.utf8))
    }
    // swiftlint:enable line_length

    static let toOnePerson = #","audience":"people","audience_connection_ids":["57d15e67-afef-43f7-b467-e823aa2e8084"],"photos_shared":true"#
    static let secret = #","audience":"secret","audience_connection_ids":[],"photos_shared":false"#

    static func connection(_ id: UUID = UUID(), _ name: String?) -> Connection {
        Connection(connectionId: id, connectedAt: .now, peer: ConnectionPeer(displayName: name, glyph: nil))
    }
}

@Suite("Moment sharing")
struct MomentSharingTests {
    @Test("the captured row: a bare moment shared with one person, photo included")
    func captured() throws {
        let sharing = try #require(try SharingFixtures.moment(sharing: SharingFixtures.toOnePerson).sharing)
        #expect(sharing == MomentSharing(level: .people, connectionIds: [SharingFixtures.namedConnection],
                                         photosShared: true))
    }

    @Test("without the columns, or with a level this build does not know, nothing is claimed")
    func unknown() throws {
        #expect(try SharingFixtures.moment(sharing: "").sharing == nil)
        #expect(try SharingFixtures.moment(sharing: #","audience":"circles","photos_shared":true"#).sharing == nil)
    }

    @Test("people with nobody left is Only you, photo included")
    func nobodyLeft() throws {
        let raw = #","audience":"people","audience_connection_ids":[],"photos_shared":true"#
        #expect(try SharingFixtures.moment(sharing: raw).sharing == .onlyMe)
    }

    @Test("a photo is shared at every level but Only you")
    func photoLevels() {
        #expect(MomentSharing(level: .public, photosShared: true).photosShared)
        #expect(!MomentSharing(level: .secret, photosShared: true).photosShared)
        #expect(MomentSharing(level: .connections, photosShared: true).photosShared)
    }

    @Test("the row names people, and counts past two")
    func summary() {
        let people = ["Léa", "Tom", "Ana", "Elio"].map { SharingFixtures.connection(UUID(), $0) }
        func line(_ count: Int, _ language: String) -> String {
            MomentSharing(level: .people, connectionIds: Set(people.prefix(count).map(\.id)))
                .summary(connections: people, locale: Locale(identifier: language))
        }
        #expect(line(1, "en") == "Léa")
        #expect(line(2, "en") == "Léa and Tom")
        #expect(line(2, "fr") == "Léa et Tom")
        #expect(line(4, "en") == "Léa, Tom +2")
        #expect(MomentSharing(level: .people, connectionIds: [UUID()])
            .summary(connections: [], locale: Locale(identifier: "en")) == "Some people")
    }

    @Test("people it cannot name are counted, never dropped")
    func unnamed() {
        let known = ["Léa", "Tom", "Ana"].map { SharingFixtures.connection(UUID(), $0) }
        func line(_ named: Int, _ unknown: Int) -> String {
            let ids = known.prefix(named).map(\.id) + (0..<unknown).map { _ in UUID() }
            return MomentSharing(level: .people, connectionIds: Set(ids))
                .summary(connections: known, locale: Locale(identifier: "en"))
        }
        #expect(line(1, 1) == "Léa +1")
        #expect(line(1, 3) == "Léa +3")
        #expect(line(2, 1) == "Léa, Tom +1")
        #expect(line(3, 1) == "Léa, Tom +2")
        #expect(line(0, 2) == "Some people")
    }

    @Test("the four choices in French",
          arguments: zip(MomentAudience.allCases,
                         ["Pour toi seulement", "Quelques personnes", "Mes connexions", "Public"]))
    func french(level: MomentAudience, expected: String) {
        var label = level.label
        label.locale = Locale(identifier: "fr")
        #expect(String(localized: label) == expected)
    }

    @Test("the call sends ids for people only, lowercase")
    func params() throws {
        func keys(_ sharing: MomentSharing) throws -> [String: Any] {
            let data = try JSONEncoder().encode(SetMomentAudienceParams(momentId: UUID(), sharing: sharing))
            return try #require(JSONSerialization.jsonObject(with: data) as? [String: Any])
        }
        let named = try keys(MomentSharing(level: .people, connectionIds: [SharingFixtures.namedConnection],
                                           photosShared: true))
        #expect(named["p_connection_ids"] as? [String] == ["57d15e67-afef-43f7-b467-e823aa2e8084"])
        #expect(named["p_audience"] as? String == "people")
        #expect(named["p_share_photos"] as? Bool == true)
        let all = try keys(MomentSharing(level: .connections))
        #expect(all["p_connection_ids"] == nil)
        #expect(all["p_share_photos"] as? Bool == false)
    }

    @Test("deleting the pebble of a shared moment says it becomes yours alone")
    func deleteMessage() {
        func english(_ target: MomentDeleteTarget) -> String {
            var message = target.message
            message.locale = Locale(identifier: "en")
            return String(localized: message)
        }
        #expect(english(MomentDeleteTarget(momentId: UUID(), pebbleId: UUID(), isShared: true))
            .contains("only you will see it"))
        #expect(!english(MomentDeleteTarget(momentId: UUID(), pebbleId: UUID())).contains("only you"))
    }
}

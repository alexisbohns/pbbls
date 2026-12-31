import Foundation
import Supabase

/// Every read and write the moments split introduced (spec §3–§4), in one
/// place: a Supabase name the split owns appears in this file and nowhere
/// else, so a grep finds every caller of the contract. Views construct it
/// from `SupabaseService.client`; it holds no state.
struct MomentsService {
    let client: SupabaseClient

    /// Explicit, so a dropped column fails loudly here rather than silently
    /// in a `*` (the web break, #1053).
    static let detailColumns =
        "id, user_id, name, description, happened_at, hidden_at, created_at, updated_at, snaps, pebble, voice, "
        + "audience, audience_connection_ids, photos_shared, souls"

    // MARK: - Reads

    /// The caller's Path, newest `happened_at` first.
    func pathMoments() async throws -> [MomentSummary] {
        try await client.rpc("path_moments").execute().value
    }

    /// The part of the Path between two instants.
    func pathMoments(from start: Date, to end: Date) async throws -> [MomentSummary] {
        try await client.rpc("path_moments")
            .gte("happened_at", value: start.ISO8601Format())
            .lt("happened_at", value: end.ISO8601Format())
            .execute().value
    }

    func moment(id: UUID) async throws -> MomentDetail {
        try await client
            .from("v_moments_full")
            .select(Self.detailColumns)
            .eq("id", value: id)
            .single()
            .execute()
            .value
    }

    /// Who the moment holds now, read just before a write of its people.
    func people(momentId: UUID) async throws -> [MomentDetail.SoulRef] {
        let rows: [MomentPeopleRow] = try await client
            .from("v_moments_full")
            .select("souls")
            .eq("id", value: momentId)
            .execute()
            .value
        return try Self.people(in: rows)
    }

    /// No row is a moment deleted meanwhile, said as `set_moment_souls` says it.
    static func people(in rows: [MomentPeopleRow]) throws -> [MomentDetail.SoulRef] {
        guard let row = rows.first else {
            throw PostgrestError(code: "P0002", message: MomentWriteError.momentNotFound.rawValue)
        }
        return row.souls
    }

    /// Moments this soul was at, with or without a pebble (F14). Two reads, no
    /// write: the link ids, intersected with the Path the caller already reads.
    func moments(taggedWithSoul soulId: UUID) async throws -> [MomentSummary] {
        async let links: [MomentLink] = client
            .from("moment_souls")
            .select("moment_id")
            .eq("soul_id", value: soulId)
            .execute()
            .value
        async let all = pathMoments()
        return try await Self.moments(all, among: Set(links.map(\.momentId)))
    }

    func moments(inCollection collectionId: UUID) async throws -> [MomentSummary] {
        async let links: [PebbleLink] = client
            .from("collection_pebbles")
            .select("pebble_id")
            .eq("collection_id", value: collectionId)
            .execute()
            .value
        async let all = pathMoments()
        return try await Self.moments(all, carrying: Set(links.map(\.pebbleId)))
    }

    static func moments(_ moments: [MomentSummary], carrying pebbleIds: Set<UUID>) -> [MomentSummary] {
        moments.filter { moment in moment.pebble.map { pebbleIds.contains($0.id) } ?? false }
    }

    static func moments(_ moments: [MomentSummary], among momentIds: Set<UUID>) -> [MomentSummary] {
        moments.filter { momentIds.contains($0.id) }
    }

    /// The pebble's derived glyph, or nil (none, unreadable, unknown id).
    func resolveGlyph(pebbleId: UUID) async throws -> PebbleGlyph? {
        let data = try await client
            .rpc("resolve_pebble_glyph", params: ["p_pebble_id": pebbleId.uuidString.lowercased()])
            .execute()
            .data
        return try Self.decodeOptionalGlyph(data)
    }

    static func decodeOptionalGlyph(_ data: Data) throws -> PebbleGlyph? {
        guard !data.isEmpty else { return nil }
        return try JSONDecoder().decode(PebbleGlyph?.self, from: data)
    }

    /// Sum of the caller's karma events for one pebble (A4). Read before and
    /// after a write; the difference is what the write earned.
    func karmaTotal(refId: UUID) async throws -> Int {
        let rows: [KarmaDeltaRow] = try await client
            .from("karma_events")
            .select("delta")
            .eq("ref_id", value: refId)
            .execute()
            .value
        return rows.reduce(0) { $0 + $1.delta }
    }

    // MARK: - Writes

    func saveMoment(_ payload: SaveMomentPayload) async throws -> UUID {
        try await client.rpc("save_moment", params: PayloadParams(payload: payload)).execute().value
    }

    func completePebble(_ payload: CompletePebblePayload) async throws -> UUID {
        try await client.rpc("complete_pebble", params: PayloadParams(payload: payload)).execute().value
    }

    /// Who was there: always the whole set, and an empty one clears it. The server
    /// copies it to the caller's pebble on the moment, and settles its karma.
    func setSouls(momentId: UUID, soulIds: [UUID]) async throws {
        try await client
            .rpc("set_moment_souls", params: SetMomentSoulsParams(momentId: momentId, soulIds: soulIds))
            .execute()
    }

    /// Who can read the moment, and whether its photos follow. Always a call of
    /// its own: when it fails, the moment keeps the audience it had.
    func setAudience(momentId: UUID, sharing: MomentSharing) async throws {
        try await client
            .rpc("set_moment_audience", params: SetMomentAudienceParams(momentId: momentId, sharing: sharing))
            .execute()
    }

    /// The caller's usual answer to "share the photo too"; nil when never asked.
    func usualPhotoAnswer() async throws -> Bool? {
        // RLS returns the caller's own row.
        let row: UsualPhotoAnswerRow = try await client
            .from("profiles").select("default_share_photos").single().execute().value
        return row.answer
    }

    func setUsualPhotoAnswer(_ answer: Bool, userId: UUID) async throws {
        try await client
            .from("profiles").update(["default_share_photos": answer]).eq("user_id", value: userId).execute()
    }

    /// The pebble only; the moment stays, as a blank stone, and goes back to Only me.
    func deletePebble(id: UUID) async throws {
        try await client.rpc("delete_pebble", params: ["p_pebble_id": id.uuidString.lowercased()]).execute()
    }

    /// The moment, its pebbles and snap rows. Returns the snap storage
    /// prefixes and the voice file paths whose files the client removes (spec §3).
    func deleteMoment(id: UUID) async throws -> DeleteMomentResult {
        let result: DeleteMomentResult = try await client
            .rpc("delete_moment", params: ["p_moment_id": id.uuidString.lowercased()])
            .execute()
            .value
        return result
    }
}

/// `{ "payload": … }`, the single jsonb argument of both writers.
struct PayloadParams<Payload: Encodable>: Encodable {
    let payload: Payload
}

/// The people of a moment alone, as `v_moments_full` answers them.
struct MomentPeopleRow: Decodable {
    let souls: [MomentDetail.SoulRef]
}

/// `set_moment_souls`'s arguments. The array is always present, even empty.
struct SetMomentSoulsParams: Encodable {
    let pMomentId: String
    let pSoulIds: [String]

    init(momentId: UUID, soulIds: [UUID]) {
        pMomentId = momentId.uuidString.lowercased()
        pSoulIds = soulIds.map { $0.uuidString.lowercased() }
    }

    enum CodingKeys: String, CodingKey {
        case pMomentId = "p_moment_id"
        case pSoulIds = "p_soul_ids"
    }
}

struct DeleteMomentResult: Decodable, Equatable {
    let storagePaths: [String]
    /// Absent from an older server's answer, which decodes as none.
    let voiceStoragePaths: [String]

    private enum CodingKeys: String, CodingKey {
        case storagePaths = "storage_paths"
        case voiceStoragePaths = "voice_storage_paths"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        storagePaths = try container.decode([String].self, forKey: .storagePaths)
        voiceStoragePaths = try container.decodeIfPresent([String].self, forKey: .voiceStoragePaths) ?? []
    }
}

private struct MomentLink: Decodable {
    let momentId: UUID

    private enum CodingKeys: String, CodingKey {
        case momentId = "moment_id"
    }
}

private struct PebbleLink: Decodable {
    let pebbleId: UUID

    private enum CodingKeys: String, CodingKey {
        case pebbleId = "pebble_id"
    }
}

private struct UsualPhotoAnswerRow: Decodable {
    let answer: Bool?

    private enum CodingKeys: String, CodingKey {
        case answer = "default_share_photos"
    }
}

private struct KarmaDeltaRow: Decodable {
    let delta: Int
}

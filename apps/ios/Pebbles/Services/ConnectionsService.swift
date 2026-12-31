import Foundation
import Observation
import Supabase
import os

/// Mutual connections (M49). Every write goes through a `security definer`
/// RPC — the three tables carry SELECT-only RLS, so there is no client write
/// path by design. All five RPCs return scalar `jsonb`, so responses decode
/// directly from the body (no `.single()`, which is for `SETOF` functions).
///
/// The service also parks the token from an invite universal link that landed
/// before a session existed: `RootView` flushes `pendingInviteToken` once
/// `supabase.session` appears.
@Observable
@MainActor
final class ConnectionsService {
    private let supabase: SupabaseService

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "connections")

    /// Token captured from a universal link. Held until the accept sheet can
    /// be presented — i.e. until there is a session to accept with.
    var pendingInviteToken: String?

    init(supabase: SupabaseService) {
        self.supabase = supabase
    }

    /// `get_connections()` returns a jsonb array, newest first.
    func list() async throws -> [Connection] {
        try await supabase.client
            .rpc("get_connections")
            .execute()
            .value
    }

    /// Returns the caller's live invite, minting one only when none exists.
    /// `rotate` revokes the live invite and issues a fresh token — the whole
    /// revocation surface (a shared link stays valid until then).
    func createInvite(rotate: Bool = false) async throws -> ConnectionInvite {
        try await supabase.client
            .rpc("create_connection_invite", params: CreateInviteParams(pRotate: rotate))
            .execute()
            .value
    }

    /// Anon-callable preview: who is inviting, before accepting (or signing up).
    /// Never raises — an unusable token comes back as a status, not an error.
    func preview(token: String) async throws -> InvitePreview {
        try await supabase.client
            .rpc("preview_connection_invite", params: ["p_token": token])
            .execute()
            .value
    }

    /// Accepting is the mutual consent. A repeat accept succeeds with
    /// `alreadyConnected` — re-scanning a shared QR is the normal case, not an
    /// error. A block in either direction surfaces as `invite_expired`.
    func accept(token: String) async throws -> AcceptInviteResult {
        try await supabase.client
            .rpc("accept_connection_invite", params: ["p_token": token])
            .execute()
            .value
    }

    /// Severs the connection for both sides. `block` additionally records a
    /// one-way block that stops the peer re-entering through a live invite.
    func remove(connectionId: UUID, block: Bool = false) async throws {
        try await supabase.client
            .rpc(
                "remove_connection",
                params: RemoveConnectionParams(pConnectionId: connectionId.uuidString, pBlock: block)
            )
            .execute()
            .value
    }

    /// One page of what a connection shares with the caller, newest first,
    /// after `last` or from the top. A connection that is gone → `not_found`.
    func sharedMoments(connectionId: UUID, after last: SharedMoment? = nil) async throws -> SharedMomentsPage {
        try await supabase.client
            .rpc("list_shared_moments", params: SharedMomentsParams(connectionId: connectionId, after: last))
            .execute()
            .value
    }

    /// Who to offer first for a moment (F13): people noted on it, then those
    /// shared with most recently, then the newest. The server decides.
    func sharingSuggestions(momentId: UUID?, limit: Int = 8) async throws -> [UUID] {
        try await supabase.client
            .rpc("sharing_suggestions", params: SharingSuggestionsParams(momentId: momentId, limit: limit))
            .execute()
            .value
    }

    /// Every person of the journal and the connection each one is.
    func soulLinks() async throws -> [SoulLink] {
        try await supabase.client
            .from("souls")
            .select(SoulLink.columns)
            .execute()
            .value
    }

    /// This person is this connection, or none with nil. Shares nothing,
    /// withdraws nothing, and the other person is never told. The only writer
    /// of `connection_id`; sending the same link again is safe.
    func linkSoul(_ soulId: UUID, to connectionId: UUID?) async throws {
        try await supabase.client
            .rpc("link_soul", params: LinkSoulParams(soulId: soulId, connectionId: connectionId))
            .execute()
    }

    /// Best-effort refresh used by incidental callers; failures are logged and
    /// swallowed rather than surfaced.
    func refreshIgnoringFailure() async -> [Connection] {
        do {
            return try await list()
        } catch {
            logger.error("connections refresh failed: \(error.localizedDescription, privacy: .private)")
            return []
        }
    }
}

// MARK: - Wire params

/// The RPCs take heterogeneous params (a bool, a uuid string), so these use
/// `Encodable` structs rather than the `[String: String]` form the older
/// single-argument RPC call sites use.
private struct CreateInviteParams: Encodable {
    let pRotate: Bool

    enum CodingKeys: String, CodingKey {
        case pRotate = "p_rotate"
    }
}

/// The cursor is the last item shown, at whole seconds as the server sorts it.
struct SharedMomentsParams: Encodable {
    let pConnectionId: String
    let pBefore: String?
    let pBeforeId: String?
    let pLimit = SharedMomentsPage.size

    init(connectionId: UUID, after last: SharedMoment?) {
        pConnectionId = connectionId.uuidString.lowercased()
        pBefore = last.map { ISO8601Flexible.string(from: $0.happenedAt) }
        pBeforeId = last?.id.uuidString.lowercased()
    }

    enum CodingKeys: String, CodingKey {
        case pConnectionId = "p_connection_id"
        case pBefore = "p_before"
        case pBeforeId = "p_before_id"
        case pLimit = "p_limit"
    }
}

/// A moment not kept yet has no id: the key is left out.
struct SharingSuggestionsParams: Encodable {
    let pMomentId: String?
    let pLimit: Int

    init(momentId: UUID?, limit: Int) {
        pMomentId = momentId?.uuidString.lowercased()
        pLimit = limit
    }

    enum CodingKeys: String, CodingKey {
        case pMomentId = "p_moment_id"
        case pLimit = "p_limit"
    }
}

private struct RemoveConnectionParams: Encodable {
    let pConnectionId: String
    let pBlock: Bool

    enum CodingKeys: String, CodingKey {
        case pConnectionId = "p_connection_id"
        case pBlock = "p_block"
    }
}

// MARK: - Errors

/// Postgres raises short slugs (`invite_expired`, …) and PostgREST delivers
/// them inside the message body, so the mapping is a substring match on the
/// lowercased text — the same contract the glyph market uses.
enum ConnectionsError: Error, LocalizedError, Equatable {
    case missingSession
    case inviteNotFound
    case inviteUnusable
    case ownInvite
    case unknown

    static func from(_ error: Error) -> ConnectionsError {
        let message = error.localizedDescription.lowercased()
        if message.contains("cannot_accept_own_invite") { return .ownInvite }
        // `invite_expired` also covers revoked tokens and a block in either
        // direction — deliberately indistinguishable, so a block is never
        // confirmed by the accept path.
        if message.contains("invite_expired") { return .inviteUnusable }
        if message.contains("invite_not_found") { return .inviteNotFound }
        if message.contains("not_authenticated") { return .missingSession }
        return .unknown
    }

    var errorDescription: String? {
        switch self {
        case .missingSession: return String(localized: "Please sign in again.")
        case .inviteNotFound, .inviteUnusable:
            return String(localized: "This invite link isn't valid anymore. Ask for a fresh one.")
        case .ownInvite: return String(localized: "That's your own invite link.")
        case .unknown: return String(localized: "Something went wrong. Please try again.")
        }
    }
}

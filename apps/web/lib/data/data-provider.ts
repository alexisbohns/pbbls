import type { ReportReason, ReportTarget } from "@/lib/data/content-report"
import type {
  Moment,
  PebbleSnap,
  Soul,
  Collection,
  Connection,
  ConnectionPeer,
  KarmaEvent,
  Mark,
  MarketGlyph,
  GlyphSubmission,
  WalletSnapshot,
  RippleSummary,
  ProfileEngagement,
  Achievement,
  AchievementCard,
  AchievementUnlock,
  CeremonyStack,
  Guide,
  HomeMonth,
  HomeWrap,
  ConnectionMoment,
  ConnectionMomentsPage,
  MomentSharing,
} from "@/lib/types"
import type { CompletePebblePayload, SaveMomentPayload } from "@/lib/data/moment-payloads"
import type { VoiceHolder } from "@/lib/voice/lost-save"

// ---------------------------------------------------------------------------
// Store snapshot — the in-memory representation of all persisted data.
// Passed through React context so all hooks re-render from the same snapshot.
// ---------------------------------------------------------------------------

export type Store = {
  /** The source of truth (#1050): every own moment from `v_moments_full`, newest first. */
  moments: Moment[]
  souls: Soul[]
  collections: Collection[]
  marks: Mark[]
  entitledMarks: Mark[]
  pebbles_count: number
  karma: number
  karma_log: KarmaEvent[]
  bounce: number
  bounce_window: string[]
}

export const EMPTY_STORE: Store = {
  moments: [],
  souls: [],
  collections: [],
  marks: [],
  entitledMarks: [],
  pebbles_count: 0,
  karma: 0,
  karma_log: [],
  bounce: 0,
  bounce_window: [],
}

// ---------------------------------------------------------------------------
// Input types — omit server-generated fields so callers never touch them.
// ---------------------------------------------------------------------------

// glyph_id is optional on create — providers default it to the system glyph
// (matches the DB column default in `20260426000000_add_glyph_to_souls.sql`).
export type CreateSoulInput = Omit<Soul, "id" | "glyph_id" | "connection_id" | "created_at" | "updated_at"> & {
  glyph_id?: string
}
export type UpdateSoulInput = Partial<Omit<Soul, "id" | "connection_id" | "created_at" | "updated_at">>

export type CreateCollectionInput = Omit<Collection, "id" | "created_at" | "updated_at">
export type UpdateCollectionInput = Partial<Omit<Collection, "id" | "created_at" | "updated_at">>

export type CreateMarkInput = Omit<Mark, "id" | "created_at" | "updated_at">
// `name: null` clears the column; `name: undefined` leaves it unchanged.
export type UpdateMarkInput = Partial<
  Omit<Mark, "id" | "name" | "created_at" | "updated_at">
> & { name?: string | null }

export type WalletHistoryPage = {
  events: KarmaEvent[]
  nextCursor: string | null
}

// One newly granted badge from `check_achievements()`. `karmaGranted` is what
// the ledger actually received at unlock time (0 for reward-less badges),
// never the catalog's current value.
export type AchievementUnlockResult = {
  slug: string
  karmaGranted: number
}

// The row `pull_ceremony` returns on the pull that landed (#1308, spec §3.4):
// the karma the stack's completion paid, 0 while its catalog row is unpriced
// or inactive.
export type CeremonyPull = {
  karmaGranted: number
}

/** `pull_ceremony` raised `not_ready`: before the offer, or no completion at all. */
export class CeremonyNotReadyError extends Error {
  constructor(stack: CeremonyStack) {
    super(`pull_ceremony(${stack}) is not ready`)
    this.name = "CeremonyNotReadyError"
  }
}

// ---------------------------------------------------------------------------
// Connections (M49) — operation results for the definer-RPC wire contract.
// See docs/superpowers/specs/2026-07-29-mutual-connections-design.md.
// ---------------------------------------------------------------------------

// The caller's live multi-use invite. The client composes the share URL
// (`${origin}/invite/<token>`) — the server returns only the token (D11).
export type ConnectionInvite = {
  token: string
  expiresAt: string
  createdAt: string
}

// Accept is idempotent: a repeat accept SUCCEEDS with `alreadyConnected: true`
// (re-scans and retries are the normal case for a multi-use QR, D5).
export type AcceptConnectionInviteResult = {
  connectionId: string
  alreadyConnected: boolean
  connectedAt: string
  peer: ConnectionPeer
}

export type SaveMomentOptions = { reload?: boolean }

// ---------------------------------------------------------------------------
// DataProvider interface — implemented by SupabaseProvider.
// All mutation methods return Promises to match async Supabase calls.
// ---------------------------------------------------------------------------

export interface DataProvider {
  getStore(): Store
  loadFromSupabase(): Promise<Store>
  reset(): Promise<Store>

  getWallet(): Promise<WalletSnapshot>
  getWalletHistory(cursor?: string, limit?: number): Promise<WalletHistoryPage>
  spendKarma(amount: number, reason: "purchase", refId?: string): Promise<string>

  getPebblesCount(): Promise<number>
  getKarma(): Promise<number>
  getBounce(): Promise<number>

  // Profile dashboard reads (on-demand, not part of the eager store):
  // ripple level/activity from v_ripple, and days-practiced + 28-day
  // assiduity from the get_profile_engagement RPC.
  getRipple(): Promise<RippleSummary>
  getProfileEngagement(tz: string): Promise<ProfileEngagement>

  // Achievements (on-demand, not part of the eager store): the full public
  // catalog including inactive rows (clients decide what to render), the
  // caller's unlock ledger, and the idempotent evaluation RPC — it inserts
  // whatever the caller now qualifies for and returns only what it NEWLY
  // granted (empty array = nothing new).
  getAchievements(): Promise<Achievement[]>
  getAchievementUnlocks(): Promise<AchievementUnlock[]>
  checkAchievements(): Promise<AchievementUnlockResult[]>

  // The achievements page (#1308): one read serves the page and its five
  // sheets. It returns the raw body, so the page caches exactly what the
  // server sent and decodes it in one place (`decodeAchievementsPage`). The
  // signal cancels a read the page no longer wants.
  getAchievementsPayload(tz: string, signal?: AbortSignal): Promise<unknown>
  /** Records that a card's sheet was opened, for its "new" marks (D10). */
  markAchievementsSeen(card: AchievementCard): Promise<void>
  /**
   * Pulls a completed set's ceremony (D9). Null when no row came back (already
   * pulled, perhaps by this very call whose first answer was lost): never a
   * success on its own. Throws `CeremonyNotReadyError` on `not_ready`.
   */
  pullCeremony(stack: CeremonyStack, tz: string): Promise<CeremonyPull | null>

  // Home (#1384, spec D10–D14): the current month as week columns, the
  // finished months' wraps and their unfolding, the About guides, and the
  // first five's claim. Decoded in lib/data/home-payloads.
  /** `path_month_wrap(p_month, p_tz)`, `p_month` as `YYYY-MM-01`. Null when the body has no month. */
  getHomeMonth(month: string, tz: string): Promise<HomeMonth | null>
  /** `home_wraps(p_tz)`: finished months with a pebble, newest first. */
  getHomeWraps(tz: string): Promise<HomeWrap[]>
  /** `reveal_wrap(p_month, p_tz)`: unfolds a month once. */
  revealWrap(month: string, tz: string): Promise<void>
  /** The published guides by `sort_order`, in the reader's language. */
  getGuides(locale: "en" | "fr"): Promise<Guide[]>
  /** The published `settings_links` rows, raw: decoded by `decodeSettingsLinks`. */
  getSettingsLinks(): Promise<unknown>
  /** `claim_blue_pebble()`: the granted row, or null when nothing was granted. */
  claimBluePebble(): Promise<AchievementUnlockResult | null>

  // Moments (#1050): the four definer RPCs, called directly, one per user
  // action (R5). Each returns once its RPC succeeded, then reloads the store
  // best-effort: a failed reload is logged and leaves the store stale, and the
  // write still counts (retrying a `save_moment` create would duplicate the
  // moment). A refused save or completion throws a `MomentWriteError`.
  /**
   * Creates (no id) or edits a moment; returns the moment id. `reload: false`
   * leaves the store as it is, for a caller that saves several and then calls
   * `reload` once.
   */
  saveMoment(payload: SaveMomentPayload, options?: SaveMomentOptions): Promise<string>
  /** Reads the store again. A failure is logged and leaves it stale. */
  reload(): Promise<void>
  /** Creates or updates the caller's pebble on a moment; returns the pebble id. */
  completePebble(payload: CompletePebblePayload): Promise<string>
  /**
   * `set_moment_souls`: replaces who was there, whole; `[]` clears it. The
   * pebble's copy follows. The store is patched at once, then reloaded when
   * the moment has a pebble, for its karma. A refusal throws a
   * `MomentWriteError`; a failed reload does not.
   */
  setMomentSouls(momentId: string, soulIds: readonly string[]): Promise<void>
  /**
   * The karma one pebble has earned the caller so far: the sum of its
   * `karma_events` (`ref_id` = the pebble id). Null when the read fails.
   */
  pebbleKarma(pebbleId: string): Promise<number | null>
  /** `set_moment_audience`: replaces who sees the moment, whole. */
  setMomentAudience(momentId: string, sharing: MomentSharing): Promise<void>
  /** The moment's sharing read afresh from the server; null when it is gone or unknown. */
  readMomentSharing(momentId: string): Promise<MomentSharing | null>
  /** The same read, bounded, and the store follows. Throws when it fails, or when the moment is gone. */
  refreshMomentSharing(momentId: string): Promise<MomentSharing>
  /**
   * `sharing_suggestions`: the caller's connection ids, best guess first. A null
   * `momentId` is a moment not saved yet. Throws when the call fails.
   */
  sharingSuggestions(momentId: string | null): Promise<string[]>
  /** Deletes the moment, its pebbles, snaps and voice note, then removes their files best-effort. */
  deleteMoment(momentId: string): Promise<void>
  /** Deletes the pebble only, keyed by the PEBBLE id; the moment stays, bare. */
  deletePebble(pebbleId: string): Promise<void>
  /**
   * Removes the files of snaps no row holds any more (a photo an edit detached,
   * an upload a cancel discarded), best-effort: a failure is logged, never thrown.
   */
  removeSnapFiles(storagePaths: string[]): Promise<void>

  // Snap media: upload processes the file client-side (mirrors iOS
  // ImagePipeline) and writes original + thumb JPEGs to `pebbles-media`. The
  // returned `PebbleSnap` is what a `save_moment` payload carries in `snaps`.
  // A photo is detached by saving the moment without it (R6), never by a
  // separate call.
  // `snapId` is reused by a retry, and a file that is already there counts as
  // uploaded (`lib/record/keep-photo.ts`).
  uploadSnap(file: File, snapId?: string): Promise<PebbleSnap>
  /** The moment that holds this snap, or null. Throws when the read fails. */
  findMomentBySnap(snapId: string): Promise<string | null>

  // Voice notes (#1727): owner-only files in the private `pebbles-voice` bucket.
  /**
   * Uploads a prepared recording. `voiceId` is reused by a retry, and a file that
   * is already there counts as uploaded, as for a snap.
   */
  uploadVoice(blob: Blob, voiceId: string): Promise<{ id: string; storage_path: string }>
  /** The moment that holds this voice, or null. Throws when the read fails. */
  findMomentByVoice(voiceId: string): Promise<string | null>
  /**
   * The moment that holds this voice now, read afresh, and whether it holds
   * nothing else; null when none does. Throws when the read fails.
   */
  findVoiceHolder(voiceId: string): Promise<VoiceHolder | null>
  /**
   * Removes the recording sent under this id, best-effort: a failure is logged,
   * never thrown. The bucket keeps a file a voice note uses, so nothing is read first.
   */
  removeVoiceFile(voiceId: string): Promise<void>
  /** A short-lived URL for the recording, asked for on Play rather than at load. */
  signVoice(storagePath: string): Promise<string>
  /**
   * Drops the moment's voice note, then removes its file best-effort. The row
   * goes first: the bucket silently keeps a file a row still names. A refused
   * save throws a `MomentWriteError` and keeps the file.
   */
  removeVoice(moment: Moment): Promise<void>

  // Connections (M49): definer-RPC-only — every write is multi-table validated
  // logic (accept touches invites, blocks and connections), so there are no
  // direct table writes on any surface. Reads return display projections
  // (name + glyph geometry), never a profiles row. Error slugs
  // (invite_not_found, invite_expired, cannot_accept_own_invite, not_found)
  // arrive as substrings of the thrown message — match with `.includes` on the
  // lowercased message. None of these touch karma (D9).
  listConnections(): Promise<Connection[]>
  /**
   * One page of the moments a connection shares with the viewer, newest first,
   * after `after` when given. Null when the connection id does not exist or is
   * not the viewer's (indistinguishable by design).
   */
  listConnectionMoments(
    connectionId: string,
    after?: Pick<ConnectionMoment, "id" | "happened_at">,
  ): Promise<ConnectionMomentsPage | null>
  /** Returns the live invite; `rotate` revokes it and mints a fresh one. */
  createConnectionInvite(rotate?: boolean): Promise<ConnectionInvite>
  acceptConnectionInvite(token: string): Promise<AcceptConnectionInviteResult>
  /** Severs for both sides, and unlinks the person it was; `block` additionally blocks the removed peer. */
  removeConnection(id: string, block?: boolean): Promise<void>
  /** Files a report on what someone else shows (#840). */
  report(target: ReportTarget, reason: ReportReason, detail: string): Promise<void>

  listSouls(): Promise<Soul[]>
  getSoul(id: string): Promise<Soul | undefined>
  createSoul(input: CreateSoulInput): Promise<Soul>
  updateSoul(id: string, input: UpdateSoulInput): Promise<Soul>
  deleteSoul(id: string): Promise<void>
  /**
   * `link_soul`: this person is this connection, or none with null. Shares
   * nothing, withdraws nothing. A refusal throws a `MomentWriteError`.
   */
  linkSoul(soulId: string, connectionId: string | null): Promise<void>

  listCollections(): Promise<Collection[]>
  getCollection(id: string): Promise<Collection | undefined>
  createCollection(input: CreateCollectionInput): Promise<Collection>
  updateCollection(id: string, input: UpdateCollectionInput): Promise<Collection>
  deleteCollection(id: string): Promise<void>

  listMarks(): Promise<Mark[]>
  getMark(id: string): Promise<Mark | undefined>
  createMark(input: CreateMarkInput): Promise<Mark>
  updateMark(id: string, input: UpdateMarkInput): Promise<Mark>
  deleteMark(id: string): Promise<void>

  listMarketGlyphs(): Promise<MarketGlyph[]>     // approved, others' glyphs, + caller flags
  listFavouriteGlyphs(): Promise<MarketGlyph[]>  // entitled ∪ favourited
  getMySubmissions(): Promise<GlyphSubmission[]> // caller's submissions (status badges)
  submitGlyph(glyphId: string): Promise<GlyphSubmission>
  buyGlyph(glyphId: string): Promise<{ entitlementId: string; karma: number }>
  setFavourite(glyphId: string, favourite: boolean): Promise<void>
}

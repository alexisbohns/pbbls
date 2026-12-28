import { reportCall, type ReportReason, type ReportTarget } from "@/lib/data/content-report"
import type { SupabaseClient } from "@supabase/supabase-js"
import {
  EMPTY_STORE,
  type DataProvider,
  type Store,
  type CreateSoulInput,
  type UpdateSoulInput,
  type CreateCollectionInput,
  type UpdateCollectionInput,
  type CreateMarkInput,
  type UpdateMarkInput,
  type WalletHistoryPage,
  type ConnectionInvite,
  type AcceptConnectionInviteResult,
  type AchievementUnlockResult,
  type CeremonyPull,
  type SaveMomentOptions,
  CeremonyNotReadyError,
} from "@/lib/data/data-provider"
import type {
  Moment,
  PebbleSnap,
  Soul,
  Collection,
  Connection,
  Mark,
  MarketGlyph,
  GlyphSubmission,
  KarmaEvent,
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
import { unlockResultsFrom } from "@/lib/data/achievement-results"
import { ceremonyPullFrom } from "@/lib/data/achievements-payload"
import { decodeClaim, decodeGuides, decodeHomeMonth, decodeHomeWraps } from "@/lib/data/home-payloads"
import { withTimeout } from "@/lib/utils/with-timeout"
import { toConnectionPeer } from "@/lib/data/invite-api"
import { DEFAULT_GLYPH_ID } from "@/lib/config/glyphs"
import {
  snapOriginalPath,
  snapThumbPath,
  sortedSnaps,
} from "@/lib/data/pebble-row"
import {
  compareMomentsNewestFirst,
  deleteMomentPaths,
  momentFromViewRow,
} from "@/lib/data/moment-row"
import { deleteMomentVoicePaths, rowHoldsOnlyVoice } from "@/lib/data/voice-row"
import type { VoiceHolder } from "@/lib/voice/lost-save"
import { VOICE_FILE_TYPE } from "@/lib/voice/repackage"
import {
  momentAudienceParams,
  momentSharingFromRow,
  sameSharing,
} from "@/lib/data/moment-sharing"
import { connectionMomentFromRpc } from "@/lib/data/shared-moment-row"
import { collectionFromRow, collectionInsertRow, collectionUpdateRow } from "@/lib/data/collection-row"
import { processPebbleImage } from "@/lib/utils/process-pebble-image"
import { MomentWriteError, SharingUnconfirmedError, isRefusal } from "@/lib/data/moment-write-error"
import { decodeProfileEngagement } from "@/lib/data/profile-engagement"
import { removeVoicePayload, type CompletePebblePayload, type SaveMomentPayload } from "@/lib/data/moment-payloads"

const PEBBLE_MEDIA_BUCKET = "pebbles-media"
const SNAP_URL_TTL_SECONDS = 3600
const SHARED_PHOTO_URL_TTL_SECONDS = 300
const VOICE_BUCKET = "pebbles-voice"
const VOICE_URL_TTL_SECONDS = 3600
const VOICE_SAVE_TIMEOUT_MS = 10000
const SHARED_MOMENTS_PAGE = 30

export class SupabaseProvider implements DataProvider {
  private store: Store
  private readonly userId: string
  private readonly supabase: SupabaseClient

  constructor(userId: string, supabase: SupabaseClient) {
    this.userId = userId
    this.supabase = supabase
    this.store = EMPTY_STORE
  }

  getStore(): Store {
    return this.store
  }

  private mutate(store: Store): void {
    this.store = store
  }

  private unwrap<T>(result: { data: T; error: unknown }): T {
    if (result.error) {
      const err = result.error as { message?: string }
      throw new Error(err.message ?? "Supabase request failed")
    }
    return result.data
  }

  // ---------------------------------------------------------------------------
  // Load all data from Supabase
  // ---------------------------------------------------------------------------

  async loadFromSupabase(): Promise<Store> {
    const [
      momentsRes,
      soulsRes,
      collectionsRes,
      collectionPebblesRes,
      glyphsRes,
      entitledRes,
      karmaRes,
      bounceRes,
    ] = await Promise.all([
      // The user_id filter is load-bearing: moments_select also opens the
      // connections' moments, which are not this user's path.
      this.supabase
        .from("v_moments_full")
        .select("id, user_id, name, description, happened_at, created_at, updated_at, snaps, pebble, voice, audience, audience_connection_ids, photos_shared, souls")
        .eq("user_id", this.userId),
      this.supabase.from("souls").select("*").eq("user_id", this.userId),
      this.supabase.from("collections").select("*").eq("user_id", this.userId),
      this.supabase.from("collection_pebbles").select("*, collections!inner(user_id)").eq("collections.user_id", this.userId),
      this.supabase.from("glyphs").select("*").eq("user_id", this.userId),
      this.supabase.from("v_glyph_market").select("*").eq("owned", true),
      this.supabase.from("v_karma_summary").select("*").eq("user_id", this.userId).maybeSingle(),
      this.supabase.from("v_bounce").select("*").eq("user_id", this.userId).maybeSingle(),
    ])

    if (momentsRes.error) throw new Error(`Failed to load moments: ${momentsRes.error.message}`)
    if (soulsRes.error) throw new Error(`Failed to load souls: ${soulsRes.error.message}`)
    if (collectionsRes.error) throw new Error(`Failed to load collections: ${collectionsRes.error.message}`)
    if (glyphsRes.error) throw new Error(`Failed to load glyphs: ${glyphsRes.error.message}`)
    if (entitledRes.error) throw new Error(`Failed to load entitled glyphs: ${entitledRes.error.message}`)

    // Snaps are stored in the private `pebbles-media` bucket as
    // `{storage_path}/original.jpg` (+ `…/thumb.jpg`); the view only carries
    // the prefix. Collect every original.jpg path across all moments, mint
    // signed URLs in a single round-trip (mirrors iOS's 1 h TTL in
    // PebbleSnapRepository), and hand the resulting URLs back to each moment
    // in `sort_order`.
    const momentRows: Record<string, unknown>[] = momentsRes.data ?? []
    const snapSets: PebbleSnap[][] = []
    for (const r of momentRows) {
      const snaps = sortedSnaps(r.snaps)
      if (snaps.length > 0) snapSets.push(snaps)
    }

    // Every original, plus the first snap's thumb: the Spine's card probes the
    // thumb for the photo's ratio. One batch either way.
    const signPaths: string[] = []
    for (const snaps of snapSets) {
      for (const s of snaps) signPaths.push(snapOriginalPath(s))
      const first = snaps[0]
      if (first) signPaths.push(snapThumbPath(first))
    }

    const signedUrlByPath = new Map<string, string>()
    if (signPaths.length > 0) {
      const { data, error } = await this.supabase.storage
        .from(PEBBLE_MEDIA_BUCKET)
        .createSignedUrls(signPaths, SNAP_URL_TTL_SECONDS)
      if (error) {
        console.warn("[moments] failed to sign snap URLs", error)
      } else {
        for (const entry of data ?? []) {
          if (entry.signedUrl && entry.path) {
            signedUrlByPath.set(entry.path, entry.signedUrl)
          }
        }
      }
    }

    const moments: Moment[] = momentRows
      .map((row) => momentFromViewRow(row, signedUrlByPath))
      .sort(compareMomentsNewestFirst)

    const souls: Soul[] = (soulsRes.data ?? []).map((row: Record<string, unknown>) => ({
      id: row.id as string,
      name: row.name as string,
      glyph_id: row.glyph_id as string,
      connection_id: (row.connection_id as string | null) ?? null,
      created_at: row.created_at as string,
      updated_at: row.updated_at as string,
    }))

    const cpMap = new Map<string, string[]>()
    for (const row of collectionPebblesRes.data ?? []) {
      const cid = (row as Record<string, string>).collection_id
      const pid = (row as Record<string, string>).pebble_id
      const arr = cpMap.get(cid) ?? []
      arr.push(pid)
      cpMap.set(cid, arr)
    }

    const collections: Collection[] = (collectionsRes.data ?? []).map((row: Record<string, unknown>) =>
      collectionFromRow(row, cpMap.get(row.id as string) ?? []),
    )

    const marks: Mark[] = (glyphsRes.data ?? []).map((row: Record<string, unknown>) => ({
      id: row.id as string,
      name: (row.name as string) ?? undefined,
      strokes: row.strokes as Mark["strokes"],
      viewBox: row.view_box as string,
      created_at: row.created_at as string,
      updated_at: row.updated_at as string,
    }))

    const entitledMarks: Mark[] = (entitledRes.data ?? []).map((row) =>
      this.rowToMark(row as Record<string, unknown>),
    )

    const karma = (karmaRes.data as Record<string, unknown>)?.total_karma as number ?? 0
    const pebblesCount = (karmaRes.data as Record<string, unknown>)?.pebbles_count as number ?? 0
    const bounce = (bounceRes.data as Record<string, unknown>)?.bounce_level as number ?? 0

    const newStore: Store = {
      moments,
      souls,
      collections,
      marks,
      entitledMarks,
      pebbles_count: pebblesCount,
      karma,
      karma_log: [],
      bounce,
      bounce_window: [],
    }

    this.mutate(newStore)
    return newStore
  }

  async reset(): Promise<Store> {
    this.mutate(EMPTY_STORE)
    return EMPTY_STORE
  }

  // ---------------------------------------------------------------------------
  // Read helpers
  // ---------------------------------------------------------------------------

  async getPebblesCount(): Promise<number> { return this.store.pebbles_count }
  async getKarma(): Promise<number> { return this.store.karma }
  async getBounce(): Promise<number> { return this.store.bounce }

  // ---------------------------------------------------------------------------
  // Profile dashboard reads — ripple summary (v_ripple) and engagement stats
  // (get_profile_engagement RPC). Both are scoped to the caller by RLS.
  // ---------------------------------------------------------------------------

  async getRipple(): Promise<RippleSummary> {
    const { data } = await this.supabase
      .from("v_ripple")
      .select("ripple_level, active_today, pebbles_28d")
      .eq("user_id", this.userId)
      .maybeSingle()
    return {
      level: (data?.ripple_level as number) ?? 0,
      activeToday: (data?.active_today as boolean) ?? false,
      pebbles28d: (data?.pebbles_28d as number) ?? 0,
    }
  }

  async getProfileEngagement(tz: string): Promise<ProfileEngagement> {
    // The RPC `returns table(...)`, so PostgREST yields an array of rows.
    const { data, error } = await this.supabase.rpc("get_profile_engagement", {
      p_tz: tz,
    })
    if (error) throw new Error(`getProfileEngagement failed: ${error.message}`)
    return decodeProfileEngagement(data)
  }

  // ---------------------------------------------------------------------------
  // Achievements (M48) — public catalog, owner-scoped unlock ledger, and the
  // idempotent check_achievements() evaluation RPC.
  // ---------------------------------------------------------------------------

  async getAchievements(): Promise<Achievement[]> {
    const { data, error } = await this.supabase
      .from("achievements")
      .select("*")
      .order("sort_order", { ascending: true })
    if (error) throw new Error(`getAchievements failed: ${error.message}`)
    return (data ?? []).map((row) => {
      const r = row as Record<string, unknown>
      return {
        id: r.id as string,
        slug: r.slug as string,
        // Unchecked: the catalog's CHECK allows families the union does not
        // list yet (see `AchievementFamily`), so consumers fall back.
        family: r.family as Achievement["family"],
        threshold: (r.threshold as number | null) ?? null,
        emotionId: (r.emotion_id as string | null) ?? null,
        domainId: (r.domain_id as string | null) ?? null,
        sortOrder: r.sort_order as number,
        glyphId: (r.glyph_id as string | null) ?? null,
        karmaReward: (r.karma_reward as number) ?? 0,
        isActive: Boolean(r.is_active),
        titleEn: (r.title_en as string | null) ?? null,
        titleFr: (r.title_fr as string | null) ?? null,
        descriptionEn: (r.description_en as string | null) ?? null,
        descriptionFr: (r.description_fr as string | null) ?? null,
      }
    })
  }

  async getAchievementUnlocks(): Promise<AchievementUnlock[]> {
    const { data, error } = await this.supabase
      .from("achievement_unlocks")
      .select("achievement_id, unlocked_at")
      .eq("user_id", this.userId)
    if (error) throw new Error(`getAchievementUnlocks failed: ${error.message}`)
    return (data ?? []).map((row) => {
      const r = row as Record<string, unknown>
      return {
        achievementId: r.achievement_id as string,
        unlockedAt: r.unlocked_at as string,
      }
    })
  }

  async checkAchievements(): Promise<AchievementUnlockResult[]> {
    // The RPC `returns table(...)`, so PostgREST yields an array of rows —
    // empty when nothing newly unlocked. Under a timeout: the achievements
    // page awaits it before its read, and a hung check must not hold that up.
    const { data, error } = await withTimeout(this.supabase.rpc("check_achievements"), 10000, "check_achievements")
    if (error) throw new Error(`check_achievements failed: ${error.message}`)
    return unlockResultsFrom(data)
  }

  // ---------------------------------------------------------------------------
  // The achievements page (#1308) — get_achievements, mark_achievements_seen,
  // pull_ceremony (spec 2026-10-29 §3.3, §3.4).
  // ---------------------------------------------------------------------------

  async getAchievementsPayload(tz: string, signal?: AbortSignal): Promise<unknown> {
    const call = this.supabase.rpc("get_achievements", { p_tz: tz })
    const { data, error } = await withTimeout(signal ? call.abortSignal(signal) : call, 10000, "get_achievements")
    if (error) throw new Error(`get_achievements failed: ${error.message}`)
    return data
  }

  async markAchievementsSeen(card: AchievementCard): Promise<void> {
    const { error } = await withTimeout(
      this.supabase.rpc("mark_achievements_seen", { p_card: card }),
      10000,
      "mark_achievements_seen",
    )
    if (error) throw new Error(`mark_achievements_seen failed: ${error.message}`)
  }

  async pullCeremony(stack: CeremonyStack, tz: string): Promise<CeremonyPull | null> {
    const { data, error } = await withTimeout(
      this.supabase.rpc("pull_ceremony", { p_stack: stack, p_tz: tz }),
      10000,
      "pull_ceremony",
    )
    if (error) {
      // The RPC's `raise exception 'not_ready' using errcode = 'P0001'`, exactly.
      if (error.code === "P0001" && error.message === "not_ready") throw new CeremonyNotReadyError(stack)
      throw new Error(`pull_ceremony failed: ${error.message}`)
    }
    return ceremonyPullFrom(data)
  }

  // ---------------------------------------------------------------------------
  // Home (#1384, spec D10–D14): reads and the two writes it makes. Bodies are
  // decoded tolerantly in lib/data/home-payloads.
  // ---------------------------------------------------------------------------

  async getHomeMonth(month: string, tz: string): Promise<HomeMonth | null> {
    const { data, error } = await withTimeout(
      this.supabase.rpc("path_month_wrap", { p_month: month, p_tz: tz }),
      10000,
      "path_month_wrap",
    )
    if (error) throw new Error(`path_month_wrap failed: ${error.message}`)
    return decodeHomeMonth(data)
  }

  async getHomeWraps(tz: string): Promise<HomeWrap[]> {
    const { data, error } = await withTimeout(this.supabase.rpc("home_wraps", { p_tz: tz }), 10000, "home_wraps")
    if (error) throw new Error(`home_wraps failed: ${error.message}`)
    return decodeHomeWraps(data)
  }

  async revealWrap(month: string, tz: string): Promise<void> {
    const { error } = await withTimeout(
      this.supabase.rpc("reveal_wrap", { p_month: month, p_tz: tz }),
      10000,
      "reveal_wrap",
    )
    if (error) throw new Error(`reveal_wrap failed: ${error.message}`)
  }

  async getSettingsLinks(): Promise<unknown> {
    // A single-table read (AGENTS.md: no RPC needed); RLS hides unpublished rows too.
    const { data, error } = await withTimeout(
      this.supabase
        .from("settings_links")
        .select("key, section, sort_order, title_en, title_fr, url")
        .eq("published", true)
        .order("section")
        .order("sort_order"),
      10000,
      "settings_links",
    )
    if (error) throw new Error(`settings_links failed: ${error.message}`)
    return data
  }

  async getGuides(locale: "en" | "fr"): Promise<Guide[]> {
    // A single-table read (AGENTS.md: no RPC needed); RLS hides unpublished rows too.
    const { data, error } = await withTimeout(
      this.supabase
        .from("guides")
        .select("slug, illustration, sort_order, title_en, title_fr, summary_en, summary_fr, body_md_en, body_md_fr")
        .eq("published", true)
        .order("sort_order"),
      10000,
      "guides",
    )
    if (error) throw new Error(`guides failed: ${error.message}`)
    return decodeGuides(data, locale)
  }

  async claimBluePebble(): Promise<AchievementUnlockResult | null> {
    const { data, error } = await withTimeout(this.supabase.rpc("claim_blue_pebble"), 10000, "claim_blue_pebble")
    if (error) throw new Error(`claim_blue_pebble failed: ${error.message}`)
    return decodeClaim(data)
  }

  // ---------------------------------------------------------------------------
  // Wallet — read summary + on-demand paginated history, and spend via RPC.
  // ---------------------------------------------------------------------------

  async getWallet(): Promise<WalletSnapshot> {
    const { data } = await this.supabase
      .from("v_wallet_summary")
      .select("*")
      .eq("user_id", this.userId)
      .maybeSingle()
    return {
      balance: (data?.balance as number) ?? 0,
      totalEarned: (data?.total_earned as number) ?? 0,
      totalSpent: (data?.total_spent as number) ?? 0,
    }
  }

  async getWalletHistory(cursor?: string, limit = 20): Promise<WalletHistoryPage> {
    let query = this.supabase
      .from("karma_events")
      .select("id, type, delta, reason, ref_id, created_at")
      .eq("user_id", this.userId)
      .order("created_at", { ascending: false })
      .order("id", { ascending: false })
      .limit(limit + 1)
    if (cursor) {
      // Composite keyset cursor "<created_at>|<id>": fetch rows strictly before
      // (created_at, id) under the (desc, desc) ordering, so same-timestamp rows
      // straddling a page boundary are not dropped.
      const sep = cursor.lastIndexOf("|")
      const ts = cursor.slice(0, sep)
      const id = cursor.slice(sep + 1)
      query = query.or(`created_at.lt.${ts},and(created_at.eq.${ts},id.lt.${id})`)
    }
    const { data, error } = await query
    if (error) throw new Error(`getWalletHistory failed: ${error.message}`)
    // `as KarmaEvent[]` is load-bearing: PostgREST types `type`/`reason` as plain
    // strings; the karma_events CHECK constraints are what make this cast sound.
    const rows = (data ?? []) as KarmaEvent[]
    const hasMore = rows.length > limit
    const events = hasMore ? rows.slice(0, limit) : rows
    const last = events[events.length - 1]
    const nextCursor = hasMore && last ? `${last.created_at}|${last.id}` : null
    return { events, nextCursor }
  }

  async spendKarma(amount: number, reason: "purchase", refId?: string): Promise<string> {
    const { data, error } = await this.supabase.rpc("spend_karma", {
      p_amount: amount,
      p_reason: reason,
      p_ref_id: refId ?? null,
    })
    if (error) throw new Error(`spend_karma failed: ${error.message}`)
    return data as string
  }
  async listSouls(): Promise<Soul[]> { return this.store.souls }
  async getSoul(id: string): Promise<Soul | undefined> { return this.store.souls.find((s) => s.id === id) }
  async listCollections(): Promise<Collection[]> { return this.store.collections }
  async getCollection(id: string): Promise<Collection | undefined> { return this.store.collections.find((c) => c.id === id) }
  async listMarks(): Promise<Mark[]> { return this.store.marks }
  async getMark(id: string): Promise<Mark | undefined> { return this.store.marks.find((m) => m.id === id) }

  // ---------------------------------------------------------------------------
  // Snap media — mirror of iOS PebbleSnapRepository.uploadProcessed.
  // ---------------------------------------------------------------------------

  async uploadSnap(file: File, id: string = crypto.randomUUID()): Promise<PebbleSnap> {
    const processed = await processPebbleImage(file)
    const snapId = id.toLowerCase()
    const storagePath = `${this.userId}/${snapId}`
    const bucket = this.supabase.storage.from(PEBBLE_MEDIA_BUCKET)
    const options = { contentType: "image/jpeg", upsert: false }
    const [originalRes, thumbRes] = await Promise.all([
      bucket.upload(`${storagePath}/original.jpg`, processed.original, options),
      bucket.upload(`${storagePath}/thumb.jpg`, processed.thumb, options),
    ])
    // "409" means an earlier attempt already wrote this file.
    if (originalRes.error && originalRes.error.statusCode !== "409") {
      throw new Error(`Snap original upload failed: ${originalRes.error.message}`)
    }
    if (thumbRes.error && thumbRes.error.statusCode !== "409") {
      throw new Error(`Snap thumb upload failed: ${thumbRes.error.message}`)
    }
    return { id: snapId, storage_path: storagePath, sort_order: 0 }
  }

  async findMomentBySnap(snapId: string): Promise<string | null> {
    const { data, error } = await this.supabase.from("snaps").select("moment_id").eq("id", snapId).maybeSingle()
    if (error) throw new Error(`snaps read failed: ${error.message}`)
    return (data as { moment_id: string } | null)?.moment_id ?? null
  }

  // ---------------------------------------------------------------------------
  // Voice notes (#1727). Signed one at a time, when someone presses Play.
  // ---------------------------------------------------------------------------

  /** The server takes this path only, in lowercase. */
  private voicePath(voiceId: string): string {
    return `${this.userId}/${voiceId}/voice.m4a`.toLowerCase()
  }

  async uploadVoice(blob: Blob, voiceId: string): Promise<{ id: string; storage_path: string }> {
    const id = voiceId.toLowerCase()
    const storagePath = this.voicePath(id)
    // The bucket refuses the type with its codec. The client sends the blob's own type, not the option's.
    const file = new Blob([blob], { type: VOICE_FILE_TYPE })
    const { error } = await this.supabase.storage
      .from(VOICE_BUCKET)
      .upload(storagePath, file, { contentType: VOICE_FILE_TYPE, upsert: false })
    // "409" means an earlier attempt already wrote this file.
    if (error && error.statusCode !== "409") throw new Error(`Voice upload failed: ${error.message}`)
    return { id, storage_path: storagePath }
  }

  async findMomentByVoice(voiceId: string): Promise<string | null> {
    const { data, error } = await withTimeout(
      this.supabase.from("voice_notes").select("moment_id").eq("id", voiceId.toLowerCase()).maybeSingle(),
      10000,
      "find a voice's moment",
    )
    if (error) throw new Error(`voice_notes read failed: ${error.message}`)
    return (data as { moment_id: string } | null)?.moment_id ?? null
  }

  async findVoiceHolder(voiceId: string): Promise<VoiceHolder | null> {
    const momentId = await this.findMomentByVoice(voiceId)
    if (!momentId) return null
    const { data, error } = await withTimeout(
      this.supabase
        .from("v_moments_full")
        .select("name, description, snaps, pebble, voice, souls")
        .eq("id", momentId)
        .eq("user_id", this.userId)
        .maybeSingle(),
      10000,
      "read a voice's moment",
    )
    if (error) throw new Error(`v_moments_full read failed: ${error.message}`)
    const row = data as Record<string, unknown> | null
    // Replaced between the two reads.
    if (!row || (row.voice as { id?: unknown } | null)?.id !== voiceId.toLowerCase()) return null
    return { momentId, onlyVoice: rowHoldsOnlyVoice(row) }
  }

  async signVoice(storagePath: string): Promise<string> {
    const { data, error } = await withTimeout(
      this.supabase.storage.from(VOICE_BUCKET).createSignedUrl(storagePath, VOICE_URL_TTL_SECONDS),
      10000,
      "sign voice URL",
    )
    if (error) {
      console.warn("[moments] failed to sign the voice URL", error)
      throw new Error(`Voice signing failed: ${error.message}`)
    }
    return data.signedUrl
  }

  async removeVoice(moment: Moment): Promise<void> {
    await this.saveMoment(removeVoicePayload(moment.id))
    if (moment.voice) await this.removeVoiceFiles([moment.voice.storage_path])
  }

  async removeVoiceFile(voiceId: string): Promise<void> {
    try {
      await this.removeVoiceFiles([this.voicePath(voiceId)])
    } catch (err) {
      console.warn("[moments] voice file cleanup failed (orphan sweep is the backstop)", err)
    }
  }

  /** Only once no row names them: the bucket silently keeps a file a row still does. */
  private async removeVoiceFiles(paths: string[]): Promise<void> {
    if (paths.length === 0) return
    const { error } = await this.supabase.storage.from(VOICE_BUCKET).remove(paths)
    if (error) console.warn("[moments] voice file cleanup failed (orphan sweep is the backstop)", error)
  }

  // ---------------------------------------------------------------------------
  // Connections (M49) — definer-RPC-only, no direct table access: every write
  // is multi-table validated logic (accept touches invites, blocks and
  // connections), and cross-user reads are display projections, never a
  // profiles row. Deliberately outside the eager store (their own surface,
  // refreshed on screen open — no realtime). Error slugs (invite_not_found,
  // invite_expired, cannot_accept_own_invite, not_found) survive as substrings
  // of the thrown message for callers to `.includes`-match. Zero karma (D9).
  // ---------------------------------------------------------------------------

  async listConnections(): Promise<Connection[]> {
    // The RPC returns a jsonb array ordered connected_at desc (newest first).
    const { data, error } = await this.supabase.rpc("get_connections")
    if (error) throw new Error(`get_connections failed: ${error.message}`)
    const rows = Array.isArray(data) ? (data as Record<string, unknown>[]) : []
    return rows.map((row) => ({
      id: row.connection_id as string,
      connectedAt: row.connected_at as string,
      peer: toConnectionPeer(row.peer),
    }))
  }

  async listConnectionMoments(
    connectionId: string,
    after?: Pick<ConnectionMoment, "id" | "happened_at">,
  ): Promise<ConnectionMomentsPage | null> {
    const { data, error } = await this.supabase.rpc("list_shared_moments", {
      p_connection_id: connectionId,
      p_limit: SHARED_MOMENTS_PAGE,
      ...(after && { p_before: after.happened_at, p_before_id: after.id }),
    })
    if (error) {
      if (error.message.includes("not_found")) return null
      throw new Error(`list_shared_moments failed: ${error.message}`)
    }

    const raw: unknown[] = Array.isArray(data) ? data : []
    const rows = raw.flatMap((item) => {
      const row = connectionMomentFromRpc(item)
      if (!row) console.warn("[supabase-provider] dropped a shared moment it could not read")
      return row ? [row] : []
    })

    // Someone else's photos: signed for five minutes, and kept out of the
    // one-hour URLs of the store. A signed URL outlives a withdrawn share.
    const signed = new Map<string, string>()
    const paths = rows.flatMap((r) => r.photos.map((p) => p.thumbPath))
    if (paths.length > 0) {
      const { data: urls, error: signError } = await this.supabase.storage
        .from(PEBBLE_MEDIA_BUCKET)
        .createSignedUrls(paths, SHARED_PHOTO_URL_TTL_SECONDS)
      if (signError) console.warn("[supabase-provider] failed to sign shared photos", signError)
      for (const entry of urls ?? []) {
        if (entry.signedUrl && entry.path) signed.set(entry.path, entry.signedUrl)
      }
    }

    return {
      moments: rows.map((moment) => ({
        ...moment,
        photos: moment.photos.map(({ id, authorName, thumbPath }) => ({
          id,
          authorName,
          url: signed.get(thumbPath) ?? null,
        })),
      })),
      // Counted before unreadable items are dropped: they still fill the page.
      hasMore: raw.length === SHARED_MOMENTS_PAGE,
    }
  }

  async createConnectionInvite(rotate = false): Promise<ConnectionInvite> {
    // Returns the live invite if one exists; `p_rotate` revokes it and mints
    // fresh (the entire revocation surface — there is no separate revoke RPC).
    const { data, error } = await this.supabase.rpc("create_connection_invite", {
      p_rotate: rotate,
    })
    if (error) throw new Error(`create_connection_invite failed: ${error.message}`)
    const r = data as { token: string; expires_at: string; created_at: string }
    return { token: r.token, expiresAt: r.expires_at, createdAt: r.created_at }
  }

  async acceptConnectionInvite(token: string): Promise<AcceptConnectionInviteResult> {
    const { data, error } = await this.supabase.rpc("accept_connection_invite", {
      p_token: token,
    })
    if (error) throw new Error(`accept_connection_invite failed: ${error.message}`)
    const r = data as Record<string, unknown>
    return {
      connectionId: r.connection_id as string,
      alreadyConnected: Boolean(r.already_connected),
      connectedAt: r.connected_at as string,
      peer: toConnectionPeer(r.peer),
    }
  }

  async removeConnection(id: string, block = false): Promise<void> {
    const { error } = await this.supabase.rpc("remove_connection", {
      p_connection_id: id,
      p_block: block,
    })
    if (error) throw new Error(`remove_connection failed: ${error.message}`)
    // The server's foreign key clears the link too.
    this.mutate({
      ...this.store,
      souls: this.store.souls.map((s) => (s.connection_id === id ? { ...s, connection_id: null } : s)),
    })
  }

  async report(target: ReportTarget, reason: ReportReason, detail: string): Promise<void> {
    const { fn, args } = reportCall(target, reason, detail)
    const { error } = await this.supabase.rpc(fn, args)
    if (error) throw new Error(`${fn} failed: ${error.message}`)
  }

  // ---------------------------------------------------------------------------
  // Moment writes (#1050) — save_moment / complete_pebble / delete_moment /
  // delete_pebble, no edge function. Reload is not the write: see reloadAfter.
  // ---------------------------------------------------------------------------

  async saveMoment(payload: SaveMomentPayload, { reload = true }: SaveMomentOptions = {}): Promise<string> {
    const withVoice = payload.voice !== undefined || payload.remove_voice !== undefined
    const { data, error } = await (withVoice ? this.sendVoiceSave(payload) : this.supabase.rpc("save_moment", { payload }))
    if (error || typeof data !== "string") {
      console.error("[moments] save_moment failed", error ?? data)
      throw new MomentWriteError("save_moment", error)
    }
    // A moment the store lacks is waited for: its page has nothing to show without it.
    const known = this.store.moments.some((m) => m.id === payload.id)
    if (reload) await this.reloadAfter("save_moment", withVoice && known ? VOICE_SAVE_TIMEOUT_MS : undefined)
    return data
  }

  /**
   * A save that changes a voice can be sent again without a second moment, so it
   * is not waited for without end. Past the limit its answer is lost, as when
   * the network drops: it may have landed.
   */
  private async sendVoiceSave(payload: SaveMomentPayload) {
    const cut = new AbortController()
    const call = this.supabase.rpc("save_moment", { payload }).abortSignal(cut.signal)
    try {
      return await withTimeout(call, VOICE_SAVE_TIMEOUT_MS, "save_moment")
    } catch (err) {
      cut.abort()
      return { data: null, error: { message: err instanceof Error ? err.message : "answer lost" } }
    }
  }

  async reload(): Promise<void> {
    await this.reloadAfter("a batch")
  }

  async completePebble(payload: CompletePebblePayload): Promise<string> {
    const { data, error } = await this.supabase.rpc("complete_pebble", { payload })
    if (error || typeof data !== "string") {
      console.error("[moments] complete_pebble failed", error ?? data)
      throw new MomentWriteError("complete_pebble", error)
    }
    await this.reloadAfter("complete_pebble")
    return data
  }

  async setMomentSouls(momentId: string, soulIds: readonly string[]): Promise<void> {
    const id = momentId.toLowerCase()
    const ids = soulIds.map((s) => s.toLowerCase())
    const { error } = await this.supabase.rpc("set_moment_souls", { p_moment_id: id, p_soul_ids: ids })
    if (error) {
      console.error("[moments] set_moment_souls failed", error)
      throw new MomentWriteError("set_moment_souls", error)
    }
    this.mutate({
      ...this.store,
      moments: this.store.moments.map((m) =>
        m.id === id ? { ...m, soul_ids: ids, pebble: m.pebble && { ...m.pebble, soul_ids: ids } } : m,
      ),
    })
    // A pebble's karma is recomputed by the write; a bare moment earns none.
    if (this.store.moments.some((m) => m.id === id && m.pebble)) await this.reloadAfter("set_moment_souls")
  }

  async setMomentAudience(momentId: string, sharing: MomentSharing): Promise<void> {
    const { error } = await this.supabase.rpc("set_moment_audience", momentAudienceParams(momentId, sharing))
    if (error) {
      console.error("[moments] set_moment_audience failed", error)
      const failure = new MomentWriteError("set_moment_audience", error)
      if (isRefusal(failure)) throw failure
      // The answer was lost: the share may have gone through, so ask what is there now.
      const now = await withTimeout(this.readMomentSharing(momentId), 10000, "read sharing back").catch((err: unknown) => {
        console.warn("[moments] could not read the sharing back", err)
        return null
      })
      if (!now) throw new SharingUnconfirmedError()
      this.patchMomentSharing(momentId, now)
      // Anything else there is no proof of a no: the write may still land.
      if (!sameSharing(now, sharing)) throw new SharingUnconfirmedError()
      return
    }
    this.patchMomentSharing(momentId, sharing)
  }

  private patchMomentSharing(momentId: string, sharing: MomentSharing): void {
    // Patched rather than reloaded: nothing else changed, and a failed reload
    // would leave the page saying someone else can still see it.
    this.mutate({
      ...this.store,
      moments: this.store.moments.map((m) => (m.id === momentId ? { ...m, sharing } : m)),
    })
  }

  async readMomentSharing(momentId: string): Promise<MomentSharing | null> {
    const row = await this.readSharingRow(momentId)
    return row ? momentSharingFromRow(row) : null
  }

  async refreshMomentSharing(momentId: string): Promise<MomentSharing> {
    const row = await withTimeout(this.readSharingRow(momentId), 10000, "read sharing")
    if (!row) throw new MomentWriteError("set_moment_audience", { message: "moment_not_found", code: "P0002" })
    const sharing = momentSharingFromRow(row)
    if (!sharing) throw new MomentWriteError("set_moment_audience", { message: "unknown audience" })
    this.patchMomentSharing(momentId, sharing)
    return sharing
  }

  private async readSharingRow(momentId: string) {
    const { data, error } = await this.supabase
      .from("v_moments_full")
      .select("id, audience, audience_connection_ids, photos_shared")
      .eq("id", momentId)
      .eq("user_id", this.userId)
      .maybeSingle()
    if (error) throw new MomentWriteError("set_moment_audience", error)
    return data
  }

  async sharingSuggestions(momentId: string | null): Promise<string[]> {
    const { data, error } = await this.supabase.rpc("sharing_suggestions", {
      ...(momentId !== null && { p_moment_id: momentId.toLowerCase() }),
    })
    if (error) throw new Error(`sharing_suggestions failed: ${error.message}`)
    return data ?? []
  }

  async pebbleKarma(pebbleId: string): Promise<number | null> {
    const { data, error } = await this.supabase
      .from("karma_events")
      .select("delta")
      .eq("user_id", this.userId)
      .eq("ref_id", pebbleId)
    if (error) {
      console.warn("[moments] pebble karma read failed", error)
      return null
    }
    return (data ?? []).reduce((sum, r) => sum + (typeof r.delta === "number" ? r.delta : 0), 0)
  }

  async deleteMoment(momentId: string): Promise<void> {
    const { data, error } = await this.supabase.rpc("delete_moment", { p_moment_id: momentId })
    if (error) {
      console.error("[moments] delete_moment failed", error)
      throw new Error(`delete_moment failed: ${error.message}`)
    }
    const paths = deleteMomentPaths(data)
    if (paths.length > 0) {
      const { error: rmErr } = await this.supabase.storage
        .from(PEBBLE_MEDIA_BUCKET)
        .remove(paths.flatMap((p) => [`${p}/original.jpg`, `${p}/thumb.jpg`]))
      if (rmErr) console.warn("[moments] snap file cleanup failed (orphan sweep is the backstop)", rmErr)
    }
    await this.removeVoiceFiles(deleteMomentVoicePaths(data))
    await this.reloadAfter("delete_moment")
  }

  async removeSnapFiles(storagePaths: string[]): Promise<void> {
    if (storagePaths.length === 0) return
    const { error } = await this.supabase.storage
      .from(PEBBLE_MEDIA_BUCKET)
      .remove(storagePaths.flatMap((p) => [`${p}/original.jpg`, `${p}/thumb.jpg`]))
    if (error) console.warn("[moments] snap file cleanup failed (orphan sweep is the backstop)", error)
  }

  async deletePebble(pebbleId: string): Promise<void> {
    const result = await this.supabase.rpc("delete_pebble", { p_pebble_id: pebbleId })
    this.unwrap(result)
    await this.reloadAfter("delete_pebble")
  }

  /**
   * Reload after a write that already succeeded. A failure is logged and the
   * store stays stale; it never turns the write into an error, because the
   * caller would retry it (and a `save_moment` create is not idempotent).
   */
  private async reloadAfter(fn: string, limitMs?: number): Promise<void> {
    try {
      const load = this.loadFromSupabase()
      await (limitMs === undefined ? load : withTimeout(load, limitMs, `reload after ${fn}`))
    } catch (err) {
      console.warn(`[moments] reload after ${fn} failed`, err)
    }
  }

  // ---------------------------------------------------------------------------
  // Soul mutations
  // ---------------------------------------------------------------------------

  async createSoul(input: CreateSoulInput): Promise<Soul> {
    const result = await this.supabase
      .from("souls")
      .insert({
        user_id: this.userId,
        name: input.name,
        glyph_id: input.glyph_id ?? DEFAULT_GLYPH_ID,
      })
      .select()
      .single()
    const soul = this.unwrap(result) as Record<string, unknown>
    const created: Soul = {
      id: soul.id as string,
      name: soul.name as string,
      glyph_id: soul.glyph_id as string,
      connection_id: (soul.connection_id as string | null) ?? null,
      created_at: soul.created_at as string,
      updated_at: soul.updated_at as string,
    }
    this.mutate({ ...this.store, souls: [...this.store.souls, created] })
    return created
  }

  async updateSoul(id: string, input: UpdateSoulInput): Promise<Soul> {
    const result = await this.supabase
      .from("souls")
      .update({
        ...(input.name !== undefined && { name: input.name }),
        ...(input.glyph_id !== undefined && { glyph_id: input.glyph_id }),
      })
      .eq("id", id)
      .select()
      .single()
    const soul = this.unwrap(result) as Record<string, unknown>
    const updated: Soul = {
      id: soul.id as string,
      name: soul.name as string,
      glyph_id: soul.glyph_id as string,
      connection_id: (soul.connection_id as string | null) ?? null,
      created_at: soul.created_at as string,
      updated_at: soul.updated_at as string,
    }
    const souls = this.store.souls.map((s) => (s.id === id ? updated : s))
    this.mutate({ ...this.store, souls })
    return updated
  }

  async linkSoul(soulId: string, connectionId: string | null): Promise<void> {
    const id = soulId.toLowerCase()
    const connection_id = connectionId?.toLowerCase() ?? null
    const { error } = await withTimeout(
      this.supabase.rpc("link_soul", { p_soul_id: id, p_connection_id: connection_id }),
      10000,
      "link a person",
    )
    if (error) {
      console.error("[souls] link_soul failed", error)
      throw new MomentWriteError("link_soul", error)
    }
    this.mutate({
      ...this.store,
      souls: this.store.souls.map((s) => (s.id === id ? { ...s, connection_id } : s)),
    })
  }

  async deleteSoul(id: string): Promise<void> {
    this.unwrap(await this.supabase.from("souls").delete().eq("id", id))
    const souls = this.store.souls.filter((s) => s.id !== id)
    const without = (ids: string[]) => ids.filter((sid) => sid !== id)
    const moments = this.store.moments.map((m) => ({
      ...m,
      soul_ids: without(m.soul_ids),
      pebble: m.pebble && { ...m.pebble, soul_ids: without(m.pebble.soul_ids) },
    }))
    this.mutate({ ...this.store, souls, moments })
  }

  // ---------------------------------------------------------------------------
  // Collection mutations
  // ---------------------------------------------------------------------------

  async createCollection(input: CreateCollectionInput): Promise<Collection> {
    const result = await this.supabase
      .from("collections")
      .insert(collectionInsertRow(this.userId, input))
      .select()
      .single()
    const col = this.unwrap(result) as Record<string, unknown>

    if (input.pebble_ids.length > 0) {
      this.unwrap(await this.supabase.from("collection_pebbles").insert(
        input.pebble_ids.map((pid) => ({ collection_id: col.id as string, pebble_id: pid })),
      ))
    }

    const created = collectionFromRow(col, input.pebble_ids)
    this.mutate({ ...this.store, collections: [...this.store.collections, created] })
    return created
  }

  async updateCollection(id: string, input: UpdateCollectionInput): Promise<Collection> {
    const prev = this.store.collections.find((c) => c.id === id)
    if (!prev) throw new Error(`Collection not found: ${id}`)
    const updates = collectionUpdateRow(input)
    if (updates) {
      this.unwrap(await this.supabase.from("collections").update(updates).eq("id", id).select().single())
    }
    if (input.pebble_ids !== undefined) {
      this.unwrap(await this.supabase.from("collection_pebbles").delete().eq("collection_id", id))
      if (input.pebble_ids.length > 0) {
        this.unwrap(await this.supabase.from("collection_pebbles").insert(
          input.pebble_ids.map((pid) => ({ collection_id: id, pebble_id: pid })),
        ))
      }
    }

    const updated: Collection = {
      ...prev,
      ...input,
      updated_at: new Date().toISOString(),
    }
    const collections = this.store.collections.map((c) => (c.id === id ? updated : c))
    this.mutate({ ...this.store, collections })
    // Its pebbles' stones draw the derived glyph (D5), which only the view
    // resolves: reload so they redraw when the glyph changes, or when pebbles
    // join or leave a collection that has one.
    const glyphChanged = input.glyph_id !== undefined && input.glyph_id !== prev.glyph_id
    const glyphedMembersChanged = input.pebble_ids !== undefined && (prev.glyph_id !== null || updated.glyph_id !== null)
    const touchesPebbles = prev.pebble_ids.length > 0 || (input.pebble_ids?.length ?? 0) > 0
    if ((glyphChanged || glyphedMembersChanged) && touchesPebbles) {
      await this.reloadAfter("collections update")
      return this.store.collections.find((c) => c.id === id) ?? updated
    }
    return updated
  }

  async deleteCollection(id: string): Promise<void> {
    const prev = this.store.collections.find((c) => c.id === id)
    this.unwrap(await this.supabase.from("collections").delete().eq("id", id))
    const collections = this.store.collections.filter((c) => c.id !== id)
    this.mutate({ ...this.store, collections })
    // Its pebbles lose the derived glyph (D5): reload so their stones redraw.
    if (prev && prev.glyph_id !== null && prev.pebble_ids.length > 0) {
      await this.reloadAfter("collections delete")
    }
  }

  // ---------------------------------------------------------------------------
  // Mark mutations (DB table: glyphs)
  // ---------------------------------------------------------------------------

  private rowToMark(row: Record<string, unknown>): Mark {
    return {
      id: row.id as string,
      name: (row.name as string) ?? undefined,
      strokes: row.strokes as Mark["strokes"],
      viewBox: row.view_box as string,
      created_at: row.created_at as string,
      updated_at: row.updated_at as string,
    }
  }

  async createMark(input: CreateMarkInput): Promise<Mark> {
    const result = await this.supabase
      .from("glyphs")
      .insert({
        user_id: this.userId,
        name: input.name ?? null,
        strokes: input.strokes,
        view_box: input.viewBox,
      })
      .select()
      .single()
    const row = this.unwrap(result) as Record<string, unknown>
    const created: Mark = {
      id: row.id as string,
      name: (row.name as string) ?? undefined,
      strokes: row.strokes as Mark["strokes"],
      viewBox: row.view_box as string,
      created_at: row.created_at as string,
      updated_at: row.updated_at as string,
    }
    this.mutate({ ...this.store, marks: [...this.store.marks, created] })
    return created
  }

  async updateMark(id: string, input: UpdateMarkInput): Promise<Mark> {
    const updates: Record<string, unknown> = {}
    if (input.name !== undefined) updates.name = input.name
    if (input.strokes !== undefined) updates.strokes = input.strokes
    if (input.viewBox !== undefined) updates.view_box = input.viewBox
    const result = await this.supabase.from("glyphs").update(updates).eq("id", id).select().single()
    const row = this.unwrap(result) as Record<string, unknown>
    const updated: Mark = {
      id: row.id as string,
      name: (row.name as string) ?? undefined,
      strokes: row.strokes as Mark["strokes"],
      viewBox: row.view_box as string,
      created_at: row.created_at as string,
      updated_at: row.updated_at as string,
    }
    const marks = this.store.marks.map((m) => (m.id === id ? updated : m))
    this.mutate({ ...this.store, marks })
    return updated
  }

  async deleteMark(id: string): Promise<void> {
    this.unwrap(await this.supabase.from("glyphs").delete().eq("id", id))
    const marks = this.store.marks.filter((m) => m.id !== id)
    this.mutate({ ...this.store, marks })
  }

  // ---------------------------------------------------------------------------
  // Glyph marketplace (#496)
  // ---------------------------------------------------------------------------

  private rowToMarketGlyph(row: Record<string, unknown>): MarketGlyph {
    return {
      ...this.rowToMark(row),
      price: row.price as number,
      owned: Boolean(row.owned),
      favourited: Boolean(row.favourited),
    }
  }

  async listMarketGlyphs(): Promise<MarketGlyph[]> {
    const { data, error } = await this.supabase.from("v_glyph_market").select("*")
    if (error) throw new Error(`Failed to load market glyphs: ${error.message}`)
    // Hide the caller's own creations — they live under Mine, not the Market.
    return (data ?? [])
      .filter((row) => (row as Record<string, unknown>).user_id !== this.userId)
      .map((row) => this.rowToMarketGlyph(row as Record<string, unknown>))
  }

  async listFavouriteGlyphs(): Promise<MarketGlyph[]> {
    // Bought (owned) ∪ favourited, both drawn from approved listings. (A glyph
    // delisted after purchase would drop out — acceptable for V1; D doesn't exist yet.)
    const { data, error } = await this.supabase
      .from("v_glyph_market")
      .select("*")
      .or("owned.eq.true,favourited.eq.true")
    if (error) throw new Error(`Failed to load favourites: ${error.message}`)
    return (data ?? []).map((row) => this.rowToMarketGlyph(row as Record<string, unknown>))
  }

  async getMySubmissions(): Promise<GlyphSubmission[]> {
    const { data, error } = await this.supabase
      .from("glyph_submissions")
      .select("id, glyph_id, status, price, created_at, review_note")
      .eq("submitter_id", this.userId)
      .order("created_at", { ascending: false }) // newest first → page's .find picks the active row
    if (error) throw new Error(`Failed to load submissions: ${error.message}`)
    return (data ?? []).map((row) => {
      const r = row as Record<string, unknown>
      return {
        id: r.id as string,
        glyph_id: r.glyph_id as string,
        status: r.status as GlyphSubmission["status"],
        price: r.price as number,
        created_at: r.created_at as string,
        review_note: (r.review_note as string | null) ?? null,
      }
    })
  }

  async submitGlyph(glyphId: string): Promise<GlyphSubmission> {
    const { data, error } = await this.supabase.rpc("submit_glyph", { p_glyph_id: glyphId })
    if (error) throw new Error(error.message)
    const r = data as Record<string, unknown>
    return {
      id: r.id as string,
      glyph_id: r.glyph_id as string,
      status: r.status as GlyphSubmission["status"],
      price: r.price as number,
      created_at: r.created_at as string,
    }
  }

  async buyGlyph(glyphId: string): Promise<{ entitlementId: string; karma: number }> {
    const { data, error } = await this.supabase.rpc("buy_glyph", { p_glyph_id: glyphId })
    if (error) throw new Error(error.message)
    const r = data as { entitlement_id: string; balance: number }
    // Reload so karma and entitledMarks refresh together (the bought glyph
    // becomes usable in the picker).
    await this.loadFromSupabase()
    return { entitlementId: r.entitlement_id, karma: this.store.karma }
  }

  async setFavourite(glyphId: string, favourite: boolean): Promise<void> {
    if (favourite) {
      const { error } = await this.supabase
        .from("glyph_favourites")
        .upsert({ user_id: this.userId, glyph_id: glyphId }, { onConflict: "user_id,glyph_id" })
      if (error) throw new Error(error.message)
    } else {
      const { error } = await this.supabase
        .from("glyph_favourites")
        .delete()
        .eq("user_id", this.userId)
        .eq("glyph_id", glyphId)
      if (error) throw new Error(error.message)
    }
  }
}

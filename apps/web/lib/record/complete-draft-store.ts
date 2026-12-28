import type { SentenceDraft } from "@/lib/data/moment-payloads"
import type { Intensity, Positiveness } from "@/lib/types"

// ---------------------------------------------------------------------------
// Device-local autosave for a half-finished sentence, one entry per
// moment (#1050, PD-W7; iOS `CompleteDraftStore`). Crash insurance, not
// offline support: no sync, no merge. Pure over an injected storage so Vitest
// runs it on a fake; `useCompleteAutosave` binds it to `localStorage` and
// guards every access.
//
// Body: `complete_pebble`'s key names with absent keys omitted, plus the owner
// and the moment. The duration and the polarity are two answers, each kept on
// its own. `emotion_id` is how a draft kept its one emotion before it could
// hold two: read, never written. `soul_ids` dates from when a pebble held the people (#1871):
// an older draft's are restored as pending and saved on the moment. Who can see
// it is never kept: that is the moment's own sharing, asked once the pebble is
// made. An entry with another owner, a mismatched moment, nothing in it, or
// unreadable JSON is deleted on read.
// ---------------------------------------------------------------------------

export const COMPLETE_DRAFT_PREFIX = "pbbls-complete-draft:"

export type DraftStorage = Pick<Storage, "getItem" | "setItem" | "removeItem" | "key" | "length">

export type CompleteDraftSnapshot = {
  owner_id: string
  moment_id: string
  intensity?: Intensity
  positiveness?: Positiveness
  emotion_ids?: string[]
  domain_ids?: string[]
  soul_ids?: string[]
  collection_ids?: string[]
}

function isIntensity(v: unknown): v is Intensity {
  return v === 1 || v === 2 || v === 3
}

function isPositiveness(v: unknown): v is Positiveness {
  return v === -1 || v === 0 || v === 1
}

function keyFor(momentId: string): string {
  return COMPLETE_DRAFT_PREFIX + momentId.toLowerCase()
}

function lower(ids: readonly string[]): string[] {
  return ids.map((id) => id.toLowerCase())
}

/** Nothing the user picked. */
function isEmptySnapshot(s: CompleteDraftSnapshot): boolean {
  return (
    s.intensity === undefined &&
    s.positiveness === undefined &&
    (s.emotion_ids?.length ?? 0) === 0 &&
    (s.domain_ids?.length ?? 0) === 0 &&
    (s.soul_ids?.length ?? 0) === 0 &&
    (s.collection_ids?.length ?? 0) === 0
  )
}

/**
 * What gets written, or null when there is nothing worth keeping: an untouched
 * sentence is not a draft.
 */
export function snapshotFromDraft(
  ownerId: string,
  momentId: string,
  d: SentenceDraft,
): CompleteDraftSnapshot | null {
  const snap: CompleteDraftSnapshot = {
    owner_id: ownerId.toLowerCase(),
    moment_id: momentId.toLowerCase(),
    ...(d.intensity !== null && { intensity: d.intensity }),
    ...(d.positiveness !== null && { positiveness: d.positiveness }),
    ...(d.emotionIds.length > 0 && { emotion_ids: lower(d.emotionIds) }),
    ...(d.domainIds.length > 0 && { domain_ids: lower(d.domainIds) }),
    // Pending people are written back until the moment holds them.
    ...(d.pendingSoulIds.length > 0 && { soul_ids: lower(d.pendingSoulIds) }),
    ...(d.collectionIds.length > 0 && { collection_ids: lower(d.collectionIds) }),
  }
  return isEmptySnapshot(snap) ? null : snap
}

/**
 * Back to a draft, sanitized: souls and collections are deletable and a draft
 * can outlive them, so an unknown one costs a chip rather than a
 * `soul_not_owned` at the write. Two emotions, three domains and one collection
 * at most.
 */
export function draftFromSnapshot(
  s: CompleteDraftSnapshot,
  known: { soulIds: ReadonlySet<string>; collectionIds: ReadonlySet<string> },
): SentenceDraft {
  return {
    intensity: s.intensity ?? null,
    positiveness: s.positiveness ?? null,
    emotionIds: [...new Set(s.emotion_ids)].slice(0, 2),
    domainIds: (s.domain_ids ?? []).slice(0, 3),
    pendingSoulIds: (s.soul_ids ?? []).filter((id) => known.soulIds.has(id)),
    collectionIds: (s.collection_ids ?? []).filter((id) => known.collectionIds.has(id)).slice(0, 1),
  }
}

function stringArray(value: unknown): string[] | undefined {
  if (!Array.isArray(value)) return undefined
  return value.filter((v): v is string => typeof v === "string")
}

/** Shape-checks a parsed body. Malformed optional fields are dropped, not fatal. */
function parseSnapshot(raw: unknown): CompleteDraftSnapshot | null {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) return null
  const o = raw as Record<string, unknown>
  if (typeof o.owner_id !== "string" || typeof o.moment_id !== "string") return null
  const emotionIds = stringArray(o.emotion_ids) ?? (typeof o.emotion_id === "string" ? [o.emotion_id] : undefined)
  const domainIds = stringArray(o.domain_ids)
  const soulIds = stringArray(o.soul_ids)
  const collectionIds = stringArray(o.collection_ids)
  return {
    owner_id: o.owner_id,
    moment_id: o.moment_id,
    ...(isIntensity(o.intensity) && { intensity: o.intensity }),
    ...(isPositiveness(o.positiveness) && { positiveness: o.positiveness }),
    ...(emotionIds && { emotion_ids: emotionIds }),
    ...(domainIds && { domain_ids: domainIds }),
    ...(soulIds && { soul_ids: soulIds }),
    ...(collectionIds && { collection_ids: collectionIds }),
  }
}

/** The moment's draft for this owner, or null. Anything unusable is removed. */
export function readCompleteDraft(
  store: DraftStorage,
  ownerId: string,
  momentId: string,
): CompleteDraftSnapshot | null {
  const key = keyFor(momentId)
  const raw = store.getItem(key)
  if (raw === null) return null

  let parsed: unknown
  try {
    parsed = JSON.parse(raw)
  } catch {
    store.removeItem(key)
    return null
  }

  const snap = parseSnapshot(parsed)
  if (
    !snap ||
    snap.owner_id.toLowerCase() !== ownerId.toLowerCase() ||
    snap.moment_id.toLowerCase() !== momentId.toLowerCase() ||
    isEmptySnapshot(snap)
  ) {
    store.removeItem(key)
    return null
  }
  return snap
}

/** Whether this owner has a sentence started on the moment. */
export function hasCompleteDraft(store: DraftStorage, ownerId: string, momentId: string): boolean {
  return readCompleteDraft(store, ownerId, momentId) !== null
}

export function writeCompleteDraft(store: DraftStorage, snap: CompleteDraftSnapshot): void {
  store.setItem(keyFor(snap.moment_id), JSON.stringify(snap))
}

/**
 * The snapshot without the pending people that are dealt with: those in
 * `handled`, or all of them when it is omitted. Null when nothing is left.
 */
export function withoutPendingPeople(
  snap: CompleteDraftSnapshot,
  handled?: readonly string[],
): CompleteDraftSnapshot | null {
  const done = handled && new Set(lower(handled))
  const left = done ? (snap.soul_ids ?? []).filter((id) => !done.has(id.toLowerCase())) : []
  const rest = { ...snap }
  if (left.length > 0) rest.soul_ids = left
  else delete rest.soul_ids
  return isEmptySnapshot(rest) ? null : rest
}

/**
 * Takes the dealt-with people out of the moment's stored draft, so a later
 * visit does not add back someone removed since (`handled` as above). Never
 * creates an entry; an unreadable one is left for `readCompleteDraft` to remove.
 */
export function dropDraftPeople(store: DraftStorage, momentId: string, handled?: readonly string[]): void {
  const raw = store.getItem(keyFor(momentId))
  if (raw === null) return
  let snap: CompleteDraftSnapshot | null
  try {
    snap = parseSnapshot(JSON.parse(raw))
  } catch {
    return
  }
  if (!snap) return
  const rest = withoutPendingPeople(snap, handled)
  if (rest) store.setItem(keyFor(momentId), JSON.stringify(rest))
  else store.removeItem(keyFor(momentId))
}

export function clearCompleteDraft(store: DraftStorage, momentId: string): void {
  store.removeItem(keyFor(momentId))
}

/** Every moment's draft, on sign-out and account deletion. Other keys survive. */
export function clearAllCompleteDrafts(store: DraftStorage): void {
  const keys: string[] = []
  for (let i = 0; i < store.length; i++) {
    const key = store.key(i)
    if (key?.startsWith(COMPLETE_DRAFT_PREFIX)) keys.push(key)
  }
  for (const key of keys) store.removeItem(key)
}

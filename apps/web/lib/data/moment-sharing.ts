import type { Connection, MomentAudience, MomentSharing } from "@/lib/types"

// ---------------------------------------------------------------------------
// Who sees a moment (#1850), pure: reading `v_moments_full`'s three columns,
// the choice as it stands on screen, and `set_moment_audience`'s arguments.
// Mirrors `MomentSharing`, `SharingState` and `PhotoAnswer` on iOS and Android.
// ---------------------------------------------------------------------------

/** Disclosure order: each step down shares with more people. */
export const MOMENT_AUDIENCES: readonly MomentAudience[] = ["secret", "people", "connections", "public"]

export const ONLY_ME: MomentSharing = { level: "secret", connectionIds: [], photosShared: false }

function isAudience(raw: unknown): raw is MomentAudience {
  return MOMENT_AUDIENCES.some((level) => level === raw)
}

/** The levels at which someone else can see a photo: all but Only me. */
export function canCarryPhoto(level: MomentAudience): boolean {
  return level !== "secret"
}

/** Keeps the three consistent. `people` with nobody left is read by nobody, so it is Only me. */
export function momentSharing(
  level: MomentAudience,
  connectionIds: readonly string[] = [],
  photosShared = false,
): MomentSharing {
  if (level === "people" && connectionIds.length === 0) return ONLY_ME
  return {
    level,
    connectionIds: level === "people" ? [...new Set(connectionIds)].sort() : [],
    photosShared: canCarryPhoto(level) && photosShared,
  }
}

/** Null when the level is missing or unknown: the page then says nothing rather than something false. */
export function momentSharingFromRow(row: Record<string, unknown>): MomentSharing | null {
  if (!isAudience(row.audience)) {
    if (row.audience !== undefined) console.warn("[moments] unexpected audience", row.id)
    return null
  }
  const ids = Array.isArray(row.audience_connection_ids)
    ? row.audience_connection_ids.filter((id): id is string => typeof id === "string")
    : []
  return momentSharing(row.audience, ids, row.photos_shared === true)
}

export function sameSharing(a: MomentSharing, b: MomentSharing): boolean {
  return (
    a.level === b.level &&
    a.photosShared === b.photosShared &&
    a.connectionIds.length === b.connectionIds.length &&
    a.connectionIds.every((id) => b.connectionIds.includes(id))
  )
}

export type MomentAudienceParams = {
  p_moment_id: string
  p_audience: MomentAudience
  p_connection_ids?: string[]
  p_share_photos: boolean
}

/** `p_connection_ids` goes with `people` only: the server refuses it anywhere else. */
export function momentAudienceParams(momentId: string, sharing: MomentSharing): MomentAudienceParams {
  return {
    p_moment_id: momentId.toLowerCase(),
    p_audience: sharing.level,
    ...(sharing.level === "people" && { p_connection_ids: sharing.connectionIds }),
    p_share_photos: sharing.photosShared,
  }
}

/** The names the row and the list print, in the connections' order. Empty while they are unknown. */
export function sharedNames(sharing: MomentSharing, connections: readonly Connection[], unnamed: string): string[] {
  return connections
    .filter((c) => sharing.connectionIds.includes(c.id))
    .map((c) => c.peer.displayName.trim() || unnamed)
}

// ---------------------------------------------------------------------------
// "Share the photo too"
// ---------------------------------------------------------------------------

/** `profiles.default_share_photos`: null once known means never asked. */
export type UsualPhotoAnswer = { status: "loading" } | { status: "failed" } | { status: "known"; answer: boolean | null }

/**
 * The answer for one moment. It starts on the moment's own answer, or the
 * person's usual one; the first time there is neither, nothing is preselected
 * and they must pick.
 */
export type PhotoAnswer = {
  /** The answer of a moment already shared; null otherwise. */
  current: boolean | null
  usual: UsualPhotoAnswer
  picked: boolean | null
}

function preselected({ current, usual }: PhotoAnswer): boolean | null {
  return current ?? (usual.status === "known" ? usual.answer : null)
}

/** Null while the person still has to pick. */
export function photoAnswerValue(answer: PhotoAnswer): boolean | null {
  return answer.picked ?? preselected(answer)
}

/** Drawn as two choices with none selected, not as a switch. */
export function mustPickPhoto(answer: PhotoAnswer): boolean {
  return preselected(answer) === null
}

export function isPhotoAnswerLoading(answer: PhotoAnswer): boolean {
  return answer.current === null && answer.usual.status === "loading"
}

/**
 * The first answer ever given, to keep as the usual one; null when there is
 * nothing to keep. An unreadable usual answer may exist, so it is not replaced.
 */
export function photoAnswerToRemember(answer: PhotoAnswer): boolean | null {
  const neverAsked = answer.usual.status === "known" && answer.usual.answer === null
  return mustPickPhoto(answer) && neverAsked ? answer.picked : null
}

// ---------------------------------------------------------------------------
// The choice on screen
// ---------------------------------------------------------------------------

/** What the moment holds, as far as showing it goes. */
export type SharedContent = {
  hasPhoto: boolean
  /** The moment has a name or a description: something to show without its photo. */
  hasText: boolean
  /** Never shown to anyone: it only changes what is said. */
  hasVoice: boolean
}

export type SharingChoice = SharedContent & {
  level: MomentAudience
  connectionIds: readonly string[]
  photo: PhotoAnswer
}

/** The photo question applies: the moment has one, and someone else can see it. */
export function asksPhoto(choice: SharingChoice): boolean {
  return choice.hasPhoto && canCarryPhoto(choice.level)
}

/** `people` with nobody chosen yet: `momentSharing` would read it as Only me. */
export function needsPeople(choice: SharingChoice): boolean {
  return choice.level === "people" && choice.connectionIds.length === 0
}

/** Every question the choice raises is answered. */
export function isChoiceComplete(choice: SharingChoice): boolean {
  return !needsPeople(choice) && (!asksPhoto(choice) || photoAnswerValue(choice.photo) !== null)
}

export function sharingOf(choice: SharingChoice): MomentSharing {
  return momentSharing(
    choice.level,
    choice.connectionIds,
    asksPhoto(choice) && photoAnswerValue(choice.photo) === true,
  )
}

/** Shared, but with nothing in it for anyone else to see. Not said while the photo question is open. */
export function showsNothing(choice: SharingChoice): boolean {
  return (
    choice.level !== "secret" &&
    !choice.hasText &&
    (!asksPhoto(choice) || photoAnswerValue(choice.photo) === false)
  )
}

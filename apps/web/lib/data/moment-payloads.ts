import { wholeSecondIso } from "@/lib/auth/signup-metadata"
import type { Intensity, PebbleSnap, Positiveness, VoiceNote } from "@/lib/types"

// ---------------------------------------------------------------------------
// Wire payloads for `save_moment` and `complete_pebble` (#1050), pure so the
// exact JSON is testable. Conventions shared with iOS and Android:
//   - UUIDs lowercased;
//   - `happened_at` at whole seconds (the narrowest precision every reader
//     accepts), truncated, never rounded;
//   - an absent key is OMITTED, never null (the RPCs read JSON null as absent).
// Key order is part of what the tests pin, so it is written out by hand.
// ---------------------------------------------------------------------------

export type SnapPayload = { id: string; storage_path: string; sort_order: number }

export type SaveMomentPayload = {
  id?: string
  name?: string
  description?: string
  happened_at?: string
  snaps?: SnapPayload[]
  /** Replaces the moment's voice note; absent leaves it alone. */
  voice?: VoiceNote
  /** Drops the moment's voice note; absent leaves it alone. */
  remove_voice?: true
}

export type CompletePebblePayload = {
  moment_id: string
  /** One or two, the main one first (#1876): the whole answer, so a second left out is cleared. */
  emotion_ids: string[]
  intensity: Intensity
  positiveness: Positiveness
  domain_ids: string[]
  collection_ids: string[]
}

/**
 * What the sentence holds (re-exported by `lib/record/sentence.ts`). Null is a
 * question not answered. `emotionIds` is the main emotion, then the second if
 * any. `domainIds` keeps the order picked, three at most, though an untouched
 * legacy pebble may carry more.
 */
export type SentenceDraft = {
  intensity: Intensity | null
  positiveness: Positiveness | null
  emotionIds: string[]
  domainIds: string[]
  collectionIds: string[]
  pendingSoulIds: string[]
}

function snapPayload(snap: PebbleSnap, sortOrder: number): SnapPayload {
  // The storage path is a storage key: the files live at exactly that spelling.
  return { id: snap.id.toLowerCase(), storage_path: snap.storage_path, sort_order: sortOrder }
}

/** Its length is `keptDuration`'s: the server refuses any other. */
function voicePayload(voice: VoiceNote): VoiceNote {
  return { id: voice.id.toLowerCase(), storage_path: voice.storage_path, duration_ms: voice.duration_ms }
}

/** `happenedAt` must parse as a date (an ISO string from a picker); an invalid one throws a RangeError. */
function whenPayload(happenedAt: string): string {
  return wholeSecondIso(new Date(happenedAt))
}

/** Create: no id; the name and the words omitted when blank, snaps and voice omitted without them. */
export function captureSavePayload(input: {
  name: string
  description?: string
  happenedAt: string
  snap: PebbleSnap | undefined
  voice?: VoiceNote
}): SaveMomentPayload {
  const name = input.name.trim()
  const description = input.description?.trim() ?? ""
  return {
    ...(name !== "" && { name }),
    ...(description !== "" && { description }),
    happened_at: whenPayload(input.happenedAt),
    ...(input.snap && { snaps: [snapPayload(input.snap, 0)] }),
    ...(input.voice && { voice: voicePayload(input.voice) }),
  }
}

/**
 * Edit moment: every field. `""` clears the name or the description, and
 * `snaps` is the whole set, so `[]` removes the photo (R6).
 */
export function editMomentSavePayload(
  id: string,
  input: { name: string; description: string; happenedAt: string; snaps: readonly PebbleSnap[] },
): SaveMomentPayload {
  return {
    id: id.toLowerCase(),
    name: input.name.trim(),
    description: input.description.trim(),
    happened_at: whenPayload(input.happenedAt),
    snaps: input.snaps.map((s, i) => snapPayload(s, i)),
  }
}

/** Only the flag: every absent key leaves the rest of the moment as it is. */
export function removeVoicePayload(momentId: string): SaveMomentPayload {
  return { id: momentId.toLowerCase(), remove_voice: true }
}

/** Only the voice, on a moment already kept. Sent again after a lost answer, it replaces itself. */
export function voiceSavePayload(momentId: string, voice: VoiceNote): SaveMomentPayload {
  return { id: momentId.toLowerCase(), voice: voicePayload(voice) }
}

/** Null unless the four answers are there. Every key is always sent (R13); never the people (#1871). */
export function completePebblePayload(momentId: string, draft: SentenceDraft): CompletePebblePayload | null {
  if (draft.intensity === null || draft.positiveness === null) return null
  if (draft.emotionIds.length === 0 || draft.domainIds.length === 0) return null
  return {
    moment_id: momentId.toLowerCase(),
    emotion_ids: draft.emotionIds.map((id) => id.toLowerCase()),
    intensity: draft.intensity,
    positiveness: draft.positiveness,
    domain_ids: draft.domainIds.map((id) => id.toLowerCase()),
    collection_ids: draft.collectionIds.map((id) => id.toLowerCase()),
  }
}

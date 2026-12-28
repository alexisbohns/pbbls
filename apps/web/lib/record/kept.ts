import { wholeSecondIso } from "@/lib/auth/signup-metadata"
import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { Moment } from "@/lib/types"
import { clampName } from "./name"

/**
 * The kept page (#1516, F4), pure: which doors it offers, where it and the
 * sentence opened from it, lead, and what the camera's and the voice's fields save.
 */

export type KeptDoor = "people" | "pebble" | "voice"

/** A door whose answer exists already is not shown, nor the voice's where the browser cannot record one. */
export function keptDoors(moment: Moment, canRecord: boolean): KeptDoor[] {
  const doors: KeptDoor[] = []
  if (moment.soul_ids.length === 0) doors.push("people")
  if (moment.pebble === null) doors.push("pebble")
  if (canRecord && !moment.voice) doors.push("voice")
  return doors
}

/** A moment absent from a loaded store is gone: deleted, or never read back. */
export function keptView(loading: boolean, moment: Moment | undefined): "loading" | "gone" | "kept" {
  if (moment) return "kept"
  return loading ? "loading" : "gone"
}

/** What kept the moment at once, for its owner alone: its kept page then draws the fields. */
export type KeptAtOnce = "camera" | "voice"

/** How the sentence was reached: from the kept page, or from the camera's or the voice's. */
export type KeptFrom = "kept" | KeptAtOnce

const isAtOnce = (raw: unknown): raw is KeptAtOnce => raw === "camera" || raw === "voice"

type FromParam = string | string[] | undefined

/** The kept page's own `?from=`: only the camera and the voice change it. */
export function keptFrom(raw: FromParam): KeptAtOnce | null {
  return isAtOnce(raw) ? raw : null
}

export function completeFrom(raw: FromParam): KeptFrom | null {
  return raw === "kept" || isAtOnce(raw) ? raw : null
}

export function keptHref(id: string, from: KeptFrom | null): string {
  return isAtOnce(from) ? `/record/kept/${id}?from=${from}` : `/record/kept/${id}`
}

export function completeHref(id: string, from: KeptAtOnce | null): string {
  return `/record/complete/${id}?from=${from ?? "kept"}`
}

/** Done closes to where the flow started: Home for its camera, the Path for the rest. */
export function doneHref(id: string, from: KeptAtOnce | null): string {
  return from === "camera" ? "/home" : `/path?focus=${id}`
}

export type SentenceExit = { go: number } | { replace: string } | { push: string }

/**
 * ✕ on the sentence. Opened by the kept page's door, it goes back to that
 * page's own entry, past the `pushed` step entries above the sentence's first,
 * so that Back from there leaves the flow. Reached otherwise with a `?from=`,
 * the kept page takes its place; without one, the moment's page follows.
 */
export function closeSentence(
  id: string,
  from: KeptFrom | null,
  { byDoor, pushed }: { byDoor: boolean; pushed: number },
): SentenceExit {
  if (!from) return { push: `/pebble/${id}` }
  return byDoor ? { go: -(pushed + 1) } : { replace: keptHref(id, from) }
}

/** The fields the kept page of a photo or a voice draws. `happenedAt` is an ISO string. */
export type KeptFieldsDraft = { name: string; description: string; happenedAt: string }

export function keptFields(moment: Pick<Moment, "name" | "description" | "happened_at">): KeptFieldsDraft {
  return { name: moment.name ?? "", description: moment.description ?? "", happenedAt: moment.happened_at }
}

/** Holds the name to its limit only when it is edited here: a longer one from another device stays whole. */
export function editFields(draft: KeptFieldsDraft, change: Partial<KeptFieldsDraft>): KeptFieldsDraft {
  return { ...draft, ...change, ...(change.name !== undefined && { name: clampName(change.name) }) }
}

/** What the server holds, as far as is known: an absent field is unknown. */
type HeldFields = { id: string; snaps: readonly unknown[] } & Partial<
  Pick<Moment, "name" | "description" | "happened_at" | "voice">
>

/** A name and no words: all that others would see of a voice is that, and the date. */
export function onlyNamed({ name, description }: Pick<KeptFieldsDraft, "name" | "description">): boolean {
  return name.trim() !== "" && description.trim() === ""
}

/** Without a photo or a voice, a moment needs its name. */
const emptiesMoment = (held: HeldFields, draft: KeptFieldsDraft) =>
  held.snaps.length === 0 && !held.voice && draft.name.trim() === ""

function changedFields(held: HeldFields, draft: KeptFieldsDraft): Omit<SaveMomentPayload, "id" | "snaps"> {
  const name = draft.name.trim()
  const description = draft.description.trim()
  const happened_at = wholeSecondIso(new Date(draft.happenedAt))
  const same = (value: string | null | undefined, next: string) => value !== undefined && (value ?? "").trim() === next
  const sameWhen = held.happened_at !== undefined && wholeSecondIso(new Date(held.happened_at)) === happened_at
  return {
    ...(!same(held.name, name) && { name }),
    ...(!same(held.description, description) && { description }),
    ...(!sameWhen && { happened_at }),
  }
}

/**
 * Only what changed, so a field untouched here never undoes another device's
 * edit; no `snaps` nor `voice` key, so both stay. Null when nothing changed, or when
 * the change would empty the moment.
 */
export function keptFieldsPayload(held: HeldFields, draft: KeptFieldsDraft): SaveMomentPayload | null {
  const changes = changedFields(held, draft)
  if (Object.keys(changes).length === 0 || emptiesMoment(held, draft)) return null
  return { id: held.id.toLowerCase(), ...changes }
}

/**
 * Saves a draft against what this page saved last, not against the store, which
 * a failed reload leaves behind. Throws when the save fails, or when the draft
 * would empty the moment. `voiceNow` reads the voice at each save: it may be
 * added or removed while the page is open.
 */
export function keptFieldsSaver(
  moment: HeldFields,
  send: (payload: SaveMomentPayload) => Promise<unknown>,
  voiceNow: () => Moment["voice"] | undefined = () => moment.voice,
): (draft: KeptFieldsDraft) => Promise<void> {
  let held: HeldFields = moment
  return async (draft) => {
    held = { ...held, voice: voiceNow() }
    const payload = keptFieldsPayload(held, draft)
    if (!payload) {
      if (Object.keys(changedFields(held, draft)).length === 0) return
      // The server's own answer to it.
      throw new MomentWriteError("save_moment", { message: "moment_empty", code: "P0001" })
    }
    const { name, description, happened_at } = payload
    // Unknown until the answer comes: a save whose answer is lost may have landed.
    held = {
      ...held,
      ...(name !== undefined && { name: undefined }),
      ...(description !== undefined && { description: undefined }),
      ...(happened_at !== undefined && { happened_at: undefined }),
    }
    await send(payload)
    held = { ...held, name: draft.name, description: draft.description, happened_at: draft.happenedAt }
  }
}

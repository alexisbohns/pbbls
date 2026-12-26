import type { Moment, Soul } from "@/lib/types"
import { soulMomentCounts } from "@/lib/data/moment-lists"

// Who was there (#1871). The set is always written whole (`set_moment_souls`),
// so adding someone means sending everyone.

/** `current`, then whoever `added` brings that is not in it yet. */
export function mergePeople(current: readonly string[], added: readonly string[]): string[] {
  return [...new Set([...current, ...added])]
}

/** The people noted most often first, then by name (F14). */
export function soulsByUse(souls: readonly Soul[], moments: readonly Moment[]): Soul[] {
  const counts = soulMomentCounts(moments)
  return [...souls].sort(
    (a, b) => (counts.get(b.id) ?? 0) - (counts.get(a.id) ?? 0) || a.name.localeCompare(b.name),
  )
}

/** The people these ids name, in the ids' order. An unknown one is skipped. */
export function peopleOf(soulIds: readonly string[], souls: readonly Soul[]): Soul[] {
  const byId = new Map(souls.map((s) => [s.id, s]))
  return soulIds.map((id) => byId.get(id)).filter((s): s is Soul => s !== undefined)
}

/** Their names as one phrase in this language, or null when there is none. */
export function peopleNames(soulIds: readonly string[], souls: readonly Soul[], locale: string): string | null {
  const names = peopleOf(soulIds, souls).map((s) => s.name)
  return names.length > 0 ? new Intl.ListFormat(locale).format(names) : null
}

/**
 * `souls` in the order of `order`, taken when a choice starts so that nothing
 * jumps under the finger. Anyone who is not in it (just created) comes after.
 */
export function inOrder(souls: readonly Soul[], order: readonly string[]): Soul[] {
  const listed = peopleOf(order, souls)
  const known = new Set(order)
  return [...listed, ...souls.filter((s) => !known.has(s.id))]
}

export type PeopleSave = { soulIds: string[]; added: string[] }

/**
 * What Done writes, or null when the set is still the one the choice started
 * from (`before`). A person who no longer exists is left out: the server would
 * refuse the whole set, and there is nothing on screen to remove them with.
 */
export function peopleSave(
  before: readonly string[],
  staged: readonly string[],
  souls: readonly Soul[],
): PeopleSave | null {
  const was = new Set(before)
  const is = new Set(staged)
  if (was.size === is.size && [...is].every((id) => was.has(id))) return null
  const soulIds = peopleOf([...is], souls).map((s) => s.id)
  return { soulIds, added: soulIds.filter((id) => !was.has(id)) }
}

/** A failure in the choice, by what failed. */
export type PeopleError = { from: "save" | "add"; message: string }

/** Done retries only the write it makes: a failed add is retried from the Add row. */
export function doneRetries(error: PeopleError | null): boolean {
  return error?.from === "save"
}

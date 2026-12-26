import type { Collection, CompletedMoment, Moment } from "@/lib/types"
import { compareMomentsNewestFirst, isCompleted } from "@/lib/data/moment-row"

// ---------------------------------------------------------------------------
// The soul and collection detail lists (R9), newest `happened_at` first. A
// soul's list holds every moment they were at, bare ones included: people
// belong to the moment (#1871). A collection holds pebbles, so a bare moment
// never shows in one.
// ---------------------------------------------------------------------------

/** The moments this soul was at, newest first. */
export function momentsWithSoul(moments: readonly Moment[], soulId: string): Moment[] {
  return moments.filter((m) => m.soul_ids.includes(soulId)).sort(compareMomentsNewestFirst)
}

/**
 * The completed moments whose pebble is in this collection, newest first.
 * `collection.pebble_ids` holds PEBBLE ids (`collection_pebbles`), never
 * moment ids.
 */
export function momentsInCollection(
  moments: readonly Moment[],
  collection: Pick<Collection, "pebble_ids">,
): CompletedMoment[] {
  const ids = new Set(collection.pebble_ids)
  return moments
    .filter(isCompleted)
    .filter((m) => ids.has(m.pebble.id))
    .sort(compareMomentsNewestFirst)
}

/** How many moments each soul was at (the souls page). */
export function soulMomentCounts(moments: readonly Moment[]): Map<string, number> {
  const counts = new Map<string, number>()
  for (const m of moments) {
    for (const soulId of m.soul_ids) {
      counts.set(soulId, (counts.get(soulId) ?? 0) + 1)
    }
  }
  return counts
}

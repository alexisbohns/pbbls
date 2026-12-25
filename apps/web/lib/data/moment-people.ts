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

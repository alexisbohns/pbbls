// ---------------------------------------------------------------------------
// Karma — pure utility for computing karma earned from a pebble.
// No side effects, no dependencies on the provider or localStorage.
// ---------------------------------------------------------------------------

import type { CompletedMoment } from "@/lib/types"

/**
 * What a completed moment's pebble earns: 4, or 5 when it is told by a text or a
 * voice note, once even with both. People, photos, domains, cards and a second
 * emotion earn nothing.
 *
 * Mirrors the SQL `compute_karma_delta` and the "told" test of
 * `private.settle_pebble_karma` (packages/supabase/supabase/migrations/
 * 20270102090000_karma_scale.sql): keep them in sync. The ledger can hold more
 * than this for a pebble, since edits only add.
 */
export function computeKarmaDelta(moment: CompletedMoment): number {
  const told = Boolean(moment.description?.trim()) || moment.voice !== null
  return told ? 5 : 4
}

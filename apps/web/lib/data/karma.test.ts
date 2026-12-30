// Pins the TS mirror to the SQL `compute_karma_delta` formula (packages/supabase/
// supabase/migrations/20270102090000_karma_scale.sql) so the two can't silently
// drift again — issues #621, #1944.

import { describe, expect, it } from "vitest"

import { computeKarmaDelta } from "./karma"
import type { CompletedMoment, Moment, MomentPebble } from "@/lib/types"

function makeMoment(
  moment: Partial<Omit<Moment, "pebble">> = {},
  pebble: Partial<MomentPebble> = {},
): CompletedMoment {
  return {
    id: "moment-1",
    name: "Test pebble",
    description: null,
    happened_at: "2026-07-29T00:00:00Z",
    snaps: [],
    instants: [],
    cover: null,
    voice: null,
    sharing: null,
    soul_ids: [],
    created_at: "2026-07-29T00:00:00Z",
    updated_at: "2026-07-29T00:00:00Z",
    ...moment,
    pebble: {
      id: "pebble-1",
      intensity: 2,
      positiveness: 0,
      emotion_id: "emotion-1",
      secondary_emotion_id: null,
      soul_ids: [],
      domain_ids: [],
      collection_ids: [],
      cards: [],
      glyph: null,
      created_at: "2026-07-29T00:00:00Z",
      updated_at: "2026-07-29T00:00:00Z",
      ...pebble,
    },
  }
}

const voice = { id: "voice-1", storage_path: "u/voice-1/voice.m4a", duration_ms: 5000 }

describe("computeKarmaDelta", () => {
  it("pays 4 for a bare pebble", () => {
    expect(computeKarmaDelta(makeMoment())).toBe(4)
  })

  it("pays 5 when told by a text, a voice note or both", () => {
    expect(computeKarmaDelta(makeMoment({ description: "a memory" }))).toBe(5)
    expect(computeKarmaDelta(makeMoment({ voice }))).toBe(5)
    expect(computeKarmaDelta(makeMoment({ description: "a memory", voice }))).toBe(5)
  })

  it("does not count blanks as a text", () => {
    expect(computeKarmaDelta(makeMoment({ description: "  \n " }))).toBe(4)
  })

  it("pays nothing for people, photos, domains, cards, a second emotion or a glyph", () => {
    const rich = makeMoment(
      { soul_ids: ["s1"], snaps: [{ id: "snap-1", storage_path: "u/snap-1", sort_order: 0 }] },
      {
        soul_ids: ["s1"],
        domain_ids: ["d1", "d2"],
        cards: [{ species_id: "c1", value: "v" }],
        secondary_emotion_id: "emotion-2",
        glyph: { id: "glyph-1", strokes: [], viewBox: "0 0 200 200" },
      },
    )
    expect(computeKarmaDelta(rich)).toBe(4)
  })
})

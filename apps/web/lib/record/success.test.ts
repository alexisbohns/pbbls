import { describe, expect, it } from "vitest"
import type { Moment, MomentPebble } from "@/lib/types"
import { quietSuccess, successStone } from "./success"

describe("successStone", () => {
  const bare: Moment = {
    id: "492238c2-e6c2-4cea-943b-26ea8e16b961",
    name: null,
    description: null,
    happened_at: "2026-10-11T19:04:51+00:00",
    snaps: [],
    instants: [],
    cover: null,
    sharing: null,
    created_at: "2026-10-13T00:12:41+00:00",
    updated_at: "2026-10-13T00:12:41+00:00",
    pebble: null,
    soul_ids: [],
  }
  const pebble: MomentPebble = {
    id: "bdbc0b70-f8db-46ef-873f-f93a1ccd72dc",
    intensity: 3,
    positiveness: 1,
    emotion_id: "e-server",
    secondary_emotion_id: null,
    soul_ids: [],
    domain_ids: ["d1"],
    collection_ids: [],
    cards: [],
    glyph: { id: "g1", name: "domain:hobbies", viewBox: "0 0 200 200", strokes: [] },
    created_at: "2026-10-14T00:00:00+00:00",
    updated_at: "2026-10-14T00:00:00+00:00",
  }
  const sent = { intensity: 1, positiveness: -1, emotion_id: "e-sent" } as const

  it("draws the reloaded pebble as the store holds it", () => {
    expect(successStone({ ...bare, pebble }, bare, sent)).toEqual({ pebble, reloaded: true })
  })

  it.each([
    ["the store is stale", bare],
    ["the moment has gone from the store", undefined],
  ])("draws the pebble as sent, without a glyph, when %s", (_, current) => {
    expect(successStone(current, bare, sent)).toEqual({
      reloaded: false,
      pebble: { id: bare.id, intensity: 1, positiveness: -1, emotion_id: "e-sent", secondary_emotion_id: null, glyph: null },
    })
  })
})

describe("quietSuccess", () => {
  it("is true for a lowlight at full intensity", () => {
    expect(quietSuccess({ positiveness: -1, intensity: 3 })).toBe(true)
  })
  it.each([
    [-1, 2],
    [1, 3],
    [0, 3],
  ] as const)("is false for positiveness %i at intensity %i", (positiveness, intensity) => {
    expect(quietSuccess({ positiveness, intensity })).toBe(false)
  })
})

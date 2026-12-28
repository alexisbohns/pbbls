import { describe, expect, it } from "vitest"
import type { Moment, MomentPebble } from "@/lib/types"
import { collectionPayload, quietSuccess, successStone } from "./success"

describe("successStone", () => {
  const bare: Moment = {
    id: "492238c2-e6c2-4cea-943b-26ea8e16b961",
    name: null,
    description: null,
    happened_at: "2026-10-11T19:04:51+00:00",
    snaps: [],
    instants: [],
    cover: null,
    voice: null,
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
  const sent: Parameters<typeof successStone>[2] = { intensity: 1, positiveness: -1, emotion_ids: ["e-sent"] }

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

  it("draws the second emotion as sent too", () => {
    const { pebble: drawn } = successStone(undefined, bare, { ...sent, emotion_ids: ["e-sent", "e-second"] })
    expect(drawn).toMatchObject({ emotion_id: "e-sent", secondary_emotion_id: "e-second" })
  })
})

describe("collectionPayload", () => {
  const sent = {
    moment_id: "m",
    emotion_ids: ["e", "f"],
    intensity: 2,
    positiveness: 1,
    domain_ids: ["d1", "d2"],
    collection_ids: ["c1"],
  } as const satisfies Record<string, unknown>

  it("is the first payload whole, with only the collections changed", () => {
    const first = { ...sent, emotion_ids: [...sent.emotion_ids], domain_ids: [...sent.domain_ids], collection_ids: [...sent.collection_ids] }
    const second = collectionPayload(first, ["C2"])
    expect(second).toEqual({ ...first, collection_ids: ["c2"] })
    expect(first.collection_ids).toEqual(["c1"])
    expect(collectionPayload(first, []).collection_ids).toEqual([])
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

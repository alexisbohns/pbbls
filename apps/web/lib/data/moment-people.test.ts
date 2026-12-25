import { describe, expect, it } from "vitest"
import type { Moment, Soul } from "@/lib/types"
import { mergePeople, soulsByUse } from "./moment-people"

function soul(id: string, name: string): Soul {
  return { id, name, glyph_id: "g", created_at: "2026-10-01T09:00:00Z", updated_at: "2026-10-01T09:00:00Z" }
}

function moment(id: string, soul_ids: string[]): Moment {
  return {
    id,
    name: id,
    description: null,
    happened_at: "2026-10-01T09:00:00Z",
    snaps: [],
    instants: [],
    cover: null,
    sharing: null,
    soul_ids,
    created_at: "2026-10-01T09:00:00Z",
    updated_at: "2026-10-01T09:00:00Z",
    pebble: null,
  }
}

describe("mergePeople", () => {
  it("adds the newcomers after the current people, once each", () => {
    expect(mergePeople(["a"], ["b", "a"])).toEqual(["a", "b"])
    expect(mergePeople([], ["b", "b"])).toEqual(["b"])
  })
})

describe("soulsByUse", () => {
  it("puts the people noted most often first, then by name", () => {
    const souls = [soul("z", "Zoé"), soul("t", "Tom"), soul("l", "Léa"), soul("a", "Ana")]
    const moments = [moment("m1", ["t", "l"]), moment("m2", ["t"]), moment("m3", ["l"]), moment("m4", ["z"])]
    expect(soulsByUse(souls, moments).map((s) => s.name)).toEqual(["Léa", "Tom", "Zoé", "Ana"])
    // The caller's list is left as it was.
    expect(souls.map((s) => s.name)).toEqual(["Zoé", "Tom", "Léa", "Ana"])
  })
})

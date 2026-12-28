import { describe, expect, it } from "vitest"
import type { Moment, Soul } from "@/lib/types"
import { doneRetries, inOrder, mergePeople, peopleNames, peopleOf, peopleSave, soulsByUse } from "./moment-people"

function soul(id: string, name: string): Soul {
  return { id, name, glyph_id: "g", connection_id: null, created_at: "2026-10-01T09:00:00Z", updated_at: "2026-10-01T09:00:00Z" }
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
    voice: null,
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

const PEOPLE = [soul("l", "Léa"), soul("t", "Tom"), soul("z", "Zoé")]

describe("peopleOf and peopleNames", () => {
  it("keeps the moment's order and skips an unknown person", () => {
    expect(peopleOf(["t", "gone", "l"], PEOPLE).map((s) => s.name)).toEqual(["Tom", "Léa"])
  })

  it("joins the names as the language does", () => {
    expect(peopleNames(["l", "t", "z"], PEOPLE, "en")).toBe("Léa, Tom, and Zoé")
    expect(peopleNames(["l", "t"], PEOPLE, "fr")).toBe("Léa et Tom")
    expect(peopleNames(["l"], PEOPLE, "fr")).toBe("Léa")
  })

  it("says nothing when nobody is known", () => {
    expect(peopleNames([], PEOPLE, "en")).toBeNull()
    expect(peopleNames(["gone"], PEOPLE, "en")).toBeNull()
  })
})

describe("inOrder", () => {
  it("keeps the order taken at the start, with anyone new after", () => {
    const later = [soul("n", "Nils"), ...PEOPLE]
    expect(inOrder(later, ["z", "gone", "l", "t"]).map((s) => s.id)).toEqual(["z", "l", "t", "n"])
  })
})

describe("peopleSave", () => {
  it("writes nothing when the set is the one the choice started from", () => {
    expect(peopleSave(["l", "t"], ["t", "l"], PEOPLE)).toBeNull()
    expect(peopleSave([], [], PEOPLE)).toBeNull()
  })

  it("sends everyone, and names the ones added", () => {
    expect(peopleSave(["l"], ["l", "t"], PEOPLE)).toEqual({ soulIds: ["l", "t"], added: ["t"] })
  })

  it("can leave nobody", () => {
    expect(peopleSave(["l"], [], PEOPLE)).toEqual({ soulIds: [], added: [] })
  })

  it("leaves out a person who no longer exists, which the server would refuse", () => {
    expect(peopleSave(["gone", "l"], ["gone", "l", "t"], PEOPLE)).toEqual({ soulIds: ["l", "t"], added: ["t"] })
  })
})

describe("doneRetries", () => {
  it("turns Done into Retry after a failed save only", () => {
    expect(doneRetries({ from: "save", message: "no" })).toBe(true)
    // After a failed add the Add row, which still holds the name, is what retries.
    expect(doneRetries({ from: "add", message: "no" })).toBe(false)
    expect(doneRetries(null)).toBe(false)
  })
})

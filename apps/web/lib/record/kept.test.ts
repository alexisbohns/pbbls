import { describe, expect, it, vi } from "vitest"
import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { momentErrorKey, MomentWriteError } from "@/lib/data/moment-write-error"
import type { Moment, MomentPebble, PebbleSnap } from "@/lib/types"
import {
  closeSentence,
  completeFrom,
  completeHref,
  doneHref,
  keptDoors,
  keptFields,
  keptFieldsPayload,
  keptFieldsSaver,
  keptFrom,
  keptHref,
  keptView,
} from "./kept"

const moment = (over: Partial<Moment> = {}) => ({ id: "abc", soul_ids: [], pebble: null, ...over }) as unknown as Moment
const pebble = {} as MomentPebble

describe("keptDoors", () => {
  it("asks who was there, then offers the pebble", () => {
    expect(keptDoors(moment())).toEqual(["people", "pebble"])
  })

  it("drops a door whose answer exists", () => {
    expect(keptDoors(moment({ soul_ids: ["s1"] }))).toEqual(["pebble"])
    expect(keptDoors(moment({ pebble }))).toEqual(["people"])
    expect(keptDoors(moment({ soul_ids: ["s1"], pebble }))).toEqual([])
  })
})

describe("keptView", () => {
  it("waits for the store, and calls a moment gone only once it has loaded", () => {
    expect(keptView(true, undefined)).toBe("loading")
    expect(keptView(false, undefined)).toBe("gone")
    expect(keptView(false, moment())).toBe("kept")
    // A reload behind a moment already on screen keeps it there.
    expect(keptView(true, moment())).toBe("kept")
  })
})

describe("where the kept page leads", () => {
  it("reads only the values it knows from the address", () => {
    expect(keptFrom("camera")).toBe("camera")
    expect(keptFrom("kept")).toBeNull()
    expect(keptFrom(undefined)).toBeNull()
    expect(completeFrom("kept")).toBe("kept")
    expect(completeFrom("camera")).toBe("camera")
    expect(completeFrom("capture")).toBeNull()
    expect(completeFrom(["kept", "camera"])).toBeNull()
  })

  it("remembers the camera through the sentence and back", () => {
    expect(keptHref("abc", null)).toBe("/record/kept/abc")
    expect(keptHref("abc", "kept")).toBe("/record/kept/abc")
    expect(keptHref("abc", "camera")).toBe("/record/kept/abc?from=camera")
    expect(completeHref("abc", null)).toBe("/record/complete/abc?from=kept")
    expect(completeHref("abc", "camera")).toBe("/record/complete/abc?from=camera")
  })

  it("closes on the Path at this moment, or on Home after the camera", () => {
    expect(doneHref("abc", null)).toBe("/path?focus=abc")
    expect(doneHref("abc", "camera")).toBe("/home")
  })

  it("closes the sentence back to where it was opened", () => {
    expect(closeSentence("abc", "kept")).toEqual({ href: "/record/kept/abc", replace: true })
    expect(closeSentence("abc", "camera")).toEqual({ href: "/record/kept/abc?from=camera", replace: true })
    expect(closeSentence("abc", null)).toEqual({ href: "/pebble/abc", replace: false })
  })
})

const SNAP: PebbleSnap = { id: "s1", storage_path: "u/s1", sort_order: 0 }
const shot = (over: Partial<Moment> = {}) =>
  moment({ name: null, description: null, happened_at: "2026-12-23T17:52:00+00:00", snaps: [SNAP], ...over })

describe("keptFieldsPayload", () => {
  it("is null when nothing changed", () => {
    expect(keptFieldsPayload(shot(), keptFields(shot()))).toBeNull()
    const named = shot({ name: "Le canal", description: "Léa" })
    expect(keptFieldsPayload(named, { ...keptFields(named), name: " Le canal " })).toBeNull()
    // The same second, written another way.
    expect(keptFieldsPayload(named, { ...keptFields(named), happenedAt: "2026-12-23T17:52:00.400Z" })).toBeNull()
  })

  it("sends only what changed, and never the photos", () => {
    expect(keptFieldsPayload(shot({ id: "ABC" }), { ...keptFields(shot()), name: " Le canal " })).toEqual({
      id: "abc",
      name: "Le canal",
    })
    expect(keptFieldsPayload(shot(), { ...keptFields(shot()), description: "Léa" })).toEqual({
      id: "abc",
      description: "Léa",
    })
    expect(keptFieldsPayload(shot(), { ...keptFields(shot()), happenedAt: "2026-12-24T08:00:00.900Z" })).toEqual({
      id: "abc",
      happened_at: "2026-12-24T08:00:00Z",
    })
  })

  it("clears the name of a photo, never of a moment that has nothing else", () => {
    const cleared = { name: " ", description: "Léa", happenedAt: "2026-12-23T17:52:00Z" }
    expect(keptFieldsPayload(shot({ name: "Le canal", description: "Léa" }), cleared)).toEqual({ id: "abc", name: "" })
    expect(keptFieldsPayload(shot({ name: "Le canal", snaps: [] }), cleared)).toBeNull()
  })
})

describe("keptFieldsSaver", () => {
  const fields = (over: Partial<ReturnType<typeof keptFields>> = {}) => ({ ...keptFields(shot()), ...over })

  it("compares with what it saved last, not with the moment it opened on", async () => {
    const send = vi.fn(async (payload: SaveMomentPayload) => void payload)
    const save = keptFieldsSaver(shot(), send)
    await save(fields({ name: "Le canal" }))
    await save(fields({ name: "Le canal" }))
    await save(fields({ name: "Le canal", description: "Léa" }))
    // Back to the first text: a change all the same.
    await save(fields())
    expect(send.mock.calls.map(([payload]) => payload)).toEqual([
      { id: "abc", name: "Le canal" },
      { id: "abc", description: "Léa" },
      { id: "abc", name: "", description: "" },
    ])
  })

  it("sends a field again after a failure, even set back: the lost save may have landed", async () => {
    const send = vi.fn(async (payload: SaveMomentPayload) => void payload)
    send.mockRejectedValueOnce(new Error("offline"))
    const save = keptFieldsSaver(shot(), send)
    await expect(save(fields({ name: "Le canal" }))).rejects.toThrow("offline")
    await save(fields())
    expect(send).toHaveBeenLastCalledWith({ id: "abc", name: "" })
  })

  it("refuses to empty a moment, rather than dropping its words in silence", async () => {
    const send = vi.fn(async (payload: SaveMomentPayload) => void payload)
    const save = keptFieldsSaver(shot({ name: "Le canal", snaps: [] }), send)
    const refused = await save(fields({ name: "", description: "Léa" })).catch((err: unknown) => err)
    expect(refused).toBeInstanceOf(MomentWriteError)
    expect(momentErrorKey(refused)).toBe("momentEmpty")
    expect(send).not.toHaveBeenCalled()
  })
})

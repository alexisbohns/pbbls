import { describe, expect, it, vi } from "vitest"
import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { momentErrorKey, MomentWriteError } from "@/lib/data/moment-write-error"
import type { Moment, MomentPebble, PebbleSnap } from "@/lib/types"
import {
  closeSentence,
  completeFrom,
  completeHref,
  doneHref,
  editFields,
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
const VOICE = { id: "v1", storage_path: "u/v1/voice.m4a", duration_ms: 42000 }

describe("keptDoors", () => {
  it("asks who was there, offers the pebble, then a voice", () => {
    expect(keptDoors(moment(), true)).toEqual(["people", "pebble", "voice"])
  })

  it("drops a door whose answer exists", () => {
    expect(keptDoors(moment({ soul_ids: ["s1"] }), false)).toEqual(["pebble"])
    expect(keptDoors(moment({ pebble }), false)).toEqual(["people"])
    expect(keptDoors(moment({ soul_ids: ["s1"], pebble }), false)).toEqual([])
  })

  it("offers a voice only where one can be recorded, and only when there is none", () => {
    expect(keptDoors(moment(), false)).toEqual(["people", "pebble"])
    expect(keptDoors(moment({ voice: VOICE }), true)).toEqual(["people", "pebble"])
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

  it("remembers the voice everywhere, and closes on the Path", () => {
    expect(keptFrom("voice")).toBe("voice")
    expect(completeFrom("voice")).toBe("voice")
    expect(keptHref("abc", "voice")).toBe("/record/kept/abc?from=voice")
    expect(completeHref("abc", "voice")).toBe("/record/complete/abc?from=voice")
    expect(doneHref("abc", "voice")).toBe("/path?focus=abc")
    expect(closeSentence("abc", "voice", { byDoor: false, pushed: 2 })).toEqual({ replace: "/record/kept/abc?from=voice" })
    expect(closeSentence("abc", "voice", { byDoor: true, pushed: 2 })).toEqual({ go: -3 })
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

  it("saves the words of a nameless voice, as long as the voice is there", async () => {
    const send = vi.fn(async (payload: SaveMomentPayload) => void payload)
    let voice: Moment["voice"] = VOICE
    const save = keptFieldsSaver(shot({ snaps: [], voice }), send, () => voice)
    await save(fields({ description: "Léa rit" }))
    expect(send).toHaveBeenLastCalledWith({ id: "abc", description: "Léa rit" })
    // Removed while the page is open.
    voice = null
    await expect(save(fields({ description: "Léa" }))).rejects.toBeInstanceOf(MomentWriteError)
  })

  it("lets the name go once a voice was added", async () => {
    const send = vi.fn(async (payload: SaveMomentPayload) => void payload)
    let voice: Moment["voice"] = null
    const save = keptFieldsSaver(shot({ name: "Le canal", snaps: [], voice }), send, () => voice)
    voice = VOICE
    await save(fields({ name: "" }))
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

describe("closeSentence", () => {
  const byDoor = (pushed: number) => ({ byDoor: true, pushed })

  it("goes back to the kept page's own entry, whatever the step", () => {
    // ✕ on the first step, then on a later one (a resumed draft lands there).
    expect(closeSentence("abc", "kept", byDoor(0))).toEqual({ go: -1 })
    expect(closeSentence("abc", "kept", byDoor(3))).toEqual({ go: -4 })
    expect(closeSentence("abc", "camera", byDoor(2))).toEqual({ go: -3 })
  })

  it("leaves Back from the kept page leading out, however many trips were made", () => {
    const entries = ["before", "kept"]
    let at = 1
    const push = (entry: string) => {
      entries.splice(++at, Infinity, entry)
    }
    for (const [forward, back] of [
      [3, 0],
      [4, 2],
    ]) {
      push("sentence:0")
      for (let step = 1; step <= forward; step++) push(`sentence:${step}`)
      // Back within the sentence: the position counts, not the furthest step.
      at -= back
      const exit = closeSentence("abc", "kept", byDoor(forward - back))
      if ("go" in exit) at += exit.go
      expect(entries[at]).toBe("kept")
    }
  })

  it("replaces with the kept page after a reload or from a typed address", () => {
    const direct = { byDoor: false, pushed: 2 }
    expect(closeSentence("abc", "kept", direct)).toEqual({ replace: "/record/kept/abc" })
    expect(closeSentence("abc", "camera", direct)).toEqual({ replace: "/record/kept/abc?from=camera" })
  })

  it("goes to the moment's page when the sentence was not opened from the kept page", () => {
    expect(closeSentence("abc", null, byDoor(2))).toEqual({ push: "/pebble/abc" })
  })
})

describe("editFields", () => {
  const long = "a".repeat(45)
  const draft = { name: long, description: "", happenedAt: "2026-12-23T17:52:00Z" }

  it("leaves a longer name from another device alone while something else changes", () => {
    expect(editFields(draft, { description: "Léa" })).toEqual({ ...draft, description: "Léa" })
    expect(editFields(draft, { happenedAt: "2026-12-24T08:00:00Z" }).name).toBe(long)
  })

  it("holds a name typed here to its limit", () => {
    expect(editFields(draft, { name: `${long}b` }).name).toBe("a".repeat(40))
  })
})

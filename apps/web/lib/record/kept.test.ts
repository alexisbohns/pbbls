import { describe, expect, it } from "vitest"
import type { Moment, MomentPebble } from "@/lib/types"
import { closeSentence, completeFrom, completeHref, doneHref, keptDoors, keptFrom, keptHref, keptView } from "./kept"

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

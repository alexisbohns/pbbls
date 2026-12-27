import { describe, expect, it } from "vitest"
import { stoneFor } from "@pbbls/stones/stone-for"
import { IOS_DETAIL_COMPLETED } from "@/lib/data/__fixtures__/moments-captured"
import { momentPebbleFromRow } from "@/lib/data/moment-row"
import type { MomentPebble } from "@/lib/types"
import { pebbleInputs } from "./pebble-inputs"

const JOY = "332cabe9-c76d-d737-bba6-f2d7024de808"
const FEAR = "second"
const PALETTES = new Map([
  [JOY, { category_slug: "joy" }],
  [FEAR, { category_slug: "fear" }],
])

/** A pebble as the server sends it, with what a test changes. */
function pebble(changes: Record<string, unknown> = {}): MomentPebble {
  const read = momentPebbleFromRow({ ...JSON.parse(IOS_DETAIL_COMPLETED).pebble, ...changes })
  if (!read) throw new Error("the captured pebble did not decode")
  return read
}

describe("pebbleInputs", () => {
  it("draws a captured pebble by its own id, with its sign", () => {
    const inputs = pebbleInputs(pebble(), PALETTES, 40)
    expect(inputs).toMatchObject({ positiveness: 1, intensity: 2, families: ["joy"], displayed: 40 })
    expect(inputs.pebbleId).toBe("bdbc0b70-f8db-46ef-873f-f93a1ccd72dc")
    expect(inputs.strokes).toHaveLength(5)
    expect(stoneFor(inputs).material).toBe("starry-opal")
  })

  it("lets the second emotion change the matter, the main one first", () => {
    const inputs = pebbleInputs(pebble({ secondary_emotion_id: FEAR }), PALETTES, 40)
    expect(inputs.families).toEqual(["joy", "fear"])
    expect(stoneFor(inputs).material).toBe("onyx")
  })

  it("leaves out an emotion it does not know", () => {
    expect(pebbleInputs(pebble({ secondary_emotion_id: "new" }), PALETTES, 40).families).toEqual(["joy"])
    expect(pebbleInputs(pebble({ emotion_id: "new" }), PALETTES, 40).families).toEqual([])
  })
})

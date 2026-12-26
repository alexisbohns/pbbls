import { describe, expect, it } from "vitest"
import { densityOf, pictureKey, type PictureJob } from "./picture-key"

const base: PictureJob = {
  inputs: { positiveness: 1, intensity: 2, families: ["joy", "fear"], strokes: [{ d: "M0 0L10 10", width: 6 }], pebbleId: "0B1C", displayed: 44 },
  density: 2,
  night: false,
}
const withInputs = (change: Partial<PictureJob["inputs"]>): PictureJob => ({ ...base, inputs: { ...base.inputs, ...change } })

describe("pictureKey", () => {
  it("is the same for the same stone, however its inputs were built", () => {
    expect(pictureKey(structuredClone(base))).toBe(pictureKey(base))
    expect(pictureKey(withInputs({ pebbleId: "0b1c" }))).toBe(pictureKey(base))
  })

  it("changes with each thing the picture depends on", () => {
    const others = [
      withInputs({ positiveness: 0 }),
      withInputs({ intensity: 3 }),
      withInputs({ families: ["fear", "joy"] }),
      withInputs({ families: ["joy"] }),
      withInputs({ strokes: [{ d: "M0 0L10 11", width: 6 }] }),
      withInputs({ strokes: null }),
      withInputs({ pebbleId: "0b1d" }),
      withInputs({ displayed: 45 }),
      { ...base, density: 3 },
      { ...base, night: true },
    ].map(pictureKey)
    expect(new Set([...others, pictureKey(base)]).size).toBe(others.length + 1)
  })
})

describe("densityOf", () => {
  it("stays between one and three", () => {
    expect([0.5, 1, 2.625, 4, NaN].map(densityOf)).toEqual([1, 1, 2.63, 3, 1])
  })
})

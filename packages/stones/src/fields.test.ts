import { describe, expect, it } from "vitest"
import { nearestSides, opticalCentre, solveMembrane } from "../scripts/solve-fields"
import { SHAPES } from "./data/shapes"
import { FIELD_SHAPES, decodeFields, shapeField } from "./fields"

const rounded = (value: number) => Math.fround(Math.round(value * 1e4) / 1e4)

describe("the fields file", () => {
  // The search behind the distance is the slow, sure one: every side, for every cell. It takes 6 s on CI.
  it("gives the exact distance to every outline", () => {
    for (const [size, polarity] of FIELD_SHAPES) {
      const { distance } = nearestSides(SHAPES[size][polarity].pts)
      const field = shapeField(size, polarity)
      expect(field.distance.every((value, i) => value === rounded(distance[i])), `${size} ${polarity}`).toBe(true)
    }
  }, 60_000)

  it("holds the dome that its script solves", () => {
    const { distance } = nearestSides(SHAPES.medium.highlight.pts)
    const membrane = solveMembrane(distance)
    const field = shapeField("medium", "highlight")
    expect(field.membrane.every((value, i) => value === rounded(membrane[i]))).toBe(true)
    expect(field.centre).toEqual(opticalCentre(distance, membrane))
  })

  it("refuses a file of another version", () => {
    expect(() => decodeFields(new ArrayBuffer(12))).toThrow(/expected/)
  })
})

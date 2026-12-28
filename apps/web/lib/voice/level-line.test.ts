import { describe, expect, it } from "vitest"
import { barScale, easeLevel, LEVEL_BARS } from "./level-line"

describe("the level line", () => {
  it("grows with the voice, within its box, and never goes flat", () => {
    for (const shape of LEVEL_BARS) {
      expect(barScale(shape, 0)).toBeGreaterThan(0)
      expect(barScale(shape, 0.5)).toBeGreaterThan(barScale(shape, 0))
      expect(barScale(shape, 1)).toBeCloseTo(shape)
      expect(barScale(shape, 4)).toBeLessThanOrEqual(1)
    }
  })

  it("rises faster than it falls", () => {
    expect(easeLevel(0, 1)).toBeGreaterThan(1 - easeLevel(1, 0))
  })
})

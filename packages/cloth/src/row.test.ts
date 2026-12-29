import { describe, expect, it } from "vitest"
import { rowOf } from "./row"

const BAND = { side: 54, gap: 26, end: 26, viewport: 393 }

describe("rowOf", () => {
  it("centres a row that fits", () => {
    expect(rowOf({ ...BAND, widths: [40, 40] })).toEqual({ width: 393, centres: [149.5, 243.5], scrolls: false })
  })

  it("gives nobody nothing to scroll", () => {
    expect(rowOf({ ...BAND, widths: [] })).toEqual({ width: 393, centres: [], scrolls: false })
  })

  it("gives a long name its own width", () => {
    expect(rowOf({ ...BAND, widths: [120, 40] }).centres).toEqual([26 + 63.5 + 60, 26 + 63.5 + 120 + 26 + 34])
  })

  it("does not scroll a row exactly as wide as the screen", () => {
    expect(rowOf({ ...BAND, widths: [40, 40], viewport: 214 })).toEqual({ width: 214, centres: [60, 154], scrolls: false })
  })

  it("cuts someone when the row goes past the screen", () => {
    const { centres, scrolls } = rowOf({ ...BAND, widths: Array(6).fill(40) })
    expect(scrolls).toBe(true)
    expect(centres.some((x) => x - 34 < 393 - 8 && x + 34 > 393 + 8)).toBe(true)
  })

  it("widens the gaps by no more than it takes", () => {
    // The screen's edge falls between the fourth and the fifth; nine more points a gap bring the fourth under it.
    expect(rowOf({ ...BAND, widths: Array(6).fill(40) })).toEqual({
      width: 635,
      centres: [60, 163, 266, 369, 472, 575],
      scrolls: true,
    })
  })

  it("leaves the gaps alone when someone is already cut", () => {
    expect(rowOf({ ...BAND, widths: Array(6).fill(40), viewport: 340 }).centres).toEqual([60, 154, 248, 342, 436, 530])
  })

  it("keeps the gaps when no widening would cut anyone", () => {
    // The edge falls between the two, and widening only takes the second farther from it.
    expect(rowOf({ ...BAND, widths: [40, 40], viewport: 100 })).toEqual({ width: 214, centres: [60, 154], scrolls: true })
  })

  it("widens a gap by 24 points at most", () => {
    // Past the second person: each extra point brings them a point closer to the edge.
    const two = { ...BAND, widths: [40, 40] }
    expect(rowOf({ ...two, viewport: 204 })).toEqual({ width: 238, centres: [60, 178], scrolls: true })
    expect(rowOf({ ...two, viewport: 205 })).toEqual({ width: 214, centres: [60, 154], scrolls: true })
  })
})

import { describe, expect, it } from "vitest"
import { fewest, piecesOf, traced, type Hand, type Ink, type Line } from "./trace"

const HAND: Hand = { off: 2, dot: 70, step: 3, smooth: 14 }
const THICK = 18

/** A pen's lines on a sheet: every pixel within half its width, its ends cut square and its turns round. */
function inked(lines: Line[], thick = THICK): Ink {
  const [width, height] = [400, 400]
  const on = Uint8Array.from({ length: width * height }, (_, at) => {
    const [x, y] = [(at % width) + 0.5, Math.floor(at / width) + 0.5]
    return lines.some((line) => line.slice(1).some(([bx, by], i) => {
      const [ax, ay] = line[i]
      if (i > 0 && Math.hypot(x - ax, y - ay) <= thick / 2) return true
      const long = Math.hypot(bx - ax, by - ay)
      const along = ((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / long
      return along >= 0 && along <= long && Math.abs((x - ax) * (by - ay) - (y - ay) * (bx - ax)) / long <= thick / 2
    })) ? 1 : 0
  })
  return { width, height, on }
}
const near = (a: Line[number], b: Line[number]) => Math.hypot(a[0] - b[0], a[1] - b[1])

describe("traced", () => {
  it("follows a square bar from end to end, short of each by half its width, without a spur", () => {
    const lines = traced(inked([[[200, 60], [200, 340]]]), HAND)
    expect(lines).toHaveLength(1)
    expect(lines[0]).toHaveLength(2)
    const ys = lines[0].map(([, y]) => y).sort((a, b) => a - b)
    expect(Math.abs(ys[0] - 69)).toBeLessThan(2.5)
    expect(Math.abs(ys[1] - 331)).toBeLessThan(2.5)
    for (const [x] of lines[0]) expect(Math.abs(x - 200)).toBeLessThan(1.5)
  })

  it("lets a line pass straight where another one meets it", () => {
    const lines = traced(inked([[[60, 100], [340, 100]], [[200, 100], [200, 340]]]), HAND)
    expect(lines).toHaveLength(2)
    const bar = lines.find((line) => line.every(([, y]) => Math.abs(y - 100) < 2))
    expect(bar).toBeDefined()
    const stem = lines.find((line) => line !== bar)
    expect(Math.min(...(stem ?? []).map(([, y]) => y))).toBeLessThan(103)
  })

  it("takes a sharp corner to its point, in one line", () => {
    const [line, ...more] = traced(inked([[[120, 60], [200, 320], [280, 60]]]), HAND)
    expect(more).toEqual([])
    const foot = line.reduce((low, at) => (at[1] > low[1] ? at : low))
    expect(near(foot, [200, 320])).toBeLessThan(14)
  })

  it("closes a ring, and makes a dot of a spot", () => {
    const ring: Line = Array.from({ length: 73 }, (_, i) => [200 + 90 * Math.cos((i * Math.PI) / 36), 200 + 90 * Math.sin((i * Math.PI) / 36)])
    const [line] = traced(inked([ring]), HAND)
    expect(line[0]).toEqual(line[line.length - 1])
    for (const at of line) expect(Math.abs(near(at, [200, 200]) - 90)).toBeLessThan(2.5)

    const [dot] = traced(inked([[[190, 200], [214, 200]]], 24), HAND)
    expect(dot).toHaveLength(1)
    expect(near(dot[0], [202, 200])).toBeLessThan(1.5)
  })
})

describe("the tools", () => {
  it("part the pieces of ink that do not touch", () => {
    expect(piecesOf(inked([[[60, 60], [60, 200]], [[200, 60], [200, 200]]]))).toHaveLength(2)
  })

  it("keep the fewest sides within reach of a curve", () => {
    const arc: Line = Array.from({ length: 91 }, (_, i) => [100 * Math.cos((i * Math.PI) / 180), 100 * Math.sin((i * Math.PI) / 180)])
    expect(fewest(arc, 0.01).length).toBeGreaterThan(fewest(arc, 2).length)
    // A side that strays by 2 from a circle of 100 spans 22 of its degrees: five sides for 90.
    expect(fewest(arc, 2)).toHaveLength(6)
    expect(fewest([[0, 0], [1, 0], [2, 0], [3, 0]], 0.1)).toEqual([[0, 0], [3, 0]])
  })
})

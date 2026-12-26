import { describe, expect, it } from "vitest"
import drawings from "../golden/drawings.json"
import signs from "../golden/signs.json"
import { MAX_SEGMENTS, SIGN_SIDE, namedSign, signFrom, signSegments, type Sign } from "./sign"

const one = (d: string, width = 6) => signFrom([{ d, width }])
const segments = (sign: Sign | null) => (sign ? signSegments(sign).segments.length / 4 : 0)
const reach = (sign: Sign | null) => (sign ? Math.max(sign.width, sign.height) : 0)

describe("reading a drawing", () => {
  it("reads the same shape however it is written", () => {
    const square = one("M10,10 L60,10 L60,60 L10,60 Z")?.key
    expect(one("m10 10 50 0 0 50-50 0z")?.key).toBe(square)
    expect(one("M10 10H60V60H10V10")?.key).toBe(square)
    expect(one("M1e1,1.0E+1 h.5e2 v50 h-50 z")?.key).toBe(square)
    // The box it was drawn in does not matter.
    expect(one("M1,1 L6,1 L6,6 L1,6 Z", 1)?.key).toBe(square)
  })

  it("follows curves, their short forms and arcs", () => {
    expect(one("M0 0C0 30 50 30 50 0S100-30 100 0")?.key).toBe(one("M0 0C0 30 50 30 50 0C50-30 100-30 100 0")?.key)
    expect(one("M0 0Q25 40 50 0T100 0")?.key).toBe(one("M0 0Q25 40 50 0Q75-40 100 0")?.key)
    const circle = one("M0 50A50 50 0 1 1 100 50A50 50 0 1 1 0 50z")
    const middle = SIGN_SIDE / 2
    for (const [x, y] of circle?.strokes[0] ?? []) expect(Math.hypot(x - middle, y - middle)).toBeCloseTo(middle, 1)
    // Flags glued to what follows them.
    expect(one("M0 50a50 50 0 01100 0")?.key).toBe(one("M0 50A50 50 0 0 1 100 50")?.key)
  })

  it("gives no sign, and never throws, for what cannot be read", () => {
    for (const bad of [null, undefined, [], [{ d: "" }], [{ d: "hello" }], [{ d: "M" }], [{ d: "M10,10" }], [{ d: "M NaN NaN L 1 1" }], [{ d: "M0 0 L1e300 5" }], [{ d: "10 10 L 20 20" }]]) {
      expect(signFrom(bad), JSON.stringify(bad)).toBeNull()
    }
    const wrong: unknown = [null, { d: 12 }, { path: "M0 0 L9 9" }, "M0 0"]
    expect(signFrom(wrong as Parameters<typeof signFrom>[0])).toBeNull()
  })

  it("keeps what comes before a mistake", () => {
    expect(one("M0 0 L50 0 L50 50 L oops")?.key).toBe(one("M0 0 L50 0 L50 50")?.key)
  })
})

describe("fitting the shader", () => {
  it("simplifies a dense drawing instead of cutting it", () => {
    const sign = signFrom(drawings.scribble)
    expect(segments(sign)).toBeLessThanOrEqual(MAX_SEGMENTS)
    expect(segments(sign)).toBeGreaterThan(MAX_SEGMENTS / 2)
    expect(sign?.strokes).toHaveLength(3)
    // The tips of its curves may go, by a hundredth at most.
    expect(Math.abs(reach(sign) - SIGN_SIDE)).toBeLessThan(SIGN_SIDE / 100)
  })

  it("keeps to the limit with more strokes than segments", () => {
    const rain = Array.from({ length: 2000 }, (_, i) => ({ d: `M${i % 50} ${(i / 50) | 0}l3 ${i % 7}`, width: 1 }))
    expect(segments(signFrom(rain))).toBeLessThanOrEqual(MAX_SEGMENTS)
    const dots = Array.from({ length: 300 }, (_, i) => ({ d: `M${(i % 20) * 10} ${((i / 20) | 0) * 10} l0 0`, width: 6 }))
    expect(segments(signFrom(dots))).toBe(300)
  })

  it("does not need to simplify the eighteen domains", () => {
    for (const [name, paths] of Object.entries(signs)) {
      expect(segments(signFrom(paths.map((d) => ({ d, width: 6 })))), name).toBeLessThan(MAX_SEGMENTS)
    }
    expect(Object.keys(signs)).toHaveLength(18)
  })
})

describe("small marks", () => {
  it("makes a dot of a touch of the pen, alone or among lines", () => {
    const face = signFrom(drawings.face)
    expect(face?.strokes.map((stroke) => stroke.length)).toEqual([expect.any(Number), 14, 14, expect.any(Number), 2])
    const dot = signFrom(drawings.dot)
    expect(segments(dot)).toBeGreaterThan(0)
    // Its own box is small, its scale is not: it stays a dot.
    expect(reach(dot) / 2 / (dot?.half ?? 1)).toBeLessThan(0.1)
  })

  it("does not taper a dot or a short dash to nothing", () => {
    // Only the two ends of the mouth are places where the tool lifts.
    expect(signFrom(drawings.face)?.ends).toHaveLength(2)
  })
})

describe("the key", () => {
  it("is the drawing's content", () => {
    expect(namedSign("wave").key).toBe(namedSign("wave").key)
    const keys = Object.values(signs).map((paths) => signFrom(paths.map((d) => ({ d })))?.key)
    expect(new Set(keys).size).toBe(18)
    expect(one("M0 0L50 0")?.key).not.toBe(one("M0 0L0 50")?.key)
  })
})

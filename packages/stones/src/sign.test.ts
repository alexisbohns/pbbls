import { describe, expect, it } from "vitest"
import drawings from "../golden/drawings.json"
import signs from "../golden/signs.json"
import { MAX_SEGMENTS, SIGN_SIDE, namedSign, signFrom, signSegments, type GlyphStroke, type Polyline, type Sign } from "./sign"

const one = (d: string, width = 6) => signFrom([{ d, width }])
const segments = (sign: Sign | null) => (sign ? signSegments(sign).segments.length / 4 : 0)
const reach = (sign: Sign | null) => (sign ? Math.max(sign.width, sign.height) : 0)

const extent = (stroke: Polyline) => {
  const xs = stroke.map(([x]) => x)
  const ys = stroke.map(([, y]) => y)
  return [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)]
}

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

/** Lines up and down, `n` points from left to right. */
const zigzag = (n: number, tall: number) => `M0 0${Array.from({ length: n }, (_, i) => `L${((i * 160) / n).toFixed(3)} ${(i & 1) * tall}`).join("")}`

describe("sharing the segments", () => {
  it("takes them from what is dense, and leaves a simple stroke whole", () => {
    const sign = signFrom([
      { d: "M0 0H160V160H0Z", width: 6 },
      { d: zigzag(1000, 60), width: 6 },
      { d: "M40 120L90 150L140 120", width: 6 },
    ])
    expect(sign?.strokes[0]).toEqual([[0, 0], [160, 0], [160, 160], [0, 160], [0, 0]])
    expect(sign?.strokes[2]).toEqual([[40, 120], [90, 150], [140, 120]])
    const [, y0, , y1] = extent(sign?.strokes[1] ?? [])
    expect([y0, y1]).toEqual([0, 60])
    expect(segments(sign)).toBe(MAX_SEGMENTS)
  })

  it("thins many equal strokes alike", () => {
    const many = signFrom(Array.from({ length: 150 }, (_, i) => ({ d: `M${i} 0l1 60l1 -60l1 60l1 -60l1 60`, width: 1 })))
    expect(many?.strokes).toHaveLength(150)
    expect(segments(many)).toBe(MAX_SEGMENTS)
    for (const stroke of many?.strokes ?? []) expect(stroke.length).toBeGreaterThan(2)
  })

  it("keeps the drawing's extent when there are more strokes than segments", () => {
    const frame = { d: "M0 0H200V200H0Z", width: 1 }
    const rain = Array.from({ length: 2000 }, (_, i) => ({ d: `M${4 * (i % 50)} ${5 * ((i / 50) | 0)}l1 3`, width: 1 }))
    const sign = signFrom([frame, ...rain])
    expect(sign?.strokes[0]).toHaveLength(5)
    expect(segments(sign)).toBeGreaterThan(MAX_SEGMENTS * 0.8)
    // The rain is thinner, and still falls everywhere.
    const alone = signFrom(rain)
    const quarters = [0, 0, 0, 0]
    for (const [[x, y]] of alone?.strokes ?? []) quarters[(x > 80 ? 1 : 0) + (y > 80 ? 2 : 0)]++
    for (const count of quarters) expect(count).toBeGreaterThan(100)
  })

  it("keeps the dots of a dense drawing round", () => {
    const sign = signFrom([{ d: zigzag(1000, 60), width: 6 }, { d: "M80 100l0 0", width: 6 }])
    expect(sign?.strokes[1]).toHaveLength(14)
    expect(segments(sign)).toBe(MAX_SEGMENTS)
  })
})

describe("anything at all", () => {
  const giant: Record<string, GlyphStroke[]> = {
    "many paths in one": [{ d: "M0 0L9 9".repeat(1e6) }],
    "5,000 points": [{ d: zigzag(5000, 100) }],
    "40,000 points": [{ d: zigzag(40000, 100) }],
    "a million points": [{ d: zigzag(1e6, 100) }],
    "curves": [{ d: `M0 0${"C0 900 900 0 900 900S0 0 0 0".repeat(20000)}` }],
    "arcs": [{ d: `M0 0${"a50 20 30 1 1 9 9".repeat(20000)}` }],
    "digits": [{ d: `M0 0L${"1".repeat(1e6)} 5` }],
    "many strokes": Array.from({ length: 200000 }, (_, i) => ({ d: `M${i % 100} ${i % 77}l5 5` })),
  }

  it("engraves strokes too short to see as dots", () => {
    const sign = signFrom([{ d: "M0 0l1e-9 0", width: 1e-300 }, { d: "M10 10l1e-9 0", width: 1e-300 }])
    expect(segments(sign)).toBeGreaterThan(0)
  })

  it.each(Object.entries(giant))("is read at once: %s", (_, strokes) => {
    signFrom([{ d: zigzag(900, 9) }])
    const start = performance.now()
    const sign = signFrom(strokes)
    // Some 20 ms on a laptop; the margin is for a busy CI.
    expect(performance.now() - start).toBeLessThan(250)
    expect(segments(sign)).toBeLessThanOrEqual(MAX_SEGMENTS)
  })

  it("keeps what it had the time to read", () => {
    const sign = signFrom([{ d: zigzag(40000, 100) }])
    expect(segments(sign)).toBe(MAX_SEGMENTS)
    expect(reach(sign)).toBeCloseTo(SIGN_SIDE, 0)
  })

  it("never gives a number that is not one", () => {
    const sizes = ["0", "1e-300", "1e-9", ".5", "3", "10", "1e5", "-7", "1e6"]
    const pick = (n: number) => sizes[n % sizes.length]
    for (let i = 0; i < 6000; i++) {
      const n = (k: number) => pick(Math.floor(i / 7 ** (k % 4)) + k)
      const d = `M${n(1)} ${n(2)}a${pick(i)} ${pick(Math.floor(i / 9))} ${n(3)} ${i & 1} ${(i >> 1) & 1} ${pick(Math.floor(i / 81))} ${pick(Math.floor(i / 729))}L${n(4)} ${n(5)}`
      const sign = signFrom([{ d, width: i % 3 ? 6 : 1e-300 }])
      if (!sign) continue
      const { segments: numbers, pens } = signSegments(sign)
      const all = [...numbers, ...pens, sign.mx, sign.my, sign.half, sign.width, sign.height, sign.density, ...sign.ends.flat()]
      expect(all.every(Number.isFinite), d).toBe(true)
    }
    const tiny = one("M0 0 a1e-300 1e-300 0 0 1 10 10 L 50 0")
    expect(tiny?.width).toBeGreaterThan(100)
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

describe("the tool", () => {
  it("goes in square and wide, and comes out in a point", () => {
    const { pens } = signSegments(signFrom([{ d: "M0 0H100V50" }])!)
    const widths = pens.flatMap((_, i) => (i % 4 === 0 ? [pens.slice(i + 2, i + 4)] : []))
    expect(widths[0][0]).toBeLessThan(0)
    expect(widths.slice(1).flat().every((width) => width > 0)).toBe(true)
    expect(-widths[0][0]).toBeGreaterThan(1.5)
    expect(widths[widths.length - 1][1]).toBeLessThan(0.4)
  })

  it("has no end on a closed stroke", () => {
    const { pens } = signSegments(signFrom([{ d: "M0 0H100V100H0Z" }])!)
    expect(pens.every((pen) => pen >= 0)).toBe(true)
  })

  it("cuts every drawing whole, within what the shader reads", () => {
    for (const [name, strokes] of Object.entries(drawings)) {
      const sign = signFrom(strokes as GlyphStroke[])
      if (!sign) continue
      const { segments: numbers, pens } = signSegments(sign)
      expect(numbers.length / 4, name).toBeLessThanOrEqual(MAX_SEGMENTS)
      // A lone touch of the pen has no length, and still a width.
      expect(pens.every((pen, i) => Number.isFinite(pen) && (i % 4 < 2 || pen !== 0)), name).toBe(true)
    }
  })
})

describe("how large a drawing was", () => {
  it("says how large a drawing was", () => {
    expect(signFrom([{ d: "M60 60L100 90", width: 6 }])?.drawn).toBeCloseTo(40, 6)
    expect(signFrom([{ d: "M0 0L200 0", width: 6 }])?.drawn).toBeCloseTo(200, 6)
  })

  it("keeps a dot's own size, even none at all", () => {
    expect(signFrom([{ d: "M10 10l3 0", width: 6 }])?.drawn).toBeCloseTo(3, 6)
    expect(signFrom([{ d: "M10 10l0 0", width: 6 }])?.drawn).toBe(0)
  })

  it("takes a named sign's from its box", () => {
    const wave = namedSign("wave")
    expect(wave.drawn).toBe(Math.max(wave.width, wave.height))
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

import { MAX_SEGMENTS, type GlyphStroke } from "@pbbls/stones/sign"
import { describe, expect, it } from "vitest"
import inputs from "../golden/inputs.json"
import { threadOf, threadRadius } from "./thread"

type Thread = ReturnType<typeof threadOf>

const line = (n: number): GlyphStroke[] => [{ d: `M10,100 L${10 + n},100` }]

const widest = (thread: Thread) => {
  const xs = [...thread!.ends].filter((_, i) => i % 2 === 0)
  return Math.max(...xs) - Math.min(...xs)
}

/** The segments that begin a stroke. */
const startsOf = (thread: Thread) => Array.from({ length: thread!.count }, (_, i) => thread!.along[i * 4]).filter((s) => s === 0)

const strokesOf = (strokes: readonly GlyphStroke[]) => strokes.reduce((n, { d }) => n + d.match(/m/gi)!.length, 0)

describe("threadOf", () => {
  it("fits a drawing in its room and keeps a tiny one small", () => {
    expect(widest(threadOf(line(200), 54))).toBeCloseTo(54, 2)
    expect(widest(threadOf(line(45), 54))).toBeCloseTo(27, 2) // 45 / 90 of the room
  })

  it("centres the drawing and keeps y down", () => {
    const thread = threadOf([{ d: "M0,0 L200,0 L200,100" }], 160)!
    expect(thread.count).toBe(2)
    expect([...thread.ends]).toEqual([-80, -40, 80, -40, 80, -40, 80, 40])
    expect([...thread.along]).toEqual([0, 240, 0, 0, 160, 240, 0, 0])
  })

  it("leaves an empty or broken drawing out", () => {
    for (const strokes of [null, [], [{ d: "" }], [{ d: "M nonsense" }]]) expect(threadOf(strokes, 54)).toBeNull()
  })

  it("keeps a dot as one knot", () => {
    const thread = threadOf(inputs.hard.point, 54)!
    expect(thread.count).toBeGreaterThan(0)
    for (const value of [...thread.ends, ...thread.along]) expect(Number.isFinite(value)).toBe(true)
    expect(Math.max(...[...thread.ends].map(Math.abs))).toBeLessThan(threadRadius(54))
  })

  it("starts each stroke again at zero", () => {
    expect(startsOf(threadOf(inputs.people.mara, 54))).toHaveLength(strokesOf(inputs.people.mara))
  })

  it("stays within the shader's limit", () => {
    for (const strokes of Object.values(inputs.hard)) {
      const thread = threadOf(strokes, 54)!
      expect(thread.count).toBeLessThanOrEqual(MAX_SEGMENTS)
      expect([thread.ends.length, thread.along.length]).toEqual([thread.count * 4, thread.count * 4])
    }
  })
})

describe("threadRadius", () => {
  it("sets the thread's width by the size", () => {
    expect([threadRadius(30), threadRadius(54), threadRadius(150)]).toEqual([1.05, 1.35, 2.5])
  })
})

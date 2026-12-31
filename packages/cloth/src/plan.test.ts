import { describe, expect, it } from "vitest"
import inputs from "../golden/inputs.json"
import { CLOTH, THREAD_SETS } from "./colours"
import { lobesOf } from "./outline"
import { STITCHES } from "./limits"
import { LETTERING, NAME } from "./lettering"
import { COLUMN_PIXELS, planOf, REACH, type Plan } from "./plan"
import { ringOf } from "./ring"
import { threadOf, threadOfName, threadRadius } from "./thread"
import { TONGUES } from "./tongue"
import type { Band, Drawing, Mark, Patch, Piece, RingPebble, Sand } from "./types"

const DAY = { density: 3, night: false }
const PEOPLE = Object.values(inputs.people)
/** How far from a drawing its thread still changes the cloth. */
const DENT = 7

const drawing = (i: number): Drawing => PEOPLE[i % PEOPLE.length]
const people = (count: number, side = 54, apart = 94): Mark[] =>
  Array.from({ length: count }, (_, i) => ({ x: 60 + i * apart, side, stitch: "back", strokes: drawing(i) }))
const band = (change: Partial<Band> = {}): Band => ({
  kind: "band", width: 393, height: 146, centre: 76, ends: false, marks: people(4), names: { top: 108, height: 24 }, ...change,
})
const patch = (change: Partial<Patch> = {}): Patch => ({
  kind: "patch", radius: 60, shape: "pentagon", threads: "garance", ground: "rays", stitching: 4, scallop: null, strokes: PEOPLE[1], ...change,
})
const month = inputs.months.type.pebbles as RingPebble[]
const sand = (side: number, pebbles: readonly RingPebble[] = month): Sand => ({ kind: "sand", side, pebbles })

const list = (value: number | readonly number[] | undefined) => (typeof value === "object" ? [...value] : [value ?? Number.NaN])
/** An array of four numbers each, one a mark. */
const fours = (plan: Plan, column: number, name: string) => {
  const flat = list(plan.uniforms[column][name])
  return Array.from({ length: Number(plan.uniforms[column].uMarkN) }, (_, i) => flat.slice(i * 4, i * 4 + 4))
}

const twelve = band({ width: 1130, marks: people(12, 54, 92) })
// So low that the pixels alone would let a column hold more marks than its uniforms.
const low = band({ width: 1130, height: 40, centre: 20, marks: people(30, 20, 34), names: null })
const pieces: Record<string, Piece> = {
  "a band": band(),
  "twelve people": twelve,
  "a band 40 points high": low,
  "the cover": band({ width: 369, height: 112, ends: true, marks: people(3, 52, 104) }),
  "the round tongue": { kind: "tongue", end: "round" },
  "the split tongue": { kind: "tongue", end: "split" },
  "a patch": patch(),
  "a patch too large for one column": patch({ radius: 84 }),
}

describe("the picture", () => {
  it("is the cloth and the room around it, at the density", () => {
    expect(planOf(band(), DAY)).toMatchObject({ material: "cotton", width: 1251, height: 510, pad: 12 })
    expect(planOf(patch(), DAY)).toMatchObject({ material: "patch", width: 420, height: 420, pad: 10 })
    expect(planOf(sand(361), DAY)).toMatchObject({ material: "sand", width: 1083, height: 1083, pad: 0 })
    const { width, height } = TONGUES.split
    expect(planOf({ kind: "tongue", end: "split" }, { density: 2, night: true })).toMatchObject({
      material: "cotton", width: (width + 24) * 2, height: (height + 24) * 2, pad: 12,
    })
  })

  it("is never cut when a length falls between two pixels", () => {
    expect(planOf(band({ width: 393.4 }), DAY).width).toBe(1253)
    expect(planOf(band(), { density: 2.625, night: false }).width).toBe(1095)
  })

  it("refuses a density that is not above 0, or is above 3", () => {
    for (const density of [0, -1, Number.NaN, 3.01, 4]) expect(() => planOf(band(), { density, night: false })).toThrow(/density/)
  })
})

describe("the columns", () => {
  for (const [name, piece] of Object.entries(pieces)) {
    for (const density of [2, 2.625, 3]) {
      it(`join without a gap or an overlap: ${name} at ${density}`, () => {
        const plan = planOf(piece, { density, night: false })
        expect(plan.uniforms).toHaveLength(plan.columns.length)
        let x = 0
        for (const { x: start, width, drawn } of plan.columns) {
          expect(start).toBe(x)
          expect(width).toBeGreaterThan(0)
          x += width
          expect(drawn.height).toBe(plan.height * 2)
          expect(drawn.width * drawn.height).toBeLessThanOrEqual(COLUMN_PIXELS)
          // What it shares with its neighbours, or up to the picture's edge.
          expect(drawn.x).toBeGreaterThanOrEqual(0)
          expect(drawn.x).toBeLessThanOrEqual(Math.max(0, 2 * (start - REACH * density)))
          expect(drawn.x + drawn.width).toBeLessThanOrEqual(plan.width * 2)
          expect(drawn.x + drawn.width).toBeGreaterThanOrEqual(Math.min(plan.width * 2, 2 * (x + REACH * density)))
        }
        expect(x).toBe(plan.width)
      })
    }
  }

  it("tell the shader which points they show", () => {
    const plan = planOf(twelve, DAY)
    expect(plan.columns.length).toBeGreaterThan(1)
    plan.columns.forEach(({ drawn }, i) => {
      const { uOrigin, uExt, uCen, uDrawn, uPerPoint } = plan.uniforms[i]
      expect(uPerPoint).toBe(6)
      expect(uDrawn).toEqual([drawn.width, drawn.height])
      expect(list(uOrigin)).toEqual([drawn.x, 0])
      expect(list(uCen)[0] - list(uExt)[0]).toBeCloseTo(drawn.x / 6, 6)
      expect(list(uCen)[0] + list(uExt)[0]).toBeCloseTo((drawn.x + drawn.width) / 6, 6)
      expect(list(uCen)[1] + list(uExt)[1]).toBeCloseTo(drawn.height / 6, 6)
    })
  })

  for (const [name, piece] of Object.entries({ band: band(), twelve, low })) {
    it(`hold every mark whose cloth they touch, at most 8: ${name}`, () => {
      const plan = planOf(piece, DAY)
      plan.columns.forEach(({ drawn }, column) => {
        const touching = piece.marks.filter((mark) => {
          const xs = [...threadOf(mark.strokes, mark.side)!.ends].filter((_, i) => i % 2 === 0).map((x) => x + 12 + mark.x)
          return Math.max(...xs) + DENT > drawn.x / 6 && Math.min(...xs) - DENT < (drawn.x + drawn.width) / 6
        })
        const held = fours(plan, column, "uMarks").map(([x]) => x)
        expect(held.length).toBeLessThanOrEqual(8)
        for (const { x } of touching) expect(held).toContain(x + 12)
      })
    })
  }

  it("are one when there is no limit to their pixels", () => {
    const plan = planOf(band({ width: 643, marks: people(6) }), DAY, Infinity)
    expect(plan.columns).toEqual([{ x: 0, width: 2001, drawn: { x: 0, width: 4002, height: 1020 }, letters: { x: 0, y: 720, width: 4002, height: 144 } }])
    expect(plan.uniforms[0].uMarkN).toBe(6)
  })

  it("refuse more drawings in one place than a column can hold", () => {
    expect(() => planOf(band({ marks: people(9, 54, 0) }), DAY)).toThrow(/8/)
  })
})

describe("the letters", () => {
  /** How far around a pixel the shader looks for the edge of a letter, in points. */
  const DEPTH = 1
  const long: Record<string, Band> = {
    "six people": band({ width: 619, marks: people(6) }),
    "twelve people": twelve,
    "3000 points": band({ width: 3000, marks: people(31) }),
    "3000 points, 30 high": band({ width: 3000, height: 30, centre: 10, marks: [], names: { top: 4.3, height: 22 } }),
  }
  for (const [name, piece] of Object.entries(long)) {
    for (const density of [2, 2.625, 3]) {
      it(`are cut with the columns, in slices a phone can hold: ${name} at ${density}`, () => {
        const plan = planOf(piece, { density, night: false })
        const finer = density * 2
        const { top, height } = piece.names!
        plan.columns.forEach(({ drawn, letters }, i) => {
          expect(letters!.width).toBeLessThanOrEqual(4096)
          expect(letters!.x).toBeLessThanOrEqual(Math.max(0, drawn.x - DEPTH * finer))
          expect(letters!.x + letters!.width).toBeGreaterThanOrEqual(Math.min(plan.width * 2, drawn.x + drawn.width + DEPTH * finer))
          expect(letters!.y).toBeLessThanOrEqual((12 + top) * finer)
          expect(letters!.y + letters!.height).toBeGreaterThanOrEqual((12 + top + height) * finer - 1e-6)
          // Whole pixels of the cloth, so that two slices give the same letter to the bit.
          expect(Object.values(letters!).every(Number.isInteger)).toBe(true)
          expect(plan.uniforms[i].uNames).toEqual([letters!.x, letters!.y, letters!.width, letters!.height])
        })
      })
    }
  }

  it("have no slice where no name is written", () => {
    for (const piece of [band({ names: null }), patch(), sand(361)]) expect(planOf(piece, DAY).columns[0].letters).toBeNull()
  })
})

describe("the names", () => {
  const strip = { top: 114, height: 26 }
  const named = (...texts: string[]) => band({ marks: people(texts.length), names: { ...strip, texts: texts.map((text, i) => ({ text, x: 60 + i * 94 })) } })
  /** Every mark sewn as a name, once: its place, then its pen. */
  const namesOf = (plan: Plan) =>
    [...new Map(plan.uniforms.flatMap((_, column) => {
      const marks = fours(plan, column, "uMarks")
      return fours(plan, column, "uPens").map((pen, i) => [pen[0], [marks[i], pen]] as const)
    })).values()].filter(([, pen]) => pen[3] === STITCHES.name.code)

  it("are sewn along their letters, in the middle of their place, on their line", () => {
    const plan = planOf(named("Mara", "Zoé"), DAY)
    expect(plan.unsewn).toEqual([])
    const [[at, pen], [, second]] = namesOf(plan)
    const mara = threadOfName("Mara", NAME.size)
    if (!mara || mara === "bare") throw new Error("Mara is not sewn")
    expect(at[0]).toBeCloseTo(12 + 60 + mara.x, 6)
    // Its feet stand half a thread over the line.
    expect(at[1] + at[3]).toBeCloseTo(12 + strip.top + LETTERING.baseline - NAME.pen, 0)
    expect(pen).toEqual([4, mara.thread.count, NAME.pen, 3])
    expect(second[0]).toBe(6)
  })

  it("stand on their strip's own line, however high the strip is", () => {
    const high = { top: 114, height: 39 }
    const [[at]] = namesOf(planOf(band({ marks: people(1), names: { ...high, texts: [{ text: "Mara", x: 60 }] } }), DAY))
    expect(at[1] + at[3]).toBeCloseTo(12 + high.top + (high.height * LETTERING.baseline) / LETTERING.strip - NAME.pen, 0)
  })

  it("need no strip once all are sewn, and keep it whole for those a sign is missing from", () => {
    expect(planOf(named("Mara", "Zoé"), DAY).columns.every(({ letters }) => letters === null)).toBe(true)
    const mixed = planOf(named("Mara", "李娜", "Zoé 李"), DAY)
    expect(mixed.unsewn).toEqual([1, 2])
    expect(mixed.columns.every(({ letters }) => letters !== null)).toBe(true)
    expect(namesOf(mixed)).toHaveLength(1)
  })

  it("are all left to be written when the band does not say them", () => {
    const plan = planOf(band({ names: strip }), DAY)
    expect(plan.columns[0].letters).not.toBeNull()
    expect(plan.unsewn).toEqual([])
    expect(namesOf(plan)).toEqual([])
  })

  it("follow the size they are given, thread and all", () => {
    const [[small], [large, pen]] = namesOf(planOf(band({ marks: [], names: { ...strip, texts: [{ text: "Ana", x: 60 }, { text: "Ana", x: 200, size: 25.5 }] } }), DAY))
    expect(large[3] / small[3]).toBeCloseTo(1.5, 6)
    expect(pen[2]).toBeCloseTo(NAME.pen * 1.5, 6)
  })

  it("count among the 8 marks a column can hold", () => {
    const texts = Array.from({ length: 30 }, (_, i) => ({ text: "Ana", x: 60 + i * 34 }))
    const plan = planOf({ ...low, names: { top: 8, height: 26, texts } }, DAY)
    for (const { uMarkN } of plan.uniforms) expect(uMarkN).toBeLessThanOrEqual(8)
    expect(namesOf(plan)).toHaveLength(30)
  })

  it("leave bare cloth where there is nothing to sew", () => {
    expect(namesOf(planOf(named("", " "), DAY))).toEqual([])
    expect(planOf(named("", " "), DAY).unsewn).toEqual([])
  })
})

describe("the thread", () => {
  it("has two rows a mark: its segments, then the way along them", () => {
    const marks = people(3)
    const plan = planOf(band({ marks }), DAY)
    const { thread, uniforms } = plan
    const sewn = marks.map(({ strokes, side }) => threadOf(strokes, side)!)
    expect([thread!.width, thread!.height]).toEqual([Math.max(...sewn.map(({ count }) => count)), 6])
    expect(thread!.floats).toHaveLength(thread!.width * thread!.height * 4)
    const pens = uniforms.flatMap((_, column) => fours(plan, column, "uPens"))
    sewn.forEach(({ ends, along, count }, i) => {
      const row = (n: number) => thread!.floats.slice(n * thread!.width * 4, n * thread!.width * 4 + count * 4)
      expect(row(i * 2)).toEqual(ends)
      expect(row(i * 2 + 1)).toEqual(along)
      expect(pens).toContainEqual([i * 2, count, threadRadius(54) * 0.95, 0])
    })
  })

  it("leaves bare cloth where nothing is drawn", () => {
    for (const strokes of [null, [], [{ d: "M nonsense" }]]) {
      const plan = planOf(band({ marks: [{ x: 100, side: 54, stitch: "satin", strokes }] }), DAY)
      expect(plan.thread).toBeNull()
      expect(plan.uniforms[0].uMarkN).toBe(0)
      expect(planOf(patch({ strokes }), DAY).thread).toBeNull()
    }
    expect(planOf({ kind: "tongue", end: "round" }, DAY).thread).toBeNull()
  })

  it("gives finite numbers for every difficult drawing", () => {
    for (const strokes of Object.values(inputs.hard)) {
      for (const piece of [band({ marks: [{ x: 100, side: 54, stitch: "stem", strokes }] }), patch({ strokes })]) {
        const { thread, uniforms } = planOf(piece, DAY)
        expect(thread!.floats.every(Number.isFinite)).toBe(true)
        expect(Object.values(uniforms[0]).flatMap(list).every(Number.isFinite)).toBe(true)
      }
    }
  })
})

describe("the stitches", () => {
  const three = (["back", "stem", "satin"] as const).map((stitch, i): Mark => ({ x: 60 + i * 94, side: 48, stitch, strokes: drawing(i) }))

  it("reach their mark's uniform, each with its own width of thread", () => {
    const plan = planOf(band({ marks: three }), DAY)
    const pens = new Map(plan.uniforms.flatMap((_, column) => fours(plan, column, "uPens")).map(([row, , pen, stitch]) => [row, [pen, stitch]]))
    const radius = threadRadius(48)
    expect([0, 2, 4].map((row) => pens.get(row))).toEqual([[radius * 0.95, 0], [radius * 1.05, 1], [radius * 1.35, 2]])
  })

  it("have the lengths and widths that were chosen", () => {
    expect(STITCHES).toEqual({
      back: { code: 0, length: 5.2, width: 0.95 },
      stem: { code: 1, length: 3.3, width: 1.05 },
      satin: { code: 2, length: 1.02, width: 1.35 },
      name: { code: 3, length: 1.9 },
    })
  })

  it("leave a patch's thread as it was", () => {
    const pens = fours(planOf(patch({ radius: 60 }), DAY), 0, "uPens")
    expect(pens).toEqual([[0, threadOf(PEOPLE[1], 60)!.count, 3, 0]])
  })
})

describe("the cotton", () => {
  it("takes the colours of the day or the night", () => {
    for (const night of [false, true]) {
      const uniforms = planOf(band(), { density: 3, night }).uniforms[0]
      const { cloth, thread, hem } = night ? CLOTH.night : CLOTH.day
      expect(uniforms.uNight).toBe(night ? 1 : 0)
      const expected = { uDark: cloth.dark, uLight: cloth.light, uYarn: thread, uHem: hem }
      for (const [name, colour] of Object.entries(expected)) expect(uniforms[name], name).toEqual(colour.map((c) => c / 255))
    }
  })

  it("is sewn in a soft blue by day and ecru by night, the names a shade darker by day only", () => {
    expect([CLOTH.day.thread, CLOTH.night.thread]).toEqual([[82, 104, 150], [232, 221, 200]])
    expect(planOf(band(), DAY).uniforms[0].uInk).toBe(0.72)
    expect(planOf(band(), { density: 3, night: true }).uniforms[0].uInk).toBe(1)
  })

  it("places the cloth, its middle and its names in the picture", () => {
    const uniforms = planOf(band({ ends: true }), DAY).uniforms[0]
    expect(uniforms).toMatchObject({ uCloth: [12, 12, 405, 158], uCentre: [208.5, 88], uEnds: 1, uTongue: [0, 0] })
    expect(planOf(band({ names: null }), DAY).uniforms[0]).toMatchObject({ uEnds: 0, uNames: [0, 0, 0, 0] })
  })

  it("reaches as far around its drawings as the thread pulls it down", () => {
    expect(planOf(band(), DAY).uniforms[0].uReach).toBe(DENT)
  })

  it("hangs a tongue", () => {
    expect(planOf({ kind: "tongue", end: "round" }, DAY).uniforms[0]).toMatchObject({ uTongue: [86, 0], uCloth: [12, 12, 184, 262], uCentre: [98, 174] })
    expect(planOf({ kind: "tongue", end: "split" }, DAY).uniforms[0].uTongue).toEqual([82, 36])
  })
})

describe("the patch", () => {
  it("fits its drawing by the stitching, and moves it for two shapes", () => {
    const place = (change: Partial<Patch>) => {
      const plan = planOf(patch({ strokes: [{ d: "M0,100 L200,100" }], ...change }), DAY)
      return fours(plan, 0, "uMarks")[0].map((n) => Math.round(n * 1000) / 1000)
    }
    expect(place({ shape: "round" })).toEqual([70, 70, 30, 0])
    expect(place({ shape: "round", stitching: 2 })).toEqual([70, 70, 32.4, 0])
    expect(place({ shape: "pentagon" })).toEqual([70, 71.8, 30, 0])
    expect(place({ shape: "shield" })).toEqual([70, 66.4, 30, 0])
  })

  it("reaches as far around its drawing as the ground clears for it", () => {
    // 1.3 half widths of thread (.05 of the radius, 1.15 at least), then .16 of the radius.
    expect(planOf(patch({ radius: 60 }), DAY).uniforms[0].uReach).toBeCloseTo(1.3 * 3 + 9.6, 6)
    expect(planOf(patch({ radius: 20 }), DAY).uniforms[0].uReach).toBeCloseTo(1.3 * 1.15 + 3.2, 6)
  })

  it("carries its threads and its edge", () => {
    const plan = planOf(patch(), DAY)
    const { cloth, border, drawing: sewn } = THREAD_SETS.garance
    const scale = (colour: readonly number[]) => colour.map((c) => c / 255)
    expect(plan.uniforms[0]).toMatchObject({ uRadius: 60, uStitching: 4, uGround: 0, uScallopN: 0, uBase: scale(cloth), uEdge: scale(border), uYarn: scale(sewn) })
    expect(plan.outline).toHaveLength(1441 * 4)
    expect(planOf(band(), DAY).outline).toBeNull()
  })

  it("closes its border on itself: whole numbers of threads and an even number of lobes go round", () => {
    const uniforms = planOf(patch({ scallop: [[1, 2, 3], [4, 5, 6]] }), DAY).uniforms[0]
    const [round, lobes, top] = list(uniforms.uRound)
    expect(lobes % 2).toBe(0)
    expect(lobes).toBe(lobesOf(round, 60))
    expect(top).toBeGreaterThan(round / 2)
    const [coarse, fine, line, step] = list(uniforms.uTurns)
    for (const threads of [coarse * round, fine * round, line * round, round / step]) expect(threads).toBeCloseTo(Math.round(threads), 6)
    expect(uniforms).toMatchObject({ uScallopN: 2, uScallop: [1, 2, 3, 4, 5, 6].map((c) => c / 255) })
  })

  it("has no scallop without a colour, and refuses more than it can hold", () => {
    expect(planOf(patch({ scallop: [] }), DAY)).toEqual(planOf(patch(), DAY))
    expect(() => planOf(patch({ scallop: Array.from({ length: 5 }, () => [0, 0, 0] as const) }), DAY)).toThrow(/scallop/)
  })
})

describe("the sand", () => {
  it("is one column at the density itself", () => {
    expect(planOf(sand(361), DAY).columns).toEqual([{ x: 0, width: 1083, drawn: { x: 0, width: 1083, height: 1083 }, letters: null }])
  })

  it("is the same sand on a smaller side", () => {
    const large = planOf(sand(361), DAY)
    const small = planOf(sand(300), DAY)
    expect(small.width).toBe(900)
    expect(small.uniforms).toEqual(large.uniforms)
    expect(small.thread).toEqual(large.thread)
  })

  it("has one texel a stone, however many there are", () => {
    const crowd = Array.from({ length: 70 }, (_, i): RingPebble => ({ day: 1 + (i % 31), intensity: ((i % 3) + 1) as 1 | 2 | 3 }))
    const { thread, uniforms } = planOf(sand(361, crowd), DAY)
    expect(uniforms[0].uStoneN).toBe(70)
    expect([thread!.width, thread!.height]).toEqual([64, 2])
    ringOf(crowd).forEach(({ x, y, width }, i) => {
      expect([...thread!.floats.slice(i * 4, i * 4 + 4)]).toEqual([...new Float32Array([x, y, width / 2, crowd[i].intensity])])
    })
  })

  it("can be empty", () => {
    expect(planOf(sand(361, []), DAY)).toMatchObject({ thread: null, uniforms: [{ uStoneN: 0 }] })
  })
})

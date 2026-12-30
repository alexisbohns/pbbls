import { describe, expect, it } from "vitest"
import golden from "../golden/births.json"
import signs from "../golden/signs.json"
import { BIRTH_DRAWINGS, GOLDEN_BIRTHS, goldenBirths, strokesOf } from "../scripts/golden-births"
import { differences } from "../scripts/golden-set"
import { revealIdFor, revealOf, revealView } from "./reveal"
import { birthOf, clockOf, instantOf, TOOL } from "./reveal-birth"
import { EMOTIONS, INTENSITIES, materialFor, POLARITIES } from "./rule"
import { signFrom } from "./sign"

const drawing = (name: string) => signFrom(strokesOf(name))
const library = Object.keys(signs)
const cut = ({ begins, closes }: { begins: number; closes: number }) => closes - begins
const births = GOLDEN_BIRTHS.map((input) => {
  const { film, id, material } = birthOf(input)
  return { name: `${material} ${id} ${input.sign}`, id, material, film, clock: clockOf(film.course, signFrom(strokesOf(input.sign))) }
})
const frames = (seconds: number) => Array.from({ length: Math.ceil(seconds * 60) + 1 }, (_, i) => i / 60)

const PAIRS = [
  "hot-crack ember",
  "labradorite breath", "labradorite ember", "labradorite short-ember", "labradorite silence",
  "malachite breath", "malachite long-dawn", "malachite short-breath", "malachite short-dawn",
  "mended-basalt break", "mended-basalt ember", "mended-basalt short-ember", "mended-basalt silence",
  "nicolo breath", "nicolo short-breath",
  "night-opal dawn", "night-opal silence",
  "onyx long-dawn", "onyx short-dawn",
  "starry-opal dawn", "starry-opal short-dawn",
  "veined-pebble quartz-growing", "veined-pebble short-breath",
]

describe("which birth", () => {
  it("is one of 23 pairs, and the golden births hold them all", () => {
    const seen = new Set<string>()
    for (const polarity of POLARITIES) {
      for (const size of INTENSITIES) {
        for (const one of EMOTIONS) {
          for (const two of [null, ...EMOTIONS]) {
            const moment = { polarity, size, emotions: two && two !== one ? [one, two] : [one] }
            seen.add(`${materialFor(moment)} ${revealIdFor(moment)}`)
          }
        }
      }
    }
    expect([...seen].sort()).toEqual([...PAIRS].sort())
    expect([...new Set(births.map(({ material, id }) => `${material} ${id}`))].sort()).toEqual([...PAIRS].sort())
  })

  it("answers for a pebble that says nothing", () => {
    expect(birthOf({ positiveness: 0, intensity: 1, families: [] }).id).toBe("short-breath")
  })
})

describe("the tool", () => {
  it("keeps one pace away from the joints, whatever the sign", () => {
    for (const name of library) {
      const { pressure } = clockOf(revealOf("onyx", "long-dawn").film.course, drawing(name))
      expect(Math.max(...pressure), name).toBeGreaterThan(0.97)
      expect(Math.max(...pressure), name).toBeLessThanOrEqual(1)
    }
  })

  it("never stops, and never shows the same cut twice", () => {
    for (const name of [...library, "three", "twenty-two"]) {
      const { course } = revealOf("onyx", "long-dawn").film
      const clock = clockOf(course, drawing(name))
      expect(Math.min(...clock.pressure), name).toBeGreaterThan(0.4)
      const shown = frames(cut(clock)).slice(0, -1).map((seconds) => instantOf(course, clock, clock.begins + seconds).cut)
      shown.slice(1).forEach((now, i) => expect(now, `${name} ${i}`).toBeGreaterThan(shown[i]))
    }
  })

  it("takes a moment for three strokes, its time for twenty-two, and an end for any other", () => {
    const { course } = revealOf("onyx", "long-dawn").film
    expect(cut(clockOf(course, drawing("three")))).toBeCloseTo(2.2, 1)
    expect(cut(clockOf(course, drawing("twenty-two")))).toBeCloseTo(4.74, 1)
    expect(BIRTH_DRAWINGS["twenty-two"]).toHaveLength(22)
    expect(cut(clockOf(course, drawing("combed")))).toBeCloseTo(TOOL.longest, 6)
    expect(cut(clockOf(course, drawing("endless")))).toBeLessThanOrEqual(TOOL.longest)
    for (const name of library) expect(cut(clockOf(course, drawing(name))), name).toBeLessThan(6)
  })

  it("goes from stroke to stroke without a hole", () => {
    for (const { name, clock } of births) {
      clock.strokes.slice(1).forEach((stroke, i) => {
        expect(stroke.at, name).toBeCloseTo(clock.strokes[i].at + clock.strokes[i].lasts, 9)
        expect(stroke.from, name).toBe(clock.strokes[i].to)
      })
    }
  })

  it("lays a clock out quickly for the heaviest drawing", () => {
    const sign = drawing("rain")
    const start = performance.now()
    clockOf(revealOf("onyx", "long-dawn").film.course, sign)
    expect(performance.now() - start).toBeLessThan(200)
  })
})

describe("the film", () => {
  it("never goes back, moves without a jump, and ends on the stone at rest", () => {
    for (const { name, film, clock } of births) {
      const seen = frames(clock.ends).map((seconds) => instantOf(film.course, clock, seconds))
      expect(seen[0], name).toEqual({ progress: 0, cut: 0 })
      expect(seen[seen.length - 1], name).toEqual({ progress: 1, cut: 1 })
      seen.slice(1).forEach(({ progress, cut: done }, i) => {
        expect(progress, name).toBeGreaterThanOrEqual(seen[i].progress)
        expect(done, name).toBeGreaterThanOrEqual(seen[i].cut)
        expect(progress - seen[i].progress, name).toBeLessThan(0.02)
      })
    }
  })

  it("waits for the last stroke, and is never rushed", () => {
    for (const { name, film, clock } of births) {
      expect(instantOf(film.course, clock, clock.closes).progress, name).toBeLessThanOrEqual(film.course.cut[1] + 1e-9)
      expect(instantOf(film.course, clock, clock.closes).cut, name).toBeCloseTo(clock.strokes.length ? 1 : 0, 9)
      if (clock.strokes.length) expect(clock.ends, name).toBeGreaterThan(4)
      expect(clock.ends, name).toBeLessThan(16)
    }
  })

  it("ties the embers to the tool: a point is hot when it is cut", () => {
    for (const { name, film, clock } of births.filter(({ film, clock }) => film.course.tied && clock.strokes.length)) {
      const [from, to] = film.course.cut
      for (const seconds of frames(cut(clock))) {
        const { progress, cut: done } = instantOf(film.course, clock, clock.begins + seconds)
        expect(Math.abs((progress - from) / (to - from) - done), name).toBeLessThan(0.02)
      }
    }
  })

  it("plays without a sign: no stroke, and no wait for one", () => {
    const silent = births.filter(({ clock }) => !clock.strokes.length)
    expect(silent).toHaveLength(3)
    for (const { name, film, clock } of silent) {
      expect(clock.closes, name).toBe(clock.begins)
      expect(clock.pressure, name).toEqual([])
      const around = [clock.begins - 0.05, clock.begins + 0.05].map((seconds) => instantOf(film.course, clock, seconds).progress)
      expect(around[1], name).toBeGreaterThan(around[0])
    }
  })

  it("lets the light pass slowly, and leaves it at rest", () => {
    for (const { name, film, clock } of births) {
      const { tilt } = film
      if (!tilt) continue
      const leans = frames(clock.ends).map((seconds) => Math.hypot(...tilt(instantOf(film.course, clock, seconds).progress)))
      expect(leans.filter((lean) => lean > 0.02).length / 60, name).toBeGreaterThan(1.7)
      expect(Math.max(...leans), name).toBeGreaterThan(0.8)
      expect(leans.at(-1), name).toBeLessThan(0.01)
      // Never fast: across its whole way in half a second at the very least.
      leans.slice(1).forEach((lean, i) => expect(Math.abs(lean - leans[i]) * 60, name).toBeLessThan(2.2))
    }
  })

  it("cracks once, before the tool", () => {
    for (const { name, id, clock } of births) {
      expect(clock.shocks, name).toHaveLength(id === "break" ? 1 : 0)
      for (const shock of clock.shocks) expect(shock, name).toBeLessThan(clock.begins)
    }
  })
})

describe("the picture", () => {
  it("has the same dust and one cloud on every stone", () => {
    for (const { name, id, material } of births) {
      const { light = "", ground = "", above = "" } = revealOf(material, id).shaders
      expect(light.match(/dusted\(/g), name).toHaveLength(1)
      expect(ground, name).toContain("vec3 dusted(")
      expect(above.match(/fbm\(vec2\(al\*1\.7/g), name).toHaveLength(1)
      // The dust on the stone and the cloud beside it leave on one breath.
      const [, from, span] = /sat\(\(k-([\d.]+)\)\/([\d.]+)\)/.exec(light.slice(light.indexOf("dusted("))) ?? []
      expect(above, name).toContain(`(uK-${from})/${span}`)
    }
  })

  it("is the stone at rest at the end, with the phone's own light", () => {
    const reveal = revealOf("onyx", "long-dawn")
    const view = { px: 96, tilt: [0.3, 0.1] as [number, number] }
    expect(revealView(reveal, view)).toMatchObject({ progress: 1, tilt: view.tilt, params: { uCut: 1 } })
    const midway = revealView(reveal, view, { progress: 0.2, cut: 0.4 }, 0.03)
    expect(midway).toMatchObject({ progress: 0.2, params: { uCut: 0.4, uSoft: 0.03 } })
    expect(Math.hypot(...(midway.tilt ?? view.tilt))).toBe(0)
  })
})

describe("the golden births", () => {
  // A failure means that births change, on every platform. If they were meant to: npm run golden.
  it("are what the clock still gives", () => {
    expect(differences(golden, JSON.parse(JSON.stringify(goldenBirths()))).slice(0, 20)).toEqual([])
  })
})

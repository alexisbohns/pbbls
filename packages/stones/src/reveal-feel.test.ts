import { describe, expect, it } from "vitest"
import { GOLDEN_BIRTHS, strokesOf } from "../scripts/golden-births"
import { birthOf, clockOf, instantOf } from "./reveal-birth"
import { BREATH, feelOf, FLOOR, type Hum } from "./reveal-feel"
import { FELT } from "./reveals/felt"
import { signFrom } from "./sign"
import { sizeOf } from "./stone-for"

const births = GOLDEN_BIRTHS.map((input) => {
  const { film, id, material } = birthOf(input)
  const clock = clockOf(film.course, signFrom(strokesOf(input.sign)))
  return { name: `${material} ${id} ${input.sign}`, id, course: film.course, clock, feel: feelOf(id, film.course, clock, sizeOf(input.intensity)) }
})
const cut = births.filter(({ clock }) => clock.strokes.length)
const near = (list: readonly { at: number }[], at: number) => list.some((tap) => Math.abs(tap.at - at) < FLOOR)
const peak = ({ at, lasts, force }: Hum) => at + (lasts * force.indexOf(Math.max(...force))) / (force.length - 1)

describe("what the hand feels", () => {
  it("is in order, within reach, and never two blows in one", () => {
    for (const { name, clock, feel } of births) {
      feel.taps.slice(1).forEach((tap, i) => expect(tap.at - feel.taps[i].at, name).toBeGreaterThanOrEqual(FLOOR - 1e-9))
      for (const { at, force, edge } of feel.taps) {
        expect(at, name).toBeGreaterThan(0)
        expect(at, name).toBeLessThanOrEqual(clock.ends)
        for (const value of [force, edge]) expect(value >= 0 && value <= 1, name).toBe(true)
      }
      for (const { at, lasts, force } of feel.hums) {
        expect(lasts, name).toBeGreaterThan(0)
        expect(at + lasts, name).toBeLessThanOrEqual(clock.ends + 1e-6)
        expect(force.every((value) => value >= 0 && value <= 1), name).toBe(true)
      }
    }
  })

  it("strikes as each stroke enters the stone, on the image that shows it", () => {
    for (const { name, course, clock, feel } of cut) {
      for (const stroke of clock.strokes) {
        expect(near(feel.taps, stroke.at), name).toBe(true)
        expect(Math.abs(instantOf(course, clock, stroke.at).cut - stroke.from), name).toBeLessThan(0.01)
      }
      expect(near(feel.taps, clock.closes), name).toBe(true)
    }
  })

  it("makes a mark as short as an eye a dry blow, and a long stroke a strong grain", () => {
    const { clock, feel } = births.find(({ name }) => name === "night-opal silence friends")!
    const eyes = clock.strokes.filter(({ lasts }) => lasts < 0.1)
    expect(eyes).toHaveLength(2)
    for (const { at } of eyes) expect(feel.taps.find((tap) => Math.abs(tap.at - at) < FLOOR)).toMatchObject({ force: 1, edge: 1 })
    const [grain] = feel.hums
    const during = (seconds: number) => grain.force[Math.round(((seconds - grain.at) / grain.lasts) * (grain.force.length - 1))]
    expect(during(clock.strokes[0].at + 1)).toBeGreaterThan(0.55)
    expect(during(eyes[1].at + 0.03)).toBeLessThan(0.3)
  })

  it("lets the breath be felt while its cloud passes, and only over a sign that made dust", () => {
    for (const { name, id, course, clock, feel } of births) {
      const breath = feel.hums.filter(({ edge }) => edge === BREATH.edge)
      expect(breath, name).toHaveLength(clock.strokes.length ? 1 : 0)
      const felt = FELT[id].find(({ kind }) => kind === "breath")
      if (!breath.length || felt?.kind !== "breath") continue
      const { progress } = instantOf(course, clock, peak(breath[0]))
      expect(progress, name).toBeGreaterThan(felt.from)
      expect(progress, name).toBeLessThan(felt.to)
      expect(Math.max(...breath[0].force), name).toBeLessThanOrEqual(BREATH.force)
      expect(breath[0].force[0], name).toBeLessThan(0.05)
      expect(breath[0].force.at(-1), name).toBeLessThan(0.05)
    }
  })

  it("feels the stone crack, the hardest of all", () => {
    for (const { name, clock, feel } of births.filter(({ id }) => id === "break")) {
      const crack = feel.taps.filter(({ at, force }) => force === 1 && Math.abs(at - clock.shocks[0]) < 0.1)
      expect(crack.length, name).toBeGreaterThan(0)
      expect(feel.taps.filter(({ at }) => at < clock.begins).length, name).toBeGreaterThan(20)
    }
  })

  it("feels the vein open and fill before the tool", () => {
    for (const { name, clock, feel } of births.filter(({ id }) => id === "quartz-growing")) {
      expect(feel.taps.filter(({ at }) => at < clock.begins).length, name).toBeGreaterThan(25)
      expect(feel.hums.filter(({ at }) => at < clock.begins).length, name).toBe(2)
    }
  })

  it("leaves nothing but the light silent: no gap of a second from the first blow to the breath's end", () => {
    for (const { name, feel } of cut) {
      const spans = [...feel.taps.map(({ at }) => [at, at]), ...feel.hums.map(({ at, lasts }) => [at, at + lasts])].sort((a, b) => a[0] - b[0])
      let end = spans[0][1]
      for (const [from, to] of spans) {
        expect(from - end, name).toBeLessThan(1)
        end = Math.max(end, to)
      }
    }
  })
})

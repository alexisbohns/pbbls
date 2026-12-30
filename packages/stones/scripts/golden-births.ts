/** The reference births: what goes in, which birth comes out, its clock, and what the hand feels of it. Runs in any engine, without files. */
import { birthOf, clockOf } from "../src/reveal-birth"
import { feelOf } from "../src/reveal-feel"
import { signFrom, type GlyphStroke } from "../src/sign"
import { sizeOf } from "../src/stone-for"
import { DRAWINGS } from "./golden-set"

const line = (a: number, b: number, c: number, d: number): GlyphStroke => ({ d: `M${a} ${b}L${c} ${d}`, width: 6 })
/** Rays around the middle, on whole numbers so that every engine reads the same drawing. */
const ray = (x: number, y: number, near: number, far: number) => line(100 + x * near, 100 + y * near, 100 + x * far, 100 + y * far)
const AROUND: ReadonlyArray<readonly [number, number]> = [[5, 0], [4, 3], [3, 4], [0, 5], [-3, 4], [-4, 3], [-5, 0], [-4, -3], [-3, -4], [0, -5], [3, -4], [4, -3]]

/** To feel the tool keep its pace: the first takes a moment, the second its time, the third would never end. */
export const BIRTH_DRAWINGS: Readonly<Record<string, readonly GlyphStroke[]>> = {
  three: [line(60, 140, 100, 60), line(100, 60, 140, 140), line(70, 165, 130, 165)],
  "twenty-two": [...AROUND.map(([x, y]) => ray(x, y, 10, 16)), ...AROUND.slice(0, 10).map(([x, y]) => ray(x, y, 2, 7))],
  combed: Array.from({ length: 60 }, (_, i) => line(10 + 3 * i, 10, 10 + 3 * i, 190)),
}

type Row = readonly [positiveness: number, intensity: number, families: string, sign: string | null]

/** One row per pair of a stone and a birth that can happen, then the drawings above, then no sign at all. */
const ROWS: readonly Row[] = [
  [1, 3, "joy", "identity"],
  [1, 1, "joy", "travel"],
  [1, 3, "joy sadness", "health"],
  [1, 1, "joy sadness", "fitness"],
  [1, 2, "sadness", "selfcare"],
  [1, 1, "sadness", "spirituality"],
  [0, 2, "peace", "work"],
  [0, 1, "peace", "money"],
  [0, 2, "pride fear", "tasks"],
  [0, 1, "pride fear", "education"],
  [0, 2, "sadness", "hobbies"],
  [0, 1, "sadness", "currentevents"],
  [-1, 2, "peace", "weather"],
  [-1, 1, "peace", "friends"],
  [-1, 3, "sadness joy", "family"],
  [-1, 1, "sadness joy", "partner"],
  [-1, 2, "anger joy", "dating"],
  [-1, 1, "anger joy", "community"],
  [-1, 2, "fear", "identity"],
  [-1, 1, "fear", "travel"],
  [-1, 2, "anger", "health"],
  [-1, 1, "anger", "fitness"],
  [-1, 3, "anger", "selfcare"],
  [1, 3, "joy", "three"],
  [0, 2, "peace", "twenty-two"],
  [-1, 2, "peace fear", "combed"],
  [-1, 2, "anger", "dot"],
  [1, 2, "sadness", null],
  [-1, 2, "peace fear", null],
  [-1, 3, "anger", null],
]

export const GOLDEN_BIRTHS = ROWS.map(([positiveness, intensity, families, sign]) => ({ positiveness, intensity, families: families.split(" "), sign }))
export type GoldenBirth = (typeof GOLDEN_BIRTHS)[number]

export const strokesOf = (sign: string | null) => (sign === null ? null : (BIRTH_DRAWINGS[sign] ?? DRAWINGS[sign]))

const round = (value: number) => Math.round(value * 1e6) / 1e6

export function goldenBirth({ sign, ...inputs }: GoldenBirth) {
  const { id, material, film } = birthOf(inputs)
  const clock = clockOf(film.course, signFrom(strokesOf(sign)))
  const { strokes, pressure, shocks, ...times } = clock
  const { taps, hums } = feelOf(id, film.course, clock, sizeOf(inputs.intensity))
  return {
    birth: id,
    material,
    clock: {
      ...Object.fromEntries(Object.entries(times).map(([name, value]) => [name, round(value)])),
      shocks: shocks.map(round),
      strokes: strokes.map((stroke) => [stroke.at, stroke.lasts, stroke.from, stroke.to].map(round)),
      pressure: pressure.map(round),
    },
    feel: {
      taps: taps.map((tap) => [tap.at, tap.force, tap.edge].map(round)),
      hums: hums.map((hum) => ({ at: round(hum.at), lasts: round(hum.lasts), edge: hum.edge, force: hum.force.map(round) })),
    },
  }
}

export function goldenBirths() {
  const all = GOLDEN_BIRTHS.map((input) => ({ input, expect: goldenBirth(input) }))
  return { drawings: BIRTH_DRAWINGS, courses: Object.fromEntries(GOLDEN_BIRTHS.map((input) => birthOf(input)).map(({ id, film }) => [id, film.course])), births: all }
}

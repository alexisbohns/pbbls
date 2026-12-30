/**
 * What the hand feels of a birth. The rule: what is seen is felt, when it is seen and as matter
 * would do it. No moment is left out, the hard ones least of all. Plain numbers, in seconds from
 * contact: every surface plays the same ones, on whatever it has to vibrate with.
 */
import { hash, smoothstep } from "./math"
import { type BirthClock, whenAt } from "./reveal-birth"
import { FELT } from "./reveals/felt"
import type { RevealId } from "./reveals/which"
import type { Course } from "./reveals/types"
import type { Intensity } from "./types"

/** One blow. */
export interface Tap {
  at: number
  /** 0 to 1. */
  force: number
  /** 0 dull, 1 dry. */
  edge: number
}

/** Something that lasts. Its forces are sampled evenly, from its first instant to its last. */
export interface Hum {
  at: number
  lasts: number
  force: readonly number[]
  edge: number
}

export interface BirthFeel {
  /** In order, never two closer than `FLOOR`. */
  taps: readonly Tap[]
  hums: readonly Hum[]
}

/** Two blows closer than this are one to the hand. */
export const FLOOR = 0.03
/** The breath is air, not weight: high and light, the opposite of the stone. */
export const BREATH = { force: 0.35, edge: 0.9 }
/** Seconds between two samples of a hum. */
const STEP = 0.04

const mix = (a: number, b: number, share: number) => a + (b - a) * share
const samples = (lasts: number, at: (share: number) => number) => {
  const count = Math.max(2, Math.ceil(lasts / STEP) + 1)
  return Array.from({ length: count }, (_, i) => Math.max(0, Math.min(1, at(i / (count - 1)))))
}
/** Between the values of a list, spread evenly from 0 to 1. */
const along = (values: readonly number[], share: number) => {
  const at = share * (values.length - 1)
  const i = Math.min(values.length - 2, Math.floor(at))
  return mix(values[i], values[i + 1], at - i)
}

/** 1 for a mark so short that it is a single blow, an eye or a dot; 0 for a line. */
const dryness = (lasts: number) => 1 - smoothstep(0.12, 0.28, lasts)

/** The tool in the stone: a blow as it enters, a grain that bites while it runs, and the last one when the sign is whole. */
function toolOf({ strokes, begins, closes, pressure }: BirthClock): { taps: Tap[]; hums: Hum[] } {
  if (!strokes.length) return { taps: [], hums: [] }
  const taps: Tap[] = []
  strokes.forEach(({ at, lasts }, i) => {
    const dry = dryness(lasts)
    taps.push({ at, force: mix(0.75, 1, dry), edge: mix(0.6, 1, dry) })
    // The edge of the tool skips on the grain of the stone, never quite evenly.
    let bite = 0
    for (let t = at + 0.075; t < at + lasts - 0.04; t += 0.06 + 0.03 * hash(i * 31 + bite)) taps.push({ at: t, force: 0.35 + 0.25 * hash(i * 17 + bite++), edge: 0.75 })
  })
  taps.push({ at: closes, force: 0.95, edge: 0.45 })
  let current = 0
  const grain = samples(closes - begins, (share) => {
    const seconds = begins + share * (closes - begins)
    while (current < strokes.length - 1 && strokes[current + 1].at <= seconds) current++
    // Under a short mark the grain steps back, so that its blow is heard alone.
    return (0.45 + 0.3 * along(pressure, share)) * mix(1, 0.3, dryness(strokes[current].lasts)) * mix(0.85, 1, share)
  })
  return { taps, hums: [{ at: begins, lasts: closes - begins, force: grain, edge: 0.45 }] }
}

/** How much of the breath's cloud is over the stone, as `puff` draws it. */
function cloudAt(share: number): number {
  const at = mix(-1.7, 1.9, share * share * (3 - 2 * share))
  return smoothstep(-0.95, -0.1, at) * (1 - smoothstep(0.85, 1.75, at))
}

/** Two blows closer than the floor are one: the stronger. */
const apart = (taps: readonly Tap[]): Tap[] =>
  [...taps]
    .sort((a, b) => a.at - b.at)
    .reduce<Tap[]>((kept, next) => {
      const last = kept[kept.length - 1]
      if (!last || next.at - last.at >= FLOOR) kept.push(next)
      else if (next.force > last.force) kept[kept.length - 1] = { ...next, at: last.at }
      return kept
    }, [])

export function feelOf(id: RevealId, course: Course, clock: BirthClock, size: Intensity): BirthFeel {
  const when = whenAt(course, clock)
  const { taps, hums } = toolOf(clock)
  for (const felt of FELT[id]) {
    // Dust, chips and embers come from the cut: no sign, none of them.
    if (!clock.strokes.length && (felt.kind === "tap" ? felt.at : felt.from) >= course.cut[0]) continue
    if (felt.kind === "tap") {
      if (!felt.large || size === "large") taps.push({ at: when(felt.at), force: felt.force, edge: felt.edge })
    } else if (felt.kind === "crackle") {
      const { from, to, count, force, edge } = felt
      for (let i = 0; i < count; i++) {
        const share = (i + 0.7 * hash(i * 7 + count)) / count
        taps.push({ at: when(mix(from, to, share)), force: mix(force[0], force[1], share), edge })
      }
    } else {
      const [at, end] = [when(felt.from), when(felt.to)]
      const force = felt.kind === "breath" ? (share: number) => BREATH.force * cloudAt(share) : (share: number) => along(felt.force, share)
      hums.push({ at, lasts: end - at, force: samples(end - at, force), edge: felt.kind === "breath" ? BREATH.edge : felt.edge })
    }
  }
  return { taps: apart(taps), hums }
}

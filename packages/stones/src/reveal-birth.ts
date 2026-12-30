/**
 * What a birth is made of, and its clock. The tool cuts at one pace whatever the
 * sign, so three strokes take a moment and twenty-two take their time; the film
 * waits for it. Plain numbers: every surface plays, sounds and vibrates from here.
 */
import { hypot } from "./math"
import { revealIdFor, revealOf, type Instant, type RevealId } from "./reveal"
import type { Course, RevealFilm } from "./reveals/types"
import { materialFor } from "./rule"
import type { Sign } from "./sign"
import { emotionsOf, polarityOf, sizeOf, type PebbleInputs } from "./stone-for"
import type { MaterialId } from "./types"

/**
 * The tool, approved by the maintainer on 2026-12-29: halves of the drawing a
 * second; the seconds a joint between two strokes costs, and how far it is felt,
 * in halves; the seconds a point takes to open; the longest cut.
 */
export const TOOL = { pace: 2.6, ease: 0.07, near: 0.2, soft: 0.1, longest: 9 } as const

/** How many samples of the tool's pressure a clock holds. */
const SAMPLES = 200

/** One stroke under the tool. `from` and `to` are shares of the whole cut. */
export interface Stroke {
  /** Seconds from contact. */
  at: number
  lasts: number
  from: number
  to: number
}

export interface BirthClock {
  strokes: readonly Stroke[]
  /** Seconds from contact: the first touch of the tool, its last, the end. */
  begins: number
  closes: number
  ends: number
  shocks: readonly number[]
  /** How far ahead and behind the tool the cut opens, as a share of the sign: the shaders' `uSoft`. */
  soft: number
  /** The tool's speed over its pace, sampled evenly from `begins` to `closes`: what haptics and sounds follow. */
  pressure: readonly number[]
}

const secondsOf = (steps: Course["before"]) => steps.reduce((sum, [, seconds]) => sum + seconds, 0)

/** A curve through points that only go up: no sudden change of speed, no step back. */
function smooth(points: ReadonlyArray<readonly [x: number, y: number]>): (x: number) => number {
  const last = points.length - 1
  const rise = (i: number) => (points[i + 1][1] - points[i][1]) / (points[i + 1][0] - points[i][0])
  // Monotone cubic (Fritsch and Carlson): each slope is a mean of its neighbours', flat at both ends.
  const slopes = points.map((_, i) => {
    if (i === 0 || i === last) return 0
    const before = rise(i - 1)
    const after = rise(i)
    if (before * after <= 0) return 0
    const h0 = points[i][0] - points[i - 1][0]
    const h1 = points[i + 1][0] - points[i][0]
    return (3 * (h0 + h1)) / ((2 * h1 + h0) / before + (h1 + 2 * h0) / after)
  })
  return (x) => {
    if (x <= points[0][0]) return points[0][1]
    if (x >= points[last][0]) return points[last][1]
    let i = 0
    while (x > points[i + 1][0]) i++
    const h = points[i + 1][0] - points[i][0]
    const u = (x - points[i][0]) / h
    const v = 1 - u
    return points[i][1] * v * v * (1 + 2 * u) + points[i + 1][1] * u * u * (3 - 2 * u) + h * u * v * (slopes[i] * v - slopes[i + 1] * u)
  }
}

/** The tool on this sign: its strokes, the length of the cut and its pressure, all from the first touch. */
function toolOn(sign: Sign): Pick<BirthClock, "strokes" | "soft" | "pressure"> & { lasts: number } {
  const { pace, ease, near, soft, longest } = TOOL
  const joints = [0]
  for (const stroke of sign.strokes) {
    const length = stroke.reduce((sum, p, i) => (i ? sum + hypot(p[0] - stroke[i - 1][0], p[1] - stroke[i - 1][1]) : 0), 0)
    joints.push(joints[joints.length - 1] + length / sign.half)
  }
  const long = Math.max(joints[joints.length - 1], 0.01)
  // The cut opens a little before a point is reached and closes a little after, at both ends of the sign too.
  const lead = soft * pace
  const way = long + 2 * lead
  const drag = (ease * pace) / (near * Math.sqrt(Math.PI))
  const steps = Math.min(4000, Math.max(200, Math.ceil(way / 0.02)))
  // The time at every step of the way. A joint slows the tool, it never holds it.
  const times = [0]
  const slowness: number[] = []
  let first = 0
  for (let i = 0; i < steps; i++) {
    const at = (way * (i + 0.5)) / steps - lead
    while (first < joints.length && joints[first] < at - 4 * near) first++
    let slow = 1
    for (let j = first; j < joints.length && joints[j] < at + 4 * near; j++) slow += drag * Math.exp(-(((at - joints[j]) / near) ** 2))
    slowness.push(slow)
    times.push(times[i] + (slow * way) / steps / pace)
  }
  // A sign that would never end is cut faster, all along.
  const shrink = Math.min(1, longest / times[steps])
  const lasts = times[steps] * shrink
  const shareOf = (joint: number) => (Math.min(joint, long) + lead) / way
  const timeAt = (share: number) => {
    const step = Math.min(steps - 1, Math.floor(share * steps))
    return (times[step] + (times[step + 1] - times[step]) * (share * steps - step)) * shrink
  }
  let step = 0
  const pressure = Array.from({ length: SAMPLES }, (_, i) => {
    const time = (lasts * i) / (SAMPLES - 1) / shrink
    while (step < steps - 1 && times[step + 1] < time) step++
    return 1 / slowness[step]
  })
  const strokes = sign.strokes.map((_, i) => {
    const from = shareOf(joints[i])
    const to = shareOf(joints[i + 1])
    return { at: timeAt(from), lasts: timeAt(to) - timeAt(from), from, to }
  })
  return { strokes, soft: lead / long, pressure, lasts }
}

/** When everything happens. Without a sign there is no cut, and the film goes from `before` to `after`. */
export function clockOf(course: Course, sign: Sign | null): BirthClock {
  const begins = secondsOf(course.before)
  const tool = sign ? toolOn(sign) : { strokes: [], soft: 0.02, pressure: [], lasts: 0 }
  const closes = begins + tool.lasts
  const clock: BirthClock = {
    strokes: tool.strokes.map((stroke) => ({ ...stroke, at: begins + stroke.at })),
    begins,
    closes,
    ends: closes + secondsOf(course.after),
    shocks: [],
    soft: tool.soft,
    pressure: tool.pressure,
  }
  return { ...clock, shocks: (course.shocks ?? []).map(whenAt(course, clock)) }
}

/** How much of the sign is cut `seconds` after the first touch: the tool's speed, added up. */
function cutOf({ pressure, begins, closes }: BirthClock, seconds: number): number {
  if (seconds <= 0) return 0
  if (seconds >= closes - begins) return 1
  const last = pressure.length - 1
  const at = (seconds / (closes - begins)) * last
  let done = 0
  let whole = 0
  for (let i = 0; i < last; i++) {
    const [a, b] = [pressure[i], pressure[i + 1]]
    const part = Math.max(0, Math.min(1, at - i))
    done += part * (a + ((b - a) * part) / 2)
    whole += (a + b) / 2
  }
  return Math.min(1, done / whole)
}

function progressOf(course: Course, clock: BirthClock): (seconds: number) => number {
  const { begins, closes } = clock
  const [from, to] = course.cut
  const points: Array<[number, number]> = [[0, 0]]
  let at = 0
  for (const [progress, seconds] of course.before) points.push([(at += seconds), progress])
  if (closes > begins) {
    if (course.tied) {
      for (let i = 1; i < 12; i++) {
        const time = ((closes - begins) * i) / 12
        points.push([begins + time, from + (to - from) * cutOf(clock, time)])
      }
    }
    points.push([closes, to])
  }
  at = closes
  for (const [progress, seconds] of course.after) points.push([(at += seconds), progress])
  return smooth(points)
}

/** The film's progress, and how much of the sign is cut, at any number of seconds from contact. */
export function filmOf(course: Course, clock: BirthClock): (seconds: number) => Instant {
  const progress = progressOf(course, clock)
  return (seconds) => (seconds >= clock.ends ? { progress: 1, cut: 1 } : { progress: progress(seconds), cut: cutOf(clock, seconds - clock.begins) })
}

/** One instant of `filmOf`. */
export const instantOf = (course: Course, clock: BirthClock, seconds: number): Instant => filmOf(course, clock)(seconds)

/** The first moment the film has reached a progress, within a millisecond. */
export function whenAt(course: Course, clock: BirthClock): (progress: number) => number {
  const at = progressOf(course, clock)
  return (progress) => {
    let low = 0
    let high = clock.ends
    while (high - low > 0.001) {
      const middle = (low + high) / 2
      if (at(middle) < progress) low = middle
      else high = middle
    }
    return high
  }
}

/** Which birth a pebble gets, on which stone, and how it plays. */
export function birthOf({ positiveness, intensity, families }: Pick<PebbleInputs, "positiveness" | "intensity" | "families">): {
  id: RevealId
  material: MaterialId
  film: RevealFilm
} {
  const moment = { polarity: polarityOf(positiveness), size: sizeOf(intensity), emotions: emotionsOf(families) }
  const material = materialFor(moment)
  const id = revealIdFor(moment)
  return { id, material, film: revealOf(material, id).film }
}

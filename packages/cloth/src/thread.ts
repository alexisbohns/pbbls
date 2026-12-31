/** A user's drawing as the thread that sews it: straight segments, in points. */
import { SIGN_SIDE, signFrom, type Polyline } from "@pbbls/stones/sign"
import { NAME } from "./lettering"
import { linesOf } from "./letters"
import type { Drawing } from "./types"

/** A drawing whose longest side is under this, in the units it was drawn in, is not blown up to fill its room. */
const SMALL = 90

export interface Thread {
  /** Four floats a segment: from, to, around the mark's centre, y down. */
  ends: Float32Array
  /** Four floats a segment: how far its start lies along its stroke, the stroke's length, 0, 0. */
  along: Float32Array
  count: number
}

/** Lines as segments. A line of one point is a knot: a segment without length. */
function laid(lines: readonly Polyline[]): Thread {
  const ends: number[] = []
  const along: number[] = []
  for (const line of lines) {
    const points = line.length === 1 ? [line[0], line[0]] : line
    const sides = points.slice(1).map(([x, y], i) => Math.hypot(x - points[i][0], y - points[i][1]))
    const long = sides.reduce((sum, side) => sum + side, 0)
    let start = 0
    sides.forEach((side, i) => {
      ends.push(...points[i], ...points[i + 1])
      along.push(start, long, 0, 0)
      start += side
    })
  }
  return { ends: new Float32Array(ends), along: new Float32Array(along), count: ends.length / 4 }
}

/**
 * The drawing sewn in a room of `room` points, or null when there is nothing in
 * it. At most `MAX_SEGMENTS` segments. Some may have no length: a dot is a knot,
 * and a drawing that is only a dot may shrink to a single point.
 */
export function threadOf(strokes: Drawing, room: number): Thread | null {
  const sign = signFrom(strokes)
  if (!sign) return null
  const scale = (room * Math.min(1, sign.drawn / SMALL)) / SIGN_SIDE
  return laid(sign.strokes.map((stroke) => stroke.map(([x, y]) => [(x - sign.mx) * scale, (y - sign.my) * scale] as const)))
}

export interface NameThread {
  /** Around the middle of its own box, which lies at `x`, `y` from the middle of its line. */
  thread: Thread
  x: number
  y: number
}

/** The width of a name once sewn, in points, or null when it cannot be. */
export function widthOfName(text: string, size: number): number | null {
  const lettered = linesOf(text, (NAME.spacing * 1000) / size)
  return lettered && (lettered.width * size) / 1000
}

/** A name sewn in letters of `size` points. Null when the engine lacks one of its signs, `"bare"` when it leaves nothing to sew. */
export function threadOfName(text: string, size: number): NameThread | "bare" | null {
  const scale = size / 1000
  const lettered = linesOf(text, NAME.spacing / scale)
  if (!lettered) return null
  const points = lettered.strokes.flat()
  if (points.length === 0) return "bare"
  const middle = (axis: 0 | 1) => {
    const all = points.map((point) => point[axis])
    return (Math.min(...all) + Math.max(...all)) / 2
  }
  const [mx, my] = [middle(0), middle(1)]
  const thread = laid(lettered.strokes.map((line) => line.map(([x, y]) => [(x - mx) * scale, (y - my) * scale] as const)))
  return { thread, x: (mx - lettered.width / 2) * scale, y: my * scale }
}

/** How far the thread of a mark `side` points across reaches from its centre line: half its width. */
export function threadRadius(side: number): number {
  return Math.min(2.5, Math.max(1.05, 0.025 * side))
}

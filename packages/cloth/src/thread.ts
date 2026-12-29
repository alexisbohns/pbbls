/** A user's drawing as the thread that sews it: straight segments, in points. */
import { SIGN_SIDE, signFrom } from "@pbbls/stones/sign"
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

/**
 * The drawing sewn in a room of `room` points, or null when there is nothing in
 * it. At most `MAX_SEGMENTS` segments. Some may have no length: a dot is a knot,
 * and a drawing that is only a dot may shrink to a single point.
 */
export function threadOf(strokes: Drawing, room: number): Thread | null {
  const sign = signFrom(strokes)
  if (!sign) return null
  const scale = (room * Math.min(1, sign.drawn / SMALL)) / SIGN_SIDE
  const ends: number[] = []
  const along: number[] = []
  for (const stroke of sign.strokes) {
    const points = stroke.map(([x, y]) => [(x - sign.mx) * scale, (y - sign.my) * scale])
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

/** Half the width of the thread for a mark `side` points across: how far it reaches from its centre line. */
export function threadWidth(side: number): number {
  return Math.min(2.5, Math.max(1.05, 0.025 * side))
}

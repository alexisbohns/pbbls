/** Where a sign sits on an outline, and the measures of a drawing the layouts share. */
import { remember } from "./cache"
import { FIELD_SIDE, FIELD_SPAN, shapeField } from "./fields"
import { hypot } from "./math"
import type { Polyline, Sign } from "./sign"
import type { GlyphPlacementOptions, Intensity, Point, Polarity } from "./types"

export interface GlyphPlacement {
  /** Centre of the drawing, stone units. */
  c: Point
  /** Scale: stone units per half drawing. */
  s: number
  /** Half of the drawing's longest side, in its own units. */
  half: number
  /** Centre of the drawing, in its own units. */
  mx: number
  my: number
  /** Half extents on the stone. */
  ex: number
  ey: number
}

/** Every nth point of the strokes and their ends: enough to know where the drawing is, and much faster than all. */
export function samplesOf({ strokes }: Sign, n: number): Array<readonly [number, number]> {
  return strokes.flatMap((stroke) => stroke.filter((_, i) => i % n === 0 || i === stroke.length - 1 || isCorner(stroke, i)))
}

/** An end of a long straight line. */
function isCorner(stroke: Polyline, i: number): boolean {
  const [x, y] = stroke[i]
  return [stroke[i - 1], stroke[i + 1]].some((next) => next !== undefined && hypot(next[0] - x, next[1] - y) > 6)
}

/**
 * The smallest a sign may be: its longest side takes a third of the stone's, 14
 * points in a list. The smallest sign of the approved stones is just above it.
 */
export const SIGN_FLOOR = 0.32
/** What the floor may take from the calm between the sign and the rim, at worst. */
const LEAST_MARGIN = 0.08
/** The largest scale of any sign, and the scale of a drawing as wide as it is high. */
const LARGEST = 0.56
const EVEN_SIZE = 0.47
/** The calm every matter keeps between the sign and the rim. */
const CALM = 0.17

const placements = new Map<string, GlyphPlacement>()

/**
 * The largest scale at which every point of the drawing keeps `margin` from the
 * rim, searched on a small grid around the optical centre. A sign that would be
 * smaller than the floor goes nearer the rim instead.
 */
export function placeGlyph(
  sign: Sign,
  size: Intensity,
  polarity: Polarity,
  asked: GlyphPlacementOptions = {},
): GlyphPlacement {
  // One size to the eye, whatever the matter: a long, thin drawing may be longer than a square one.
  const fill = Math.sqrt(sign.width * sign.height) / (2 * sign.half)
  const max = Math.min(asked.max ?? LARGEST, LARGEST, EVEN_SIZE / (0.55 + 0.45 * fill))
  const margin = Math.max(asked.margin ?? 0.2, CALM)
  const { zone } = asked
  const key = [sign.key, size, polarity, margin, max, zone?.c, zone?.r].join()
  return remember(placements, key, 400, () => {
    let placement = place(sign, size, polarity, { margin, max, zone })
    // A layout that asks for less than the floor is only trying: it decides itself.
    if (max < SIGN_FLOOR) return placement
    for (let less = margin - 0.02; placement.s < SIGN_FLOOR * 0.99 && less >= LEAST_MARGIN; less -= 0.02) {
      placement = place(sign, size, polarity, { margin: less, max: SIGN_FLOOR, zone })
    }
    return placement
  })
}

const CELL = FIELD_SPAN / FIELD_SIDE

/** The seats tried around the centre, nearest first. A slightly smaller sign near the centre beats a bigger one off to a side. */
const STEPS = Array.from({ length: 81 }, (_, order) => {
  const dx = (((order / 9) | 0) - 4) * 0.035
  const dy = ((order % 9) - 4) * 0.035
  return { dx, dy, off: 0.9 * hypot(dx, dy), order }
}).sort((a, b) => a.off - b.off || a.order - b.order)

function place(
  sign: Sign,
  size: Intensity,
  polarity: Polarity,
  { margin, max, zone }: GlyphPlacementOptions & { margin: number; max: number },
): GlyphPlacement {
  const { distance, centre: optical } = shapeField(size, polarity)
  const { mx, my, half, width, height } = sign
  const samples = samplesOf(sign, 4)
  const xs = samples.map(([x]) => (x - mx) / half)
  const ys = samples.map(([, y]) => -(y - my) / half)
  const centre = zone?.c ?? optical
  const radius = zone?.r
  // The point that did not fit last time is asked first: most scales are refused at once.
  let suspect = 0
  const fits = (cx: number, cy: number, scale: number) => {
    for (let k = -1; k < xs.length; k++) {
      const i = k < 0 ? suspect : k
      const x = cx + xs[i] * scale
      const y = cy + ys[i] * scale
      const column = Math.max(0, Math.min(FIELD_SIDE - 1, Math.floor((x + FIELD_SPAN / 2) / CELL)))
      const row = Math.max(0, Math.min(FIELD_SIDE - 1, Math.floor((y + FIELD_SPAN / 2) / CELL)))
      if (distance[row * FIELD_SIDE + column] < margin || (radius && hypot(x - centre[0], y - centre[1]) > radius)) {
        suspect = i
        return false
      }
    }
    return true
  }

  let best: { s: number; q: number; c: Point; order: number } = { s: 0, q: -9, c: centre, order: 0 }
  for (const { dx, dy, off, order } of STEPS) {
    // Even at full size it would not be better than what is found, and the next ones are further.
    if (max - off < best.q) break
    const cx = centre[0] + dx
    const cy = centre[1] + dy
    let low = 0
    let high = max
    // The scale stays between `low` and `high`: a seat that can no longer win is left there.
    for (let step = 0; step < 9 && Math.max(low, high) - off >= best.q; step++) {
      const middle = (low + high) / 2
      if (fits(cx, cy, middle)) low = middle
      else high = middle
    }
    const quality = low - off
    if (quality > best.q || (quality === best.q && order < best.order)) best = { s: low, q: quality, c: [cx, cy], order }
  }

  return {
    c: best.c,
    s: best.s,
    half,
    mx,
    my,
    ex: (width / 2 / half) * best.s,
    ey: (height / 2 / half) * best.s,
  }
}

/** A point of a drawing, moved onto the stone. */
export function placedPoint(placement: GlyphPlacement, [x, y]: readonly [number, number]): Point {
  return [
    placement.c[0] + ((x - placement.mx) / placement.half) * placement.s,
    placement.c[1] - ((y - placement.my) / placement.half) * placement.s,
  ]
}

/** Packs points two per vec4, padding the last one far outside the stone. */
export function pairRows(points: readonly Point[]): Array<[number, number, number, number]> {
  const rows: Array<[number, number, number, number]> = []
  for (let i = 0; i < points.length; i += 2) {
    const [x, y] = points[i]
    const [z, w] = points[i + 1] ?? [9, 9]
    rows.push([x, y, z, w])
  }
  return rows
}

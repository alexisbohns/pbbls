/** Where a sign sits on an outline, and the measures of a drawing the layouts share. */
import { GLYPHS } from "./data/glyphs"
import { shapeField } from "./fields"
import type { GlyphName, GlyphPlacementOptions, Intensity, Point, Polarity } from "./types"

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

export interface GlyphBounds {
  mx: number
  my: number
  half: number
  width: number
  height: number
}

export function glyphBounds(name: GlyphName): GlyphBounds {
  let x0 = 1e9
  let x1 = -1e9
  let y0 = 1e9
  let y1 = -1e9
  for (const stroke of GLYPHS[name]) {
    for (const [x, y] of stroke) {
      x0 = Math.min(x0, x)
      x1 = Math.max(x1, x)
      y0 = Math.min(y0, y)
      y1 = Math.max(y1, y)
    }
  }
  return {
    mx: (x0 + x1) / 2,
    my: (y0 + y1) / 2,
    half: Math.max(x1 - x0, y1 - y0) / 2 || 1,
    width: x1 - x0,
    height: y1 - y0,
  }
}

const placements = new Map<string, GlyphPlacement>()

/**
 * The largest scale at which every point of the drawing keeps `margin` from the
 * rim, searched on a small grid around the optical centre.
 */
export function placeGlyph(
  name: GlyphName,
  size: Intensity,
  polarity: Polarity,
  { margin = 0.2, max = 0.56, zone }: GlyphPlacementOptions = {},
): GlyphPlacement {
  const key = [name, size, polarity, margin, max, JSON.stringify(zone ?? null)].join()
  const hit = placements.get(key)
  if (hit) return hit

  const field = shapeField(size, polarity)
  const { mx, my, half, width, height } = glyphBounds(name)
  // Every fourth point is enough to keep the drawing inside, and much faster.
  const samples = GLYPHS[name]
    .flatMap((stroke) => stroke.filter((_, i) => i % 4 === 0 || i === stroke.length - 1))
    .map(([x, y]): Point => [(x - mx) / half, -(y - my) / half])
  const centre = zone?.c ?? field.centre
  const radius = zone?.r
  const fits = (cx: number, cy: number, scale: number) =>
    samples.every(([x, y]) => {
      const px = cx + x * scale
      const py = cy + y * scale
      if (field.at(px, py) < margin) return false
      return !radius || Math.hypot(px - centre[0], py - centre[1]) <= radius
    })

  let best: { s: number; q: number; c: Point } = { s: 0, q: -9, c: centre }
  for (let i = -4; i <= 4; i++) {
    for (let j = -4; j <= 4; j++) {
      const cx = centre[0] + i * 0.035
      const cy = centre[1] + j * 0.035
      let low = 0
      let high = max
      for (let step = 0; step < 9; step++) {
        const middle = (low + high) / 2
        if (fits(cx, cy, middle)) low = middle
        else high = middle
      }
      // A slightly smaller sign near the centre beats a bigger one off to a side.
      const quality = low - 0.9 * Math.hypot(i * 0.035, j * 0.035)
      if (quality > best.q) best = { s: low, q: quality, c: [cx, cy] }
    }
  }

  const placement: GlyphPlacement = {
    c: best.c,
    s: best.s,
    half,
    mx,
    my,
    ex: (width / 2 / half) * best.s,
    ey: (height / 2 / half) * best.s,
  }
  placements.set(key, placement)
  return placement
}

/** A point of a drawing, moved onto the stone. */
export function placedPoint(placement: GlyphPlacement, [x, y]: readonly [number, number]): Point {
  return [
    placement.c[0] + ((x - placement.mx) / placement.half) * placement.s,
    placement.c[1] - ((y - placement.my) / placement.half) * placement.s,
  ]
}

/** How long the drawing is compared to its size: 0 sparse, 1 dense. */
export function strokeDensity(name: GlyphName): number {
  const { half } = glyphBounds(name)
  let length = 0
  for (const stroke of GLYPHS[name]) {
    for (let i = 1; i < stroke.length; i++) {
      length += Math.hypot(stroke[i][0] - stroke[i - 1][0], stroke[i][1] - stroke[i - 1][1])
    }
  }
  return Math.min(1, Math.max(0, (length / half - 3) / 10))
}

/** The open ends of the strokes that meet no other end: where a tool starts and stops. */
export function freeStrokeEnds(name: GlyphName): Array<readonly [number, number]> {
  const ends: Array<readonly [number, number]> = []
  for (const stroke of GLYPHS[name]) {
    if (stroke.length < 2) continue
    const first = stroke[0]
    const last = stroke[stroke.length - 1]
    // A closed stroke has no end.
    if (Math.hypot(first[0] - last[0], first[1] - last[1]) < 4) continue
    ends.push(first, last)
  }
  return ends.filter((end, i) =>
    ends.every((other, j) => i === j || Math.hypot(end[0] - other[0], end[1] - other[1]) > 4),
  )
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

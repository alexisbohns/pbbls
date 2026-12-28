/**
 * Seam opal: a pale sandstone crossed by one, two or three seams of opal, by the
 * strength of the moment. The id is older than this look: it was an onyx.
 */
import { shapeField } from "../fields"
import { placedPoint, placeGlyph } from "../glyph-layout"
import { sineHash } from "../math"
import type { GlyphPlacementOptions, Intensity, LayoutInput, Point, StoneConcept, Vec4 } from "../types"
import { opalShaders } from "./shared/opal"

/** Half widths of the seams. */
const WIDTHS: Record<Intensity, readonly number[]> = { small: [0.056], medium: [0.056, 0.034], large: [0.054, 0.035, 0.023] }

/** How far a vein may stray from its line; the shader's own waver stays inside it. */
const STRAY = 0.055

/**
 * Lays each vein just outside the sign, on the side where the face has most room,
 * and lets the next ones cross it. A row is (nx, ny, distance, half width).
 */
function veins(input: LayoutInput): Vec4[] {
  const field = shapeField(input.size, input.polarity)
  const rows: Vec4[] = [[0, 0, 0, 0]]
  const sign: Point[] = []
  if (input.glyph) {
    const placement = placeGlyph(input.glyph, input.size, input.polarity, glyphFor(input))
    for (const stroke of input.glyph.strokes) for (const point of stroke) sign.push(placedPoint(placement, point))
  }
  const face: Point[] = []
  for (let x = -1.2; x <= 1.2; x += 0.06) for (let y = -1.2; y <= 1.2; y += 0.06) if (field.at(x, y) > 0.02) face.push([x, y])
  const reach = (points: Point[], nx: number, ny: number) => points.reduce((far, [x, y]) => Math.max(far, x * nx + y * ny), -9)
  const sides = Array.from({ length: 36 }, (_, i) => {
    const a = (i * Math.PI) / 18
    const nx = Math.cos(a)
    const ny = Math.sin(a)
    const inner = sign.length ? reach(sign, nx, ny) : 0.25
    const outer = reach(face, nx, ny)
    return { a, nx, ny, inner, outer, score: outer - inner + 0.16 * sineHash(input.seed, i + 3) - 0.05 * ny }
  }).sort((a, b) => b.score - a.score)
  const taken: number[] = []
  for (const w of WIDTHS[input.size]) {
    const apart = (a: number) => taken.every((b) => Math.abs(Math.sin(a - b)) > 0.55)
    if (taken.length === 2) {
      const [, first] = rows
      const a = taken[0] + (sineHash(input.seed, 91) < 0.5 ? -1 : 1) * (0.2 + 0.16 * sineHash(input.seed, 92))
      const nx = Math.cos(a)
      const ny = Math.sin(a)
      // It turns about a point of the first vein's line, so the two part from one end.
      const past = reach(sign, nx, ny) + 0.045 + STRAY + w
      rows.push([nx, ny, Math.max(past, first[2] * Math.cos(a - taken[0]) + first[3] + w + 0.045), w])
      break
    }
    const side = sides.find(({ a }) => apart(a)) ?? sides[0]
    taken.push(side.a)
    const near = side.inner + 0.045 + STRAY + w
    rows.push([side.nx, side.ny, Math.max(near, Math.min(side.outer - w - 0.10, near + 0.05)), w])
  }
  return rows
}

function glyphFor({ size, polarity }: LayoutInput): GlyphPlacementOptions {
  return { margin: 0.19, max: 0.52, zone: { c: shapeField(size, polarity).centre } }
}

export const onyx: StoneConcept = {
  id: "onyx",
  glyphFor,
  data: veins,
  shaders: opalShaders(false),
}

/**
 * Everything about a stone that is decided before any shader runs: where the
 * sign sits, the concept's planes and data, and the numbers the three programs
 * are given. Plain arithmetic, no browser. This is what iOS runs as it is, what
 * Android ports, and what `golden/` pins down.
 */
import { PALETTES, PALETTE_FAMILIES } from "./data/palettes"
import { shapeField } from "./fields"
import { placeGlyph, type GlyphPlacement } from "./glyph-layout"
import { namedSign, SIGN_FIELD_REACH, type Sign } from "./sign"
import type { Intensity, LayoutContext, Polarity, StoneConcept, StoneSpec, Vec4 } from "./types"

const SIZE_INDEX: Record<Intensity, number> = { small: 0, medium: 1, large: 2 }
const POLARITY_INDEX: Record<Polarity, number> = { lowlight: -1, neutral: 0, highlight: 1 }

/** What the concept's layout and the placement of the sign decided for this stone. */
export interface StoneLayout {
  width: number
  height: number
  glyphHalfWidth: number
  glyphScale: number
  glyphBox: Vec4
  planes: Vec4[]
  data: Vec4[]
}

/** Half width of the tool that cuts every sign, stone units. The stroke's own swell is in `signSegments`. */
const TOOL = 0.0285

export function signOfSpec({ glyph }: StoneSpec): Sign | null {
  return typeof glyph === "string" ? namedSign(glyph) : glyph
}

export function layoutOf(concept: StoneConcept, spec: StoneSpec, px: number): StoneLayout {
  const field = shapeField(spec.size, spec.polarity)
  const glyph = signOfSpec(spec)
  const input = { ...spec, glyph, px }
  const placement: Pick<GlyphPlacement, "c" | "s" | "ex" | "ey"> = glyph
    ? placeGlyph(glyph, spec.size, spec.polarity, { ...concept.glyph, ...concept.glyphFor?.(input) })
    : { c: [0, 0], s: 0.4, ex: 0, ey: 0 }
  const context: LayoutContext = { ...input, field }
  return {
    width: field.width,
    height: field.height,
    glyphHalfWidth: TOOL,
    glyphScale: placement.s * SIGN_FIELD_REACH,
    glyphBox: [placement.c[0], placement.c[1], placement.ex, placement.ey],
    planes: concept.planes?.(context).slice(0, 48) ?? [],
    data: concept.data?.(context).slice(0, 32) ?? [],
  }
}

/** sRGB hex to linear RGB. */
function linear(hex: string): number[] {
  return [1, 3, 5].map((i) => {
    const v = parseInt(hex.slice(i, i + 2), 16) / 255
    return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4
  })
}

/** The uniforms that belong to the stone, not to how it is looked at. Ints and floats are both plain numbers here. */
export function stoneUniforms(spec: StoneSpec, layout: StoneLayout) {
  const { emotions } = spec
  // Three slots of five tones; a missing emotion repeats the last one.
  const palette: number[] = []
  for (let slot = 0; slot < 3; slot++) {
    for (const hex of PALETTES[emotions[Math.min(slot, emotions.length - 1)]]) palette.push(...linear(hex))
  }
  const weights = (spec.weights ?? emotions.map((_, k) => [1, 0.5, 0.3][k])).concat([0, 0, 0]).slice(0, 3)
  const total = weights.reduce((a, b) => a + b, 0)
  return {
    uPal: palette,
    uFam: PALETTE_FAMILIES.flatMap((family) => PALETTES[family].flatMap(linear)),
    uWeight: [weights[0] / total, weights[1] / total, weights[2] / total],
    uEmo: emotions.length,
    uSeed: (spec.seed * 7.31) % 1000,
    uSize: SIZE_INDEX[spec.size],
    uPol: POLARITY_INDEX[spec.polarity],
    uHalf: [layout.width, layout.height],
    uGw: layout.glyphHalfWidth,
    uGs: layout.glyphScale,
    uGlyph: spec.glyph ? 1 : 0,
    uGbox: layout.glyphBox,
  }
}

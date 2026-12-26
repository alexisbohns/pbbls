/** Feeds one stone's numbers to whichever of the three programs is current. */
import { PALETTES, PALETTE_FAMILIES } from "./data/palettes"
import type { Program } from "./gl"
import type { Intensity, Polarity, StoneConcept, StoneSpec, Vec4 } from "./types"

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

export interface Frame {
  spec: StoneSpec
  px: number
  dpr: number
  supersample: number
  night: boolean
  tilt: readonly [number, number]
  time: number
  progress: number
  /** Bake the stone as it was before the tool. */
  blank: boolean
  params: Readonly<Record<string, number>>
}

/** sRGB hex to linear RGB. */
function linear(hex: string): number[] {
  return [1, 3, 5].map((i) => {
    const v = parseInt(hex.slice(i, i + 2), 16) / 255
    return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4
  })
}

export function setUniforms(
  gl: WebGL2RenderingContext,
  { uniforms }: Program,
  concept: StoneConcept,
  frame: Frame,
  layout: StoneLayout,
): void {
  const { spec } = frame
  const { emotions } = spec
  const float = (name: string, value: number) => gl.uniform1f(uniforms.get(name) ?? null, value)
  const int = (name: string, value: number) => gl.uniform1i(uniforms.get(name) ?? null, value)
  const vec2 = (name: string, x: number, y: number) => gl.uniform2f(uniforms.get(name) ?? null, x, y)
  const vec3Array = (name: string, values: number[]) => {
    const location = uniforms.get(name)
    if (location) gl.uniform3fv(location, values)
  }
  const vec4Array = (name: string, rows: Vec4[]) => {
    const location = uniforms.get(name)
    if (location && rows.length) gl.uniform4fv(location, rows.flat())
  }

  // Three slots of five tones; a missing emotion repeats the last one.
  const palette: number[] = []
  for (let slot = 0; slot < 3; slot++) {
    for (const hex of PALETTES[emotions[Math.min(slot, emotions.length - 1)]]) palette.push(...linear(hex))
  }
  vec3Array("uPal", palette)
  vec3Array("uFam", PALETTE_FAMILIES.flatMap((family) => PALETTES[family].flatMap(linear)))

  const weights = (spec.weights ?? emotions.map((_, k) => [1, 0.5, 0.3][k])).concat([0, 0, 0]).slice(0, 3)
  const total = weights.reduce((a, b) => a + b, 0)
  const weightLocation = uniforms.get("uWeight")
  if (weightLocation) gl.uniform3f(weightLocation, weights[0] / total, weights[1] / total, weights[2] / total)

  int("uEmo", emotions.length)
  float("uSeed", (spec.seed * 7.31) % 1000)
  int("uSize", SIZE_INDEX[spec.size])
  int("uPol", POLARITY_INDEX[spec.polarity])
  vec2("uHalf", layout.width, layout.height)
  vec2("uTilt", frame.tilt[0], frame.tilt[1])
  float("uPx", frame.px)
  float("uAA", (1 / (frame.px * frame.dpr * (frame.supersample || 1))) * 1.25)
  float("uGw", layout.glyphHalfWidth)
  float("uGs", layout.glyphScale)
  float("uGlyph", spec.glyph ? 1 : 0)
  float("uBlank", frame.blank ? 1 : 0)
  float("uNight", frame.night ? 1 : 0)
  float("uT", frame.time)
  float("uK", frame.progress)
  const box = uniforms.get("uGbox")
  if (box) gl.uniform4f(box, ...layout.glyphBox)
  vec4Array("uPlanes", layout.planes)
  int("uPlaneN", layout.planes.length)
  vec4Array("uData", layout.data)
  int("uDataN", layout.data.length)
  for (const [name, fallback] of Object.entries(concept.uniforms ?? {})) float(name, frame.params[name] ?? fallback)
}

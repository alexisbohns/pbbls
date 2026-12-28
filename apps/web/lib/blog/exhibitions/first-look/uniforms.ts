/** Feeds one stone's numbers to whichever of the three programs is current. */
import type { Program } from "./gl"
import { aaOf } from "./stone-frame"
import { stoneUniforms, type StoneLayout } from "./stone-layout"
import type { StoneConcept, StoneSpec, Vec4 } from "./types"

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

export function setUniforms(
  gl: WebGL2RenderingContext,
  { uniforms }: Program,
  concept: StoneConcept,
  frame: Frame,
  layout: StoneLayout,
): void {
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

  const stone = stoneUniforms(frame.spec, layout)
  vec3Array("uPal", stone.uPal)
  vec3Array("uFam", stone.uFam)
  vec3Array("uWeight", stone.uWeight)
  int("uEmo", stone.uEmo)
  float("uSeed", stone.uSeed)
  int("uSize", stone.uSize)
  int("uPol", stone.uPol)
  vec2("uHalf", stone.uHalf[0], stone.uHalf[1])
  float("uGw", stone.uGw)
  float("uGs", stone.uGs)
  float("uGlyph", stone.uGlyph)
  vec4Array("uGbox", [stone.uGbox])
  vec4Array("uPlanes", layout.planes)
  int("uPlaneN", layout.planes.length)
  vec4Array("uData", layout.data)
  int("uDataN", layout.data.length)

  vec2("uTilt", frame.tilt[0], frame.tilt[1])
  float("uPx", frame.px)
  float("uAA", aaOf(frame.px, frame.dpr, frame.supersample))
  float("uBlank", frame.blank ? 1 : 0)
  float("uNight", frame.night ? 1 : 0)
  float("uT", frame.time)
  float("uK", frame.progress)
  for (const [name, fallback] of Object.entries(concept.uniforms ?? {})) float(name, frame.params[name] ?? fallback)
}

/**
 * The one list of what the stone shaders receive. The Metal header is written
 * from it and the uniforms are packed from it, so the order is the memory
 * layout: change it only with a `generate`.
 */
export type UniformType = "float" | "int" | "float2" | "float3" | "float4"

export interface Uniform {
  name: string
  type: UniformType
  /** Elements of an array, 1 for a single value. */
  count: number
}

const uniform = (name: string, type: UniformType, count = 1): Uniform => ({ name, type, count })

export const UNIFORMS: ReadonlyArray<Uniform> = [
  ...["uExt", "uCen", "uHalf", "uTilt"].map((name) => uniform(name, "float2")),
  uniform("uBake", "float4"),
  uniform("uGbox", "float4"),
  uniform("uWeight", "float3"),
  ...["uTexel", "uSeed", "uPx", "uAA", "uGw", "uGs", "uGlyph", "uBlank", "uNight", "uT", "uK", "uCut", "uSoft", "uProbe"].map((name) => uniform(name, "float")),
  ...["uFrom", "uSize", "uPol", "uEmo", "uPlaneN", "uDataN"].map((name) => uniform(name, "int")),
  uniform("uPal", "float3", 15),
  uniform("uFam", "float3", 35),
  uniform("uPlanes", "float4", 48),
  uniform("uData", "float4", 32),
]

/** The textures of the passes: a texture's place here is its Metal index. */
export const TEXTURES: ReadonlyArray<string> = [
  "tShape", "tGlyph", "tRelief", "tMat", "tGeo", "tRelief0", "tMat0", "tGeo0", "tRight", "tLeft", "tUp", "tDown",
]

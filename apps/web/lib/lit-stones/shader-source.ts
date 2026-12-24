/** Assembles a concept's chunks into the three fragment shaders. */
import { BAKE_HEAD, BAKE_TAIL, GEO_TAIL } from "./glsl/bake"
import { HEAD } from "./glsl/head"
import { LIGHT_HEAD, LIGHT_TAIL } from "./glsl/light"
import type { StoneConcept } from "./types"

export interface ShaderSources {
  bake: string
  geometry: string
  light: string
}

const DEFAULT_EDGE = "float edgeOf(vec2 p,float d){return d;}"
export const DEFAULT_GROUND = "vec4 ground(vec2 p,float d){return groundShadow(p,.34,vec3(0),0.);}"
export const DEFAULT_ABOVE = "vec4 above(vec2 p,float d){return vec4(0);}"
export const DEFAULT_LIGHT = "vec3 light(Surf s){return pbr(s,pbrDefaults());}"

/**
 * The chunks read the bake as `texture(tRelief, p/2.3+.5)`, the whole stone's
 * square. A bake may cover only a window of it, so the mapping is a uniform.
 */
function inBakeWindow(source: string): string {
  return source.replaceAll("/2.3+.5)", "*uBake.xy+uBake.zw)")
}

export function shaderSources(concept: StoneConcept): ShaderSources {
  const { shaders } = concept
  const extra = Object.keys(concept.uniforms ?? {})
    .map((name) => `uniform float ${name};`)
    .join("")
  const shared = `${extra}\n${shaders.common ?? ""}`
  const edge = shaders.edge ?? DEFAULT_EDGE
  const bakeHead = HEAD.replace("#version 300 es", "#version 300 es\n#define BAKE 1")
  const bake = bakeHead + BAKE_HEAD + edge + shared + shaders.bake
  const lightHead = concept.ceremony ? HEAD.replace("#version 300 es", "#version 300 es\n#define CER 1") : HEAD
  return {
    bake: bake + BAKE_TAIL,
    geometry: inBakeWindow(bake + GEO_TAIL),
    light: inBakeWindow(
      lightHead +
      LIGHT_HEAD +
      edge +
      shared +
      (shaders.ground ?? DEFAULT_GROUND) +
      (shaders.above ?? DEFAULT_ABOVE) +
      (shaders.light ?? DEFAULT_LIGHT) +
      LIGHT_TAIL,
    ),
  }
}

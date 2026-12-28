/**
 * Wraps any stone in a reveal: the stone's own light, ground and above are
 * renamed `base_*` and played inside the reveal's.
 */
import { DEFAULT_ABOVE, DEFAULT_GROUND, DEFAULT_LIGHT } from "../shader-source"
import type { StoneConcept } from "../types"
import { COMMON } from "./common"
import type { RevealKind, StoneReveal } from "./types"

/**
 * A dark stone's matter is told to keep away from the sign (`glyphAt`), but a
 * reveal draws that sign: it reads the true distance, and hands the matter its own.
 */
const BASE_LIGHT = "\nvec3 base_light(Surf s){s.g=glyphAt(s.p);return matter_light(s);}\n"

function trueSign(light: string): string {
  return light
    .replaceAll("glyphAt(", "signAt(")
    .replace(/\bvec3\s+light\s*\(\s*Surf\s+s\s*\)\s*\{/, "$&s.g=signAt(s.p);")
}

function asBase(source: string, returnType: string, name: string): string {
  return source.replace(new RegExp(`${returnType}\\s+${name}\\s*\\(`), `${returnType} base_${name}(`)
}

export function wrapReveal(concept: StoneConcept, kind: RevealKind): StoneReveal {
  const { shaders } = concept
  const extra = kind.shaders
  const light = asBase(shaders.light ?? DEFAULT_LIGHT, "vec3", "light").replace(/\bbase_light\(/, "matter_light(") + BASE_LIGHT
  const ground = asBase(shaders.ground ?? DEFAULT_GROUND, "vec4", "ground")
  const above = asBase(shaders.above ?? DEFAULT_ABOVE, "vec4", "above")
  return {
    ...concept,
    id: `${concept.id}~${kind.id}`,
    ceremony: true,
    shaders: {
      bake: extra.bake ?? shaders.bake,
      edge: extra.edge ?? shaders.edge,
      common: extra.common ? (shaders.common ?? "") + extra.common : shaders.common,
      ground: ground + light + COMMON + (extra.ground ?? "vec4 ground(vec2 p,float d){return base_ground(p,d);}"),
      above: above + (extra.above ?? "vec4 above(vec2 p,float d){return base_above(p,d);}"),
      light: extra.light && trueSign(extra.light),
    },
    film: { duration: kind.duration, room: kind.room, tilt: kind.tilt, sky: kind.sky },
  }
}

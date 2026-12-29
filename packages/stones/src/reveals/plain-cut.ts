/**
 * The birth most stones have: the tool cuts the sign straight into its final
 * texture, its dust gathers, one breath clears it, and the light nods once.
 * Six births share it; they differ by their time alone.
 */
import { smoothstep } from "../math"
import { breathAt, puff } from "./common"
import type { RevealKind, Step } from "./types"

const LIGHT = `
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);
 // the finished stone only shows where the tool has passed; everywhere else is the bare bake, down to its
 // ambient shade (the finished one already darkens around grooves that do not exist yet)
 vec2 cut=carve(s,uCut);float cv=cut.x;
 float m=max(cv*(1.-smoothstep(uGw*2.0,uGw*3.6,s.g.x))*step(s.g.x,9.),ss_(.50,.60,k));
 Surf w=s;vec3 b;if(m>=1.)b=base_light(s);else{gBlank=1.;w=surf(s.p);b=base_light(w);gBlank=0.;if(m>.001)b=mix(b,base_light(s),m);}
 return dusted(s,w,b,cv,cut.y,${breathAt(0.54, 0.84)});}`

/** One small nod of the light once the dust has gone, as when the phone leans; at rest before the last frame. */
function nod(k: number): [number, number] {
  const lean = smoothstep(0.76, 0.86, k) * (1 - smoothstep(0.88, 0.99, k))
  return [0.55 * lean, -0.34 * lean]
}

/** Seconds before the tool, for the breath, and for the nod. */
function plainCut(id: string, before: number, breath: number, last: number): RevealKind {
  const after: Step[] = [
    [0.84, breath],
    [1, last],
  ]
  return { id, shader: "cut", course: { before: [[0.1, before]], cut: [0.1, 0.5], after }, tilt: nod, shaders: { light: LIGHT, above: puff(0.54, 0.84) } }
}

export const longDawn = plainCut("long-dawn", 1.1, 1.8, 0.9)
export const dawn = plainCut("dawn", 0.9, 1.8, 0.9)
export const breath = plainCut("breath", 0.7, 1.8, 0.9)
export const shortDawn = plainCut("short-dawn", 0.7, 1.5, 0.6)
export const shortBreath = plainCut("short-breath", 0.6, 1.5, 0.6)
export const silence = plainCut("silence", 0.9, 1.7, 0.7)

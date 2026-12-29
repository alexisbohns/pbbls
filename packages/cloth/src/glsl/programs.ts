/**
 * The shaders, put together. They are in the stones' dialect of GLSL, which
 * `@pbbls/stones/tools/translate` turns into Metal: no flag, no conditional.
 *
 * `vP` is the place in the picture, in points, y down, so that every pass keeps
 * row 0 at the top of the cloth. The sand's is in the 361 points of its ring.
 */
import { NOISE } from "../noise"
import { COTTON_EDGE, COTTON_WEAVE } from "./cotton"
import { COTTON_LIGHT, PATCH_LIGHT } from "./light"
import { PATCH_EDGE, PATCH_WEAVE } from "./patch"
import { SAND } from "./sand"
import { SEWN } from "./sewn"

export interface ClothProgram {
  source: string
  /** Two for a weave: `rg32f` height and distance inside, then `rgba8` colour, its alpha 1 where thread stands up. */
  targets: 1 | 2
}

/** The light finds its texels from `vP`, so a negative `uExt.y` turns a picture over for a canvas. */
export const VERTEX = `#version 300 es
in vec2 a;out vec2 vP;uniform vec2 uExt,uCen;void main(){vP=a*uExt+uCen;gl_Position=vec4(a,0,1);}`

// Full precision: the noise mixes 32-bit whole numbers, and a phone may give fewer to a plain `int`.
const head = (outputs: string) => `#version 300 es
precision highp float;precision highp int;precision highp sampler2D;
in vec2 vP;${outputs}
#define TAU 6.28318531
#define WARM (vec3(255,252,244)/255.)
float sq(float x){return x*x;}
float wave(float turns){return max(0.,.5+.5*cos(TAU*turns));}  // never a hair below 0: its roots are taken
${NOISE}`

/**
 * A pixel's place, worked out from its number in the whole cloth. Two columns
 * then agree to the last bit where they meet, even where the nearest of two
 * threads hangs on it.
 */
const PLACE = `
uniform float uPerPoint;  // pixels in one point
vec2 pixel(){return floor(vP*uPerPoint);}
vec2 place(){return (pixel()+.5)/uPerPoint;}
`

const weave = (...chunks: string[]): ClothProgram => ({
  source: head("layout(location=0) out vec4 o0;layout(location=1) out vec4 o1;") + PLACE + chunks.join(""),
  targets: 2,
})
const picture = (...chunks: string[]): ClothProgram => ({ source: head("layout(location=0) out vec4 o0;") + chunks.join(""), targets: 1 })

export const PROGRAMS = {
  cotton_weave: weave(COTTON_EDGE, SEWN, COTTON_WEAVE),
  cotton_light: picture(PLACE, COTTON_EDGE, COTTON_LIGHT),
  patch_weave: weave(PATCH_EDGE, SEWN, PATCH_WEAVE),
  patch_light: picture(PLACE, PATCH_EDGE, PATCH_LIGHT),
  cloth_sand: picture(SAND),
} as const satisfies Record<string, ClothProgram>

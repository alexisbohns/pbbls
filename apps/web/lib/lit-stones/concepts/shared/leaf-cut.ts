/** The gilded V cut the two opals share: its layout data and its helpers. */
import { freeStrokeEnds, pairRows, placedPoint, placeGlyph } from "../../glyph-layout"
import { GLYPHS } from "../../data/glyphs"
import type { GlyphPlacementOptions, LayoutInput, Vec4 } from "../../types"

/**
 * uData[0] is (density, glyph scale, number of free ends, 0), then the free
 * stroke ends, two per vec4, in stone units.
 */
export function leafCutData(input: LayoutInput, glyphFor: (input: LayoutInput) => GlyphPlacementOptions): Vec4[] {
  if (!input.glyph) return [[0, 0, 0, 0]]
  const placement = placeGlyph(input.glyph, input.size, input.polarity, glyphFor(input))
  const ends = freeStrokeEnds(input.glyph)
    .map((end) => placedPoint(placement, end))
    .slice(0, 60)
  let length = 0
  for (const stroke of GLYPHS[input.glyph]) {
    for (let i = 1; i < stroke.length; i++) {
      length += Math.hypot(stroke[i][0] - stroke[i - 1][0], stroke[i][1] - stroke[i - 1][1])
    }
  }
  const density = Math.min(1, Math.max(0, (length / placement.half - 3) / 10))
  return [[density, placement.s, ends.length, 0], ...pairRows(ends)]
}

export const CUT_COMMON = `
float smallness(){return 1.-smoothstep(48.,110.,uPx);}
float greyness(){return 1.-sat(length(toLab(PRI(0)).yz)*14.);}
float warmness(){vec3 k=toLab(PRI(0));return sat(k.z*11.)*sat(1.-abs(k.y)*9.);}   // ambers: they must never go brown
`

/** A tight contact shadow and a small coloured caustic inside it: light that crossed the stone. */
export const GROUND = `
vec4 ground(vec2 p,float d){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.5)*.17;
 float soft=smoothstep(150.,320.,uPx);
 float cast_=smoothstep(-.08-.06*soft,.07+.05*soft,inside(p-off*.85)),con=smoothstep(-.03-.06*soft,.010+.035*soft,inside(p-off*.16));
 float a=sat(cast_*.22+con*.46)*mix(1.,1.6,uNight);
 vec2 q=p-off*.95;float cau=smoothstep(-.02,.09,inside(q))*smoothstep(.26,.06,inside(q))*smoothstep(.35,1.0,dot(q/uHalf,-normalize(L.xy)));
 cau*=1.-.6*uNight;   // on a dark page the colour under the stone reads as a lamp
 vec3 tint=mix(vec3(.050,.032,.018),vec3(0),uNight),glow=tone(PRI(0),.74,1.7);
 return vec4(mix(tint,glow*.7,cau*.70)*a+glow*cau*.07,sat(a+cau*.07));}
`

/**
 * The rock that the mended basalt and the labradorite share: a broken basalt
 * nodule whose wound and writing are laid out together. The break takes one
 * side, the drawing takes the other. The layout is the large view's at every size.
 */
import { remember } from "../../cache"
import { shapeField } from "../../fields"
import { pairRows, placedPoint, placeGlyph, samplesOf, SIGN_FLOOR, type GlyphPlacement } from "../../glyph-layout"
import { hypot } from "../../math"
import type { Sign } from "../../sign"
import type { GlyphPlacementOptions, Intensity, LayoutInput, Point, ShapeField, Vec4 } from "../../types"

export const SIZE_INDEX: Record<Intensity, number> = { small: 0, medium: 1, large: 2 }

/** Park-Miller: the stone's own sequence of chance. */
function randomSequence(seed: number): () => number {
  let state = seed
  return () => {
    state = (state * 16807) % 2147483647
    return state / 2147483647
  }
}

function glyphPoints(sign: Sign, placement: GlyphPlacement): Point[] {
  return samplesOf(sign, 3).map((point) => placedPoint(placement, point))
}

interface Wound {
  options: GlyphPlacementOptions
  /** Direction from the centre to the broken side. */
  n: Point
  /** Distance of the break from the centre along n. */
  off: number
  /** How far the outline reaches along n. */
  reach: number
  centre: Point
  /** Along the break. */
  t: Point
  /** A point of the break. */
  c: Point
  lo: number
  hi: number
  flip: boolean
  field: ShapeField
}

const wounds = new Map<string, Wound>()

function layout(input: LayoutInput): Wound {
  const key = [input.size, input.polarity, input.glyph?.key, input.emotions.length > 1, input.seed].join()
  return remember(wounds, key, 64, () => computeLayout(input))
}

function computeLayout(input: LayoutInput): Wound {
  const size = SIZE_INDEX[input.size]
  const several = input.emotions.length > 1
  const { glyph } = input
  const field = shapeField(input.size, input.polarity)
  const centre = field.centre
  const random = randomSequence(Math.floor(input.seed * 977 + 13))
  const density = glyph ? glyph.density : 0
  const wounded = size > 0 || several
  const clear = size === 0 ? (several ? 0.16 : 0) : size === 1 ? (several ? 0.17 : 0.09) : several ? 0.21 : 0.15
  const base = { margin: 0.17 - 0.04 * density, max: 0.5 + 0.15 * density }
  const angles = [0.62, 2.45, -0.75, 1.05, 2.15, -2.35]
  const start = Math.floor(random() * 3)

  interface Candidate {
    quality: number
    /** The sign's. */
    scale: number
    options: GlyphPlacementOptions
    n: Point
    off: number
    reach: number
  }
  const turns = (wounded ? angles : [0]).map(() => (random() - 0.5) * 0.22)

  /** The best side to break, with the break moved toward the rim by `moved`. */
  const seatOf = (moved: number): Candidate => {
    const seats = turns.map((turn, k): Candidate => {
      const angle = angles[(k + start) % angles.length] + turn
      const n: Point = [Math.cos(angle), Math.sin(angle)]
      const reach = Math.max(...field.points.map((p) => (p[0] - centre[0]) * n[0] + (p[1] - centre[1]) * n[1]))
      const off = reach - (size === 0 ? 0.36 : size === 1 ? (several ? 0.44 : 0.36) : several ? 0.52 : 0.4) + moved
      const zoneAt = (shift: number): Point => [
        centre[0] - n[0] * (wounded ? shift : 0),
        centre[1] - n[1] * (wounded ? shift : 0),
      ]
      let pick: Pick<Candidate, "options" | "quality" | "scale"> | null = null
      if (!glyph) {
        pick = { options: base, quality: 1, scale: 1 }
      } else {
        // For each shift away from the break, the largest sign that stays clear of it.
        for (const shift of [0.04, 0.12, 0.2]) {
          for (let max = base.max; max > 0.24; max -= 0.035) {
            const options: GlyphPlacementOptions = { margin: base.margin, max, zone: { c: zoneAt(shift) } }
            const placement = placeGlyph(glyph, input.size, input.polarity, options)
            const furthest = Math.max(
              ...glyphPoints(glyph, placement).map(([x, y]) => (x - centre[0]) * n[0] + (y - centre[1]) * n[1]),
            )
            if (!wounded || furthest < off - clear) {
              const quality = placement.s - shift * 0.25 - (k > 2 ? 0.03 : 0)
              if (!pick || quality > pick.quality) pick = { options, quality, scale: placement.s }
              break
            }
          }
        }
      }
      pick ??= {
        options: { margin: base.margin, max: 0.26, zone: { c: zoneAt(0.22) } },
        quality: 0,
        scale: 0,
      }
      return { ...pick, n, off, reach }
    })
    return seats.reduce((best, seat) => (seat.quality > best.quality + 0.012 ? seat : best))
  }
  let best = seatOf(0)
  for (let k = 1; k <= 8 && best.scale < SIGN_FLOOR * 0.99; k++) best = seatOf(k * 0.03)

  // The extent of the break inside the outline.
  const { n, off } = best
  const t: Point = [-n[1], n[0]]
  const c: Point = [centre[0] + n[0] * off, centre[1] + n[1] * off]
  let lo: number | null = null
  let hi = 0
  for (let s = -1.7; s <= 1.7; s += 0.01) {
    if (field.at(c[0] + t[0] * s, c[1] + t[1] * s) > 0) {
      lo ??= s
      hi = s
    }
  }
  return {
    options: best.options,
    n,
    off,
    reach: best.reach,
    centre,
    t,
    c,
    lo: lo ?? 0,
    hi,
    flip: random() < 0.5,
    field,
  }
}

export function basaltGlyphFor(input: LayoutInput): GlyphPlacementOptions {
  return input.glyph ? layout(input).options : {}
}

/**
 * uData: 0 drawing and centre, 1..8 free stroke ends, 9..10 and 15..16 the
 * break, 11..12 crystals of the third feeling, 14 size, 17..25 broken faces,
 * 26..31 the fracture line.
 */
export function basaltData(input: LayoutInput): Vec4[] {
  const wound = layout(input)
  const size = SIZE_INDEX[input.size]
  const field = wound.field
  const random = randomSequence(Math.floor(input.seed * 523 + 41))
  const emotions = input.emotions.length
  const out: Vec4[] = Array.from({ length: 32 }, () => [9, 9, 9, 9])
  let ends: Point[] = []
  let drawing: Point[] = []
  let scale = 0.4
  let density = 0
  if (input.glyph) {
    const placement = placeGlyph(input.glyph, input.size, input.polarity, basaltGlyphFor(input))
    scale = placement.s
    density = input.glyph.density
    drawing = glyphPoints(input.glyph, placement)
    ends = input.glyph.ends
      .map((end) => placedPoint(placement, end))
      .slice(0, 16)
  }
  pairRows(ends).forEach((row, i) => {
    out[1 + i] = row
  })

  // The chord, A to B.
  let { lo, hi } = wound
  const { c, t, n } = wound
  if (wound.flip) [lo, hi] = [hi, lo]
  const A: Point = [c[0] + t[0] * lo, c[1] + t[1] * lo]
  const B: Point = [c[0] + t[0] * hi, c[1] + t[1] * hi]
  const length = hypot(B[0] - A[0], B[1] - A[1])
  const u: Point = [(B[0] - A[0]) / length, (B[1] - A[1]) / length]
  const stop = size === 2 ? 1 : 0.8
  out[9] = [n[0], n[1], wound.off, length]
  out[10] = [...A, ...u]
  out[15] = [...A, ...B]
  out[16] = [size > 0 ? 0.075 : 0, size === 2 ? 0.065 : 0, stop, 0]

  // The fracture: a jagged line along the chord.
  if (size > 0) {
    let jag = 0
    const line: Point[] = []
    for (let i = 0; i < 12; i++) {
      const k = (i / 11) * stop
      jag = jag * 0.3 + (random() - 0.5) * (i % 2 ? 0.15 : 0.06)
      const w = i === 0 || (i === 11 && size === 2) ? 0 : jag
      line.push([A[0] + u[0] * length * k + n[0] * w, A[1] + u[1] * length * k + n[1] * w])
    }
    // Run it past the rim at the ends that are open.
    line[0] = [line[0][0] - u[0] * 0.08, line[0][1] - u[1] * 0.08]
    if (size === 2) line[11] = [line[11][0] + u[0] * 0.08, line[11][1] + u[1] * 0.08]
    for (let i = 0; i < 6; i++) out[26 + i] = [...line[2 * i], ...line[2 * i + 1]]
  }

  // Third feeling: one crystal and a small companion rooted in the lining of the wound.
  if (emotions > 2) {
    const big = 0.34
    /** x, y, heading, position along the break. */
    const seats: Vec4[] = []
    if (size === 0) {
      const base: Point = [wound.centre[0] + n[0] * (wound.reach - 0.1), wound.centre[1] + n[1] * (wound.reach - 0.1)]
      for (let k = -0.5; k <= 0.5; k += 0.1) {
        const x = base[0] - n[0] * 0.4 * Math.cos(k * 1.6) + t[0] * k * 0.9
        const y = base[1] - n[1] * 0.4 * Math.cos(k * 1.6) + t[1] * k * 0.9
        seats.push([x, y, Math.atan2(n[1], n[0]) - k * 0.6, k])
      }
    } else {
      for (let k = 0.14; k <= 0.84; k += 0.05) {
        const along = k / stop
        const w = size === 1 ? 0.31 - 0.28 * Math.min(1, along / stop) ** 1.4 : 0.135 + 0.045 * (2 * k - 1) ** 2
        for (const side of [1, -1]) {
          const x = A[0] + u[0] * length * k + n[0] * side * w * 0.9
          const y = A[1] + u[1] * length * k + n[1] * side * w * 0.9
          seats.push([x, y, Math.atan2(-n[1] * side + u[1] * 0.55, -n[0] * side + u[0] * 0.55), k])
        }
      }
    }
    const score = (seat: Vec4) => {
      const tip: Point = [seat[0] + Math.cos(seat[2]) * big * 0.6, seat[1] + Math.sin(seat[2]) * big * 0.6]
      const gap = Math.min(9, ...drawing.map((q) => hypot(q[0] - tip[0], q[1] - tip[1])))
      return (
        Math.min(field.at(tip[0], tip[1]), 0.24) * 2 +
        Math.min(gap, 0.3) * 1.6 +
        (size === 1 ? -seat[3] * 0.5 : 0) +
        random() * 0.03
      )
    }
    const ranked = seats.map((seat) => ({ seat, value: score(seat) })).sort((a, b) => b.value - a.value)
    if (ranked.length) {
      const [x, y, heading] = ranked[0].seat
      out[11] = [x, y, big, heading]
      out[12] = [x + Math.cos(heading + 1.57) * big * 0.34, y + Math.sin(heading + 1.57) * big * 0.34, big * 0.56, heading + 0.7]
    }
  }

  // Broken faces: planes that bite the rim.
  const faces = [5, 6, 8][size]
  const start = random() * 6.28
  for (let i = 0; i < 9; i++) {
    if (i >= faces) {
      out[17 + i] = [1, 0, 9, 1]
      continue
    }
    const angle = start + (i / faces) * 6.283 + (random() - 0.5) * 0.7
    const x = Math.cos(angle)
    const y = Math.sin(angle)
    const reach = Math.max(...field.points.map((p) => p[0] * x + p[1] * y)) - (size * 0.015 + random() * 0.05)
    out[17 + i] = [x, y, reach, 0.55 + random() * 0.55]
  }
  out[0] = [density, scale, wound.centre[0], wound.centre[1]]
  out[14] = [wound.reach, size, 0, 0]
  return out
}

export const BASALT_COMMON = `
float endDist(vec2 p){float m=9.;for(int i=1+uFrom;i<32;i++){if(i>=uDataN)break;m=min(m,min(length(p-uData[i].xy),length(p-uData[i].zw)));}return m;}
float dens(){return uData[0].x;}
float smallness(){return 1.-smoothstep(56.,120.,uPx);}

float greyOf(vec3 b){return 1.-smoothstep(.015,.045,length(toLab(b).yz));}
// one hue at a chosen value: amber is pushed to gold so it never turns olive; brick stays brick.
vec3 hueAt(vec3 base,float L,float C){vec3 k=toLab(base);float c=length(k.yz),h=atan(k.z,k.y);
 if(h>.75&&h<1.45&&c>.05){float k2=smoothstep(.07,.34,L);h=1.25;L=mix(L*1.10,L*1.55+.09,k2);c*=mix(1.10,1.62,k2);}
 if(h>.2&&h<.6){h=.50;c*=1.08;}
 return fromLab(vec3(L,c*C*cos(h),c*C*sin(h)));}
float satOf(vec3 b){vec3 k=toLab(b);float h=atan(k.z,k.y);
 if(h>.75&&h<1.45)return 1.07;if(h>.2&&h<.75)return 1.80;if(h<.2&&h>-.6)return 1.36;if(h<=-.6&&h>-1.3)return 1.62;if(h<=-1.3&&h>-2.6)return 1.80;return 1.52;}
// a black rock, barely tinted: the colour is in the sign and in the mended seam
vec3 stoneHue(float L,float C,float warm){L*=.86;C*=.30;float g=greyOf(PRI(0));vec3 b=toLab(PRI(0));float h=atan(b.z,b.y);
 if(h>.75&&h<1.45)L*=.62;   // joy: hueAt lifts amber to gold, and this rock stays black
 vec3 a=hueAt(PRI(0),L,C*satOf(PRI(0))),n=fromLab(vec3(L*1.02,mix(.001,.008,warm),mix(.001,.022,warm)));return mix(a,n,g);}
// the mineral that fills the wound: each hue at the value its gem has
vec3 gemHue(int i,float L,float C){vec3 base=PRI(i);vec3 k=toLab(base);float c=length(k.yz),h=atan(k.z,k.y);
 if(c<.04){return fromLab(vec3(L*1.12,-.006,-.008));}                                    // grey: silver chalcedony
 if(h>.75&&h<1.45){h=1.28;L*=1.24;c=max(c,.13)*1.10;}                                    // joy: citrine
 else if(h>.2&&h<.75){h=.57;c=max(c,.13)*1.18;L*=.85;}                                   // anger: carnelian
 else if(h<0.&&h>-1.){c=max(c,.11)*1.10;L*=1.06;}                     // pride: rhodochrosite
 if(h<-1.&&h>-2.6){c=max(c,.075)*1.35;L*=1.08;}                                          // sadness, fear: chalcedony, amethyst
 if(h>2.){c=max(c,.085)*1.25;L*=1.14;}                                                   // peace: chrysoprase
 return fromLab(vec3(L,c*C*cos(h),c*C*sin(h)));}
float tinyF(){return 1.-smoothstep(56.,66.,uPx);}
`

export const BASALT_EDGE = `
float bite(vec2 p,vec2 a,vec2 dir,float w){vec2 q=p-a+(vec2(noise(p*17.+uSeed),noise(p*17.+uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(vec2 p,float d){float tiny=1.-smoothstep(46.,66.,uPx);
 d-=(noise(p*7.+uSeed)*.030+noise(p*24.+uSeed)*.012+sq(noise(p*3.+uSeed*2.))*.022)*(1.-tiny*.25);
 if(uData[16].x>0.)d=min(d,bite(p,uData[10].xy,uData[10].zw,uData[16].x));
 if(uData[16].y>0.)d=min(d,bite(p,uData[15].zw,-uData[10].zw,uData[16].y));
 float tn=1.-smoothstep(56.,66.,uPx);
 if(uEmo<2&&uSize==1&&uData[16].x>0.){vec2 q=p-uData[10].xy,u=uData[10].zw;float len=uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(vec2(dot(q,u)*5.,uSeed))-.5)*.16*sat(k*3.);float w=2.4/uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,vec2(-u.y,u.x))-jg)-w);}
 return d;}`

export const BASALT_GROUND = `vec4 ground(vec2 p,float d){vec2 o=-normalize(keyDir().xy)*.0225+vec2(0.,-.006);
 float con=smoothstep(-.045,.030,inside(p-o*.55)),soft=smoothstep(-.19,.13,inside(p-o*2.3));
 float low=mix(.40,1.,smoothstep(.55,-.65,p.y/uHalf.y));
 float a=sat((con*.24+soft*.17)*low)*mix(1.,1.8,uNight);vec3 t=mix(vec3(.022,.018,.016),vec3(0),uNight);return vec4(t*a,a)*.6;}`

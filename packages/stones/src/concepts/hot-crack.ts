/**
 * Hot crack, for a very strong hard moment with anger: what has not cooled yet.
 * A crack lit from inside, and a sign in the calm field above it.
 */
import { shapeField } from "../fields"
import { remember } from "../cache"
import { placedPoint, placeGlyph, SIGN_FLOOR, type GlyphPlacement } from "../glyph-layout"
import { sineHash, smoothstep } from "../math"
import type { GlyphPlacementOptions, Intensity, LayoutContext, LayoutInput, Point, ShapeField, StoneConcept, Vec4 } from "../types"

const chance = (seed: number, i: number) => sineHash(seed, i, 91.7, 47.31)

/** The half-width factor along the crack. Mirrored in the shader (fisW). */
function profile(size: Intensity, t: number, peak: number, side: number): number {
  if (size === "small") return 1.3 * Math.pow(Math.max(0, Math.sin(Math.PI * t)), 0.65)
  if (size === "medium") {
    const r = side < 0 ? 1 - t : t
    return 0.12 + 1.0 * smoothstep(0, 0.55, r)
  }
  return 0.62 + 1.05 * Math.exp(-(((t - peak) / 0.17) ** 2))
}

/** Kept free above the upper lip. */
const GAP = 0.085
/** On this stone a sign below this scale looks lost: it gets a better seat, and at most the size of its neighbours. */
const SMALL_SIGN = 0.35
const ROOMY_SIGN = 0.4

interface Crack {
  options: GlyphPlacementOptions
  /** Null without a sign. */
  placement: GlyphPlacement | null
  /** The crack's course, and its fork. */
  course: Point[]
  fork: Point[]
  width: number
  y0: number
  slope: number
  field: ShapeField
  /** Where the wound swells (large) and which side it leans to. */
  peak: number
  side: number
  /** Height, position and heading of the course at x. */
  along: (x: number) => [number, number, number] | null
}

const cracks = new Map<string, Crack>()

/** The crack first (its course depends on the size and the seed), then the drawing in the calm field above it. */
function plan(input: LayoutInput): Crack {
  const list = input.px < 70
  const { size, glyph } = input
  const key = [size, input.polarity, glyph?.key, input.seed, list].join()
  return remember(cracks, key, 64, () => computePlan(input, list))
}

function computePlan(input: LayoutInput, list: boolean): Crack {
  const { size, glyph } = input

  const field = shapeField(size, input.polarity)
  const seed = input.seed || 1
  const c0 = field.centre[0]
  let bottom = 0
  while (bottom > -1.4 && field.at(c0, bottom) > 0) bottom -= 0.02
  let top = 0
  while (top < 1.4 && field.at(c0, top) > 0) top += 0.02
  const height = top - bottom
  const width = size === "small" ? (list ? 0.118 : 0.095) : size === "medium" ? (list ? 0.125 : 0.112) : list ? 0.135 : 0.125
  const side = chance(seed, 7) < 0.5 ? -1 : 1
  const up = chance(seed, 11) < 0.5 ? -1 : 1
  const course: Point[] = []
  const fork: Point[] = []
  const kink = (i: number, a: number) => (i & 1 ? 1 : -1) * (0.01 + a * chance(seed, i + 3))
  let y0 =
    bottom +
    height *
      ((size === "large" ? 0.245 : size === "medium" ? 0.3 : 0.23) + (size === "small" ? 0.07 : 0.11) * (chance(seed, 13) - 0.5))
  let slope: number
  let peak = 0.5

  if (size === "small") {
    // One short hot slit, closed at both ends, off to one side and leaning.
    slope = up * (0.22 + 0.34 * chance(seed, 1))
    let cx = c0 + side * (0.16 + 0.26 * chance(seed, 2))
    let length = 0.95 + 0.14 * chance(seed, 4)
    for (let k = 0; k < 20; k++) {
      const a = cx - length / 2
      const b = cx + length / 2
      if (field.at(a, y0 - (slope * length) / 2) > 0.09 && field.at(b, y0 + (slope * length) / 2) > 0.09) break
      length *= 0.965
      cx += (c0 - cx) * 0.08
      y0 += 0.006
    }
    for (let i = 0; i < 9; i++) {
      const t = i / 8
      const x = cx - length / 2 + length * t
      course.push([x, y0 + slope * (x - cx) + kink(i, 0.04)])
    }
    y0 -= slope * (cx - c0)
  } else if (size === "medium") {
    // Open at one rim, dying inside the stone, forking on the way.
    slope = up * (0.08 + 0.34 * chance(seed, 1))
    const at = (x: number) => y0 + slope * (x - c0)
    let rim = side * 1.4
    while (rim * side > 0 && field.at(rim, at(rim)) < 0) rim -= side * 0.02
    const x0 = side < 0 ? rim - 0.08 : rim - 1.22
    const x1 = side < 0 ? rim + 1.22 : rim + 0.08
    for (let i = 0; i < 10; i++) {
      const t = i / 9
      const x = x0 + (x1 - x0) * t
      course.push([x, at(x) + kink(i, 0.035) + up * 0.045 * Math.sin(Math.PI * t)])
    }
    // The fork opens away from the rim, downward: the stem and its two arms make a Y.
    const from = course[side < 0 ? 4 : 5]
    const d = -side
    fork.push(from, [from[0] + d * 0.19, from[1] - 0.15], [from[0] + d * 0.31, from[1] - 0.34], [from[0] + d * 0.5, from[1] - 0.47])
  } else {
    // The deep one: rim to rim, sagging or arched, swelling into a pool.
    slope = up * (0.17 + 0.3 * chance(seed, 1))
    peak = side < 0 ? 0.3 + 0.06 * chance(seed, 5) : 0.66 + 0.06 * chance(seed, 5)
    const bend = (chance(seed, 9) < 0.5 ? -1 : 1) * (0.05 + 0.1 * chance(seed, 15))
    for (let i = 0; i < 11; i++) {
      const t = i / 10
      const x = -1.25 + 2.5 * t
      course.push([
        x,
        y0 +
          slope * (x - c0) +
          kink(i, 0.045) +
          (chance(seed, i + 20) - 0.5) * 0.07 -
          bend * Math.sin(Math.PI * (t * 1.6 - 0.3)) -
          0.055 * Math.exp(-(((t - peak) / 0.17) ** 2)),
      ])
    }
    const from = course[side < 0 ? 7 : 3]
    const d = side < 0 ? 1 : -1
    fork.push(from, [from[0] + d * 0.1, from[1] - 0.13], [from[0] + d * 0.07, from[1] - 0.27], [from[0] + d * 0.2, from[1] - 0.5])
  }

  // The drawing is placed against the large view's crack, so it has one place and one size at every size.
  const largeWidth = size === "small" ? 0.095 : size === "medium" ? 0.112 : 0.125
  const along = (x: number): [number, number, number] | null => {
    for (let i = 0; i < course.length - 1; i++) {
      const a = course[i]
      const b = course[i + 1]
      if ((x - a[0]) * (x - b[0]) <= 0) {
        return [
          a[1] + ((b[1] - a[1]) * (x - a[0])) / (b[0] - a[0]),
          (i + (x - a[0]) / (b[0] - a[0])) / (course.length - 1),
          Math.atan2(b[1] - a[1], b[0] - a[0]),
        ]
      }
    }
    return null
  }
  // The highest point of the wound under a span.
  const ceiling = (a: number, b: number) => {
    let highest = -9
    for (let k = 0; k <= 24; k++) {
      const x = a + ((b - a) * k) / 24
      const q = along(x)
      if (q && field.at(x, q[0]) > -0.05) highest = Math.max(highest, q[0] + largeWidth * profile(size, q[1], peak, side) * 1.0)
    }
    return highest
  }

  // The drawing: as large as it can be while staying clear of the upper lip.
  const clearOfLip = ({ c, ex, ey }: GlyphPlacement) => c[1] - ey > ceiling(c[0] - ex, c[0] + ex) + GAP * 0.5
  let options: GlyphPlacementOptions = {}
  let placement: GlyphPlacement | null = null
  if (glyph) {
    const clear = Math.max(ceiling(c0 - 0.45, c0 + 0.45), y0) + GAP
    const room = top - clear
    const cy = clear + room * 0.46
    let max = Math.min(size === "large" ? 0.46 : 0.48, room * 0.66)
    for (let k = 0; k < 16; k++) {
      options = { margin: 0.15, max, zone: { c: [c0, cy + k * 0.012] } }
      placement = placeGlyph(glyph, size, input.polarity, options)
      if (clearOfLip(placement)) break
      max *= 0.955
    }
    // That seat is high, where the stone is narrow: a square drawing ends up tiny in a wide empty field.
    // It then comes down toward the crack, and if that is not enough the crack goes down too.
    for (let sunk = 0; size === "large" && placement && placement.s < SMALL_SIGN; sunk++) {
      for (let y = cy + 0.04; y > y0; y -= 0.04) {
        for (const wanted of [ROOMY_SIGN, SMALL_SIGN]) {
          const tried: GlyphPlacementOptions = { margin: 0.15, max: wanted, zone: { c: [c0, y] } }
          const there = placeGlyph(glyph, size, input.polarity, tried)
          if (there.s > placement.s && clearOfLip(there)) {
            placement = there
            options = tried
          }
        }
      }
      // Four steps for comfort, more only for a sign that is still under the floor.
      if (sunk >= 4 && placement.s >= SIGN_FLOOR * 0.99) break
      if (sunk === 12) break
      if (placement.s < SMALL_SIGN) {
        for (const point of [...course, ...fork.slice(1)]) point[1] -= 0.03
        y0 -= 0.03
      }
    }
  }

  return { options, placement, course, fork, width, y0, slope, field, peak, side, along }
}

/**
 * uData: 0 number of free ends, 1..15 the ends, 16 header, 17..22 the crack,
 * 23..24 the fork, 25 crust root, 26 crystal root, 27 the crack's line, 28 the pool.
 */
function data(input: LayoutContext): Vec4[] {
  const { placement, course, fork, width, y0, slope, field, peak, side, along } = plan(input)
  const { size, glyph } = input
  const ends: Point[] =
    glyph && placement
      ? glyph.ends
          .map((end) => placedPoint(placement, end))
          .slice(0, 28)
      : []
  const out: Vec4[] = [[0, 0, ends.length, 0]]
  const far: Point = [9, 9]
  for (let i = 0; i < 30; i += 2) out.push([...(ends[i] ?? far), ...(ends[i + 1] ?? far)])
  out.push([course.length, width, fork.length, 0])
  for (let i = 0; i < 11; i += 2) {
    out.push(i < course.length ? [...course[i], ...(course[i + 1] ?? course[i])] : [9, 9, 9, 9])
  }
  for (let i = 0; i < 4; i += 2) out.push(fork.length ? [...fork[i], ...fork[i + 1]] : [9, 9, 9, 9])

  // The third feeling grows out of the lower wall, the second crusts the lips beside it.
  const seats: Array<{ x: number; y: number; a: number; at: number; score: number }> = []
  for (let k = 0; k <= 30; k++) {
    const t = 0.1 + (0.8 * k) / 30
    const x = course[0][0] + (course[course.length - 1][0] - course[0][0]) * t
    const q = along(x)
    if (!q) continue
    const half = width * profile(size, q[1], peak, side)
    const y = q[0] - half * 0.78
    const depth = field.at(x, y)
    if (depth < 0.07) continue
    // Wide enough, inside the stone, not on the hottest of the pool nor on the fork.
    const score =
      Math.min(half, 0.14) * 3 +
      Math.min(depth, 0.2) -
      (size === "large" ? Math.max(0, 0.28 - Math.abs(q[1] - peak)) * 1.4 : 0) -
      (fork.length ? Math.max(0, 0.2 - Math.abs(x - fork[0][0])) * 1.5 : 0)
    seats.push({ x, y, a: q[2], at: q[1], score })
  }
  seats.sort((a, b) => b.score - a.score)
  const root = seats[0] ?? { x: field.centre[0], y: y0 - width, a: 0, at: 0.5 }
  const crust = seats.find((seat) => Math.abs(seat.x - root.x) > 0.3) ?? root
  const reach = size === "small" ? 0.25 : size === "medium" ? 0.33 : 0.39
  out.push([crust.x, crust.y, crust.at, 0])
  out.push([root.x, root.y, reach, root.a])
  out.push([field.centre[0], y0, slope, 0])
  out.push([peak, side, 0, 0])
  return out
}

const EDGE = `
// unsigned distance to the crack (x), arc position 0..1 (y), side +1 above / -1 below (z), local width factor (w)
vec4 fisD(vec2 p){int n=int(uData[16].x);float best=9.,at=0.,side=1.,wk=1.;
 for(int i=uFrom;i<15;i++){if(i>=n-1)break;vec4 A=uData[17+i/2],B=uData[17+(i+1)/2];vec2 a=(i&1)==0?A.xy:A.zw,b=((i+1)&1)==0?B.xy:B.zw;
  vec2 v=b-a,w=p-a;float k=clamp(dot(w,v)/dot(v,v),0.,1.);vec2 q=w-v*k;float d=length(q);
  if(d<best){best=d;at=(float(i)+k)/float(n-1);side=v.x*q.y-v.y*q.x<0.?-1.:1.;if(v.x<0.)side=-side;}}
 int nb=int(uData[16].z);
 for(int i=uFrom;i<3;i++){if(i>=nb-1)break;vec4 A=uData[23+i/2],B=uData[23+(i+1)/2];vec2 a=(i&1)==0?A.xy:A.zw,b=((i+1)&1)==0?B.xy:B.zw;
  vec2 v=b-a,w=p-a;float k=clamp(dot(w,v)/dot(v,v),0.,1.);vec2 q=w-v*k;
  float u=(float(i)+k)/float(nb-1);float k2=(uSize==1?1.05:.68)-(uSize==1?.55:.44)*u;float d=length(q)/k2;
  if(d*k2<best&&d<max(best/wk,.001)){best=d*k2;wk=k2;at=.60+.25*u;side=v.x*q.y-v.y*q.x<0.?-1.:1.;}}
 return vec4(best,at,side,wk);}
// a broken line, not a river: large kinks and sharp small ones. Both lips share it, so they match
vec2 fisWarp(vec2 p){return p+(vec2(noise(p*4.2+uSeed),noise(p*4.2+uSeed+31.))-.5)*vec2(.07,.085)+(abs(vec2(noise(p*11.+uSeed),noise(p*11.+uSeed+7.))-.5)-.08)*.105+(vec2(noise(p*31.+uSeed),noise(p*31.+uSeed+3.))-.5)*.022;}
float fisW(float at){float w=uData[16].y,pk=uData[28].x;
 float r=uData[28].y<0.?1.-at:at;
 float prof=uSize==2?.62+1.05*exp(-sq((at-pk)/.17)):uSize==1?.12+1.0*smoothstep(0.,.55,r):1.30*pow(max(sin(3.14159*at),0.),.65);
 return w*prof*(.80+.40*noise(vec2(at*9.+uSeed,3.)));}
// signed, warped: s>0 above the crack. w is the half width there
void crack(vec2 p,out float s,out float w,out float at){vec4 f=fisD(fisWarp(p));s=f.x*f.z;at=f.y;w=fisW(f.y)*f.w;}
float edgeOf(vec2 p,float d){d-=noise(p*9.+uSeed)*.028+noise(p*26.+uSeed)*.011+sq(noise(p*3.2+uSeed*2.))*.020;
 if(d>.17)return d;
 float s,w,at;crack(p,s,w,at);
 // where the crack leaves the stone the rim is cut open
 d-=.028*sat(1.-abs(s)/(w*.85+.001))*smoothstep(.035,.115,w);
 return d;}
`

const COMMON = `
vec3 lch(float L,float C,float h){return fromLab(vec3(L,C*cos(h),C*sin(h)));}
// the family law: (value at rest, chroma, hue in radians) from the palette's primary
vec3 famOf(){vec3 k=toLab(PRI(0));if(length(k.yz)<.025)return vec3(.33,.010,1.134);
 float h=atan(k.z,k.y)*57.29578;if(h<0.)h+=360.;
 vec3 f=h<45.?vec3(.33,.108,25.):h<112.?vec3(.54,.135,84.):h<210.?vec3(.33,.066,154.):h<286.?vec3(.34,.060,266.):h<322.?vec3(.33,.082,307.):vec3(.34,.104,345.);
 f.z*=.0174533;f.x*=.86;f.y*=.38;return f;}   // burnt rock, barely tinted: the colour is in the lava
// a cleaved population: offset from the cell centre (xy), distance to the border (z), id (w)
vec4 cells(vec2 x){vec2 n=floor(x),f=fract(x),mr=vec2(0),mg=vec2(0);float m1=8.,m2=8.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<m1){m2=m1;m1=d;mr=r;mg=g;}else if(d<m2)m2=d;}
 return vec4(-mr,sqrt(m2)-sqrt(m1),h21(n+mg+17.));}
// height of a plane broken out of one cell, faded at its borders so the joints stay as creases
float facet(vec4 c,float bev){vec2 g=vec2(fract(c.w*13.7),fract(c.w*71.3))-.5;return dot(g,c.xy)*smoothstep(0.,bev,c.z);}
vec2 warpR(vec2 p){return p+(vec2(noise(p*6.+uSeed*3.),noise(p*6.+uSeed*3.+9.))-.5)*.14;}
// the block: large broken faces, each with its own lean, then grain
float crustH(vec2 p,float dome){
 float sm=1.-smoothstep(56.,120.,uPx);vec2 q=warpR(p);
 float h=(ridge(p*1.6+uSeed,3)-.55)*.050*smoothstep(.02,.30,dome);
 h+=facet(cells(q*2.7+uSeed),.22)*.170*smoothstep(.0,.2,dome);
 h+=facet(cells(q*7.+uSeed*2.3),.42)*.044*(1.-.7*sm);
 h+=(ridge(p*9.+uSeed*3.,3)-.55)*.016*(1.-sm);
 h+=(fbm(p*30.+uSeed,3)-.5)*.0105*(1.-sm);
 return h;}
// the chasm, as depth: a steep wall above (in the lamp's shadow), a broad broken wall below, a flat floor
// u = s/w. floor from -.30 to .66, upper lip at .95, lower lip at -1.30
float chasm(float u,float uE){return smoothstep(uE+.05,uE-.05,u)*smoothstep(-1.34,-.64,u);}
float deep(){return uSize==0?.13:uSize==1?.155:.19;}

// the inlay of a feeling: a metal or mineral in its hue, as (lightness, chroma, hue in radians)
vec3 metalOf(int e){vec3 k=toLab(e==1?PRI(1):PRI(0));float h=atan(k.z,k.y)*57.29578;if(h<0.)h+=360.;
 if(length(k.yz)<.04)return vec3(.750,.004,1.57);      // shame: plain silver
 if(h<45.)return vec3(.625,.140,.700);                 // anger: red copper
 if(h<112.)return vec3(.790,.140,1.501);               // joy: real gold
 if(h<210.)return vec3(.745,.120,2.147);               // peace: green gold
 if(h<286.)return vec3(.690,.092,4.350);               // sadness: blue steel
 if(h<322.)return vec3(.625,.160,5.271);               // fear: violet anodised metal
 return vec3(.670,.175,6.090);}                        // pride: rose magenta metal
vec3 metalAt(vec3 m,float dL){return fromLab(vec3(m.x+dL,m.y*cos(m.z),m.y*sin(m.z)));}
bool isJoy(vec3 m){return abs(m.z-1.501)<.01;}
`

const BAKE = `void bake(vec2 p,float d,float dome,inout Bake b){
 float e=edgeOf(p,d);float sm=1.-smoothstep(56.,120.,uPx);float tiny=1.-smoothstep(46.,66.,uPx);
 float h=.40*pow(sat(dome),.66)*smoothstep(-.012,.085,e);
 vec2 g=glyphAt(p);float calm=smoothstep(uGw*6.5,uGw*2.2,g.x);vec2 gb=abs(p-uGbox.xy)/max(uGs,.001);calm*=smoothstep(.99,.72,max(gb.x,gb.y));
 float s,w,at;crack(p,s,w,at);w*=mix(1.,.9,sm);
 float onW=smoothstep(.006,.035,w);
 // chips bitten out of each lip on its own, so the edge is broken and not ruled
 vec4 wc=cells(warpR(p)*13.+uSeed*9.);
 float chip=((wc.w-.5)*.34+(noise(p*29.+uSeed)-.5)*.14)*(1.-sm);
 float u=s/max(w,1e-4)+chip*(1.-smoothstep(.0,.5,abs(s/max(w,1e-4)-.2)));
 // the upper lip overhangs: tongues of the weathered skin reach out over the melt and hide it
 float tongue=noise(vec2(p.x*5.5+uSeed*3.,5.))+(noise(vec2(p.x*19.,uSeed))-.5)*.26;
 float uE=.96-(uSize==0?.34:.62)*smoothstep(.54,.76,tongue)*(1.-.6*sm)*(1.-.75*(uSize==2?exp(-sq((at-uData[28].x)/.16)):0.));
 float open_=step(-1.32,u)*step(u,uE)*step(.006,w);
 float lower=open_*step(u,-.62),upper=open_*step(uE-.24,u)*(1.-lower),bed=open_*(1.-lower)*(1.-upper);
 float ch=crustH(p,dome);h+=ch*(1.-.70*calm)*(1.-.8*bed);
 // the two lips heaved, the lower plate riding a little higher
 float lipD=u>0.?max(u-uE,0.):max(-1.32-u,0.);
 // which way the split is, and how high the rock stands between. Only the place decides, so it is read
 // here: at the end, next to everything else, it doubles the memory a Mali phone keeps for this shader
 bool lit_=w>.006&&lipD<1.3;float ang=0.;vec3 between=vec3(0);
 if(lit_){
  float s2,w2,a2;float ss=s>0.?1.:-1.;crack(p+vec2(.014,0.),s2,w2,a2);float gx=abs(s2)-abs(s);crack(p+vec2(0.,.014),s2,w2,a2);float gy=abs(s2)-abs(s);
  vec2 dir=-vec2(gx,gy)/(length(vec2(gx,gy))+1e-5);
  // inside the mouth the source is the floor's middle
  if(open_>0.){float toC=u>.18?-1.:1.;dir*=-toC*ss;}
  ang=atan(dir.y,dir.x);
  if(open_<.5){float dist=max(abs(s)-w,0.)+.02;for(int i=1+uFrom;i<=3;i++)between[i-1]=.40*pow(sat(dome),.66)+crustH(p+dir*dist*(float(i)/3.)*.9,dome);}}
 h+=(s>0.?.040:.030)*exp(-sq(lipD/.55))*onW*(1.-open_);
 // gas pores, few and of uneven outline
 float pits=0.;for(int i=uFrom;i<2;i++){float fr=8.+float(i)*10.;vec4 v=voro(warpR(p*1.7)*fr*.62+uSeed+float(i)*7.);float r=(.14+.27*v.z)*step(i==0?.72:.62,v.w);if(r>0.){float k=sat(1.-(v.x+(noise(p*34.+uSeed)-.5)*.16)/r);k=sqrt(sat(1.-sq(1.-k)));float a_=k*(1.-calm)*(1.-sm)*(1.-open_);h-=a_*r/fr*.70;pits=max(pits,a_);}}
 float D=deep()*onW;
 h-=D*chasm(u,uE)*step(.006,w);
 // fresh fracture planes on the walls, each with its own lean
 vec4 fw=cells(vec2(p.x*9.,s*11.)+warpR(p)*2.+uSeed*4.);
 h+=(facet(fw,.04)*.150+(fw.w-.5)*.024)*lower*(1.-.6*sm)*smoothstep(-1.32,-1.12,u)*onW;
 h+=facet(wc,.08)*.035*upper*(1.-.6*sm)*onW;
 h+=((ridge(p*34.+uSeed,2)-.5)*.014+(noise(p*85.+uSeed)-.5)*.006)*(lower+upper)*(1.-sm)*onW;
 // ── the melt: low down, a skin of plates, hot only where it is deep and uncovered ──
 float pk=uData[28].x,sdR=uData[28].y;
 float along=uSize==2?exp(-sq((at-pk)/.28)):uSize==1?max(.62,exp(-sq(((sdR<0.?at:1.-at)-.56)/.30))):max(.80,exp(-sq((at-.5)/.34)));
 along=max(along,.55*exp(-sq((at-(pk<.5?.82:.18))/.09)));
 along=sat(along+(noise(vec2(at*13.+uSeed,7.))-.5)*.40);
 float c0=(u-.04)/.68+(noise(p*8.+uSeed*4.)-.5)*1.05+(noise(p*21.+uSeed)-.5)*.30;
 vec4 pl=cells((p+(vec2(noise(p*22.+uSeed),noise(p*22.+uSeed+4.))-.5)*.030)*vec2(8.5,12.5)+uSeed*5.);
 float pool=uSize==2?exp(-sq((at-pk)/.15)):0.;
 float cover=sat((uSize==0?.62:.74)+.30*smoothstep(.15,.85,abs(c0))+.24*(1.-along)-.04*pool);
 float isP=step(pl.w,cover)*(1.-sm);
 float joint=.026+.078*along*(1.-smoothstep(.1,.8,abs(c0)))+.026*noise(p*19.+uSeed)+.012*pool;
 float plate=isP*smoothstep(joint,joint+.012,pl.z);
 float grain=fbm(p*30.+uSeed,3);
 float T=mix(.52,.86,along)-.22*smoothstep(.1,1.,abs(c0))+(grain-.5)*.40*(1.-sm)+(noise(p*55.+uSeed)-.5)*.18*(1.-sm);
 // white-gold only in the joints of the middle seam, where it is hottest
 float seam=(1.-smoothstep(.18,.70,abs(c0)))*(1.-smoothstep(joint*.40,joint*.85,pl.z));
 float hot=max(seam*(1.-sm),(1.-smoothstep(.05,.11,abs(c0)))*sm);
 T=mix(T,1.02+.17*along+(grain-.5)*.16,hot*smoothstep(.42,.84,along));
 float rope=sin(p.x*95.+noise(p*11.+uSeed)*16.+s*60.);
 float rim=1.-smoothstep(joint+.012,joint+.064,pl.z);
 float skinT=.02+.16*sq(noise(p*24.+uSeed))+.09*smoothstep(.3,1.,rope)*along+rim*(.20+.34*along);
 T=mix(T,min(skinT,T+.04),plate*(1.-step(1.,T)*(1.-smoothstep(joint,joint+.03,pl.z))));
 // shadow of the overhang, and the melt freezing against the walls
 // large dark rafts, so the pool is not one even mesh
 vec4 rf=cells((warpR(p)+(vec2(noise(p*17.+uSeed),noise(p*17.+uSeed+2.))-.5)*.06)*3.5+uSeed*13.);
 float raft=step(fract(rf.w*5.1),.34)*(1.-sm);float raftIn=raft*smoothstep(.10,.15,rf.z);
 T=mix(T,min(T,.56),raft*smoothstep(.0,.08,rf.z)*(1.-raftIn));T=mix(T,.06+.18*sq(noise(p*26.+uSeed)),raftIn);
 // dull red against both walls
 float ac=abs(u+.06)/.66+(noise(p*9.+uSeed*2.)-.5)*.34;
 T=min(T,mix(1.30,.46,smoothstep(.40,1.10,ac)));
 // the upper lip throws a fixed shadow on the floor
 float sU,wU,aU;crack(p+vec2(0.,.040),sU,wU,aU);
 float under=max(smoothstep(uE-.16,uE+.10,sU/max(wU,1e-4)),smoothstep(uE-.22,uE,u));
 T*=1.-(uSize==0?.66:.80)*under*(1.-.55*sm);
 // in a list: a dark gash with one thin thread
 T=mix(T,.18+.94*(1.-smoothstep(.09,.30,abs((u-.02)/.68+(noise(p*7.+uSeed)-.5)*.22)))*(.66+.34*along),sm);
 T*=bed*onW;
 plate=max(plate,raftIn);
 h+=bed*onW*raftIn*(.030+facet(rf,.06)*.10);
 h+=bed*onW*(plate*(.040+facet(pl,.06)*.085+rope*.0030+(fbm(p*50.,2)-.5)*.008)+(1.-plate)*(grain-.5)*.012);
 // broken slabs of the roof, fallen across: they stand above the melt and half cover it
 vec4 sl=cells((warpR(p*1.4)+vec2(noise(p*15.+uSeed),noise(p*15.+uSeed+9.))*.07)*5.2+uSeed*11.);
 float slabOn=step(fract(sl.w*7.3),(uSize==0?.14:uSize==1?.16:.28)-.14*pool)*(1.-sm)*bed*step(.035,w);
 float slab=slabOn*smoothstep(.085,.105,sl.z);
 float slabRim=slab*(1.-smoothstep(.105,.19,sl.z));
 T*=1.-slabOn*(1.-slab)*.0;
 T=mix(T,(.34+.24*noise(p*40.+uSeed))*along*(1.-.6*under),slabRim*.9);
 T*=1.-slab*(1.-slabRim);
 h+=slab*(D*(.46+.20*fract(sl.w*3.1))+facet(sl,.05)*.16+(ridge(p*30.+uSeed,2)-.5)*.016);
 plate=max(plate,slab);
 // heat that climbs the inner walls and dies
 float wn=.35+1.25*sq(noise(p*26.+uSeed*5.));
 T+=lower*onW*(1.-.7*sm)*.50*along*exp(-max(-.62-u,0.)/.22)*wn*(1.-.45*smoothstep(.0,.035,fw.z));
 T+=upper*onW*.40*along*smoothstep(uE-.03,uE-.15,u)*wn*(.35+1.1*sq(fract(fw.w*7.7)))*(1.-.7*sm);
 // ── second feeling: a fumarole crust caked on the lower lip ; third: crystals grown out of it ──
 float face_=0.,crust=0.,crys=0.,sock=0.,under3=0.,shad3=0.;vec3 crysC=vec3(0);float grain2=0.;
 if(uEmo>1){vec4 A=uData[25];
  // a fumarole deposit that follows the lips, thickest near its vent, breaking into crumbs
  float reach=length((p-A.xy)*vec2(1.,1.5));
  float bandL=u>0.?max(u-uE,0.):max(-1.0-u,0.);
  float n2=noise(p*14.+uSeed)*.65+noise(p*36.)*.35;
  float amt=smoothstep(.48,.10,reach)*exp(-bandL/(u>0.?.45:.85))*step(.012,w);
  crust=smoothstep(.0,.07,amt-.62*n2+.02)*(1.-bed)*(1.-slab)*(1.-calm);
  if(crust>0.){vec4 v=voro(warpR(p)*24.+uSeed);float knob=sqrt(sat(1.-sq(v.x*1.30)));vec4 v2=voro(p*60.+uSeed);
   h+=crust*(.024*knob+.011*sqrt(sat(1.-sq(v2.x*1.3))))*(1.-.4*sm);grain2=mix(sat(knob*.30+v.z*.30+v2.z*.65-.12),.62,sm);}}
 if(uEmo>2){vec4 K=uData[26];float best=-1.;float R=K.z*(1.+.14*sm);
  float surfH=.40*pow(sat(dome),.66);vec2 tg=vec2(cos(K.w),sin(K.w)),nm=vec2(-tg.y,tg.x);
  for(int i=uFrom;i<3;i++){float fi=float(i);float ang=K.w+1.5707963+(1.-fi)*.56+(h11(uSeed+fi)-.5)*.46;vec2 ax=vec2(cos(ang),sin(ang)),ay=vec2(-ax.y,ax.x);
   float len=R*(i==1?.76+.30*h11(uSeed+17.):.46+.34*h11(uSeed+fi*3.)),wd=R*(i==1?.185:.135+.025*h11(uSeed+fi*9.))*(1.+.35*sm);
   vec2 r=p-(K.xy+tg*(fi-1.)*R*.33-nm*R*.10);float x=dot(r,ax),y=dot(r,ay);
   float tipd=(len-x)*.62-abs(y-wd*.10)*.80;float inside_=min(min(wd-abs(y),x+.03),tipd);
   // its fixed shadow on the melt below
   vec2 r2=vec2(x,y)-vec2(-.030,0.);shad3=max(shad3,smoothstep(-.05,.02,min(min(wd-abs(r2.y),r2.x),(len-r2.x)*.62-abs(r2.y)*.80)));
   if(inside_>0.){
    // three faces of the prism: a flat one and two that fall away, then the two of the point
    float e1=-wd*.34,e2=wd*.38;float face=y>e2?1.:y<e1?-1.:0.;
    float zS=wd*.62-max(y-e2,0.)*1.15-max(e1-y,0.)*1.15;
    float zT=wd*.62+(tipd-wd*.42)*1.15;
    float z=min(zS,zT)+x*.22+(i==1?.022:fi*.003);
    if(z>best){best=z;face_=face*(ay.y>0.?1.:-1.);crys=smoothstep(0.,.006,inside_);
     float tipF=step(zT,zS);
     float arris=(1.-smoothstep(.003,.009,min(abs(y-e1),abs(y-e2))))*(1.-tipF)*(1.-sm);
     arris=max(arris,(1.-smoothstep(.002,.007,abs(zS-zT)))*(1.-sm));
     float grow=smoothstep(.50,.66,noise(vec2(x*75.+fi*9.,y*9.)))+.8*smoothstep(.60,.76,noise(p*38.+fi*5.))-.7*smoothstep(.62,.80,noise(vec2(y*90.,x*9.+fi)));
     float side_=ay.y>0.?1.:-1.;
     crysC=vec3(.50+.13*face*side_+tipF*(.10+.08*sign(y)*side_)-grow*.055+arris*.20,x/len,fi);}}}
  // the root goes into the wall: rock closes over the base only
  float out_=dot(p-K.xy,nm)+R*.10+(noise(p*24.+uSeed)-.5)*.06;
  crys*=smoothstep(.0,.040,out_);
  if(crys>0.){h=mix(h,surfH-D*.62+best,crys);under3=crys*smoothstep(.46,.22,crysC.y+(noise(p*30.+uSeed)-.5)*.34+.07*face_);}
  sock=smoothstep(R*.55,R*.10,length((p-K.xy+nm*R*.10)*vec2(1.,1.6)))*(1.-crys);
  h+=sock*.040*smoothstep(.3,.8,noise(p*16.+uSeed))*(1.-.5*sm);
  T*=1.-.60*shad3*(1.-crys);}
 // ── colour: basalt carrying the hue, deep but never black ──
 float mt=fbm(p*2.6+uSeed*1.3,4),gr=fbm(p*40.+uSeed,3);
 vec3 F=famOf();
 float L0=F.x-.012*smoothstep(.2,.9,dome)+.022*sm;
 vec3 a=mixLab(lch(L0+.035,F.y*1.15,F.z),lch(L0-.105,F.y*.82,F.z),smoothstep(.36,.66,mt));
 a*=.66+.68*gr;
 vec4 fc=cells(warpR(p)*2.7+uSeed);
 a*=mix(.78+.46*fc.w,1.,sm);
 vec4 sp=voro(p*62.+uSeed);a=mix(a,a*.42,step(.68,sp.z)*smoothstep(.45,.22,sp.x)*(1.-sm));
 a=mix(a,a*2.1+.012,step(.90,sp.w)*smoothstep(.34,.13,sp.x)*(1.-sm));
 a=mix(a,tone(DRK(0),.14,1.),pits*.7);
 // feldspar laths
 {vec2 c2=p*21.+uSeed;vec2 i=floor(c2),ff=fract(c2)-.5;vec2 r=h22(i);if(r.x>.86){vec2 q=rot(r.y*6.28)*(ff-(h22(i+9.)-.5)*.4);float lath=smoothstep(.34,.20,abs(q.x))*smoothstep(.085,.03,abs(q.y))*(1.-calm*.8)*(1.-sm)*(1.-open_);a=mix(a,lch(.56,F.y*.55,F.z),lath*.6);}}
 // scorched beside the split
 float near_=exp(-lipD/.9)*onW*step(.006,w);
 vec3 slabC=lch(F.x*.58+.025,F.y*.45,F.z)*(.50+1.0*noise(p*65.+uSeed))*(.55+.9*fract(sl.w*5.7));
 a*=1.-.34*near_*(.5+.5*smoothstep(.35,.65,fbm(p*9.+uSeed*2.,3)));
 // the walls: fresh black fracture, each plane its own shade
 vec3 brk=lch(F.x*.60+.02,F.y*.28,F.z)*(.45+1.1*noise(p*75.+uSeed))*(.35+1.4*sq(fract(fw.w*5.3)));
 brk=mix(brk,brk*2.6+.01,smoothstep(.035,.0,fw.z)*step(.5,fw.w)*(1.-sm));
 a=mix(a,brk,lower);
 a=mix(a,brk*.55,upper);
 // the floor is black skin; its colour is its heat
 a=mix(a,vec3(.022,.016,.015)*(.4+1.5*gr)*(.5+1.0*pl.w),bed);
 a=mix(a,slabC,slab);
 a*=1.-.45*under*bed*(1.-.6*slab);
 float rough=mix(.56,.82,pits);rough=mix(rough,.60,0.);rough=mix(rough,.70+.25*fw.w,lower);rough=mix(rough,.60,bed);
 if(crust>0.){vec3 k=toLab(PRI(1));float grey=1.-smoothstep(.015,.04,length(k.yz));
  vec3 cc=fromLab(vec3(mix(.385,.52,grey)+.12*sm,k.yz*.72))*(.45+.80*grain2);cc*=1.-.5*smoothstep(.34,.12,grain2)*(1.-sm);a=mix(a,cc,crust);rough=mix(rough,.97,crust);T*=1.-.92*crust;}
 if(crys>0.){vec3 k=toLab(PRI(2));float grey=1.-smoothstep(.015,.04,length(k.yz));
  vec3 cr=fromLab(vec3((.50+(crysC.x-.50)*1.5)*mix(.55,1.08,smoothstep(.05,.80,crysC.y))+.04+.10*grey+.08*sm,k.yz*1.05))*(.60+.35*noise(p*24.+crysC.z*9.)+.50*fbm(p*46.+uSeed,3));
  cr*=1.-.45*smoothstep(.62,.80,noise(p*27.+crysC.z*13.));
  a=mix(a,cr,crys);rough=mix(rough,.24+.34*smoothstep(.42,.68,noise(p*33.+uSeed)),crys);T*=1.-crys;
  // lit from below: the melt colours the roots. kept in T below zero, so it never counts as melt
  T-=under3*(.80+.30*along)*(face_>0.?.30:face_<0.?1.:.68)*(.55+.9*noise(p*55.+uSeed));}
 a=mix(a,slabC*.8,sock*.75);
 // ── its light on the rock: how far the split is, and whether something stands between ──
 float power=(.45+.75*along)*(uSize==0?.75:uSize==1?.90:1.);
 float spill=0.;
 if(lit_){
  float fall=exp(-lipD/.55)*(1.-smoothstep(.9,1.3,lipD));
  float occ=1.;
  if(open_<.5)for(int i=1+uFrom;i<=3;i++){float ray=h-.012*(float(i)/3.);occ*=1.-.6*smoothstep(.002,.016,between[i-1]-ray);}
  float wallK=lower>0.?.55+.9*fw.w*fw.w:upper>0.?.75:1.;
  spill=fall*occ*power*wallK*onW*(1.-.75*pits)*(1.-crys*.6);
  // the lowest of the walls stands right over the melt
  if(open_>.5){float far_=max(lower>0.?-.62-u:u-.70,0.);float chips=smoothstep(.35,.75,fract(fw.w*9.7)+.25*noise(p*40.+uSeed));
   spill*=(lower>0.?1.0*exp(-far_/.20):upper>0.?.55*exp(-far_/.16):1.)*(upper+lower>0.?.12+.88*chips:1.);}}
 if(open_<.5&&s>0.)spill*=.12+.55*smoothstep(.10,.45,lipD);
 // ── the glyph: a V cut through the weathered skin into fresh rock ──
 float ed=9.;for(int i=1+uFrom;i<16;i++){ed=min(ed,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
 float gw=uGw*1.48*mix(.50,1.,smoothstep(0.,.13,ed))*(.86+.28*noise(vec2(g.y*17.,uSeed)));
 gw=mix(gw,uGw*1.40,sm);
 float dd=g.x+(noise(p*48.+uSeed)-.5)*gw*.10*(1.-sm);
 float c=sat(1.-dd/gw);
 h-=gw*.85*min(c*1.5,1.)*(1.-open_);
 spill*=(1.-.90*crust)*(1.-crys)*(1.-.5*slab)*open_;
 // the calm around the sign: the skin a little darker and quieter, so the cut stands out of it
 a*=1.-.14*calm*(1.-open_);
 if(uGlyph>.5&&open_<.5&&g.x<uGw*3.4)spill=-exp(-max(abs(s)-w,0.)/.50);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=vec3(T,spill,ang);}`

const LIGHT = `
// short relief shadow, three reads: the upper lip shades the floor and its own wall
float shade4(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=3;i++){float t=.135*float(i)/3.-.022;o=max(o,(H(p+dir*t)-(h+t)-.0012)/(t+.006));}return 1.-sat(o*2.4);}
// incandescent rock. Hot = the same for every feeling (white-gold, orange); only the dying crust leans to it.
vec3 heat(float t){vec3 lab=toLab(PRI(0));float grey=1.-smoothstep(.015,.04,length(lab.yz));
 vec3 dull=mix(vec3(.085,.006,.002),mix(tone(PRI(0),.34,1.3),vec3(.070,.030,.025),grey),.30);
 vec3 c=vec3(0);
 c=mix(c,dull,smoothstep(.08,.30,t));
 c=mix(c,vec3(.34,.012,.002),smoothstep(.30,.52,t));
 c=mix(c,vec3(.86,.085,.002),smoothstep(.52,.73,t));
 c=mix(c,vec3(1.18,.29,.005),smoothstep(.72,.91,t));
 c=mix(c,vec3(1.36,.74,.09),smoothstep(.92,1.04,t));
 c=mix(c,vec3(1.60,1.36,.70),smoothstep(1.05,1.15,t));
 return c;}
vec3 light(Surf s){float sm=1.-smoothstep(56.,120.,uPx);vec3 L=keyDir(),N=s.n,V=s.v;
 float T=s.m.x,sp=max(s.m.y,0.);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.42;q.f0=.04;vec3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.50,1.22,smoothstep(.10,.95,lam));
 // the faces of the block turn with the hand
 float turn=dot(N.xy,uTilt);c*=1.+clamp(turn*1.7,-.45,.80);
 c*=1.-(1.-shade4(s.p,s.h,L))*.62;
 vec3 F=famOf();
 // the letter: a black near wall, a far wall that takes the heat of the split, pale fresh stone where the heat dies.
 // The heat is baked and the walls are chosen by the lamp at rest, so the sign never moves.
 vec2 ld=normalize(vec2(-.52,.66));
 // the sign says the second feeling, or the only one. Anger's own light is the ember itself
 vec3 M=metalOf(uEmo>1?1:0);bool ember=abs(M.z-.700)<.01;
 if(uGlyph>.5&&s.g.x<uGw*3.){
  float ed=9.;for(int i=1+uFrom;i<16;i++){ed=min(ed,min(length(s.p-uData[i].xy),length(s.p-uData[i].zw)));}
  float gw=uGw*1.48*mix(.50,1.,smoothstep(0.,.15,ed))*(.84+.32*swell(s.p,vec2(s.g.y*17.,uSeed)));
  gw=mix(gw,uGw*1.36,sm);
  float chip=((noise(s.p*26.+uSeed)-.5)*.30+(noise(s.p*70.+uSeed)-.5)*.18)*smoothstep(90.,200.,uPx);
  float u=s.g.x/gw+chip,aa=uAA/gw*1.4,cold=1.-smoothstep(.05,.2,T),in_c=smoothstep(1.+aa,1.-aa,u)*cold;
  float face=wallFace(s.p,s.g.x,ld),prox=sat(-s.m.y),z=closeUp();
  if(in_c>0.){
   // across the V: +1 is the lip by the lamp, -1 the far lip
   float x=u*clamp(face*mix(2.2,1.3,z),-1.,1.);   // up close the walls trade places slowly, never as a patch
   float gr=noise(s.p*85.+uSeed)*.65+noise(s.p*33.)*.35;
   // the far wall is broken stone: small fracture planes, each its own value
   vec4 v=voro(s.p*31.+uSeed*3.);
   float plane=mix(.62+.62*v.z+.34*(gr-.5),.93,max(sm,.65*z));
   float hot=smoothstep(.16,.80,prox)*(1.-.45*sm);
   // ember near the split, the paler raw cut further up: lightness holds, the warmth drains
   vec3 far_=lch(mix(.83,.69,hot),mix(.058,.160,hot),mix(1.15,.72,hot))*plane;
   vec3 floor_=lch(mix(.31,.35,hot),mix(.025,.095,hot),mix(1.0,.55,hot))*mix(.45+1.1*gr,1.,sm);
   if(ember){far_=lch(mix(.75,.65,hot),mix(.110,.170,hot),mix(.86,.60,hot))*plane;
    floor_=lch(mix(.33,.37,hot),mix(.045,.105,hot),mix(.75,.50,hot))*mix(.45+1.1*gr,1.,sm);}
   else{// an inlay of that feeling, still warmed where the split is near
    vec3 heat_=lch(M.x-.04,.150,.75);
    far_=mixLab(metalAt(M,.01),heat_,hot*.26)*mix(plane,1.,.30);
    floor_=mixLab(metalAt(vec3(M.x,M.y*.80,M.z),-.30),heat_*.25,hot*.25)*mix(.55+.90*gr,1.,sm);}
   floor_=mix(floor_,far_,.45*sm);
   // a stroke running along the lamp has no wall in shadow: its floor takes the heat, so it never goes dim
   floor_=mix(floor_,far_*.80,1.-smoothstep(mix(.18,0.,z),mix(.55,.95,z),abs(face)));
   vec3 near_=lch(.062,.014,.6)*(.6+.8*gr);
   // the foot of the far wall is ragged, not ruled
   float rag=(noise(s.p*44.+uSeed)-.5)*.30*(1.-sm);
   float farW=smoothstep(mix(-.20,.14,sm)+.05,mix(-.20,.14,sm)-.09,x+rag);
   float nearW=smoothstep(mix(-.04,.05,sm),mix(.16,.30,sm),x+rag*.5);
   vec3 cc=mix(floor_,near_,nearW);
   cc=mix(cc,far_,farW);
   // the crisp edge where the far wall meets the skin
   cc=mix(cc,far_*1.22,farW*smoothstep(.70,.92,u)*step(.34,v.w)*(1.-sm));
   // the wall goes down into shadow: deeper toward the floor, sharp at the lip
   cc*=mix(1.,mix(.66,1.10,smoothstep(.12,.82,u)),farW*(1.-sm));
   // the heat stays; the lamp's share of the cut comes and goes with the hand
   cc*=1.+clamp(dot(N.xy,uTilt)*1.6+dot(uTilt,vec2(.10,-.08)),-.24,.20)*(1.-.5*hot);
   c=mix(c,dulled(cc),in_c);}
  // the lips: black on the near side, a thin broken arris on the far one
  if(u>.9){float out_=smoothstep(.9,1.05,u)*cold;
   float nl=(1.-smoothstep(1.14+.76*sm,1.38+1.07*sm,u))*smoothstep(-.1,.6,face)*out_;c=mix(c,lch(.06,.015,.6),nl*(.72+.23*sm));
   float fl=exp(-sq((u-1.14)/.11))*smoothstep(.3,.9,-face)*(1.-sm)*cold;c=mixLab(c,ember?lch(.64,.085,mix(.95,.66,prox)):dulled(metalAt(M,-.06)),fl*.42*smoothstep(.3,.7,noise(s.p*41.+uSeed)));}
 }
 // the light of the split on the rock: only what turns toward it, coloured by the rock
 if(sp>.002){vec3 Lg=normalize(vec3(cos(s.m.z),sin(s.m.z),.06));
  float nd=max(dot(N,Lg),0.);nd*=nd*(.4+.6*nd);nd*=1.15;
  c+=vec3(1.0,.27,.035)*sp*nd*(s.albedo*11.+.020)*(1.+.3*sm)*1.8*(1.-smoothstep(.1,.3,T));}
 // crystal and crust glints follow the lamp
 // the matter that glows: its own light, the same from every side
 float on=smoothstep(.06,.18,T);
 c=c*(1.-smoothstep(.22,.55,T))+heat(T+sm*.05)*on;
 // the roots of the crystals, warmed from the melt below them
 float un=max(-T,0.);c=mix(c,c*vec3(1.7,.66,.30)+vec3(.34,.070,.004)*(.25+.75*max(-N.y*1.6+.45,0.)),sat(un*.80));
 return rawCut(c,s);}`

const GROUND = `vec4 ground(vec2 p,float d){return groundShadow(p,.11,vec3(0),0.);}`

export const hotCrack: StoneConcept = {
  id: "hot-crack",
  glyphFor: (input) => (input.glyph ? plan(input).options : {}),
  data,
  shaders: { common: COMMON, edge: EDGE, bake: BAKE, light: LIGHT, ground: GROUND },
}

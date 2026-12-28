/**
 * Polished malachite, for heavy feelings in a good or an ordinary moment: unequal
 * eyes growing around what was tight, silk, one healed fracture, worn chips.
 */
import { PALETTE_FAMILIES } from "../data/palettes"
import { placedPoint, placeGlyph } from "../glyph-layout"
import { hypot, sineHash } from "../math"
import type { GlyphPlacementOptions, LayoutContext, LayoutInput, Point, StoneConcept, Vec4 } from "../types"

const MARGIN = 0.2

interface Eye {
  e: Point
  r: number
}

const hash = (a: number, b: number) => sineHash(a, b, 12.9898, 78.233)

/** Which side the eyes grow on; the drawing is pushed to the other one. */
function eyeAngle(seed: number): number {
  return [3.9, 5.5, 0.75, 2.4, 4.3, 0.45][Math.floor(hash(seed, 1) * 6)] + (hash(seed, 2) - 0.5) * 0.5
}

function glyphFor(input: LayoutInput): GlyphPlacementOptions {
  const angle = eyeAngle(input.seed)
  const push = input.size === "small" ? 0.17 : input.size === "medium" ? 0.13 : 0.11
  return {
    margin: MARGIN,
    max: input.size === "small" ? 0.47 : 0.5,
    zone: { c: [-Math.cos(angle) * push, -Math.sin(angle) * push] },
  }
}

/** The placed drawing as closely spaced points. */
function drawingPoints(input: LayoutInput): Point[] {
  if (!input.glyph) return []
  const placement = placeGlyph(input.glyph, input.size, input.polarity, glyphFor(input))
  const out: Point[] = []
  for (const stroke of input.glyph.strokes) {
    for (let i = 1; i < stroke.length; i++) {
      const a = placedPoint(placement, stroke[i - 1])
      const b = placedPoint(placement, stroke[i])
      const steps = Math.max(1, Math.ceil(hypot(b[0] - a[0], b[1] - a[1]) / 0.015))
      for (let k = 0; k <= steps; k++) out.push([a[0] + ((b[0] - a[0]) * k) / steps, a[1] + ((b[1] - a[1]) * k) / steps])
    }
  }
  return out
}

/** Evenly spread samples, so the bake knows where the drawing is far beyond its own box. */
function spread(points: readonly Point[], count: number): Point[] {
  if (!points.length) return Array.from({ length: count }, (): Point => [9, 9])
  const out = [points[0]]
  const distances = points.map((q) => hypot(q[0] - points[0][0], q[1] - points[0][1]))
  while (out.length < count) {
    let furthest = 0
    for (let i = 1; i < points.length; i++) {
      // The first of two that are equally far, whatever an engine's sine does to their last bits.
      if (distances[i] > distances[furthest] + 1e-9) furthest = i
    }
    out.push(points[furthest])
    for (let i = 0; i < points.length; i++) {
      distances[i] = Math.min(distances[i], hypot(points[i][0] - points[furthest][0], points[i][1] - points[furthest][1]))
    }
  }
  return out
}

/** Side of the squares the drawing's points are filed in. */
const TILE = 0.04

/** A square's points, and the box that holds them. */
interface Tile {
  x0: number
  y0: number
  x1: number
  y1: number
  points: Point[]
}

/**
 * How far a place is from the drawing, at most 2, as exact as asking every point:
 * a square that cannot hold a nearer one is skipped. It stops under `enough`,
 * for a caller that only needs to know it is closer than that. A dense sign has
 * tens of thousands of points, too many to ask each seat.
 */
function distanceTo(drawing: readonly Point[]): (x: number, y: number, enough: number) => number {
  const tiles = new Map<string, Tile>()
  for (const q of drawing) {
    const key = `${Math.floor(q[0] / TILE)},${Math.floor(q[1] / TILE)}`
    const tile = tiles.get(key)
    if (!tile) {
      tiles.set(key, { x0: q[0], y0: q[1], x1: q[0], y1: q[1], points: [q] })
      continue
    }
    tile.x0 = Math.min(tile.x0, q[0])
    tile.y0 = Math.min(tile.y0, q[1])
    tile.x1 = Math.max(tile.x1, q[0])
    tile.y1 = Math.max(tile.y1, q[1])
    tile.points.push(q)
  }
  const list = [...tiles.values()]
  return (x, y, enough) => {
    let nearest = 2
    for (const { x0, y0, x1, y1, points } of list) {
      if (hypot(Math.max(x0 - x, 0, x - x1), Math.max(y0 - y, 0, y - y1)) >= nearest) continue
      for (const q of points) nearest = Math.min(nearest, hypot(q[0] - x, q[1] - y))
      if (nearest < enough) break
    }
    return nearest
  }
}

interface Seat {
  x: number
  y: number
  /** Distance to the rim. */
  rim: number
  /** Distance to the drawing. */
  clear: number
  angle: number
}

function eyes({ field, size, seed }: LayoutContext, drawing: readonly Point[]): Eye[] {
  const { centre } = field
  const start = eyeAngle(seed)
  const clearOf = distanceTo(drawing)
  const seats: Seat[] = []
  for (let x = -1; x <= 1.001; x += 0.04) {
    for (let y = -1; y <= 1.001; y += 0.04) {
      const rim = field.at(x, y)
      if (rim < 0.03) continue
      const clear = clearOf(x, y, 0.2)
      if (clear < 0.2) continue
      seats.push({ x, y, rim, clear, angle: Math.atan2(y - centre[1], x - centre[0]) })
    }
  }

  const out: Eye[] = []
  const alignment = (a: number, b: number) => Math.cos(a - b)
  if (size === "small") {
    // One eye, as large as the room allows.
    let best: Eye | null = null
    let bestScore = -1e9
    for (const seat of seats) {
      const r = Math.min(seat.rim / 1.05, (seat.clear - 0.07) / 1.12, 0.47)
      const score = r * 3 + 0.16 * alignment(seat.angle, start) - 0.7 * Math.max(0, seat.rim - r * 1.12)
      if (score > bestScore) {
        bestScore = score
        best = { e: [seat.x, seat.y], r }
      }
    }
    if (best) out.push(best)
  } else {
    const medium = size === "medium"
    const radii = medium ? [0.56, 0.46] : [0.5, 0.4, 0.33, 0.27, 0.23]
    const turns = medium ? [-0.25, 0.55] : [0, 0.85, -0.8, 1.6, -1.5]
    radii.forEach((target, i) => {
      let best: Eye | null = null
      let bestScore = -1e9
      for (const seat of seats) {
        const r = Math.min(target, (seat.clear - 0.09) / 1.1)
        if (r < 0.15) continue
        let nearest = 9
        let buried = 0
        for (const eye of out) {
          const d = hypot(seat.x - eye.e[0], seat.y - eye.e[1])
          nearest = Math.min(nearest, d / (r + eye.r))
          if (d < Math.max(r, eye.r) * 0.85) buried = 1
        }
        const score =
          r * 2.6 +
          0.45 * alignment(seat.angle, start + turns[i]) -
          1.1 * Math.abs(seat.rim - r * (medium ? 0.72 : 0.55)) -
          (i ? 2.4 * Math.abs(nearest - (medium ? 0.86 : 0.8)) : 0) -
          buried * 3
        if (score > bestScore) {
          bestScore = score
          best = { e: [seat.x, seat.y], r }
        }
      }
      if (best && bestScore > -1.5) out.push(best)
    })
  }
  if (!out.length) out.push({ e: [centre[0] + Math.cos(start) * 0.7, centre[1] + Math.sin(start) * 0.5], r: 0.24 })
  return out
}

/** How far the nearest of the sorted values is from `value`, at most 9. */
function gapTo(sorted: Float64Array, value: number): number {
  let low = 0
  let high = sorted.length
  while (low < high) {
    const middle = (low + high) >> 1
    if (sorted[middle] < value) low = middle + 1
    else high = middle
  }
  const after = low < sorted.length ? sorted[low] - value : 9
  const before = low > 0 ? value - sorted[low - 1] : 9
  return Math.min(after, before, 9)
}

/** One healed fracture: a chord that misses the drawing. Returns its normal and offset. */
function fracture({ field, seed }: LayoutContext, drawing: readonly Point[]): [number, number, number] {
  const { centre } = field
  let best: { score: number; n: Point; offset: number } | null = null
  for (let k = 0; k < 16; k++) {
    const angle = (k / 16) * 6.2831853 + hash(seed, 11) * 0.4
    const n: Point = [Math.cos(angle), Math.sin(angle)]
    // Where the drawing's points fall across this direction, sorted once for every shift.
    const across = Float64Array.from(drawing, (q) => q[0] * n[0] + q[1] * n[1]).sort()
    for (let shift = 0.22; shift <= 0.62; shift += 0.04) {
      const offset = n[0] * centre[0] + n[1] * centre[1] + shift
      const clearance = gapTo(across, offset)
      const score = Math.min(clearance, 0.2) * 3 - Math.abs(shift - 0.4) + 0.22 * hash(seed + k, 13)
      if (!best || score > best.score) best = { score, n, offset }
    }
  }
  return best ? [best.n[0], best.n[1], best.offset] : [1, 0, 0]
}

/** Worn chips bitten out of the outline. */
function chips({ field, seed, size }: LayoutContext): Vec4[] {
  const { points, centre } = field
  const start = hash(seed, 21) * 6.28
  const bites = [
    [0, 0.17],
    [2.2, 0.11],
    [3.9, 0.135],
  ]
  return bites.map(([turn, radius], i): Vec4 => {
    const angle = start + turn + (hash(seed, 22 + i) - 0.5) * 0.7
    const d: Point = [Math.cos(angle), Math.sin(angle)]
    let at = points[0]
    let most = -9
    for (const p of points) {
      const x = p[0] - centre[0]
      const y = p[1] - centre[1]
      const along = (x * d[0] + y * d[1]) / (hypot(x, y) || 1)
      if (along > most) {
        most = along
        at = p
      }
    }
    const r = radius * (size === "small" ? 0.85 : 1)
    return [at[0] + d[0] * r * 0.62, at[1] + d[1] * r * 0.62, r, hash(seed, 30 + i) * 40]
  })
}

/** uData: eye count and families, five eyes, the heart and the fracture, the drawing's samples, the chips. */
function data(context: LayoutContext): Vec4[] {
  const drawing = drawingPoints(context)
  const found = eyes(context, drawing)
  const { emotions, seed, field } = context
  const families = [0, 1, 2].map((i) => PALETTE_FAMILIES.indexOf(emotions[Math.min(i, emotions.length - 1)]))
  const samples = spread(drawing, 42)
  const crack = fracture(context, drawing)
  // The heart goes to the eye the hand kept most of.
  let heart = 0
  let heartScore = -9
  found.forEach((eye, i) => {
    const score = Math.min(field.at(eye.e[0], eye.e[1]), eye.r * 0.7) + eye.r * 0.6
    if (score > heartScore) {
      heartScore = score
      heart = i
    }
  })
  const five = Array.from({ length: 5 }, (_, i): Vec4 => {
    const eye = found[i]
    return eye ? [eye.e[0], eye.e[1], eye.r, hash(seed, i + 5) * 40] : [9, 9, 0.1, 0]
  })
  return [
    [found.length, families[0], families[1], families[2]],
    ...five,
    [heart, ...crack],
    [0, 0, 0, 0],
    ...Array.from({ length: 21 }, (_, i): Vec4 => [...samples[i * 2], ...samples[i * 2 + 1]]),
    ...chips(context),
  ]
}

const COMMON = `
// hue in degrees, chroma, shift in lightness, one row for each family. A table: this is called some forty times
const vec3 MAL[7]=vec3[7](vec3(0,0,.02),vec3(345,.150,0),vec3(27,.155,-.035),vec3(305,.135,0),vec3(65,.012,.015),vec3(264,.105,-.01),vec3(158,.115,0));
// in an ordinary moment the stone is grey and only leans toward its feeling
float muted(){return uPol==0?.42:1.;}
// the rings of another feeling keep their colour on the grey
float ringGain(int f,int f0){return uPol==0&&f!=f0?1.9:1.;}
vec3 mal(int f,float L,float ch){
 vec3 m=MAL[f];if(f==0)m.xy=vec2(L<.45?50.:L>.82?86.:L>.64?74.:64.,L>.82?.085:L<.40?.11:.152); // joy turns with its lightness
 float a=m.x*.0174533;return fromLab(vec3(clamp(L+m.z,0.,.97),vec2(cos(a),sin(a))*m.y*ch*muted()));}
// crystals with their own centre: xy = offset from it, z = gap to the neighbour, w = id
vec4 druse(vec2 x){vec2 n=floor(x),f=fract(x),mr=vec2(0),mg=vec2(0);float a=8.,b2=8.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<a){b2=a;a=d;mr=r;mg=g;}else b2=min(b2,d);}
 return vec4(-mr,sqrt(b2)-sqrt(a),h21(n+mg+31.));}
vec2 warpP(vec2 p){return p+(vec2(noise(p*3.1+uSeed),noise(p*3.1+uSeed+17.))-.5)*.075+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+5.))-.5)*.018;}
vec3 bedTone(float k,int f,int f0,float ev,float third,float ws,float R,float w,vec2 dir,float nearSign,float small,float mid){
 float hk=h11(k*3.71+ws+9.),hk2=h11(k*5.3+ws+4.);
 float L=ev>.5?mix(.26,.40,hk):mix(.62,.80,hk);
 if(f==0)L=ev>.5?mix(.34,.60,hk):mix(.74,.92,hk*hk);
 if(f!=f0)L=ev>.5?.40:.66+.10*hk;
 if(third>.5)L=mix(.46,.70,hk);
 L+=(ev>.5?-.03:.04)*small;
 vec3 c=mal(f,L,(third>.5?.90:ev>.5?1.0:.90)*ringGain(f,f0));
 // the share of the bed under its chalk lip, which the small drawing no longer draws
 float wl=(.012+.075*sq(noise(dir*4.+k*5.+ws)))*step(.42,hk2)/max(w*R,.03)*.8;
 return mix(c,mal(f,mix(.90,.76,nearSign),.34),sat(wl*.8)*.4*(1.-mid));}
// how far the drawing is, anywhere on the stone
float signDist(vec2 p){float m=glyphAt(p).x;for(int i=uFrom;i<21;i++){vec4 G=uData[8+i];m=min(m,min(length(p-G.xy),length(p-G.zw)));}return m;}
// signed distance to the healed fracture (jagged), and the bands' small throw across it
float crackD(vec2 p){vec2 n=uData[6].yz;float a=dot(p,vec2(-n.y,n.x));return dot(p,n)-uData[6].w+(noise(vec2(a*3.7,uSeed+2.))-.5)*.17+(noise(vec2(a*16.,uSeed+8.))-.5)*.040;}
// 1 along most of the chord, 0 where the fracture has pinched out before reaching one rim
float crackFade(vec2 p){vec2 n=uData[6].yz;float a=dot(p,vec2(-n.y,n.x))*(h11(uSeed+4.)<.5?-1.:1.);return smoothstep(-.52,.12,a);}
vec2 faultP(vec2 p){vec2 n=uData[6].yz;return p+vec2(-n.y,n.x)*.025*crackFade(p)*step(0.,crackD(p));}
// s = own = nearest eye in units of its own reach: the contours of the minimum meet in cusps
float eyeField(vec2 p,out int id,out float own,out float s2){
 vec2 w=warpP(p);float s=1e3;s2=1e3;id=0;int n=int(uData[0].x+.5);
 for(int i=uFrom;i<5;i++){if(i>=n)break;vec4 E=uData[1+i];vec2 q=w-E.xy;float l=length(q);vec2 dir=q/max(l,1e-4);
  // a few broad botryoidal swellings, each of its own size
  float lob=noise(dir*1.7+E.w)-.5;float lob2=pow(abs(sin(atan(dir.y,dir.x)*(2.+floor(mod(E.w,3.)))+E.w+noise(dir*2.3+E.w)*3.)),.6)-.65;
  float v=l/E.z*(1.-.22*lob-.075*lob2);
  if(v<s){s2=s;s=v;id=i;}else s2=min(s2,v);}
 own=s;return s;}
`

const EDGE = `float chipD(vec2 p){float m=9.;for(int i=29+uFrom;i<32;i++){vec4 C=uData[i];m=min(m,length(p-C.xy)-C.z+(noise(p*11.+C.w)-.5)*.040+(noise(p*34.+C.w)-.5)*.013);}return m;}
float edgeOf(vec2 p,float d){d-=.011*noise(p*7.+uSeed)+.006*noise(p*23.+uSeed)+.030*smoothstep(.70,.90,noise(p*3.3+uSeed*3.));return min(d,chipD(p));}`

const BAKE = `void bake(vec2 p,float d,float dome,inout Bake b){
 float px=2./max(uPx,1.);float big=smoothstep(60.,170.,uPx),mid=smoothstep(40.,90.,uPx);float tiny=1.-smoothstep(56.,100.,uPx);
 int f0=int(uData[0].y+.5),f1=int(uData[0].z+.5),f2=int(uData[0].w+.5);
 float s2,own;int id;float fd=crackD(p);vec2 pf=faultP(p);float sm=eyeField(pf,id,own,s2);float s=own;
 vec4 E=uData[1+id];float R=E.z,ws=E.w;vec2 rel=warpP(pf)-E.xy;float rr=length(rel);vec2 dir=rel/max(rr,1e-4);float ang=atan(dir.y,dir.x);
 float gd=signDist(p);float nearSign=1.-smoothstep(.09,.19,gd);
 float x=s+(noise(dir*5.+s*2.+ws)-.5)*.07+(noise(p*19.+ws)-.5)*.018*big;
 // most arcs stay round; only here and there a bed breaks into sharp little steps
 float sharp=smoothstep(.56,.72,noise(dir*2.6+ws+s*1.3));
 x+=sharp*(1.-smoothstep(1.02,1.3,s))*(pow(abs(sin(ang*(R*26.)+noise(dir*4.+ws)*5.)),.45)-.65)*.055*mid;
 x+=smoothstep(.17,.06,gd)*.6; // the growth bends away from the drawing
 // the silk: needles radiating from the eye, straight across every bed. Seamless round the circle.
 float K=uPx<110.?17.:40.;
 float fib=noise3(vec3(dir*K+ws,rr*4.5));float fib2=noise3(vec3(dir*K*2.3+ws*2.,rr*9.));
 float needle=smoothstep(.34,.70,fib*.65+fib2*.35);
 float NW=floor(9.+R*14.);float wc=(ang/6.2831853+.5)*NW+(noise3(vec3(dir*4.+ws,rr*2.))-.5)*1.3+(fib-.5)*.9;
 float phase=h11(mod(floor(wc),NW)*3.17+ws);
 float wshade=h11(mod(floor(wc),NW)*7.9+ws+2.);
 // ── the bed ladder: widths from one to six, dark and pale by turns ──
 float nb=6.5;float small=1.-smoothstep(40.,100.,uPx);
 // the narrowest bed this size can show, in the ladder's own units: 0 on the large stone
 float wmin=(1.-smoothstep(80.,170.,uPx))*.7*px/max(R,.2);
 float lo=0.,w=1.;float k=0.;
 // gk: the bed that leads the group. A group ends only where the large stone turns from dark to pale or back,
 // and only once it is wide enough: fewer beds, at the same places, in the same order.
 float gk=0.,g0=0.;
 float pk=0.,plo=0.,pw=1.;bool found=false;vec4 acc=vec4(0);
 // where the centre (cavity, button, crescent) lies over the beds, they no longer count
 bool third_eye=uEmo>2&&id==int(uData[6].x+.5);float reach=.80+(noise(dir*2.2+ws+7.)-.5)*.30;
 for(int i=uFrom;i<12;i++){k=float(i);float hh=h11(k*7.13+ws+1.);w=(.34+1.75*hh*hh)/nb;
  if(mod(k-gk,2.)>.5&&lo-g0>=wmin){if(found)break;gk=k;g0=lo;acc=vec4(0);}
  if(wmin>0.){ // every bed the group replaces, weighted by the ring of stone it covers
   float a0=clamp(lo,.30,1.),a1=clamp(i==11?1.:lo+w,.30,1.);
   float ev=1.-mod(k+float(id),2.);int fb=(ev<.5&&uEmo>1)?f1:f0;
   float cut_=third_eye&&mod(k,2.)<.5?clamp(reach,a0,a1):a0;
   float A3=cut_*cut_-a0*a0,A=a1*a1-cut_*cut_;
   if(A3>0.)acc+=vec4(toLab(bedTone(k,f2,f0,ev,1.,ws,R,w,dir,nearSign,small,mid)),1.)*A3;
   if(A>0.)acc+=vec4(toLab(bedTone(k,fb,f0,ev,0.,ws,R,w,dir,nearSign,small,mid)),1.)*A;}
  if(!found&&(x<lo+w||i==11)){found=true;pk=k;plo=lo;pw=w;if(wmin<=0.)break;}
  lo+=w;}
 float fineK=pk;k=gk;lo=plo;w=pw;
 float t=sat((x-lo)/w);float hk=h11(k*3.71+ws+9.),hk2=h11(k*5.3+ws+4.);
 float even_=1.-mod(k+float(id),2.);
 float calm=smoothstep(.995,1.008,x);
 int f=(even_<.5&&uEmo>1)?f1:f0;float honey=f0==0?1.:0.;
 // the third emotion grows inside one eye, one bed out of two: the same lips and laminae run over it
 float third=0.;
 if(uEmo>2&&id==int(uData[6].x+.5)&&mod(k,2.)<.5){float reach=.80+(noise(dir*2.2+ws+7.)-.5)*.30;if(own<reach){f=f2;third=1.;}}
 float L=even_>.5?mix(.26,.40,hk):mix(.62,.80,hk);
 if(f==0)L=even_>.5?mix(.34,.60,hk):mix(.74,.92,hk*hk);
 if(f!=f0)L=even_>.5?.40:.66+.10*hk;
 if(third>.5)L=mix(.46,.70,hk);
 L+=(even_>.5?-.03:.04)*small;
 vec3 col=mal(f,L,(third>.5?.90:even_>.5?1.0:.90)*ringGain(f,f0));
 // merged beds take the area-weighted tone of all they replace
 if(wmin>0.&&acc.a>1e-4)col=mix(col,fromLab(acc.rgb/acc.a-vec3(f0==4?.008:.028,0.,0.)),smoothstep(0.,.02,wmin));
 col*=mix(1.,mix(.80,1.20,even_>.5?t:1.-t),mid);
 // hair-fine laminae inside the wider beds
 float lam=noise(vec2(x*R*75.+noise(dir*6.+ws)*1.6,ws+3.));
 col=mix(col,mal(f,L+.17,.72),smoothstep(.60,.82,lam)*.65*big);
 col=mix(col,mal(f,L-.17,1.05),smoothstep(.40,.20,lam)*.6*big);
 // chalky lips, pinching, swelling, sometimes gone; a black hair that comes and goes
 float here=smoothstep(.36,.62,noise(dir*3.4+k*2.7+ws));
 float wl=(.012+.075*sq(noise(dir*4.+k*5.+ws)))*step(.42,hk2)/max(w*R,.03)*.8;
 float lip=(1.-smoothstep(wl*.55,wl+.02,t+(noise(p*40.)-.5)*.12*big))*mid*step(.001,wl)*(.25+.75*here);
 col=mix(col,mal(f,mix(.90,.76,nearSign),.34)*(.85+.3*noise(p*55.)),lip*.9);
 float hair=(1.-smoothstep(0.,max(.06,px/max(w*R,.03)*.6),abs(t-wl-.07)))*smoothstep(.42,.68,noise(dir*5.+k*9.+ws));
 col=mix(col,mal(f,.18,.8),hair*.7*big);
 // needles modulate the matter itself, strong in the pale beds
 float nk=1.;
 col*=1.+((.72+.52*needle)-1.)*nk*mid*(1.-.6*lip)*(1.-.35*tiny)*(1.-.45*honey*calm);
 // ── the field: the same growth, broad and quiet — scalloped fronts, never parallel planks ──
 // lobes bulge outward and meet in inward cusps; two sizes of them, and they die out along the way
 float nl1=floor(3.+R*7.);
 float sc1=pow(abs(sin(ang*nl1*.5+noise(dir*2.+ws+2.)*3.4)),.55)-.68;
 float sc2=pow(abs(sin(ang*nl1*1.7+noise(dir*3.3+ws+5.)*5.)),.6)-.65;
 float y=max(rr-R*(1.+.22*(noise(dir*1.7+ws)-.5))+(noise(pf*2.3+ws)-.5)*.11,0.);
 float quiet=smoothstep(.07,.17,gd);
 float yf=max(y-(.075*sc1+.022*sc2*smoothstep(.4,.65,noise(dir*1.9+ws+y*3.)))*quiet*smoothstep(.0,.08,y),0.);
 float yy=yf*8.2+(noise(vec2(yf*6.5,ws+6.))-.5)*4.2+(noise(dir*2.5+ws+4.)-.5)*.7; // very unequal
 float fk=floor(yy),ft=fract(yy);
 float edge_=smoothstep(.93,1.,ft);
 float lv=mix(h11(fk*4.7+ws)-.5,h11((fk+1.)*4.7+ws)-.5,edge_);
 float bandL=lv*(f0==4?1.25:1.);
 float cloud=fbm(pf*3.1+uSeed*2.,4)-.5;
 float fL=.475+bandL*.21*quiet*(.3+.7*mid)+(wshade-.5)*.055+cloud*.16+(noise(p*9.+uSeed*3.)-.5)*.05;
 if(f0==0)fL=.665+bandL*.25*quiet*(.35+.65*mid)+(wshade-.5)*.05+cloud*.17+(noise(p*9.+uSeed*3.)-.5)*.06;
 // far from its eye a needle splits: the silk stays fine
 float ff=noise3(vec3(dir*K*2.4+ws*3.,rr*3.)),ff2=noise3(vec3(dir*K*3.9+ws,rr*5.));
 float fine=smoothstep(.34,.70,ff*.6+ff2*.4);
 vec3 field=mal(f0,fL,1.04);
 field=mix(field,mal(f0,fL+.11,.86),smoothstep(.55,.95,fine)*mix(.34,.20,honey)*mid);
 field=mix(field,mal(f0,fL-.11,1.0),smoothstep(.45,.10,fine)*mix(.38,.16,honey)*mid);

 // packets of thin beds inside some of the broad ones
 float tl_=noise(vec2(yy*7.+noise(dir*5.+ws)*1.2,ws+11.));
 float pack=step(.5,h11(fk*2.9+ws+5.))*quiet;
 field=mix(field,mal(f0,fL-.15,1.08),smoothstep(.40,.28,tl_)*.62*pack*big);
 field=mix(field,mal(f0,fL+.14,.8),smoothstep(.62,.74,tl_)*.5*pack*big);
 // the crisp lines between beds: chalk and deep, broken along the way, of unequal weight
 float lw=max(.035+.11*sq(noise(dir*3.+fk*3.1+ws)),px*5.);
 float run=smoothstep(.30,.52,noise(dir*3.7+fk*1.9+ws+y*4.));
 float chalk=(1.-smoothstep(lw*.6,lw,ft+(noise(p*44.)-.5)*.07))*step(mix(.52,.30,honey),h11(fk*9.1+ws))*run*quiet*mid;
 float dk=(1.-smoothstep(lw*.5,lw*.95,abs(ft-.90+(noise(p*51.)-.5)*.06)))*step(mix(.55,.35,honey),h11(fk*6.3+ws+1.))*run*quiet*mid;
 field=mix(field,mal(f0,mix(.80,.96,honey),.45),chalk*.85);
 field=mix(field,mal(f0,mix(.22,.34,honey),1.05),dk*mix(.7,.92,honey));
 col=mix(col,field,calm);
 // two growths meet: a thin dark suture
 float sut=(1.-smoothstep(0.,.045,s2-sm+(fib2-.5)*.05))*step(1.5,uData[0].x)*calm*big*(1.-nearSign);
 col=mix(col,mal(f0,.24,.9),sut*mix(.8,.45,calm));
 // the outermost lip around the whole eye
 float ow=(1.-mid)*.5*px/max(R,.2);float olip=(1.-smoothstep(.012+ow,.034+ow,abs(x-1.012)+(noise(p*31.+uSeed)-.5)*.018))*mix(.7,1.,mid)*(.35+.65*smoothstep(.3,.6,noise(dir*3.+ws+8.)))*(.023/(.023+ow))*mix(.75,1.,mid);
 col=mix(col,mal(f0,mix(.88,.70,nearSign),.42)*(.88+.24*needle),olip*.9);
 col=mix(col,mal(f0,.22,.9),(1.-smoothstep(.0,.04,abs(x-1.065)))*mix(.5,.8,big)*(1.-nearSign));
 col*=1.+(noise(p*48.+uSeed*9.)-.5)*.22*big+(noise(p*21.+uSeed*4.)-.5)*.10*mid;
 float silk=mix((.35+.70*needle)*(1.-.6*lip),.36+.20*fine,calm);
 float glint=0.,openr=0.,open_=0.;
 // h: hand polish over a botryoidal mass; each eye its own swelling, soft beds worn lower
 float h=.235*dome;
 h+=.062*(1.-sq(min(sm,1.)))*smoothstep(0.,.22,d);
 h+=.010*(1.-smoothstep(.93,1.02,own))*smoothstep(0.,.12,d)*(1.-nearSign);
 h-=.016*(1.-smoothstep(0.,.24,s2-sm))*step(1.5,uData[0].x)*smoothstep(.95,1.1,own);
 h+=(1.-calm)*mid*(-.0042*even_-.0028*hair-.0022*(1.-needle)+.0020*lip);
 // soft beds worn lower: a step at each front, and the chalk lines a little hollow
 h+=calm*mid*(1.-nearSign)*(.0075*bandL*quiet-.0006*(1.-fine)-.0028*chalk-.0018*dk);
 h-=.0035*(1.-smoothstep(0.,.035,abs(x-1.065)))*big*(1.-nearSign)+.004*sut;
 h+=(noise(p*5.+uSeed*2.)-.5)*.007*(1.-nearSign*.7)+(noise(p*31.+uSeed)-.5)*.0006*big;
 {float free_=(1.-nearSign)*mid;
  vec2 ta=h22(vec2(fk*1.7+3.,ws))-.5,tb=h22(vec2((fk+1.)*1.7+3.,ws))-.5;
  vec2 te=h22(vec2(k*2.3+float(id)*11.,ws+1.))-.5;
  h+=free_*.014*mix(dot(te,pf-E.xy),dot(mix(ta,tb,edge_),pf)*.8,calm);
  float saw=mix(t-smoothstep(.88,1.,t),ft-edge_,calm);
  h+=free_*mix(.0045,.0030,calm)*saw;
  vec2 cell=calm>.5?vec2(fk,floor(ang*(R*8.+3.))):vec2(k+20.+float(id)*13.,floor(ang*7.));
  if(h21(cell+ws)<.085)glint=.02+.98*h21(cell*3.1+ws+5.);
  glint*=free_;}
 // ── three kinds of centre, of very unequal footprint: a drusy cavity, a solid button, a crescent of fibres ──
 {int kind=(id+int(uSeed))%3;bool third_=uEmo>2&&id==int(uData[6].x+.5);
  if(third_)kind=0;
  int fc=third_?f2:f0;float free_=mix(.9,1.,mid)*(1.-nearSign);float ch_=third_?.90:1.;
  if(kind==0){
   float u=s+(noise(dir*3.+ws)-.5)*.15+(noise(dir*9.+ws)-.5)*.05;
   float cav=(1.-smoothstep(.25,.28,u))*free_,wall=(1.-smoothstep(.015,.055,abs(u-.29)))*free_,crust=(1.-smoothstep(.015,.04,abs(u-.355)))*free_;
   vec4 v=druse(p*(uPx<110.?13.:21.)+uSeed);vec2 tl=vec2(h11(v.w*57.),h11(v.w*131.))-.5;float ed=smoothstep(0.,.11,v.z);
   vec3 cc=mal(fc,min(.30+.44*v.w*v.w+dot(v.xy,tl)*.45,.70),.95*ch_);cc=mix(mal(fc,.14,1.),cc,ed);cc=mix(mal(fc,.36,.95*ch_),cc,mid);
   col=mix(col,mal(fc,.82,.5),crust*.8);col=mix(col,mal(fc,.17,.9),wall*.92);col=mix(col,cc,cav);
   h+=crust*.004-wall*.004+cav*(-.020+dot(v.xy,tl)/20.+ed*.009);
   openr=max(openr,cav);silk*=1.-cav;glint*=1.-cav;
   glint=mix(glint,.02+.98*v.w,cav*step(.45,h11(v.w*7.))*ed);}
  else if(kind==1){
   vec2 q=rel-vec2(cos(ws),sin(ws))*R*.05;float u=length(q*vec2(1.,1.18))/R+(noise(q*14.+ws)-.5)*.07;
   float bt=(1.-smoothstep(.33,.35,u))*free_;
   float rn=u*13.+noise(q*9.+ws)*1.3;float ri=floor(rn),rt=fract(rn);
   vec3 bc=mal(f0,mix(.34,.86,h11(ri*3.7+ws))+(noise(p*46.)-.5)*.08,.82);
   bc=mix(mal(f0,.20,.9),bc,smoothstep(.04,.17,rt));bc=mix(mal(f0,u<.17?.30:.74,.85),bc,mid);
   col=mix(col,bc,bt);col=mix(col,mal(f0,.19,.9),(1.-smoothstep(.008,.03,abs(u-.36)))*free_);
   h+=bt*(.014*sqrt(sat(1.-sq(u/.35)))-.0025*(1.-smoothstep(.0,.2,rt)));silk*=1.-.7*bt;glint*=1.-bt;}
  else{
   vec2 o_=vec2(cos(ws*1.7),sin(ws*1.7));vec2 q=rel/R-o_*.10;float u=length(q);vec2 q2=q-o_*.17;
   float cres=(1.-smoothstep(.36,.39,u+(noise(q*9.+ws)-.5)*.07))*smoothstep(.24,.28,length(q2))*free_;
   float a2=atan(q2.y,q2.x);float fb=noise(vec2(a2*11.,u*3.+ws));
   col=mix(col,mal(f0,mix(.80,mix(.45,.94,smoothstep(.30,.72,fb)),mid),.6),cres);
   float hole=(1.-smoothstep(.22,.25,length(q2)+(noise(q*7.)-.5)*.05))*(1.-smoothstep(.34,.40,u))*free_;
   col=mix(col,mal(f0,.24+.10*noise(p*40.),1.05),hole*.9);
   h+=cres*(.005+(fb-.5)*.006)-hole*.005;}}
 // pits opened by the polish: two tight clusters of unequal hollows, shaded as hollows
 {vec2 c1=(h22(vec2(uSeed,3.))-.5)*uHalf*1.25,c2=(h22(vec2(uSeed,9.))-.5)*uHalf*1.5;
  float clus=max(1.-smoothstep(.10,.30,length(p-c1)),1.-smoothstep(.06,.20,length(p-c2)))*mid*(1.-smoothstep(.0,.5,nearSign));
  vec2 vq=warpP(p)*11.+uSeed*7.;vec4 vh=voro(vq);float hr=.14+.30*vh.w*vh.w;
  float rr_=(vh.x+(noise(p*47.)-.5)*.20)/hr;
  float on=step(.42,vh.z)*step(.25,clus);
  float hole=on*(1.-smoothstep(.86,1.04,rr_));
  float upper=clamp((voro(vq+vec2(-.62,.78)*.09).x-vh.x)/.09,-1.,1.); // >0: going up-left leaves the centre
  h-=hole*.020*(1.-sq(min(rr_,1.)));
  col=mix(col,mal(f0,mix(.24,.48,sat(.5-upper)*smoothstep(.35,.9,rr_)),.95),hole*.92);
  col=mix(col,mal(f0,.86,.45),on*smoothstep(.95,1.05,rr_)*(1.-smoothstep(1.12,1.30,rr_))*sat(-upper)*.7);
  open_=max(open_,hole);glint*=1.-hole;}
 // ── one healed fracture: a jagged seam of later chalk, a dark lip on one side, a hair of a step ──
 {float fade=crackFade(p);float away=smoothstep(.05,.11,gd)*mid*smoothstep(.0,.35,fade);float cw=(.008+.022*sq(noise(p*4.2+uSeed*6.)))*mix(1.5,1.,big)*.42*fade;
  float af=fd+(noise(p*47.+uSeed)-.5)*.008;
  float fill=(1.-smoothstep(cw*.5,cw+.001,abs(af)))*away;
  float lipd=max(1.-smoothstep(.003,.010,abs(af+cw+.003)),.8*(1.-smoothstep(.002,.006,abs(af-cw-.002)))*smoothstep(.35,.6,noise(p*13.)))*away*smoothstep(.1,.7,fade);
  col=mix(col,mal(f0,mix(.80,.92,honey)-.20*noise(p*19.)-.20*smoothstep(.55,.75,noise(p*41.+uSeed)),.34),fill*.9);
  col=mix(col,mal(f0,.17,.85),lipd*.9);
  h+=away*fade*(.006*smoothstep(-.004,.004,af)-.003)-.006*lipd-.002*fill*noise(p*60.);}
 // ── worn chips on the outline: rough, pale, faceted, falling to the edge ──
 float ch=chipD(p)+(noise(p*19.+uSeed)-.5)*.02;
 float chip=(1.-smoothstep(.033,.040,ch))*smoothstep(30.,70.,uPx);
 if(chip>0.){vec4 cv=voro(p*15.+uSeed*3.);vec2 tl=h22(cv.zw*91.)-.5;
  vec3 raw=mal(f0,.34+.48*cv.z*cv.z+(noise(p*70.)-.5)*.30+smoothstep(.0,.12,cv.y)*.06,.72);
  col=mix(col,raw,chip*.92);float brk=(1.-smoothstep(.004,.011,abs(ch-.037)))*smoothstep(30.,70.,uPx);col=mix(col,mal(f0,.20,.8),brk*.7);h-=.004*brk;
  h+=chip*(-.45*max(.035-ch,0.)+dot(tl,fract(p*15.)-.5)*.010+(noise(p*40.+uSeed)-.5)*.005);
  open_=max(open_,chip*.8);glint*=1.-chip;}
 silk*=(1.-open_)*(1.-openr);
 // ── the sign, cut by hand: matter taken away, the floor deeper and rougher ──
 vec2 g=glyphAt(p);float gw=uGw*mix(mix(1.06,1.42,tiny),1.10,1.-smoothstep(34.,80.,uPx))*(1.+(noise(p*11.+uSeed)-.5)*.22);
 float list_=1.-step(72.,uPx);
 // a lip worked by a point: it wavers, and here and there a flake has left with the tool
 float gx=g.x+(noise(p*30.+uSeed)-.5)*.10*gw*(1.-list_)+(noise(p*60.)-.5)*.006*big;
 gx-=smoothstep(.76,.86,noise(p*14.+uSeed*5.))*gw*.26*big;
 float cut=1.-smoothstep(gw*1.02,gw*1.16,gx);
 if(cut>0.){vec4 cv=voro(p*55.+uSeed);vec2 tl=h22(cv.zw*73.)-.5;
  h-=.060*(1.-smoothstep(gw*.50,gw*1.18,gx));
  h+=cut*(1.-list_)*(dot(tl,fract(p*55.)-.5)*.005+(cv.z-.5)*.0025);
  // >0: the wall on the lamp's side, in its own shade. <0: the wall that faces the lamp
  float toward=clamp((glyphAt(p+vec2(-.62,.78)*gw*.45).x-g.x)/(gw*.45),-1.,1.);
  float side=smoothstep(.24,.58,gx/gw);
  // the floor is this very bed, freshly broken: the same hue and needles, only deeper
  vec3 lb=toLab(col);float L0=lb.x;
  lb.x=max(L0-mix(.17,.37,tiny)+(cv.z-.5)*.07-.02*smoothstep(.0,.08,.08-cv.y),.13);
  lb.yz*=mix(1.,lb.x/max(L0,.2),.35);
  lb.x=max(lb.x-.11*side*smoothstep(-.1,.7,toward),.10);
  vec3 cutc=fromLab(lb);
  float lit=side*smoothstep(-.10,.45,-toward)*smoothstep(.22,.44,noise(p*19.+uSeed));
  cutc=mix(cutc,mal(f0,max(mix(.74,.68,tiny),L0+.12),f0==4?.6:.55),lit*(.85+.3*cv.z)*mix(1.,.6,tiny));
  float edgeLit=(f0>=3?1.:0.)*(1.-smoothstep(.10,.24,abs(gx/gw-.93)))*smoothstep(-.05,.40,-toward)*smoothstep(.30,.48,noise(p*23.+uSeed*2.))*smoothstep(90.,170.,uPx);
  cutc=mix(cutc,mal(f0,.87,f0==4?.5:.45),edgeLit*.9);
  col=mix(col,cutc,sat(cut*1.3));open_=max(open_,cut*.85);silk*=1.-.8*cut;glint*=1.-cut;}
 // small: the lit lip of the far wall, the one light line that says the dark shape was cut
 {float sm_=1.-smoothstep(56.,110.,uPx);if(sm_>0.){
  float far_=sat((g.x-glyphAt(p+vec2(-.62,.78)*px*.9).x)/(px*.6));
  float wide=min(gw*.09+px*.43,gw); // the dark cut is 2.2 gw across
  float ring=smoothstep(gw*1.0,gw*1.12,gx)*(1.-smoothstep(gw*1.06+wide-px*.2,gw*1.06+wide+px*.2,gx));
  float pale=f0==0?.665+.125*(.35+.65*mid):.475+.105*(.3+.7*mid);
  col=mix(col,mal(f0,pale,f0==4?.6:.7),ring*far_*.36*sm_);}}
 // a dark rind where the hand never reached: the rim
 col*=mix(.62,1.,smoothstep(0.,.055+.03*noise(p*9.),d));
 float rough=mix(.50-.17*clamp(silk,0.,1.1),.88,max(open_,openr*.8));
 b.h=h;b.albedo=col;b.rough=rough;b.m=vec3(phase,sat(sm*.25),glint);}`

const LIGHT = `vec3 light(Surf s){
 vec3 L=keyDir();
 Pbr q=pbrDefaults();q.f0=.035;q.coat=.02*(1.-smoothstep(.5,.8,s.rough));q.envGain=.14;
 vec3 c=pbr(s,q);
 // silk: a bundle lights when its own lie faces the lamp; the needles never move
 float cut=smoothstep(.55,.8,s.rough);
 float a=s.m.x*6.2832+uTilt.x*3.6+uTilt.y*2.9;
 float w=pow(max(.5+.5*cos(a),0.),2.2);
 float silk=clamp((.50-s.rough)/.17,0.,1.1)*(1.-cut);
 c*=1.+silk*(w*1.05-.30);
 c+=(s.albedo*1.0+.035)*silk*silk*pow(w,3.)*.30;
 // crystal faces and mica points: each one fires at its own lean
 float g=s.m.z;
 if(g>.01){float gl=pow(.5+.5*cos(g*61.+uTilt.x*5.5+uTilt.y*4.1),14.);
  float am=mix(.55,1.,cut); // a whole segment of a bed answers more gently than a crystal face
  c*=mix(1.,.72+.8*pow(.5+.5*cos(g*37.+uTilt.x*3.+uTilt.y*2.2),2.),am*mix(.45,1.,cut));
  // a bed segment never lights as a plain slab: only some of its fibres answer, and its ends fade into the bed
  float fib=mix(smoothstep(.46,.74,noise(s.p*47.+uSeed*2.)*.6+noise(s.p*109.+uSeed)*.4)*.75,1.,cut);
  c+=gl*fib*s.albedo*.9*am*smoothstep(30.,100.,uPx);}
 // the hand polish: a low satin answer and small hard glints, only where the fixed relief turns to the lamp
 float nh=max(dot(s.n,normalize(L+s.v)),0.);
 float br=noise(s.p*23.+uSeed),br2=noise(s.p*61.+uSeed*3.);
 c+=vec3(1.,.95,.86)*pow(nh,55.)*.09*smoothstep(.30,.80,br)*(1.-cut);
 c+=vec3(1.,.97,.92)*pow(nh,150.)*.95*smoothstep(.62,.70,br2)*smoothstep(.34,.52,br)*(1.-cut)*smoothstep(70.,150.,uPx);
 return c;}`

const GROUND = `float cutIn(vec2 q){return min(inside(q),chipD(q));}
vec4 ground(vec2 p,float d){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.45)*.13;
 float far=smoothstep(-.24,.20,inside(p-off)),near=smoothstep(-.07,.07,cutIn(p-off*.40)),con=smoothstep(-.016,.018,cutIn(p-off*.07));
 float a=sat(far*.15+near*.20+con*.44)*mix(1.,1.7,uNight);
 return vec4(mix(vec3(.060,.040,.022),vec3(0),uNight)*a,a)*.6;}`

export const malachite: StoneConcept = {
  id: "malachite",
  glyph: { margin: MARGIN, max: 0.5 },
  glyphFor,
  data,
  shaders: { common: COMMON, edge: EDGE, bake: BAKE, light: LIGHT, ground: GROUND },
}

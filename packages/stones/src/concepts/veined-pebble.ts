/**
 * Veined river pebble, for an ordinary moment with only bright feelings: one
 * quartz vein, or two that cross beside the sign. Emotion 1 is the rock, 2 the
 * stain in the quartz, 3 one crystal pocket on the lode.
 *
 * The veins are planes through the stone. The layout is the large view's at
 * every size; in a list a vein is only never thinner than the eye can see.
 */
import { remember } from "../cache"
import { shapeField } from "../fields"
import { placedPoint, placeGlyph } from "../glyph-layout"
import { hypot, sineHash } from "../math"
import type { GlyphPlacementOptions, Intensity, LayoutContext, LayoutInput, Point, StoneConcept, Vec4 } from "../types"

const DEGREES = Math.PI / 180
/** How far up the dome a unit of membrane reaches; the shader uses the same. */
const DEPTH_SCALE = 0.55

type Point3 = [number, number, number]

/** A vein as planned: heading in degrees, half width, how much it branches. */
interface VeinPlan {
  a: number
  w: number
  br: number
}

/** A vein as placed: the plane n·p = c. */
interface Vein {
  n: Point3
  c: number
  w: number
  br: number
  /** How much face is left beyond it; negative when it barely shows. */
  room: number
}

interface Attempt {
  options: GlyphPlacementOptions
  /** The drawing as points on the dome. */
  sign: Point3[]
  ends: Point[]
}

interface Layout {
  options: GlyphPlacementOptions
  face: Array<[number, number, number, number]>
  ends: Point[]
  veins: Vein[]
  density: number
}

const dot = (n: Point3, q: readonly number[]) => n[0] * q[0] + n[1] * q[1] + n[2] * q[2]

/** The main vein may pass anywhere around the sign; the others cross it at their own angle. */
function plan(size: Intensity, seed: number): VeinPlan[] {
  const heading = sineHash(seed, 1) * 360
  const turn = sineHash(seed, 2) < 0.5 ? -1 : 1
  const x = (k: number) => sineHash(seed, 20 + k)
  if (size === "small") return [{ a: heading, w: 0.036, br: x(0) < 0.35 ? 0.3 : 0 }]
  if (size === "medium") {
    return [
      { a: heading, w: 0.052, br: 0.32 },
      { a: heading + turn * (48 + 40 * x(1)), w: 0.028, br: 0 },
    ]
  }
  return [
    { a: heading, w: 0.1, br: 0.42 },
    { a: heading + turn * (52 + 34 * x(1)), w: 0.047, br: 0.3 },
  ]
}

function computeLayout(input: LayoutInput): Layout {
  const { size, seed, glyph } = input
  const field = shapeField(size, input.polarity)
  const veins = plan(size, seed)
  const density = glyph ? glyph.density : 0
  const duo = input.emotions.length > 1

  const domeAt = (x: number, y: number) => {
    const column = Math.max(0, Math.min(255, Math.floor((x + 1.6) / 0.0125)))
    const row = Math.max(0, Math.min(255, Math.floor((y + 1.6) / 0.0125)))
    return Math.sqrt(Math.max(0, field.membrane[row * 256 + column]))
  }
  const face: Layout["face"] = []
  for (let x = -1; x <= 1; x += 0.045) {
    for (let y = -1; y <= 1; y += 0.045) {
      if (field.at(x, y) > 0.012) face.push([x, y, DEPTH_SCALE * domeAt(x, y), field.at(x, y)])
    }
  }
  const onDome = (x: number, y: number): Point3 => [x, y, DEPTH_SCALE * domeAt(x, y)]

  // The sign is pushed away from where the veins lean.
  const attempt = (maxScale: number, push: number, turn: number): Attempt => {
    let mx = 0
    let my = 0
    for (const vein of veins.slice(0, duo ? 1 : 2)) {
      const a = (vein.a + turn) * DEGREES
      mx += Math.cos(a) * vein.w
      my += Math.sin(a) * vein.w
    }
    const length = hypot(mx, my) || 1
    const options: GlyphPlacementOptions = {
      margin: 0.17 - 0.03 * density,
      max: maxScale,
      zone: { c: [field.centre[0] - (mx / length) * push, field.centre[1] - (my / length) * push] },
    }
    const sign: Point3[] = []
    const ends: Point[] = []
    if (!glyph) return { options, sign, ends }
    const placement = placeGlyph(glyph, size, input.polarity, options)
    for (const stroke of glyph.strokes) {
      // The whole strokes, not only their points: an arrow has very few.
      let last: Point | null = null
      for (let i = 0; i < stroke.length; i++) {
        const p = placedPoint(placement, stroke[i])
        if (!last) {
          sign.push(onDome(p[0], p[1]))
          last = p
          continue
        }
        const step = hypot(p[0] - last[0], p[1] - last[1])
        if (step < 0.045 && i < stroke.length - 1) continue
        const pieces = Math.max(1, Math.ceil(step / 0.055))
        for (let k = 1; k <= pieces; k++) {
          sign.push(onDome(last[0] + ((p[0] - last[0]) * k) / pieces, last[1] + ((p[1] - last[1]) * k) / pieces))
        }
        last = p
      }
      if (stroke.length > 1) {
        const a = stroke[0]
        const b = stroke[stroke.length - 1]
        if (hypot(a[0] - b[0], a[1] - b[1]) > 4) ends.push(placedPoint(placement, a), placedPoint(placement, b))
      }
    }
    return { options, sign, ends }
  }

  // Places every vein, the main one scaled by `widen`, keeping each clear of the sign.
  const place = (tried: Attempt, widen: number, turn: number): Vein[] =>
    veins.map((planned, k) => {
      const main = k === 0
      const w = duo && main ? planned.w * widen : planned.w
      let best: Omit<Vein, "br"> | null = null
      const nudges = duo && main ? [0, 14, -14, 28, -28, 45, -45] : [0, 12, -12, 24, -24, 38, -38, 55, -55, 75, -75]
      for (const nudge of nudges) {
        const a = (planned.a + turn + nudge) * DEGREES
        const nz = -[0.5, 0.28, 0.2][k] * (0.4 + 1.1 * sineHash(seed, 5 + k))
        const length = hypot(Math.cos(a), Math.sin(a), nz)
        const n: Point3 = [Math.cos(a) / length, Math.sin(a) / length, nz / length]
        let signReach = -9
        for (const q of tried.sign) signReach = Math.max(signReach, dot(n, q))
        if (!tried.sign.length) signReach = 0.25
        let faceReach = -9
        for (const q of face) {
          if (!main || q[3] > (size === "large" ? 0.15 : size === "medium" ? 0.08 : 0.05)) faceReach = Math.max(faceReach, dot(n, q))
        }
        // Nearest the sign the vein may run.
        const near = signReach + w + (main ? (duo ? 0.085 : 0.11) : 0.085)
        const visible = Math.min(2 * w, 0.22)
        const room = faceReach - (near - w) - visible - (main ? 0.1 : 0.06) - Math.abs(nudge) * 0.0006
        const slack = Math.max(0, faceReach - near - w - 0.12)
        const c = near + slack * (duo && main ? 0.1 : sineHash(seed, 30 + k) * (k === 2 ? 0.8 : 0.45))
        if (!best || room > best.room) best = { room, n, c, w }
        if (room > 0) break
      }
      if (!best) throw new Error("stones: no seat for a vein")
      return { ...best, br: planned.br }
    })

  // The younger vein is aimed at a point of the lode well inside the face, and clears the sign.
  const cross = (placed: Vein[], tried: Attempt, w: number) => {
    const main = placed[0]
    const heading = Math.atan2(main.n[1], main.n[0])
    const lode = face.filter((q) => q[3] > 0.15 && Math.abs(dot(main.n, q) - main.c) < Math.max(0.02, main.w * 0.45))
    if (!lode.length) return
    const wanted = veins[1].a - veins[0].a
    const base = Math.abs(wanted)
    const sign = Math.sign(wanted)
    let best: { score: number; n: Point3; c: number } | null = null
    for (const nudge of [0, -12, 12, -24, 24]) {
      for (const flip of [1, -1]) {
        const a = heading + flip * sign * (base + nudge) * DEGREES
        const nz = -0.26 * (0.4 + 1.1 * sineHash(seed, 6))
        const length = hypot(Math.cos(a), Math.sin(a), nz)
        const n: Point3 = [Math.cos(a) / length, Math.sin(a) / length, nz / length]
        const signDepths = tried.sign.map((q) => dot(n, q))
        for (let i = 0; i < lode.length; i += 2) {
          const q = lode[i]
          const c = dot(n, q)
          let clearance = 9
          for (const depth of signDepths) clearance = Math.min(clearance, Math.abs(depth - c))
          if (clearance < w + 0.075) continue
          let shown = 0
          for (const f of face) {
            if (f[3] > 0.07 && Math.abs(dot(n, f) - c) < w) shown++
          }
          const score =
            Math.min(q[3], 0.3) * 3 +
            Math.min((shown * 0.045 * 0.045) / (2 * w), 1.4) +
            Math.min(clearance, 0.22) -
            Math.abs(nudge) * 0.004 +
            sineHash(seed, 50 + (i % 7)) * 0.12
          if (!best || score > best.score) best = { score, n, c }
        }
      }
    }
    if (best) placed[1] = { ...placed[1], n: best.n, c: best.c, room: 1 }
  }

  // Share of the face the veins cover.
  const coverage = (placed: Vein[]) => {
    let hit = 0
    for (const q of face) {
      for (const vein of placed) {
        if (Math.abs(dot(vein.n, q) - vein.c) < vein.w) {
          hit++
          break
        }
      }
    }
    return hit / face.length
  }

  // Try smaller signs and turned veins until both read.
  let best: { quality: number; tried: Attempt; placed: Vein[]; bad: number } | null = null
  const firstScale = (size === "large" ? 0.39 : size === "small" ? 0.45 : 0.46) + 0.07 * density
  const scales = duo ? [0.45, 0.4, 0.35, 0.31] : [firstScale, firstScale - 0.05, firstScale - 0.09]
  for (const scale of scales) {
    for (const turn of duo ? [0, 40, -40, 90, -90, 150] : [0]) {
      const push = duo ? 0.17 : size === "medium" ? 0.13 : size === "large" ? 0.19 : 0.13
      const tried = attempt(scale + (duo ? 0.04 * density : 0), push, turn)
      const placeAt = (widen: number) => {
        const placed = place(tried, widen, turn)
        if (placed.length > 1) cross(placed, tried, placed[1].w)
        return placed
      }
      let placed: Vein[]
      if (duo) {
        let low = 0.6
        let high = 7
        for (let i = 0; i < 9; i++) {
          const middle = (low + high) / 2
          if (coverage(placeAt(middle)) < 0.2) low = middle
          else high = middle
        }
        placed = placeAt(low)
      } else {
        placed = placeAt(1)
      }
      const covered = coverage(placed)
      const bad = Math.max(0, -placed[0].room) * 3 + Math.max(0, 0.18 - covered) * (duo ? 4 : 0)
      const quality = -bad + scale * 0.25 - Math.abs(turn) * 0.0002
      if (!best || quality > best.quality) best = { quality, tried, placed, bad }
      if (bad < 0.01) break
    }
    if (best && best.bad < 0.01) break
  }
  if (!best) throw new Error("stones: no layout for the veins")
  return { options: best.tried.options, face, ends: best.tried.ends, veins: best.placed, density }
}

const layouts = new Map<string, Layout>()

function layout(input: LayoutInput): Layout {
  const key = [input.size, input.polarity, input.seed, input.glyph?.key, input.emotions.length > 1].join()
  return remember(layouts, key, 64, () => computeLayout(input))
}

/** uData: each vein's plane and looks, where the pocket sits, then the free stroke ends. */
function data(context: LayoutContext): Vec4[] {
  const { face, veins, ends, density } = layout(context)
  const { seed, px } = context
  const out: Vec4[] = []
  veins.forEach((vein, k) => {
    out.push([...vein.n, vein.c], [vein.w, sineHash(seed, 9 + k) * 40, vein.br, (sineHash(seed, 13 + k) - 0.5) * 0.6])
  })
  while (out.length < 8) out.push([0, 0, 0, 0])
  out.push([veins.length, density, 0, 0])

  // Where the pocket sits on the lode (also where the glint rests): well inside the face, clear of the sign.
  const main = veins[0]
  const n = main.n
  const length = hypot(n[0], n[1]) || 1
  const tangent: Point = [n[1] / length, -n[0] / length]
  const onLode = face.map((q) => ({ q, s: dot(n, q) - main.c })).filter((entry) => Math.abs(entry.s - main.w * 0.35) < 0.04)
  const deepest = onLode.length ? Math.max(...onLode.map((entry) => entry.q[3])) : 0
  const good = onLode
    .filter((entry) => entry.q[3] > Math.min(0.2, deepest * 0.85))
    .map((entry) => entry.q[0] * tangent[0] + entry.q[1] * tangent[1])
    .sort((a, b) => a - b)
  out.push([good.length ? good[Math.floor(good.length * (0.25 + 0.5 * sineHash(seed, 41)))] : 0, 0, 0, 0])

  const free = ends
    .filter((e, i) => ends.every((g, j) => i === j || hypot(e[0] - g[0], e[1] - g[1]) > 0.02))
    .slice(0, 40)
  for (let i = 0; i < free.length; i += 2) out.push([...free[i], ...(free[i + 1] ?? [9, 9])])

  // A vein is never thinner than a list can show.
  if (px >= 60) return out
  const count = out[8][0]
  return out.map((row, i): Vec4 => (i % 2 && i < 2 * count ? [Math.max(row[0], 1.9 / px), row[1], row[2], row[3]] : row))
}

const COMMON = `#define ZS 0.55
vec3 tc(vec3 c,float L,float k){vec3 a=toLab(c);float C=length(a.yz);return fromLab(vec3(L,a.yz*min(k,.135/max(C,.001))));}
float greyness(vec3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
// the value at which a hue is still itself as a stained quartz (amber is light, garnet-quartz is not)
float stoneL(vec3 c){vec3 k=toLab(c);float h=atan(k.z,k.y);
 if(greyness(c)>.5)return .50;
 if(h>.9&&h<1.7)return .76;            // citrine
 if(h>=0.&&h<=.9)return .54;           // carnelian
 if(h>1.7)return .68;                  // prase
 if(h<-1.35)return .66;                // blue quartz
 if(h<-.75)return .57;                 // amethyst
 return .70;}                          // rose quartz
`

const BAKE = `
float endDist(vec2 p){float m=9.;for(int i=10+uFrom;i<32;i++){if(i>=uDataN)break;m=min(m,min(length(p-uData[i].xy),length(p-uData[i].zw)));}return m;}
void veinAt(int k,vec3 Q,out float s,out float t,out float w){vec4 A=uData[2*k],B=uData[2*k+1];
 s=dot(A.xyz,Q)-A.w;vec3 T=normalize(cross(A.xyz,vec3(0,0,1)));t=dot(Q,T);
 float sw=noise(vec2(t*2.3+B.y,B.y*.7)),sw2=noise(vec2(t*7.+B.y*2.,3.1));
 float var=uEmo>1&&k==0?.55:1.;
 w=B.x*(1.+var*(-.50+.95*sw+.34*(sw2-.5)));
 s+=(noise(vec2(t*3.7+B.y,9.))-.5)*min(B.x,.05)*.9;}
void bake(vec2 p,float d,float dome,inout Bake b){
 float so=uSeed*.173,aa=uAA*.9+.0018;
 bool tiny=uPx<60.;float lod=smoothstep(40.,110.,uPx);
 float h=.50*dome;
 h+=(noise(p*1.35+so)-.5)*.11*smoothstep(0.,.6,dome)+(noise(p*3.1+so*2.)-.5)*.022*dome;
 vec3 P=vec3(p,ZS*dome);
 vec3 Q=P+vec3(noise3(P*2.4+so)-.5,noise3(P*2.4+so+7.)-.5,noise3(P*2.4+so+13.)-.5)*.080
          +vec3(noise3(P*8.+so)-.5,noise3(P*8.+so+5.)-.5,noise3(P*8.+so+9.)-.5)*.030*lod;
 float n2=noise(p*31.+so),n3=noise(p*78.+so),n4=noise(p*150.+so);
 int nv=int(uData[8].x);
 // the grain that the eye will also find inside the edges of the quartz
 vec4 gA=voro(p*13.+so*3.+vec2(n2,n3)*.55),gB=voro(p*29.+so+vec2(n3,n4)*.7),gC=voro(p*61.+so*2.);
 float patch_=noise(p*2.6+so*5.);                      // coarse here, fine there
 // ── veins: the younger one faults the older
 float cov=0.,U=0.,T=0.,W=1.,halo=9.,side=0.,edge=9.,sm=9.,tm=0.,wm=1.;
 float s1=-1.,t1,w1;if(nv>1)veinAt(1,Q,s1,t1,w1);
 for(int k=uFrom;k<3;k++){if(k>=nv)break;float s,t,w;
  vec3 Qk=Q;if(k==0&&nv>1){vec4 A=uData[0];Qk+=A.xyz*(.055*smoothstep(-.004,.004,s1));}
  veinAt(k,Qk,s,t,w);
  float rag=((noise(vec2(t*19.+float(k)*9.,sign(s)*3.+so))-.5)*.34+(noise(vec2(t*55.,sign(s)*7.+so))-.5)*.20)*min(w,.06)*lod
    +((gB.z-.5)*.016+(gC.z-.5)*.008)*lod             // the wall runs grain by grain
    +((noise(vec2(t*6.5+float(k)*5.,sign(s)*3.+so))-.5)*.95+(noise(vec2(t*15.,sign(s)+so))-.5)*.45)*min(w,.09)*(1.-lod);
  float e=abs(s)-w+rag;
  if(k==0){sm=s;tm=t;wm=w;}
  float br=uData[2*k+1].z,t0=uData[2*k+1].w;
  if(br>0.){float tt=t-t0;if(tt>0.){float off=br*tt*(1.-.45*tt)+(noise(vec2(t*6.,so))-.5)*.035;
     float wb=min(w,.08)*.46*smoothstep(.85,.1,tt)*smoothstep(0.,.05,tt);float sb=s-off;float eb=abs(sb)-wb+rag*.7;
     if(eb<e&&wb>.003){e=eb;s=sb;w=max(wb,.004);}}
    float tb=t0-.22-t;if(tb>0.&&k==0){float off=br*.8*tb;float wb=min(w,.08)*.30*smoothstep(.5,.05,tb)*smoothstep(0.,.05,tb);float sb=s-off;float eb=abs(sb)-wb+rag*.6;
     if(eb<e&&wb>.003){e=eb;s=sb;w=max(wb,.004);}}}
  float c=smoothstep(aa,-aa,e);
  if(c>.01&&c>=cov*.6){cov=max(cov,c);U=clamp(s/max(w,.003),-1.,1.);T=t+float(k)*3.7;W=w;side=float(k);edge=e;}
  halo=min(halo,e);
 }
 // gash veinlets: short en-echelon lenses splintering off the lode, on the side away from the sign
 if(uSize==2&&!tiny){float s,t,w;veinAt(0,Q,s,t,w);
  for(int i=uFrom;i<5;i++){float fi=float(i);float tc0=uData[9].x+(fi-2.)*.20+(h11(so+fi)-.5)*.12;float s0=w+.040+.040*h11(so*2.+fi);
   vec2 r=rot(.55)*vec2(t-tc0,s-s0);float L=.07+.07*h11(so+fi*3.);
   float e=abs(r.y+(noise(vec2(r.x*20.,fi))-.5)*.014)-.012*sqrt(sat(1.-sq(r.x/L)));if(abs(r.x)>L)e=1.;
   float c=smoothstep(aa,-aa,e);if(c>cov){cov=c;U=clamp(r.y/.013,-1.,1.);T=t*2.+fi;W=.012;edge=e;}halo=min(halo,e);}}
 // ── the host rock: a greywacke, grains of several sizes
 float g=greyness(PRI(0));
 float m1=fbm(p*1.7+so*3.,4),m2=fbm(p*5.2+so,4);
 float L0=.505,K=.90;
 float hue=atan(toLab(PRI(0)).z,toLab(PRI(0)).y);
 float joy=smoothstep(.55,.8,hue)*(1.-smoothstep(1.35,1.6,hue))*(1.-g);
 float anger=(1.-smoothstep(.5,.72,hue))*smoothstep(.15,.3,hue)*(1.-g);
 L0+=joy*.135-anger*.03-g*.01;K+=joy*.14+anger*.50;
 if(tiny)L0+=.05*(1.-joy);
 K*=.42;   // a grey rock that leans toward its feeling: sand, pink sandstone, green slate
 vec3 base=tc(PRI(0),L0+.095*(m1-.5),K),deep=tc(SHA(0),L0-.12,K),pale=tc(SEC(0),L0+.14,K*.7);
 if(g>.01){base=mix(base,fromLab(vec3(L0-.02+.09*(m1-.5),.006,.010)),g);deep=mix(deep,fromLab(vec3(L0-.15,.000,-.008)),g);pale=mix(pale,fromLab(vec3(L0+.15,.006,.018)),g);}
 if(joy>0.){vec3 k=toLab(base);k.yz=rot(-.10*joy)*k.yz;base=fromLab(k);k=toLab(deep);k.yz=rot(-.10*joy)*k.yz;deep=fromLab(k);k=toLab(pale);k.yz=rot(-.10*joy)*k.yz;pale=fromLab(k);}
 float pink=smoothstep(-.75,-.45,hue)*(1.-smoothstep(-.05,.30,hue))*(1.-g);   // pride: from plum to pink sandstone
 if(pink>0.){vec3 k=toLab(base);k.x+=.07*pink;k.yz=rot(-.62*pink)*k.yz;base=fromLab(k);k=toLab(deep);k.x+=.05*pink;k.yz=rot(-.62*pink)*k.yz;deep=fromLab(k);k=toLab(pale);k.x+=.04*pink;k.yz=rot(-.62*pink)*k.yz;pale=fromLab(k);}
 vec3 a=mixLab(base,deep,smoothstep(.44,.70,m2)*.75);
 vec3 ash=mixLab(tc(PRI(0),L0+.05,.25),fromLab(vec3(L0+.05,.004,.014)),(1.-joy)*.7);
 // large clasts, scattered in patches
 float cl=step(.76,gA.z)*smoothstep(.015,.07,gA.y)*smoothstep(.35,.62,patch_)*lod;
 vec3 clC=gA.w<.35?deep*.82:gA.w<.7?mixLab(ash,pale,.5):mixLab(a,pale,.6);
 a=mix(a,clC*(.92+.16*n3),cl*.50*(1.-.45*joy));
 a=mix(a,fromLab(vec3(.36,.008,.030)),joy*step(.70,gB.w)*smoothstep(.34,.14,gB.x+(n3-.5)*.3)*.75*lod);
 // medium sand
 float spD=step(.76,gB.z)*smoothstep(.40,.18,gB.x+(n3-.5)*.3),spL=step(.80,gB.w)*smoothstep(.36,.14,gB.x+(n4-.5)*.3)*(1.-spD);
 a=mix(a,deep*.55,spD*.6*lod);a=mix(a,ash*1.12,spL*.65*lod*(1.-.4*joy));
 // silt
 a*=1.+((gC.z-.5)*.20*step(.45,gC.w)+(n2-.5)*.10+(n3-.5)*.17+(n4-.5)*.15)*lod*(1.3-.6*patch_);
 float bd=noise(vec2(dot(Q,normalize(vec3(.3,.9,.4)))*9.+so,so));a=mixLab(a,pale,smoothstep(.55,.85,bd)*.20*lod);
 float grainH=((n3-.5)*.0036+(n4-.5)*.0022+(n2-.5)*.0026-spD*.0034+spL*.0022+cl*(gA.w-.4)*.0050)*lod;h+=grainH;
 vec4 v3=voro(p*11.+so*5.);float pit=step(.93,v3.z)*smoothstep(.16,.03,v3.x)*lod;h-=pit*.008;a*=1.-pit*.3;
 // the rock is silicified beside the vein: a soft, broken breath, no line
 a=mix(a,pale,smoothstep(.07,.0,halo)*(1.-cov)*(uEmo>1?.10:.22)*smoothstep(.3,.7,noise(p*9.+so)));
 // selvage: the rock is altered against the quartz, a broken dark seam at the wall
 float sel=smoothstep(.024,.003,halo)*(1.-cov);a=mix(a,deep*.66,sel*.62*smoothstep(.28,.62,noise(p*13.+so*4.)));
 float rough=.86-.06*m1;
 float facet=0.,qz=0.,third=0.;float k0=side;
 // the resistant vein stands a little proud of the worn face, with a soft shoulder (same height field, same light)
 float lift=(uEmo>1?.014:.018)*smoothstep(.040,-.035,halo)*min(1.,.45+W*8.);
 h+=lift;
 if(cov>0.){
  float au=abs(U);
  vec2 cq=vec2(T*(W>.07?13.:22.)+U*1.3+(noise(vec2(T*9.,U*2.))-.5)*1.2,U*clamp(W*17.,1.2,3.2)+(noise(vec2(T*14.,3.))-.5)*.9);
  vec4 cr=voro(cq+so),cr2=voro(p*19.+so*7.+vec2(n2,n3));
  facet=fract(cr.z*7.13+cr.w*3.7)*.96+.02;
  float clear=smoothstep(.45,.80,noise(vec2(T*4.+so,U*1.4))*.65+cr.w*.5-.08);
  float milk=fbm(vec2(T*10.,U*clamp(W*20.,1.4,4.))+so,4);
  // what the quartz is made of: milk alone, or stained by the second emotion
  vec3 white=vec3(.80,.775,.71),body=vec3(.47,.465,.44),glass=mixLab(a,vec3(.28,.29,.30),.55);
  if(uEmo>1){float L=stoneL(PRI(1));float gr=greyness(PRI(1));
    white=tc(PRI(1),L+.13,.85);body=tc(PRI(1),L-.02,1.9);glass=tc(PRI(1),L-.19,1.9);
    if(gr>.01){white=mix(white,fromLab(vec3(.69,.004,.012)),gr);body=mix(body,fromLab(vec3(.50,.006,.014)),gr);glass=mix(glass,fromLab(vec3(.33,.008,.012)),gr);}}
  vec3 q=mix(body,white,smoothstep(.42,.70,milk+(cr.z-.5)*.40));
  q=mix(q,glass,clear*.82);
  // things seen at depth: milky clouds and dark hollows behind the face
  float deepm=fbm(vec2(T*17.,U*3.4)+so*5.+vec2(cr2.z*.8),3);q=mix(q,white*1.08,smoothstep(.54,.74,deepm)*.55);
  q=mix(q,glass*.72,smoothstep(.48,.28,deepm)*.55);
  q*=1.-.14*smoothstep(.07,.0,cr.y)*lod*smoothstep(.3,.6,cr.z);      // some grain boundaries
  float fx=abs(fract(T*4.3+(noise(vec2(T*3.,U*1.7+so))-.5)*1.6)-.5);q=mix(q,white*1.1,smoothstep(.030,.0,fx)*.40*lod*step(.45,noise(vec2(T*6.,so))));
  q*=.93+.14*n3;
  // walls: a milky rim (r2)
  if(uEmo<2)q=mix(q,white,smoothstep(.55,.95,au)*.40);
  // the stain never reaches the heart: a ragged core of paler quartz
  if(uEmo>1){float cu=abs(U+(noise(vec2(T*6.,so+4.))-.5)*.75+(noise(vec2(T*21.,U*2.+so))-.5)*.35);
    float core=smoothstep(.44,.20,cu+(cr.z-.5)*.30)*(k0>.5?0.:1.)*(W>.03?1.:.5);
    q=mix(q,mix(white,vec3(.80,.775,.72),.62)*(.86+.2*milk),core*.82);}
  float rust=smoothstep(.58,.76,noise(vec2(T*8.+so*3.,U*3.)))*smoothstep(.45,.95,au)*lod;
  q=mix(q,vec3(.30,.16,.055),rust*.40*(uEmo>1?.3:1.));
  if(W>.06){float med=smoothstep(.13,.02,abs(U+(noise(vec2(T*13.,so))-.5)*.55))*smoothstep(.40,.68,noise(vec2(T*4.,so*2.)));
    q=mix(q,mix(a,glass,.5),med*.65);}
  // translucency: toward its walls the quartz thins and the grain of the rock shows through it
  float thin=smoothstep(.20,1.,au+(gB.z-.5)*.55+(noise(p*14.+so)-.5)*.5);
  vec3 under=a*1.55+q*.18;
  q=mix(q,uEmo>1?mix(under,glass*.9,.55):under,thin*.66*lod);
  q=mix(q,a*1.3,(spD*.45+cl*.18)*smoothstep(.3,.9,au)*lod);          // grains caught in the wall
  float qh=(cr.z-.5)*.0022*lod*(1.-thin)+((n3-.5)*.0016+(n4-.5)*.001)*lod-smoothstep(.05,.0,cr.y)*.0012*lod;
  if(tiny){float tc_=smoothstep(.62,.08,abs(U+(noise(vec2(T*6.5,so+4.))-.5)*1.3))*smoothstep(.30,.65,noise(vec2(T*4.3,so+8.)));
    q=uEmo>1?mix(body,white,.25+.60*tc_):white*.82;
    if(uEmo>1){float cu=abs(U+(noise(vec2(T*6.,so+4.))-.5)*.75);float core=smoothstep(.62,.20,cu)*(k0>.5?0.:1.);q=mix(q,mix(white,vec3(.80,.775,.72),.72),core*.85);}q=mix(q,a,.08);clear=0.;}
  h+=qh*cov-grainH*cov*.45;
  a=mix(a,q,cov*(tiny?1.:.97));
  rough=mix(rough,mix(.38,.14,clear),cov*(1.-.6*thin));
  qz=cov*(.55+.45*clear)*(1.-.4*thin);
 }
 // ── third emotion: ONE pocket of crystals opened on the lode, on the side away from the sign
 if(uEmo>2){
  float R=max(.112,5.2/uPx);
  vec2 r=vec2((tm-uData[9].x)/1.55,sm-wm*.35);
  float sc=tiny?7.:19.;
  vec4 cz=voro(vec2(tm*.85,sm*1.2)*sc+so*6.+(vec2(n2,n3)-.5)*.25);
  float e3=length(r)-R+(noise(vec2(tm*11.+so,sm*11.))-.5)*R*.85*(tiny?.4:1.)+(tiny?0.:(cz.z-.5)*.032);
  third=smoothstep(aa,-aa,e3);
  a*=1.-(tiny?.55:.62)*smoothstep(tiny?.6/uPx*2.:.040,.0,e3)*(1.-third);          // the dark lip of the cavity
  if(third>0.){
   vec3 c3=PRI(2);
   float dark=(uEmo>1&&stoneL(PRI(1))>.62)?1.:0.;
   float L=(dark>.5?.43:.66)+(fract(cz.z*5.7)-.5)*(tiny?0.:.46);
   vec3 m3=tc(c3,L,2.3);
   if(greyness(c3)>.5)m3=fromLab(vec3((dark>.5?.28:.84)+(cz.z-.5)*.20,.002,.006));
   float gap=smoothstep(.13,.01,cz.y)*lod;
   m3*=1.-.62*gap;
   m3=mix(m3,vec3(.82,.81,.77),smoothstep(.62,.9,fract(cz.w*4.3))*smoothstep(-R*.35,-R*.8,e3+R*.2)*.0+step(.84,fract(cz.w*4.3))*.45*lod);
   m3*=1.-.60*smoothstep(-.045,-.004,e3)*sat(.5+r.y/R)*lod;                // shadowed rim: it sits in a hollow
   a=mix(a,m3,third);rough=mix(rough,.22+.3*gap,third);facet=mix(facet,fract(cz.w*9.1)*.96+.02,step(.5,third));
   h+=third*(-.022+(.55-min(cz.x,.55))*.060*lod-gap*.009);}
 }
 float mica=0.;if(cov<.01&&lod>.5){vec4 mv=voro(p*38.+so*13.);if(mv.z>.90&&mv.x<.20)mica=fract(mv.w*5.)*.9+.05;}
 // ── the sign, cut with a graver
 vec2 gl=glyphAt(p);float e=endDist(p);
 float dn=uData[8].y;
 float w=uGw*mix(1.55,1.18,dn)*(.86+.28*noise(vec2(gl.y*17.,so)));
 w*=mix(.42,1.,smoothstep(0.,.14-.05*dn,e));
 w=mix(uGw*mix(1.36,.76,dn),w,lod);
 float dd=gl.x+((noise(p*52.+so)-.5)*.12-smoothstep(.72,.90,noise(p*21.+so*3.))*.20)*w*lod;
 float c=sat(1.-dd/w);
 float cut=smoothstep(0.,.10,c);
 float depth=w*1.75*smoothstep(0.,.48,c)*(.9+.2*noise(vec2(gl.y*29.,so+2.)));
 h-=depth;
 vec3 floorC=mix(tc(SHA(0),mix(.175,.27,joy),1.0),tc(deep,L0-.30,.9),.25);
 floorC=mix(floorC,fromLab(vec3(.165,.000,-.006)),g);
 vec2 eg=vec2(glyphAt(p+vec2(.006,0)).x-glyphAt(p-vec2(.006,0)).x,glyphAt(p+vec2(0,.006)).x-glyphAt(p-vec2(0,.006)).x);
 float far=dot(eg/max(length(eg),1e-5),vec2(.55,-.83));
 vec3 wallC=mix(a*.55,floorC,.45);
 vec3 farC=mix(tc(PRI(0),L0+.12,K),pale,.10);farC=mix(farC,fromLab(vec3(L0+.16,.004,.012)),g);
 wallC=mix(wallC,farC*(.82+.36*n3),smoothstep(-.05,.55,far));
 vec3 cutC=mix(wallC,floorC*(.9+.2*n4),smoothstep(.34,.60,c));
 a=mix(a,cutC,cut*smoothstep(.0,.16,c));
 if(tiny)a=mix(a,floorC*.55,smoothstep(.02,.45,c)*.94);
 rough=mix(rough,.95,cut);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=vec3(qz*(1.-third),cov>0.||third>0.?facet:mica,cut>0.?cut:-third);
}`

const LIGHT = `
float softShadow(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=7;i++){float t=.085*float(i)/7.;o=max(o,(H(p+dir*t)-(h+t)-.0012)/(t+.006));}return 1.-sat(o*2.0);}
vec3 pbrFlat(Surf s,Pbr q){vec3 L=keyDir(),N=s.n,Hh=normalize(L+s.v);float nl=dot(N,L),nv=max(N.z,.03);
 vec3 key=vec3(1.,.95,.875)*1.18;vec3 amb=mix(mix(paper()*.26,vec3(.05,.047,.05),uNight),mix(vec3(.40,.42,.47),vec3(.15,.16,.20),uNight),N.y*.35+.5+.15*N.z);
 vec3 c=s.albedo*(key*max(nl,0.)*mix(1.,.72,uNight)+amb*s.ao);
 float a=max(s.rough,.04);c+=key*ggx(max(dot(N,Hh),0.),a)*fres(dot(s.v,Hh),q.f0)*max(nl,0.)*.55*smoothstep(.10,.38,a);
 return c+env(reflect(-s.v,N),a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);}
vec3 light(Surf s){Pbr q=pbrDefaults();
 float qz=sat(s.m.x),cut=sat(s.m.z),third=sat(-s.m.z);
 q.envGain=mix(.5,.95,sat(qz*1.4));q.f0=mix(.03,.048,qz);
 vec3 c=pbrFlat(s,q);
 vec3 L=keyDir(),Hh=normalize(L+vec3(0,0,1));
 float wall=dot(s.n.xy,normalize(L.xy));
 c*=1.+cut*clamp(wall*1.15,-.66,.55);
 float lit=softShadow(s.p,s.h,L);
 c*=1.-(1.-lit)*.50;
 c*=mix(1.,.80,sq(1.-s.dome));
 // nothing travels: every crystal of the lode keeps its place and its own angle, and wakes when it meets the lamp
 float lean=smoothstep(0.,.8,length(uTilt)),fq=s.m.y;
 float bed=noise(s.p*5.5+uSeed*3.)+.35*(noise(s.p*17.+uSeed)-.5);   // neighbours share roughly the same angle
 float ang=fract(fq*9.13)*6.2832+bed*1.6;
 float wake=.5+.5*cos(ang+dot(uTilt,vec2(1.6,1.2)));
 float band=pow(wake,5.),wide=smoothstep(.15,.95,wake);
 vec3 tint=s.albedo/max(max(s.albedo.r,max(s.albedo.g,s.albedo.b)),.04);
 vec3 gc=mix(vec3(1.,.97,.93),tint,.20);
 float big=smoothstep(40.,120.,uPx);
 if(qz>.01){
  float far=sat(.45-dot(s.p/uHalf,normalize(L.xy))*.7);
  c+=s.albedo*qz*(.09+.28*far+.26*wide)*mix(1.,.65,uNight);
  float f=s.m.y;vec2 dir=vec2(cos(f*39.7),sin(f*39.7))*(.12+.55*fract(f*13.7));
  vec3 nf=normalize(s.n+vec3(dir,0));float gl=pow(max(dot(nf,Hh),0.),55.);
  c+=gc*gl*qz*smoothstep(.45,.8,fract(f*5.31))*1.8*big;
  c*=1.-qz*(1.-wide)*(.18+.20*lean);
  c=mix(c,mix(gc,tint,.10)*(1.05+.6*smoothstep(.35,.9,fract(f*7.7))),sat(qz*band*(.42+.24*lean))*mix(1.,.6,1.-big));
  c+=tint*qz*wide*lean*.14;
 }else if(third>.3){
  float f=s.m.y;vec2 dir=vec2(cos(f*39.7),sin(f*39.7))*(.15+.6*fract(f*13.7));
  vec3 nf=normalize(s.n+vec3(dir,0));
  c+=s.albedo*(.18+1.6*pow(max(dot(nf,Hh),0.),14.)+.6*band)*third;
  c+=gc*pow(max(dot(nf,Hh),0.),70.)*.8*third*big;
 }else if(cut<.01){
  c*=1.+clamp(dot(s.n.xy,uTilt)*1.7,-.42,.65);   // the worn face turns with the hand
  if(s.m.y>.02){float f=s.m.y;vec2 dir=vec2(cos(f*47.),sin(f*47.))*(.15+.6*fract(f*17.));
   c+=gc*(pow(max(dot(normalize(s.n+vec3(dir,0)),Hh),0.),120.)*1.3+pow(max(0.,cos(fract(f*5.3)*6.2832+dot(uTilt,vec2(4.2,3.1)))),20.)*.20);}
 }
 // list sizes: a darker floor and the far lip catching the lamp, so a bare cut holds next to gilded ones
 float few=1.-smoothstep(48.,110.,uPx);
 if(few>.01&&uGlyph>.5){vec2 Ld=normalize(L.xy);float w=uGw*1.55;float lip=(1.-smoothstep(w*.55,w*1.15,glyphAt(s.p+Ld*w*1.05).x))*(1.-sat(cut*1.6));
  c*=1.-.55*few*cut;c=mixLab(c,sqrt(max(s.albedo,vec3(.02)))*mix(1.02,.86,uNight),lip*few*.72);}
 return c;}`

const GROUND = `vec4 ground(vec2 p,float d){if(d>uAA*2.)return vec4(0);return groundShadow(p,.12,vec3(0),0.);}`

export const veinedPebble: StoneConcept = {
  id: "veined-pebble",
  glyphFor: (input) => (input.glyph ? layout(input).options : {}),
  data,
  shaders: { common: COMMON, bake: BAKE, light: LIGHT, ground: GROUND },
}

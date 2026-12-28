/**
 * Calcite onyx, for a good moment with mixed feelings: two emotions laid side by
 * side as beds, a crystal nest seated clear of the sign, and a deep groove.
 */
import { shapeField } from "../fields"
import { placedPoint, placeGlyph } from "../glyph-layout"
import { hypot, sineHash } from "../math"
import type { Sign } from "../sign"
import type { GlyphPlacementOptions, LayoutContext, LayoutInput, Point, ShapeField, StoneConcept, Vec4 } from "../types"

const PLACEMENT = { margin: 0.16, max: 0.54 }

/** In a list the drawing takes more of the stone. */
function placementAt(px: number): { margin: number; max: number } {
  if (px < 30) return { margin: 0.12, max: 0.68 }
  if (px < 60) return { margin: 0.135, max: 0.64 }
  return PLACEMENT
}

/** The sheet of the second emotion passes beside the sign: low right, low left or high right. */
function frame(input: LayoutInput) {
  const field = shapeField(input.size, input.polarity)
  const centre = field.centre
  const base = [-38, -142, -58, -20][Math.floor(sineHash(input.seed, 1) * 4)] + (sineHash(input.seed, 2) - 0.5) * 16
  const angle = (base * Math.PI) / 180
  const normal: Point = [Math.cos(angle), Math.sin(angle)]
  const large = input.size === "large"
  const three = input.emotions.length > 2
  const shift = large ? (input.px < 40 ? 0.13 : 0.19) : input.size === "medium" ? 0.11 : 0.06
  const placement = placementAt(input.px)
  const options: GlyphPlacementOptions = {
    margin: placement.margin,
    max: large && !(input.px < 30) ? (input.px < 60 ? 0.53 : 0.47) : placement.max,
    zone: { c: [centre[0] - normal[0] * shift, centre[1] - normal[1] * shift] },
  }
  return { field, centre, normal, large, three, options }
}

/** The placed drawing, sampled finely along every stroke. */
function signPoints(input: LayoutInput, glyph: Sign, options: GlyphPlacementOptions): Point[] {
  const placement = placeGlyph(glyph, input.size, input.polarity, { ...PLACEMENT, ...options })
  const out: Point[] = []
  for (const stroke of glyph.strokes) {
    let a = placedPoint(placement, stroke[0])
    out.push(a)
    for (let i = 1; i < stroke.length; i++) {
      const b = placedPoint(placement, stroke[i])
      const steps = Math.ceil(hypot(b[0] - a[0], b[1] - a[1]) / 0.025) || 1
      for (let k = 1; k <= steps; k++) out.push([a[0] + ((b[0] - a[0]) * k) / steps, a[1] + ((b[1] - a[1]) * k) / steps])
      a = b
    }
  }
  return out
}

/**
 * The nest never touches the sign: the nearest free seat inside the stone, and a
 * smaller nest only if there is none.
 */
function clearNest(
  input: LayoutInput,
  glyph: Sign,
  field: ShapeField,
  options: GlyphPlacementOptions,
  seat: Point,
  radius: number,
): [Point, number] {
  const sign = signPoints(input, glyph, options)
  const gap = (q: Point) => {
    let nearest = 1e9
    for (const p of sign) nearest = Math.min(nearest, hypot(q[0] - p[0], q[1] - p[1]))
    return nearest
  }
  if (gap(seat) >= 1.3 * radius + 3 * 0.027) return [seat, radius]

  let fallback: { shortfall: number; at: Point; radius: number } | null = null
  for (const scale of [1, 0.92, 0.84, 0.75]) {
    const r = radius * scale
    const needed = 1.3 * r + 3 * 0.027
    const depth = r * (input.size === "large" ? 0.5 : 0.62)
    let best: Point | null = null
    let bestDistance = 1e9
    for (let x = -1; x <= 1.001; x += 0.025) {
      for (let y = -1; y <= 1.001; y += 0.025) {
        if (field.at(x, y) < depth) continue
        const free = gap([x, y])
        const distance = hypot(x - seat[0], y - seat[1])
        if (free >= needed) {
          if (distance < bestDistance) {
            bestDistance = distance
            best = [x, y]
          }
        } else if (scale === 0.75 && (!fallback || free - needed > fallback.shortfall)) {
          fallback = { shortfall: free - needed, at: [x, y], radius: r }
        }
      }
    }
    if (best) return [best, r]
  }
  return fallback
    ? [fallback.at, Math.max(radius * 0.6, fallback.radius + fallback.shortfall / 1.3)]
    : [seat, radius * 0.75]
}

/** uData: the sheet (normal, offset, width), the nest (seat, radius), the centre, then the nest's crystals. */
function data(context: LayoutContext): Vec4[] {
  const { field, centre, normal, large, three, options } = frame(context)
  const { glyph, px, seed, size } = context
  const tangent: Point = [-normal[1], normal[0]]
  let reach = 0
  for (const q of field.points) reach = Math.max(reach, (q[0] - centre[0]) * normal[0] + (q[1] - centre[1]) * normal[1])

  let offset = reach * 0.6
  if (glyph) {
    const placed = placeGlyph(glyph, size, context.polarity, { ...PLACEMENT, ...options })
    offset =
      (placed.c[0] - centre[0]) * normal[0] +
      (placed.c[1] - centre[1]) * normal[1] +
      0.82 * hypot(placed.ex * normal[0], placed.ey * normal[1]) +
      (large ? 0.19 : 0.11)
  }
  offset = Math.min(Math.max(offset, reach * (large ? 0.56 : 0.52)), reach - (large ? 0.2 : 0.13))

  const width = large ? 0.165 : size === "medium" ? 0.135 : 0.05
  const nest = (large || three) && !(px < 30)
  let radius = (large ? (three ? 0.27 : 0.245) : size === "medium" ? 0.175 : 0.15) * (px < 40 ? 0.82 : 1)
  const side = (sineHash(seed, 5) < 0.5 ? -1 : 1) * (0.24 + 0.2 * Math.abs(sineHash(seed, 5) - 0.5))
  let seat: Point = [
    centre[0] + normal[0] * (offset + (large ? 0.05 : 0.01)) + tangent[0] * side,
    centre[1] + normal[1] * (offset + (large ? 0.05 : 0.01)) + tangent[1] * side,
  ]
  // Pull the seat inward until there is stone around it.
  for (let i = 0; i < 14 && field.at(seat[0], seat[1]) < radius * (large ? 0.55 : 0.7); i++) {
    seat = [seat[0] + (centre[0] - seat[0]) * 0.035, seat[1] + (centre[1] - seat[1]) * 0.035]
  }
  if (nest && glyph) [seat, radius] = clearNest(context, glyph, field, options, seat, radius)

  const out: Vec4[] = [
    [normal[0], normal[1], offset, width],
    [seat[0], seat[1], radius, nest ? 1 : 0],
    [centre[0], centre[1], 0, 0],
  ]
  if (!nest) return out

  const crystals = large ? 10 : size === "medium" ? 9 : 8
  const outer = Math.round(crystals * 0.7)
  const lean = Math.atan2(tangent[1], tangent[0])
  for (let i = 0; i < crystals; i++) {
    const inner = i >= outer
    const q = lean + (inner ? (i - outer) * 2.3 + 1.1 : (i / outer) * 6.2832) + (sineHash(seed, 30 + i) - 0.5) * 0.6
    const ring = inner ? radius * (0.3 + 0.3 * sineHash(seed, 50 + i)) : radius * (1.0 + 0.1 * sineHash(seed, 60 + i))
    const x = seat[0] + Math.cos(q) * ring * 1.3 * Math.cos(lean) - Math.sin(q) * ring * 0.85 * Math.sin(lean)
    const y = seat[1] + Math.cos(q) * ring * 1.3 * Math.sin(lean) + Math.sin(q) * ring * 0.85 * Math.cos(lean)
    const heading = Math.atan2(seat[1] - y, seat[0] - x) + (sineHash(seed, 80 + i) - 0.5) * (inner ? 2.6 : 1.0)
    out.push([x, y, heading, radius * (inner ? 0.7 + 0.35 * sineHash(seed, 90 + i) : 0.72 + 0.62 * sineHash(seed, 90 + i))])
  }
  return out
}

const COMMON = `
vec3 tc(vec3 c,float L,float k){vec3 a=toLab(c);float C=length(a.yz);return fromLab(vec3(L,a.yz*min(k,.14/max(C,.001))));}
float greyness(vec3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
float hueOf(vec3 c){vec3 k=toLab(c);return atan(k.z,k.y);}
// the value at which each hue is still itself as a translucent calcite
float bodyL(vec3 c){float h=hueOf(c);if(greyness(c)>.5)return .57;
 if(h>.9&&h<1.7)return .66; if(h>=.3&&h<=.9)return .48; if(h>1.7)return .53;
 if(h>-.4&&h<.3)return .50; if(h<-1.35)return .51; return .49;}
vec3 calc(vec3 c,float L,float k){return mix(tc(c,L,k),fromLab(vec3(L,.002,.007)),greyness(c));}
// half width of the groove: a hand does not hold one width (same in the bake and the light)
float grooveW(vec2 p){return uGw*mix(mix(1.00,1.08,smoothstep(24.,34.,uPx)),1.30,smoothstep(60.,130.,uPx))*(1.+(noise(p*11.+uSeed)-.5)*.28*smoothstep(40.,110.,uPx));}
// distance to the sign, carried on past the glyph texture's box so that no soft fade draws the box
float signD(vec2 p){vec2 r=vec2(uGs*.99),pc=clamp(p,uGbox.xy-r,uGbox.xy+r);return uGlyph<.5?9.:glyphAt(pc).x+length(p-pc);}
// interlocking grains: xy = vector to the grain's centre, z = distance to its boundary, w = its own number
vec4 grain(vec2 x){vec2 n=floor(x),f=fract(x),mg=vec2(0),mr=vec2(0);float md=8.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(float(i),float(j)),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+uFrom;j<=2;j++)for(int i=-2+uFrom;i<=2;i++){vec2 g=mg+vec2(float(i),float(j)),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return vec4(mr,b,h21(n+mg+17.3));}
`

const EDGE = `float edgeOf(vec2 p,float d){if(d>.09)return d;float so=uSeed*.37;
 float nick=smoothstep(.66,.84,noise(p*4.6+so))*.034+smoothstep(.70,.82,noise(p*15.+so*2.))*.008;
 return d-nick-noise(p*41.+so)*.0025;}`

const BAKE = `
void bake(vec2 p,float d,float dome,inout Bake b){
 float so=uSeed*.173,aa=uAA*.9+.0016;
 bool tiny=uPx<60.;float lod=smoothstep(40.,120.,uPx);
 float de=edgeOf(p,d);
 float n2=noise(p*34.+so),n3=noise(p*83.+so),n4=noise(p*157.+so);
 vec2 n=uData[0].xy,T=vec2(-n.y,n.x),C=uData[2].xy;float off=uData[0].z,wd=uData[0].w;
 vec3 c1=PRI(0),c2=uEmo>1?PRI(1):PRI(0);
 float L0=bodyL(c1);
 // ── the crystals of the stone: coarse (0.09) and fine (0.03), sutured into one another
 vec2 jg=vec2(noise(p*24.+so),noise(p*24.+so+9.))-.5,jf=vec2(n3,noise(p*83.+so+5.))-.5;
 float SA=11.,SB=32.;
 vec4 gA=grain(p*SA+so*3.+jg*.55+jf*.12),gB=grain(p*SB+so+jg*.9+jf*.35);
 vec2 cA=gA.xy/SA,cB=gB.xy/SB;
 float hA=gA.w,hB=gB.w;
 // round the strokes only: the grains come closer to their local mean, none is lost
 float calm=uGlyph>.5?1.-smoothstep(uGw*1.8,uGw*6.5,signD(p)):0.;
 float ev_=1.-.62*calm;
 // ── growth: a few broad skins on one gentle axis, each grain taking its bed a little differently
 float sp0=dot(p-C,n),tp=dot(p-C,T);
 float bend=(noise(vec2(tp*1.5+so,.5))-.5)*.36+(noise(vec2(tp*4.+so,3.5))-.5)*.05;
 float s=sp0+bend;
 float sG=s+(dot(cA,n)*.55+dot(cB,n)*.25)*ev_;
 float quiet=(uSize==0?.48:uSize==1?.80:1.05)*mix(.55,1.,smoothstep(.04,.24,signD(p)));
 float band=noise(vec2(sG*2.7+so*1.7,.3))-.5,fine=noise(vec2(sG*11.+so,7.7))-.5;
 float cloud=fbm(p*3.2+so*2.,4)-.5;
 float light_=smoothstep(.00,.14,band+cloud*.22),dark_=smoothstep(.02,-.14,band+cloud*.2);
 float L=L0+(light_*.19-dark_*.15+fine*.09)*quiet+cloud*.05;
 float K=1.55-light_*.75*quiet+dark_*.40*quiet;
 // every grain its own value: some are clear (deep), some milky
 // a calm, slightly paler field under the sign
 L=mix(L,max(L,L0+.06),1.-smoothstep(.04,.24,signD(p)));
 float gv=(hA-.5)*.052+(hB-.5)*.032;
 L+=gv*(.45+.55*lod)*ev_;K*=1.+(.5-hB)*.16*ev_;
 L+=(smoothstep(.07,.0,gA.z)*.035-smoothstep(.10,.0,gB.z)*.012)*lod*step(.45,noise(p*8.+so))*ev_;
 L+=((n3-.5)*.04+(n4-.5)*.04)*lod*ev_;
 // cleavage: in some grains two or three parallel steps, at that grain's own angle
 float ang=hA*23.;vec2 cd=vec2(cos(ang),sin(ang));
 float has=step(.55,fract(hA*5.7))*smoothstep(.02,.10,gA.z)*lod;
 float x=dot(-gA.xy,cd)*4.2+.5,st=clamp(floor(x),-1.,1.),edgeK=smoothstep(.13,.0,abs(fract(x)-.08))*step(abs(x-.5),1.5);
 L+=(edgeK*has*.10-smoothstep(.10,.0,abs(fract(x)-.93))*has*.05)*ev_;
 float h=.46*dome+(noise(p*1.5+so)-.5)*.075*smoothstep(0.,.5,dome)+(noise(p*4.2+so)-.5)*.016*dome;
 h+=((hA-.5)*.0036+(hB-.5)*.0022+st*.0022*has-smoothstep(.05,.0,gA.z)*.0010+(n3-.5)*.0016+(n4-.5)*.0009)*lod*(1.-.5*calm);
 float facet=fract(hA*7.31+step(.6,hB)*hB*3.17),rough=.62+(hB-.5)*.22,thinT=1.+dark_*.3-light_*.3,trans=0.;
 // ── second emotion: a sheet of clear calcite inside the stone; its edges are made of the host's own grains
 float wl=wd*(1.05+.55*noise(vec2(tp*2.6+so,2.)));
 float sB=s+dot(cB,n);
 float e=abs(sB-off)-wl+(hB-.5)*.075+(hA-.5)*.060;
 float sheet=smoothstep(.006,-.006,e);
 float u=sat(abs(s-off)/max(wl,.01));
 float L2=uEmo>1?bodyL(c2)+(abs(hueOf(c2)-hueOf(c1))<.3?-.13:.03):L0-.10;
 float k2=uEmo>1?1.8:1.8;
 // long clear crystals standing across the sheet
 vec4 pr=grain(vec2((tp+bend*.4)*17.,(s-off)*6.)+so*2.+jf*.4);
 float cl=noise(vec2((s-off)*9.+so,tp*4.));
 float qL=L2+(pr.w-.5)*.24+gv*.6+(L-L0)*.20+smoothstep(.55,.82,cl)*.13-smoothstep(.45,.2,cl)*.07+smoothstep(.55,1.,u)*.09+((n3-.5)*.06+(n4-.5)*.05)*lod+edgeK*has*.06;
 float qK=k2*(1.-smoothstep(.20,1.1,u)*.55)*(1.-smoothstep(.55,.82,cl)*.3);
 float al=sheet*(uSize==0&&uEmo<2?.55:uSize==0?.90:.95)*(1.-.25*smoothstep(.6,1.,u)*step(.5,fract(hB*3.3)));
 qL+=smoothstep(.055,.008,pr.z)*.17*lod-smoothstep(.10,.055,pr.z)*smoothstep(.0,.055,pr.z)*.07*lod-smoothstep(.55,.9,noise(vec2(tp*23.,(s-off)*5.+so)))*.07;
 qL=mix(qL,mix(L2,L,.45),calm*.30);al*=1.-.15*calm;
 vec3 a=mix(calc(c1,L,K),calc(c2,qL,qK),al);
 // the walls of the sheet: a broken skin of fine white crystals
 float skin=smoothstep(.022,.004,abs(e+(hB-.5)*.02))*smoothstep(.35,.62,noise(vec2(tp*7.+so,sign(s-off)*2.)))*(uSize==0?.3:1.);
 a=mix(a,mix(calc(c1,.86,.45),calc(c2,.86,.45),.5),skin*(.40+.30*hB)*(1.-.8*calm));
 rough=mix(rough,.34+.14*pr.w,al);thinT=mix(thinT,1.3,al);trans=al;
 facet=mix(facet,fract(.18+.37*step(.5,pr.w)+pr.w*.05),step(.5,al));   // two cleavage sets: the sheet answers the lamp as one crystal
 h+=((pr.w-.5)*.0030-smoothstep(.06,.0,pr.z)*.0012)*al*lod;
 vec3 pale=calc(c1,min(L0+.20,.86),.9),cream=mix(calc(c1,.88,.45),vec3(.78,.72,.60),.2);
 // ── a few healed fractures and pits: large and small, gathered in places
 float fr=dot(p-C,vec2(cos(so*3.),sin(so*3.)))-.22+(noise(p*4.+so)-.5)*.22+(noise(p*19.+so)-.5)*.045;
 float crack=smoothstep(.0050,.0,abs(fr))*smoothstep(.45,.66,noise(p*2.3+so*7.))*(uSize==0?.4:.85)*lod;
 crack*=1.-calm;a=mix(a,cream,crack*.6);h-=crack*.0022;
 float pz=smoothstep(.56,.74,noise(p*2.4+so*4.));
 vec4 pv=voro(p*21.+so*5.+jg*.5);
 float prad=.05+.22*sq(pv.w);
 float pit=step(.975-.20*pz,pv.z)*smoothstep(prad,prad*.4,pv.x+(n3-.5)*.12)*lod*(1.-calm);
 h-=pit*(.006+.010*pv.w);a=mix(a,a*.42,pit*.85);rough=mix(rough,.9,pit);
 // ── broken open on a vug of dogtooth calcite
 float vug=0.,cry=0.;
 if(uData[1].w>.5){
  float R=max(uData[1].z,5./uPx);vec2 r=p-uData[1].xy;vec2 rr=vec2(dot(r,T)/1.30,dot(r,n)/.86);
  vec4 jag=grain(p*27.+so*9.+jf*.4);
  float ev=length(rr)-R+(noise(p*6.+so)-.5)*R*.55+(noise(p*15.+so)-.5)*R*.22+(tiny?0.:(jag.w-.5)*.028);
  ev=max(ev,.035-de+(noise(p*11.+so)-.5)*.03);
  vug=smoothstep(aa,-aa,ev);
  // a thick broken lip, grain by grain
  float lip=smoothstep(.004,-.004,ev-.035-fract(jag.w*5.3)*.065)*(1.-vug);
  vec3 lc=calc(c1,L0+.04+(fract(jag.w*7.7)-.4)*.32+(n3-.5)*.12,1.15);
  a=mix(a,lc,lip);
  h+=lip*((fract(jag.w*3.9)-.5)*.026+smoothstep(.0,.3,jag.z)*.012-.020*smoothstep(.045,0.,ev));
  facet=mix(facet,fract(jag.w*11.),step(.5,lip));rough=mix(rough,.36,lip);
  if(vug>0.){
   vec3 c3=uEmo>2?PRI(2):c2;
   float floorH=h-.030-.080*smoothstep(0.,.05,-ev);
   // drusy lining: the body's own stone, in small teeth
   vec4 dr=grain(p*30.+so+jf*.3);
   float hh=floorH+min(dr.z,.35)*.050+(dr.w-.5)*.018;
   vec3 col=calc(c1,L0-.20+(dr.w-.5)*.22+min(dr.z,.3)*.25+(n3-.5)*.10,1.6);
   float fc=fract(dr.w*13.),shade=0.,rg=.45;
   for(int i=3+uFrom;i<19;i++){if(i>=uDataN)break;vec4 X=uData[i];vec2 q=p-X.xy;vec2 ax=vec2(cos(X.z),sin(X.z));
    float Ln=max(X.w,4./uPx),cu=dot(q,ax),v=dot(q,vec2(-ax.y,ax.x));
    float fi=float(i),W=Ln*(.25+.05*h11(fi+so))*min(1.,(1.-sat(cu/Ln))*1.25)*(.8+.2*sat(cu/Ln*4.));
    if(cu<-.06||cu>Ln+.04||abs(v)>W+.05)continue;
    float rv=(h11(fi*3.+so)-.5)*.7*W,H0=W*.95+.004;
    float tipS=(Ln-cu)*.55,vk=v*(.55+.25*h11(fi*5.));
    float f[6];f[0]=(W-v)*1.9;f[1]=(W+v)*1.9;f[2]=H0-(v-rv)*.55;f[3]=H0+(v-rv)*.20;f[4]=tipS-vk;f[5]=tipS+vk*.8;
    float m=9.,m2=9.;int id=0;
    for(int j=uFrom;j<6;j++){if(f[j]<m){m2=m;m=f[j];id=j;}else m2=min(m2,f[j]);}
    m=min(m,(cu+.035)*1.5);
    float sm=min(min(W-abs(v-.012),cu+.03),Ln-cu);
    shade=max(shade,smoothstep(-.040,.002,sm));
    if(m<=0.)continue;
    float z=floorH+.022+m+cu*(.08+.42*h11(fi+9.));
    if(z>hh){hh=z;cry=1.;
     float tu=sat(cu/Ln+(n2-.5)*.14);
     float g3=greyness(c3);
     vec3 rootC=calc(c1,L0-.06,1.5),midC=calc(c1,min(L0+.14,.80),1.0);
     vec3 tipC=uEmo<2?calc(c1,.86,.55):calc(c3,clamp(bodyL(c3)+.09,.58,.76),2.2);
     if(g3>.5&&uEmo>1)tipC=vec3(.70,.70,.68);
     col=mix(rootC,midC,smoothstep(.05,.45,tu));
     col=mix(col,tipC,smoothstep(uEmo>2?.24:.45,uEmo>2?.55:.85,tu));
     col*=.80+.40*h11(fi*7.+float(id)*1.7);
     col*=1.+(n3-.5)*.14+(noise(vec2(cu*55.+fi,v*9.))-.5)*.16*lod;
     col=mix(col,rootC*.6,smoothstep(.62,.82,noise(p*24.+so+fi))*.40);      // inclusions
     col=mix(col,cream,smoothstep(.0055,.0,m2-m)*.45*lod*step(.008,m));     // the arris
     col*=mix(.55,1.,smoothstep(0.,.016,m));
     fc=fract(h11(fi*5.+float(id)*.61+so)*7.);rg=.20;shade=0.;}
   }
   col*=1.-.50*shade;
   col*=mix(1.,.55,smoothstep(R*.45,0.,-ev)*(1.-cry*.6)*sat(.5+dot(r/R,vec2(-.55,.83))));    // the overhang's own shade
   a=mix(a,col,vug);h=mix(h,hh,vug);rough=mix(rough,rg,vug);facet=mix(facet,fc,step(.5,vug));
   thinT=mix(thinT,cry>.5?.8:.2,vug);
  }
 }
 // in a list the dark cut needs a field that stays light, more so on black paper
 if(uPx<60.){vec3 la=toLab(a);float fl=uNight>.5?.60:.53;if(la.x<fl)a=mix(a,fromLab(vec3(fl,la.yz)),calm*(1.-vug));}
 // ── worn rim
 float wear=smoothstep(.050,.004,de+(noise(p*23.+so)-.5)*.05)*(1.-vug);
 a=mix(a,pale*(.82+.36*hB),wear*smoothstep(.50,.72,noise(p*9.+so*3.))*.6);
 h+=wear*(hB-.5)*.014*lod;rough=mix(rough,.8,wear*.6);
 // at list sizes the beds quieten under the sign
 vec3 base=calc(c1,L0,1.55);
 a=mix(a,base,(1.-smoothstep(48.,120.,uPx))*.55*(1.-smoothstep(.06,.20,signD(p)))*(1.-vug));
 // ── the sign: a deep narrow groove, steep walls, a flat floor, clean lips
 float W=grooveW(p),cd_=sat((W-glyphAt(p).x)/(W*.62));
 h-=W*1.5*cd_*(1.-vug);
 b.h=h;b.albedo=a;b.rough=rough;
 // m.x: light through the matter (thin rim, grain by grain) · m.y: the face's own orientation · m.z: + groove, - vug
 float rim=smoothstep(.105,.0,de+(hB-.5)*.05+(hA-.5)*.04);
 float thin=sat((rim*(.55+.9*hA)+sq(1.-sat(dome*1.3))*.35+.03)*thinT*(.75+.5*hB)+trans*.06);
 b.m=vec3(thin,facet,vug>0.?-vug*(cry>.5?1.:.45):calm);
}`

const LIGHT = `
float softShadow(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=4;i++){float t=.09*float(i)/4.;o=max(o,(H(p+dir*t)-(h+t)-.0015)/(t+.008));}return 1.-sat(o*1.8);}
vec3 light(Surf s){vec3 L=keyDir(),N=s.n,Hh=normalize(L+s.v);float nl=dot(N,L),nv=max(N.z,.03);
 float thin=sat(s.m.x),calm=sat(s.m.z),vug=sat(-s.m.z),f=s.m.y;
 float W=grooveW(s.p),aw=uAA*.8,cut=uGlyph>.5?smoothstep(W+aw,W-aw,s.g.x)*(1.-step(.5,vug)):0.;
 float lit=softShadow(s.p,s.h,L);
 vec3 key=vec3(1.,.955,.88)*1.16;vec3 amb=mix(mix(paper()*.27,vec3(.05,.047,.05),uNight),mix(vec3(.40,.42,.47),vec3(.17,.18,.22),uNight),N.y*.35+.5+.15*N.z);
 float dif=max((nl+.10)/1.10,0.)*1.04;                                  // soft terminator: the light goes in before it comes back
 vec3 c=s.albedo*(key*dif*mix(.45,1.,lit)*mix(1.,.76,uNight)+amb*s.ao*.92);
 float a=max(s.rough,.06);
 c+=key*ggx(max(dot(N,Hh),0.),a)*fres(dot(s.v,Hh),.04)*max(nl,0.)*lit*.30*smoothstep(.10,.40,a);
 c+=env(reflect(-s.v,N),a)*fresR(nv,.045,sqrt(a))*s.ao*(1.-a*.75)*.45;
 c*=mix(1.,.66,sq(1.-s.dome)*(1.-thin*.6));
 c*=1.-.20*sat(-dot(s.p/uHalf,vec2(-.55,.83)))*(1.-cut);                       // the side away from the window
 // transmitted light: what crossed the matter comes out warmer and stronger in colour, grain by grain
 vec3 lab=toLab(s.albedo);vec3 warm=fromLab(vec3(min(lab.x*1.14+.03,.88),lab.yz*1.45+vec2(.006,.016)*smoothstep(.01,.05,length(lab.yz))));
 float through=.90+.36*dot(L.xy,vec2(.62,-.78));
 c=mix(c,warm*through*mix(1.,.8,uNight),thin*.62*(1.-vug*.7));
 // cleavage: every grain has one plane of its own, fixed; turning the stone some flash and others go dark
 vec2 dir=vec2(cos(f*39.7),sin(f*39.7))*(.12+.55*fract(f*13.7));
 vec3 nf=normalize(N+vec3(dir,0));float nh=max(dot(nf,Hh),0.);
 float big=smoothstep(36.,120.,uPx);
 float deepFace=(1.-cut)*(1.-vug),stir=1.-.24*calm;          // round the strokes the grains wake softly
 c*=1.+(pow(nh,7.)-.50)*1.15*deepFace*stir;
 c+=mix(vec3(1.,.97,.92),warm,.4)*pow(nh,45.)*.36*deepFace*stir*step(.45,fract(f*5.3))*lit;
 c+=(warm*.7+.06)*pow(nh,14.)*.22*deepFace*stir*step(.35,fract(f*3.7))*mix(.5,1.,lit);        // whole grains light up
 c+=vec3(1.,.97,.93)*pow(nh,300.)*1.2*step(.75,fract(f*9.1))*deepFace*stir*stir*big*lit;
 // the crystals: flat faces, each one dark or ablaze
 if(vug>.6){float g=pow(nh,10.);
  c*=.62+1.0*g;
  c+=s.albedo*(.14+.12*step(.5,fract(f*3.1)));
  c+=mix(vec3(1.,.97,.93),warm,.35)*(pow(nh,55.)*.50+pow(nh,400.)*1.4*big)*lit;}
 // ── the dark cut. The lamp's place at rest fixes which wall is which; turning the stone only changes how bright.
 if(uGlyph>.5&&s.g.x<W*2.6&&vug<.5){
  vec2 L0=vec2(-.62,.785);float e=W*.45;
  float side=clamp((s.g.x-glyphAt(s.p+L0*e).x)/e,-1.,1.);            // +1 on the side away from the lamp
  float many=smoothstep(40.,110.,uPx);
  float turn=sat(.5+1.6*dot(L.xy-vec2(-.46,.58),vec2(.62,-.78)));
  vec3 c1=PRI(0);
  float t=s.g.x/W,up=smoothstep(.12,.95,t);
  float gn=noise(s.p*34.+uSeed*2.),gf=noise(s.p*80.+uSeed);
  vec4 cell=grain(s.p*30.+uSeed);                                       // the broken crystals the tool went through
  // floor and near wall: freshly broken stone held in shadow, grain by grain, a few faces catching as it turns
  float farK=sat(.5+.5*side*t);
  float flash=step(.72,fract(cell.w*7.))*smoothstep(.30,.75,turn+(fract(cell.w*3.)-.5)*.5);
  float fL=.17+((cell.w-.5)*.16+.10*(farK-.5))*many;
  fL=mix(fL,.33,flash*many);
  fL*=1.-.40*sat(-side)*up;                                             // darkest under the near lip
  fL+=(smoothstep(.07,.0,cell.z)*.045+(gf-.5)*.08)*many*(1.-sat(-side)*up);
  vec3 floorC=calc(c1,fL,1.25);
  // the far wall: a sloping face of fresh sugary break, warming as it climbs to the thin edge
  float gk=noise(s.p*19.+uSeed*5.);
  float crease=mix(.34,.20,many)+(gk-.5)*.30*many;                                    // where the slope meets the floor, grain by grain
  float fw=sat(side*1.9)*smoothstep(crease-.04,crease+.04,t);
  // a wall only where the face is really there: where two strokes cross, walking away from the lamp stays in the cut
  float open_=smoothstep(W*.72,W*.96,glyphAt(s.p-L0*max(W*1.15-s.g.x,0.)*1.45).x);
    vec3 wallC=mix(calc(c1,.34,1.35),calc(c1,.62,1.3),smoothstep(.35,1.,t))*(.79+.44*turn)*(1.+((cell.w-.5)*(.55+.5*turn*step(.5,fract(cell.w*7.)))+(gf-.5)*.35)*many);
  wallC=mix(wallC,calc(c1,.30,1.35),(1.-open_)*.55);
  floorC=mix(floorC,wallC,fw*mix(.35,1.,many));
  // grain boundaries bite a little into the near arris
  float bite=(smoothstep(.09,.0,cell.z)*.10+step(.6,fract(cell.w*11.))*.05)*sat(-side*1.5)*many;
  float cutN=mix(cut,smoothstep(W*(1.+bite)+aw,W*(1.+bite)-aw,s.g.x),step(.001,bite));
  c=mix(c,floorC,cutN);
  // the near lip: a crisp arris, the face turning sharply away
  float nl_=smoothstep(W-aw,W+aw,s.g.x)*(1.-smoothstep(W*1.12,W*1.45,s.g.x))*sat(-side*1.3)*many*(1.-cutN);
  c*=1.-.30*nl_;
  // the far lip: light passing through the thin edge, broken where grains part
  float lw=max(uAA*1.4,W*mix(mix(.34,.58,smoothstep(26.,44.,uPx)),.34,many))*mix(1.,.5+.9*smoothstep(.30,.70,noise(s.p*24.+uSeed*3.)),many);
  float band=smoothstep(W-aw,W+aw,s.g.x)*(1.-smoothstep(W+lw-aw,W+lw+aw,s.g.x));
  float brk=mix(.85,.55+.45*step(.30,fract(cell.w*5.3))+.35*(gf-.5),many);
  float on=smoothstep(.05,.8,side);
  vec3 lipC=calc(c1,mix(.93,.87,many),mix(.85,1.05,many))+vec3(.09,.06,.015)*(1.-.4*many);
  lipC*=1.+(cell.w-.5)*.35*many;
  // the light it lets into the stone just past the edge
  float halo=smoothstep(W+lw*.5,W+lw,s.g.x)*(1.-smoothstep(W+lw,W*2.5,s.g.x))*on;
  c*=1.+halo*.13*many*step(.45,fract(cell.w*9.));
  c=mix(c,lipC*(.82+.44*turn),sat(band*on*open_*brk*(.85+.15*turn)*mix(1.,.86,many)));
 }
 return c;}`

const GROUND = `vec4 ground(vec2 p,float d){if(d>uAA*2.)return vec4(0);vec3 t=tone(PRI(0),.70,1.6);return groundShadow(p,.125,t,.22);}`

export const onyx: StoneConcept = {
  id: "onyx",
  stroke: 0.027,
  glyph: PLACEMENT,
  glyphFor: (input) => (input.glyph ? frame(input).options : {}),
  data,
  shaders: { common: COMMON, edge: EDGE, bake: BAKE, light: LIGHT, ground: GROUND },
}

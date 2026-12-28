/**
 * Night opal, for a hard moment that held only bright feelings. A rough nodule
 * of black opal with one polished face and one trail of fire grown in it. The
 * sign is the metal of the second feeling, or of the only one.
 */
import { shapeField } from "../fields"
import { hash, hypot } from "../math"
import type { GlyphPlacementOptions, Intensity, LayoutContext, LayoutInput, Point, StoneConcept, Vec4 } from "../types"
import { CUT_COMMON, leafCutData } from "./shared/leaf-cut"
import { CRAZE, SEAT } from "./shared/polish"

const SIZE_INDEX: Record<Intensity, number> = { small: 0, medium: 1, large: 2 }

function glyphFor(input: LayoutInput): GlyphPlacementOptions {
  const { centre } = shapeField(input.size, input.polarity)
  return { margin: 0.23, max: 0.48, zone: { c: [centre[0] - 0.05, centre[1] + 0.07] } }
}

/** Signed distance to the outline, positive inside. */
function insideDistance(points: readonly Point[], x: number, y: number): number {
  let nearest = 9
  let inside = false
  for (let k = 0, j = points.length - 1; k < points.length; j = k++) {
    const a = points[k]
    const b = points[j]
    const vx = b[0] - a[0]
    const vy = b[1] - a[1]
    let t = ((x - a[0]) * vx + (y - a[1]) * vy) / (vx * vx + vy * vy + 1e-12)
    t = t < 0 ? 0 : t > 1 ? 1 : t
    nearest = Math.min(nearest, hypot(x - a[0] - t * vx, y - a[1] - t * vy))
    if (a[1] > y !== b[1] > y && x < a[0] + ((y - a[1]) * vx) / vy) inside = !inside
  }
  return inside ? nearest : -nearest
}

/** uData 0..16: the drawing's density and free ends. 17..18: the trail of fire. 20..27: the planes the nodule broke along. */
function data(context: LayoutContext): Vec4[] {
  const out: Vec4[] = Array.from({ length: 28 }, () => [9, 9, 9, 9])
  const cut = leafCutData(context, glyphFor)
  out[0] = cut[0]
  for (let i = 1; i < Math.min(cut.length, 17); i++) out[i] = cut[i]

  let state = Math.floor(context.seed * 613 + 29) % 2147483647
  const random = () => {
    state = (state * 16807) % 2147483647
    return state / 2147483647
  }
  random()
  random()
  const { points } = context.field
  const size = SIZE_INDEX[context.size]
  const planes = [5, 6, 7][size]
  const start = random() * 6.283
  for (let i = 0; i < 8; i++) {
    if (i >= planes) {
      out[20 + i] = [1, 0, 9, 0]
      continue
    }
    const angle = start + (i / planes) * 6.283 + (random() - 0.5) * 0.6
    const x = Math.cos(angle)
    const y = Math.sin(angle)
    const reach = Math.max(...points.map((p) => p[0] * x + p[1] * y))
    out[20 + i] = [x, y, reach - (0.025 + random() * 0.075), 0]
  }

  const seed = (context.seed * 7.31) % 1000
  const angle = 0.6 + (hash(seed) - 0.5) * 0.24
  out[17] = [Math.max(...points.map((p) => p[0] * Math.sin(angle) - p[1] * Math.cos(angle))), 0, 0, 0]

  // The stretch of the trail that lies on the polish: the second feeling takes its upper third.
  const low = [-0.46, -0.72, -1.3][size] + 0.18
  const high = [0.62, 0.84, 1.3][size] - 0.12
  const offset = Math.min(0.46, Math.max(0.22, out[17][0] - [0.34, 0.37, 0.43][size]))
  let from = 9
  let to = -9
  for (let u = low; u <= high; u += 0.02) {
    const v = offset + 0.085 * Math.sin(u * 3.1 + seed)
    const x = u * Math.cos(angle) + v * Math.sin(angle)
    const y = u * Math.sin(angle) - v * Math.cos(angle)
    if (insideDistance(points, x, y) > 0.14) {
      from = Math.min(from, u)
      to = Math.max(to, u)
    }
  }
  if (to < from) {
    from = -0.2
    to = 0.5
  }
  out[18] = [from, to, 0, 0]
  return out
}

const SKIN = SEAT + `// a fixed cool lamp direction for what must not travel
float farWall(Surf s){vec2 q=s.p/uHalf;return sat(.5-dot(q,normalize(vec2(-.52,.66)))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
void skin(inout vec3 c,Surf s){
 vec2 p=s.p;vec3 N=s.n;float big=smoothstep(60.,150.,uPx);
 float free_=smoothstep(uGw*1.2,uGw*2.4,s.g.x);
 // a crack is under the polish: a dark side, and a faint light of the body's own colour when it catches
 float rimOnly=free_*big*smoothstep(.80,.30,s.dome);
 float c0=crazeAt(p),c1=crazeAt(p+vec2(-.62,.78)*.007);
 float cz=c0*rimOnly;
 float own=pow(sat(.5+.5*cos(uSeed*2.3+dot(uTilt,vec2(2.8,-2.1)))),3.);
 c*=1.-cz*.46;
 c+=tone(PRI(0),.70,1.3)*max(c1-c0,0.)*rimOnly*(.16+.34*own);
 // pits left by the polish
 vec2 g=p*19.+uSeed;vec2 i=floor(g),f=fract(g)-.5-(h22(i+3.)-.5)*.6;float hh=h21(i*1.3+uSeed);
 float pit=step(.925,hh)*smoothstep(.08+.11*fract(hh*37.),.03,length(f))*big*free_;
 c*=1.-pit*.52;
 c+=vec3(.95,.97,1.)*pit*smoothstep(.02,.10,length(f-vec2(.05,-.05)))*(.02+.18*pow(sat(.5+.5*cos(hh*190.+dot(uTilt,vec2(3.,2.)))),3.));
 // the lamp on the polish: one small crisp image, broken up by the wear
 vec2 wear=(vec2(noise(p*31.+uSeed),noise(p*31.+uSeed+5.))-.5)*.012*big+(vec2(noise(p*11.+uSeed),noise(p*11.+uSeed+8.))-.5)*.016*big;
 vec3 Nw=normalize(N+vec3(wear,0.));vec3 R=reflect(-s.v,Nw);
 // the lamp jitters from stone to stone, so a list never repeats the same spot
 vec3 K=normalize(vec3(-.58+(h11(uSeed+11.)-.5)*.40,.70+(h11(uSeed+12.)-.5)*.30,.42));float k=max(dot(R,K),0.);
 // one slim reflection lying along the dome, broken by two old scratches into three unequal pieces
 vec2 rad=normalize(K.xy),dK=R.xy-K.xy;
 float du=dot(dK,vec2(-rad.y,rad.x)),dv=dot(dK,rad);
 du+=(noise(p*23.+uSeed)-.5)*.010*big;dv+=(noise(p*47.+uSeed+3.)-.5)*.012*big+du*du*1.6;
 float lu=.105+1.4/uPx,lv=.030+1.5/uPx;
 float sh=sq(du/lu)+sq(dv/lv);
 float b1=-.030+(h11(uSeed+13.)-.5)*.024,b2=.047+(h11(uSeed+14.)-.5)*.020,gw=.0045+1.0/uPx*.5;
 float slant=du+dv*(h11(uSeed+15.)-.5)*1.8;
 float gaps=mix(1.,smoothstep(gw*.6,gw*1.5,abs(slant-b1))*smoothstep(gw*.4,gw*1.1,abs(slant-b2)),big);
 float part=slant<b1?.78:(slant<b2?1.:.64);
 float peel=mix(1.,.80+.34*smoothstep(.25,.75,noise(p*70.+uSeed)),big);
 float scr=smoothstep(.55,.75,noise(vec2(dot(p,vec2(.8,.6))*9.,dot(p,vec2(-.6,.8))*95.)+uSeed));
 float core=(.82+.18*cos(dot(uTilt,vec2(2.2,1.6))))*smoothstep(1.25,.60,sh)*gaps*mix(1.,part,big)*peel*(1.-.30*scr*big)*(1.-.7*pit)*step(0.,dot(R,K)-.9);
 float cutFree=smoothstep(uGw*1.2,uGw*2.2,s.g.x);
 vec3 hi=mix(vec3(1.,.975,.93),tone(PRI(0),.82,1.5),.25);
 c=mix(c,hi,sat(core*.90)*mix(.5,1.,cutFree));
 c+=hi*(pow(k,900.)*.10*(.4+1.2*noise(p*55.+uSeed))+pow(k,240.)*.03*(.5+noise(p*60.)))*mix(.5,1.,cutFree);
}
`

const LEAF = `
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
float endDist(vec2 p){float m=9.;for(int i=1+uFrom;i<17;i++){if(i>=uDataN)break;m=min(m,min(length(p-uData[i].xy),length(p-uData[i].zw)));}return m;}
// (value taken off, chroma kept) for each inlay below 70 px, measured against the 250 px view
vec2 leafSmall(vec3 m){if(isJoy(m))return vec2(.143,.60);float h=m.z;
 if(abs(h-1.57)<.01)return vec2(.133,1.);if(abs(h-.700)<.01)return vec2(.093,.70);if(abs(h-2.147)<.01)return vec2(.133,.64);
 if(abs(h-4.350)<.01)return vec2(.108,.66);if(abs(h-5.271)<.01)return vec2(.086,.70);return vec2(.108,.68);}
void leafCut4(inout vec3 c,Surf s,vec3 body){
 if(uGlyph<.5||s.g.x>uGw*2.7)return;
 float sm=smallness(),dens=uData[0].x;vec2 p=s.p;vec2 Ld=normalize(keyDir().xy);
 float w=uGw*(1.70-.46*dens)*(1.+.28*(swell(p,vec2(s.g.y*24.,uSeed*.37))-.5))*mix(mix(.68,.45,sm),1.,smoothstep(0.,.12,endDist(p)));
 w=mix(w,uGw*(1.55-.42*dens),sm);if(uPx<70.)w*=1.14;                 // bolder in a list, never bigger
 float tip=1.-smoothstep(.02,.14,endDist(p));
 float u=s.g.x/w,aa=uAA/w;
 float cut=smoothstep(1.+aa,1.-aa,u);
 float face=wallFace(p,s.g.x,Ld);                     // +1: the wall next to the lamp, -1: the far wall
 float grain=.84+.32*noise(p*70.+uSeed);
 vec3 shade=body*.05+c*.08;
 float frac=noise(p*26.+uSeed*4.);
 vec3 lit=(c*1.34+body*.26)*grain*(.55+.80*frac);   // fresh stone, grained, never a coloured outline
 vec3 wall=mix(lit,shade,smoothstep(-.85,-.10,face));
 wall=mix(wall,body*.30,sm*.75);
 float t=noise(vec2(s.g.y*22.,uSeed+1.));
 float hk=h21(vec2(floor(s.g.y*30.),uSeed))*6.283;
 float flk=cos(hk+dot(uTilt,vec2(3.0,2.2)))-cos(hk);
 float sweep=exp(-sq((dot(p,vec2(.80,.60))+.10)/.34));
 float m=sat(.34+.75*(t-.5)+.55*sweep+.24*flk);
 vec3 au=mix(vec3(.36,.19,.025),vec3(.80,.52,.11),smoothstep(.05,.55,m));
 au=mix(au,vec3(1.,.82,.40),smoothstep(.55,1.,m));
 au*=.92+.16*noise(p*55.+uSeed*2.);
 vec3 M=metalOf(uEmo>1?1:0);
 if(!isJoy(M))au=metalAt(M,mix(-.27,0.,smoothstep(.05,.55,m))+.11*smoothstep(.55,1.,m))*(.92+.16*noise(p*55.+uSeed*2.));
 // in a list: the same metal at the same strength, never lifted toward a flat light
 au=mix(au,isJoy(M)?vec3(.74,.46,.075):metalAt(M,-.015),sm*.85);
 // in a list the flat floor loses the wear and shading that lower the large one: give it the large one's mean value and chroma
 if(uPx<70.){vec3 k=toLab(au);vec2 q=leafSmall(M);k.x-=q.x;k.yz*=q.y;au=fromLab(k);}
 float sh=smoothstep(.28,.72,glyphAt(p+Ld*w*.42).x/w);
 au*=1.-mix(.80,.50,sm)*sh*sat(face*1.5+.55);
 au=dulled(au)*1.38;
 float bed=mix(.43-.09*tip+(noise(p*46.+uSeed)-.5)*.16,.54,sm);
 float worn=smoothstep(.80,.88,noise(p*19.+uSeed*5.))*(1.-sm);
 au=mix(au,shade*3.,worn*.7);
 au=seatLeaf(au,p,u,bed,face,body*.16+vec3(.016,.009,.001),sm,tip);
 wall+=potch(.50,.30)*.14*smoothstep(-.15,-.80,face)*(1.-sm);
 vec3 inner=mix(wall,au*mix(1.,.93,uNight),smoothstep(bed+aa,bed-aa,u));
 c=mix(c,inner,cut);
 seatEdge(c,u,aa,face,sm);
 // the crisp edge of the break, on the far side only, chipped along its length
 float lip=exp(-sq((u-.98)/max(.052,aa*.8)))*smoothstep(.10,.80,-face)*(1.-sm);
 c+=mix(tone(PRI(0),.86,.6),vec3(1),.4)*lip*.42*mix(.20,1.,smoothstep(.32,.68,noise(p*34.+uSeed)));
}
`

const EDGE = `
float edgeOf(vec2 p,float d){
 float fine=mix(.75,1.,smoothstep(40.,110.,uPx));
 vec2 q=p+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+4.))-.5)*.055*fine;
 for(int i=20+uFrom;i<28;i++){vec4 F=uData[i];if(F.z<5.)d=min(d,F.z+.045*(1.-fine)/.65-dot(F.xy,q));}
 d-=(noise(p*7.+uSeed)*.022+noise(p*23.+uSeed)*.012+sq(noise(p*3.3+uSeed*2.))*.030+noise(p*61.)*.003)*fine;
 return d;}`

const COMMON = `
float seamAng(){return .60+(h11(uSeed)-.5)*.24;}                 // the fire climbs to the right
vec2 seamUV(vec2 p){float a=seamAng();vec2 u=vec2(cos(a),sin(a));return vec2(dot(p,u),dot(p,vec2(u.y,-u.x)));}  // along, across (down-right +)
float tinyF(){return 1.-smoothstep(58.,72.,uPx);}
// a colour of the fire: the hue of feeling e, turned a little, at full spectral saturation
vec3 fireOf(int e,float turn,float L){vec3 base=PRI(0);if(e==1)base=PRI(1);if(e==2)base=PRI(2);
 vec3 k=toLab(base);float a=atan(k.z,k.y)+turn,C=.19;
 float grey=1.-sat(length(k.yz)*14.);
 if(grey>.5){a=1.25+turn*.6;C=.022;L+=.06;}                                  // shame: a silver fire
 else{float warm=sat(k.z*11.)*sat(1.-abs(k.y)*9.);if(warm>.3){L+=.07;C=.17;a+=.06;}}
 return fromLab(vec3(L,C*cos(a),C*sin(a)));}
// the black body and its rind, barely tinted: the colour is in the fire and the sign
vec3 potch(float L,float C){C*=.45;vec3 k=toLab(PRI(0));return fromLab(vec3(L,k.y*C,k.z*C));}
// the colour the black body shows when light gets into it: honey, rose, green
vec3 depthOf(float L){vec3 k=toLab(PRI(0));float c=length(k.yz);vec2 h=k.yz/max(c,1e-4);
 float warm=smoothstep(.3,.8,warmness()),on=sat(c*16.);h=normalize(h+vec2(-h.y,h.x)*.22*warm);
 return fromLab(vec3(L+.10*warm,h*on*L*(.31-.02*warm)*.55));}
// signed distance into the polished face (+ inside), with the scallops where it was broken back
float faceAt(vec2 p,float e){
 float tiny=tinyF();
 float w=(uSize==0?.100:(uSize==1?.112:.122))+.15*sq(noise(p*1.9+uSeed*3.))-.035;
 float ch=abs(noise(p*5.2+uSeed)-.5)*.11+abs(noise(p*16.+uSeed+2.)-.5)*.055+(ridge(p*3.4+uSeed*5.,2)-.55)*.055;
 float f=e-(w*mix(1.,.95,tiny))-ch*mix(1.,.5,tiny)+.02;
 // one side kept more of its matrix
 float a=h11(uSeed+5.)*.9+1.9;
 f=min(f,uHalf.x*(uSize==0?.66:.62)-dot(p,vec2(cos(a),sin(a)))+(noise(p*4.+uSeed)-.5)*.20+(noise(p*14.+uSeed)-.5)*.07+mix(0.,.10,tiny));
 // the drawing is always cut in polished stone
 float g=glyphAt(p).x;
 return max(f,min(uGw*mix(3.4,2.4,tiny)-g+(noise(p*11.+uSeed)-.5)*.05,e-.05));}
// the trail: x = how far inside (0..1), y = its own along-coordinate
float seamV(float u){return clamp(uData[17].x-(uSize==0?.34:(uSize==1?.37:.43)),.22,.46)+.085*sin(u*3.1+uSeed)+(noise(vec2(u*3.5,uSeed))-.5)*.16;}
// 0..1 along the stretch that shows
float along(float u){return (u-uData[18].x)/max(uData[18].y-uData[18].x,.2);}
// which feeling a point of the fire belongs to: the first, except the upper third, which is the second's
int fireEm(vec2 p,float u,float j){if(uEmo<2)return 0;
 float t=along(u)+((noise(p*8.+uSeed+21.)-.5)*.20+(j-.5)*.20);
 return t>.63?1:0;}
// five angular chips at fixed places along the trail, in the trail's own bent coordinates
float thirdAt(vec2 p){
 vec2 wp=p+(vec2(noise(p*2.6+uSeed),noise(p*2.6+uSeed+7.))-.5)*.20+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+3.))-.5)*.065;
 vec2 s=seamUV(wp);s.y-=seamV(s.x);
 s+=(vec2(noise(p*34.+uSeed+5.),noise(p*34.+uSeed+8.))-.5)*.020;
 float u3=mix(uData[18].x,uData[18].y,.34),m=0.;
 for(int i=uFrom;i<5;i++){float k=float(i),h=h11(uSeed+61.+k*3.7),h2=h11(uSeed+83.+k*5.3);
  vec2 q=rot(h*6.283)*(s-vec2(u3+(k-2.)*.078+(h2-.5)*.045,(fract(h*7.31)-.5)*.105));
  q.x*=.80;
  float d=max(max(abs(q.x),q.x*.5+q.y*.87),q.x*.5-q.y*.87);
  float r=(.019+.015*h2)*(uSize==2?1.12:1.);
  m=max(m,smoothstep(r+uAA,r-uAA,d));}
 return m;}
vec2 trailAt(vec2 p){
 float tiny=0.;                                   // one trail: same course, width and ends at 34 px as at 250
 vec2 wp=p+(vec2(noise(p*2.6+uSeed),noise(p*2.6+uSeed+7.))-.5)*.20+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+3.))-.5)*.065*(1.-tiny);
 vec2 s=seamUV(wp);float u=s.x;
 float v0=seamV(u);
 float wmax=(uSize==0?.122:(uSize==1?.142:.180))*mix(1.,1.55,tiny);
 float lo=uSize==0?-.46:(uSize==1?-.72:-1.3),hi=uSize==0?.62:(uSize==1?.84:1.3);
 float ends=smoothstep(lo,lo+.48,u)*smoothstep(hi,hi-.40,u);
 float w=wmax*(.55+.95*noise(vec2(u*3.1+4.,uSeed*.7)))*(.25+.75*ends);
 float r=abs(s.y-v0)/max(w,1e-3);
 r+=((noise(vec2(u*9.,s.y*14.)+uSeed)-.5)*.9+(noise(vec2(u*24.,s.y*40.)+uSeed)-.5)*.55)*(1.-tiny);
 float t=sat((1.30-r)/mix(.80,.45,tiny))*smoothstep(0.,.25,ends);
 if(uSize==2){ // a finer thread leaves it and dies in the dark
  float k=sat((u+.05)/.75);float v1=v0-.05-.34*k*k+(noise(vec2(u*9.,uSeed+2.))-.5)*.07;
  t=max(t,.85*sat((1.3-abs(s.y-v1)/(.040*(1.-k)+.010))/.7)*step(-.05,u)*step(u,.66)*(1.-tiny));}
 return vec2(t,u);}
`

const BAKE = `void bake(vec2 p,float d,float dome,inout Bake b){
 float tiny=tinyF();float e=edgeOf(p,d);
 float f=faceAt(p,e),face=smoothstep(-.006,.006,f);
 float dm=sat(dome);
 // the polished face: nearly flat, a few shallow conchoidal waves left by the wheel
 float hf=.30*pow(dm,.55)+(noise(p*2.4+uSeed)-.5)*.009;
 // the matrix: it falls away from the face, in broken planes, grain and pits
 float br=(ridge(p*3.6+uSeed,4)-.55),gr=fbm(p*26.+uSeed,3)-.5;
 vec4 pv=voro(p*13.+(vec2(noise(p*19.),noise(p*19.+3.))-.5)*1.3+uSeed*2.);float pit=step(.80,pv.z)*smoothstep(.12+.40*sq(pv.w),.03,pv.x);
 float hm=hf-.028-.11*sat(-f*5.)+br*.105+gr*.030+(ridge(p*11.+uSeed+4.,3)-.55)*.030*(1.-tiny)-pit*.014*(1.-tiny);
 b.h=mix(hm,hf,face)*smoothstep(-.012,.06,e);
 // colour
 float cl=fbm(p*1.7+uSeed*2.,4);
 vec3 blk=potch(.072+.038*smoothstep(.38,.74,cl),.56-.34*warmness());
 float grey=greyness();
 float band=fbm(rot(seamAng()+.2)*p*vec2(2.2,6.5)+uSeed,3);
 vec3 mx=potch(.355+.24*(band-.5)+.16*(noise(p*5.+uSeed+9.)-.5),mix(.30,.30,grey)-.15*warmness());
 mx=mix(mx,fromLab(vec3(.42,.010,.022)),smoothstep(.66,.84,noise(p*3.4+uSeed+11.))*.45);       // a little ironstone
 float gold=smoothstep(.3,.8,warmness());
 mx=mix(mx,fromLab(vec3(.495+.28*(band-.5)+.20*(noise(p*5.+uSeed+9.)-.5),.006,.042)),gold*.94);
 mx*=mix(.72+.56*noise(p*31.+uSeed),1.,tiny*.5);
 mx=mix(mx,mix(potch(.50+.14*(band-.5),.34-.14*warmness()),fromLab(vec3(.60+.14*(band-.5),.007,.045)),gold),tiny*.22);
 vec4 gv=voro(p*29.+uSeed);mx=mix(mx,potch(.62,.30),step(.93,gv.z)*smoothstep(.55*gv.w+.05,.06,gv.x)*.60*(1.-tiny));
 mx*=1.-pit*.55*(1.-tiny);
 b.albedo=mix(mx,blk,face);
 b.rough=sat(.5+f*5.);
 // the fire: angular domains drawn out along the trail, dark potch between some of them
 vec2 T=trailAt(p);
 vec2 wp=p+(vec2(noise(p*7.+uSeed),noise(p*7.+uSeed+5.))-.5)*.10;
 wp+=(vec2(noise(p*21.+uSeed),noise(p*21.+uSeed+5.))-.5)*.055;
 vec4 v=voro(vec2(seamUV(wp).x*6.0,seamUV(wp).y*19.)*(uSize==0?1.12:1.)+uSeed);
 float fill=mix(smoothstep(.00,.30,v.y),1.,tiny);
 float keep=mix(.25+.75*smoothstep(.12,.55,fract(v.w*7.7)),1.,tiny);
 float inT=T.x*face*smoothstep(.0,.05,f+.02);
 b.m=vec3(inT*mix(.45,1.,fill)*keep,fract(v.z*.983+v.w*.317),inT);}`

const LIGHT = `vec3 light(Surf s){
 vec2 p=s.p;
 // the third feeling: a few small flakes of the same fire, another colour and nothing else.
 // Read first: deeper in, it doubles the memory a Mali phone keeps for this shader
 float third=uEmo>2&&s.m.z>.001?thirdAt(p):0.;
 vec3 L=keyDir(),N=s.n;float tiny=tinyF(),grey=greyness(),warm=warmness();
 float f=(s.rough-.5)/5.,aa=max(uAA*1.2,.004);
 float face=smoothstep(-aa,aa,f);
 // ── the dull matrix: matte, lit by its own broken relief ──
 float sh=mix(1.,reliefShadow(p,s.h,L,.09,2.4),.85);
 float dif=max(dot(N,L),0.)*sh;
 vec3 mx=s.albedo*(dif*vec3(1.30,1.22,1.10)+mix(vec3(.30,.32,.38),vec3(.44,.37,.25),smoothstep(.3,.8,warm))*s.ao);
 {vec4 k=voro(p*6.+(vec2(noise(p*14.+uSeed),noise(p*14.+uSeed+3.))-.5)*.30+uSeed);
  vec3 kn=normalize(vec3((k.zw-.5)*1.7,1.));
  mx*=mix(1.,clamp(1.+1.8*(dot(kn,L)-dot(kn,normalize(vec3(-.52,.66,.72)))),.55,1.5),(1.-face)*(1.-.7*tiny)*smoothstep(.0,.05,k.y)*(.45+1.1*noise(p*24.+uSeed)));
  mx+=potch(.62,.35)*smoothstep(.93,1.,dot(kn,normalize(L+vec3(0,0,1))))*.11*step(.6,fract(k.z*7.3))*smoothstep(.0,.06,k.y)*sq(noise(p*38.+uSeed)*1.6)*(1.-tiny);}
 mx*=mix(1.,1.12,uNight);
 // ── the polished face: black, deep ──
 vec3 c=s.albedo*(.80+.45*max(dot(N,L),0.));
 // a fainter sheet of colour far down, seen through the black
 vec2 sv=seamUV(p);
 // ── the depth of the black is the first feeling's: light that entered wakes it in cloudy, faceted masses ──
 {float dv=sv.y-seamV(sv.x),ta=along(sv.x);
  float near=exp(-sq(dv/.34))*smoothstep(-.55,.15,ta)*smoothstep(1.45,.85,ta);
  vec2 cw=rot(seamAng()+.25)*p;float cl=fbm(cw*vec2(2.4,4.4)+uSeed+31.,4)+(noise(cw*vec2(9.,23.)+uSeed)-.5)*.16*(1.-tiny);
  vec4 k=voro(p*4.2+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+6.))-.5)*.9+uSeed*1.3);
  float facet=mix(1.,(.40+1.15*k.z)*(1.+.75*cos(k.w*6.283+dot(uTilt,vec2(2.4,-1.8)))),smoothstep(.0,.14,k.y)*(1.-tiny));
  float g=sat(near*(.16+1.30*smoothstep(.42,.64,cl))+farWall(s)*.45*smoothstep(.40,.62,cl));
  float calm=mix(.62,1.,smoothstep(uGw*1.3,uGw*3.0,s.g.x));
  c=mix(c,depthOf(.40)*facet*(.86+.28*noise(p*17.+uSeed)),sat(g*(.68+.32*cos(dot(uTilt,vec2(1.9,1.5))+cl*9.)))*.80*calm);
  c+=depthOf(.30)*.10*(.4+cl);}
 float deepOn=exp(-sq((sv.y-.40)/.26))*smoothstep(.52,.74,noise(p*6.+uSeed+4.))*(1.-tiny);
 c+=fireOf(0,(noise(p*4.)-.5)*.7,.45)*deepOn*(.10+.07*cos(noise(p*9.)*20.+dot(uTilt,vec2(3.,-2.))))*face;
 // ── the trail of fire ──
 float I=s.m.x,id=s.m.y,soft=s.m.z;
 float quiet=uGlyph<.5?1.:mix(mix(.45,.80,tiny),1.,smoothstep(uGw*1.3,uGw*3.0,s.g.x));
 if(soft>.001){
  float h2=fract(id*13.7),h3=fract(id*3.17),h5=fract(id*5.77);
  float a=seamAng()+(h3-.5)*1.5;vec2 dir=vec2(cos(a),sin(a));
  float turn=(h3-.5)*.62+(noise(p*5.+uSeed)-.5)*.35+dot(uTilt,vec2(.14,-.12));
  float gain=exp((1.98+.22*sat(-toLab(PRI(0)).y*14.))*(cos(id*6.283+dot(uTilt,vec2(cos(id*6.283+2.),sin(id*6.283+2.)))*2.3)-cos(id*6.283)));
  float own=.5+.5*cos(h2*6.283+dot(N.xy,dir)*2.+dot(uTilt,dir)*1.5);
  float blaze=exp(-sq((sv.x-.10)/.40));
  float al=sat(.10+.70*own*own+.45*blaze);
  float x=dot(p,dir),y=dot(p,vec2(-dir.y,dir.x));
  float tex=mix(sat(.48+.34*sin(x*86.+noise(vec2(x*11.,y*2.4)+id*31.)*4.2)+(noise(vec2(x*9.,y*9.)+id*11.)-.5)*1.25+(noise(p*75.+uSeed)-.5)*.75),.55,tiny*.6);
  int e=fireEm(p,sv.x,fract(id*29.3));
  if(e==1)al=sat(al+.16);
  vec3 col=fireOf(e,turn,.62+.18*al);
  col=mix(col,fireOf(2,turn,.58+.18*al),third);I=max(I,third*s.m.z*.55);
  vec3 fire=col*(.06+al*(.30+1.75*tex*tex))*(1.+.12*tiny);
  fire+=mix(col,vec3(1),.45)*smoothstep(.66,.98,al)*smoothstep(.70,1.,tex)*.45;
  // the body of the trail glows before its domains do: a depth, not a stripe
  c+=fireOf(e,turn,.38)*soft*soft*.15*quiet*(.5+noise(p*13.+uSeed));
  c=mix(c,fire*gain,sat(I*1.15)*quiet);
  // veils of common potch lie over it
  float veil=smoothstep(.52,.82,noise(seamUV(p)*vec2(3.,9.)+uSeed+4.));
  c=mix(c,s.albedo,veil*.55);
 }
 // grains that strayed from the trail into the black
 if(uPx>90.){vec2 g=p*27.+uSeed;vec2 i=floor(g),q=fract(g)-.5-(h22(i+uSeed)-.5)*.6;float hh=h21(i+uSeed*5.);
  float near=exp(-sq((sv.y-.45)/.25));
  float on=step(.90,hh)*near*mix(pow(sat(.5+.5*cos(hh*90.)),4.),pow(sat(.5+.5*cos(hh*90.+dot(uTilt,vec2(3.6,2.8)))),4.),.45);
  c+=fireOf(fireEm(p,sv.x,h21(i+7.)),(h21(i)-.5)*1.1,.80)*on*smoothstep(.20,.05,length(q))*quiet;}
 if(uPx>90.){vec2 q=p+(vec2(noise(p*4.+uSeed),noise(p*4.+uSeed+2.))-.5)*.10;
  float ln=smoothstep(.80,.90,noise(vec2(dot(q,vec2(.90,.43))*6.,dot(q,vec2(-.43,.90))*115.)+uSeed+3.));
  float ln2=smoothstep(.82,.91,noise(vec2(dot(q,vec2(.34,-.94))*7.,dot(q,vec2(.94,.34))*125.)+uSeed+9.));
  c+=vec3(.20,.23,.30)*(ln*pow(sat(.5+.5*cos(noise(p*5.)*18.+dot(uTilt,vec2(3.2,2.4)))),3.)+ln2*pow(sat(.5+.5*cos(noise(p*4.+7.)*18.+dot(uTilt,vec2(-2.6,3.0)))),3.))*.45*smoothstep(.45,.70,noise(p*3.+uSeed+8.))*smoothstep(uGw*1.3,uGw*2.6,s.g.x);}
 c=mix(mx,c,face);
 // grains of the matrix that catch
 {vec2 g=p*23.+uSeed;vec2 i=floor(g),q=fract(g)-.5-(h22(i+2.)-.5)*.6;float hh=h21(i+uSeed*2.);
  float on=step(.91,hh)*smoothstep(.20*fract(hh*31.)+.05,.03,length(q))*(1.-tiny)*(1.-face);
  c+=vec3(.90,.88,.84)*on*pow(sat(.5+.5*cos(hh*130.+dot(uTilt,vec2(3.4,2.6)))),6.)*.50*sh;}
 // the arris where the polish meets the break: chipped, bright on the lamp side, dark on the other
 vec2 out_=normalize(p+vec2(1e-4));float lit=dot(out_,normalize(L.xy));
 float ar=exp(-sq(f/max(.006,uAA*1.1)));
 float chip=smoothstep(.50,.78,noise(p*13.+uSeed*5.));
 c+=mix(potch(.72,.35),vec3(.75),.3)*ar*sat(lit*1.4)*(.02+.40*chip)*mix(1.,.6,tiny);
 c*=1.-.55*ar*sat(-lit*1.4);
 // light that entered pools on the far wall
 c+=potch(.40,.8)*farWall(s)*.06*face;
 leafCut4(c,s,potch(.34,.28));
 {float u=s.g.x/uGw;float band=smoothstep(2.3,1.5,u)*smoothstep(.85,1.15,u)*(1.-tiny)*face;c*=1.-band*(smoothstep(.35,.70,noise(p*46.+uSeed))*.50+.10);}\n vec3 pol=c;skin(pol,s);c=mix(c,pol,face);
 // the polish: the cool room, in a broken band along the lamp side of the face
 // (f stops at .1, so without the last step a quarter of the band would lie over the whole face, in grey smears)
 float room=exp(-sq((f-.075)/.022))*smoothstep(.0995,.090,f)*sat(lit*1.5-.3)*smoothstep(.38,.72,noise(p*4.5+uSeed+6.))*(.75+.5*noise(p*40.));
 c+=vec3(.52,.62,.82)*room*face*(.06+.05*cos(dot(uTilt,vec2(2.6,2.0))))*mix(1.,.8,uNight)*(1.-tiny)*smoothstep(uGw,uGw*2.5,s.g.x);
 // the outline against paper and night
 vec3 R_=reflect(-s.v,N),Rl=R_*tiltM();float Fr=fres(N.z,.05);
 c+=mix(vec3(.55,.66,.86),potch(.70,1.),.45)*Fr*smoothstep(-.4,.9,Rl.y)*.20;
 float edge_=smoothstep(max(.022,uAA*1.6),.004,edgeOf(p,s.d));
 c+=potch(.72,.9)*edge_*(.30*smoothstep(-.1,.9,dot(normalize(p+1e-4),normalize(vec2(-.6,.75)))))*uNight;
 return rawCut(c,s);}`

const GROUND = `vec4 ground(vec2 p,float d){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.5)*.085;
 vec2 a=p-off*.85,b=p-off*.16;
 float cast_=smoothstep(-.08,.07,edgeOf(a,inside(a))),con=smoothstep(-.03,.010,edgeOf(b,inside(b)));
 float al=sat(cast_*.22+con*.46)*mix(1.,1.6,uNight);
 return vec4(mix(vec3(.050,.032,.018),vec3(0),uNight)*al,al)*.6;}`

export const nightOpal: StoneConcept = {
  id: "night-opal",
  glyphFor,
  data,
  shaders: {
    common: CUT_COMMON + CRAZE + COMMON,
    edge: EDGE,
    bake: BAKE,
    light: SKIN + LEAF + LIGHT,
    ground: GROUND,
  },
}

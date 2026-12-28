/** The short reveals, for small everyday moments: each long one cut to its strongest instant. */
import { bump, smoothstep } from "../math"
import type { RevealKind } from "./types"

/** The carving front with a soft outer edge: in low light a hard one draws a thin line round the sign. */
const CUT = `
vec3 cut_(Surf s,float a,out float cv,out float tip){vec2 c=carve(s,a);cv=c.x;tip=c.y;vec3 r=base_light(s);
 float m=(1.-cv)*smoothstep(uGw*3.15,uGw*1.6,s.g.x);if(m<.001)return r;gBlank=1.;Surf w=surf(s.p);vec3 u=base_light(w);gBlank=0.;return mix(r,u,m);}
`

const BUMP = `float bump_(float k,float a,float b,float c,float d){return smoothstep(a,b,k)*(1.-smoothstep(c,d,k));}`

interface BreathOptions {
  cut: [string, string]
  br: string
  thin: string
  tint: string
  lifted: string
  rest: string
  glint: string
}

/** One breath over a sign cut under dust: played bright, or thin, tinted and slow. */
const breathLight = (options: BreathOptions) => CUT + `
float bf(vec2 p){return dot(p/uHalf,normalize(vec2(.90,.32)))+(fbm(p*2.6+uSeed,3)-.5)*.55;}
vec3 light(Surf s){float k=uK;if(k>=.985)return base_light(s);
 // the sign: one quick stroke under the dust
 float a=sat((k-${options.cut[0]})/${options.cut[1]});a=mix(a,a*a*(3.-2.*a),.5);float cv,tip;vec3 b=cut_(s,a,cv,tip);
 vec3 pn=s.n;float pa=s.ao;if(cv<.999){gBlank=1.;Surf w=surf(s.p);gBlank=0.;pn=mix(w.n,s.n,cv);pa=mix(w.ao,s.ao,cv);}
 // the breath: slow to start, fast, then spent
 ${options.br}float pos=mix(-1.15,1.42,br);float f=bf(s.p)-pos;
 float gone=smoothstep(.10,-.10,f);
 float dn=fbm(s.p*7.+uSeed,3),fine=noise(s.p*64.+uSeed);
 float near=exp(-max(s.g.x-uGw*.9,0.)/(uGw*2.6))*cv*step(s.g.x,9.);
 float cover=sat(.70+.55*(dn-.5)+.34*(fine-.5)+.25*near)*(.60+.40*pn.z)*(1.-gone);${options.thin}
 // the groove stays nearly clean, so the sign reads dark in the powder from the first stroke
 float in_=smoothstep(uGw*1.35,uGw*.7,s.g.x)*cv;
 float nl=sat(dot(normalize(pn+vec3(noise(s.p*30.)-.5,noise(s.p*30.+7.)-.5,0.)*.35),keyDir()));
 vec3 powder=mixLab(vec3(.66,.63,.57),${options.tint})*(.40+.66*nl)*mix(.55,1.,pa)*(1.-.34*uNight);
 vec3 c=mix(b,powder,cover*(1.-.90*in_));
 c*=1.-.45*in_*(1.-gone);
${options.lifted} // behind the breath the cut is swept last: a thin line of powder along its bed, then the lit wall comes up clean
 float rest=gone*(1.-ss_(.0,.16,pos-bf(s.p)))*(1.-ss_(${options.rest},k));
 c=mix(c,powder*.92,smoothstep(uGw*.55,uGw*.1,s.g.x)*cv*rest*.45);
 c*=1.+.60*bump_(k,${options.glint})*smoothstep(uGw*2.0,uGw*.8,s.g.x)*sat(dot(s.n,keyDir())*1.6-.6);
 c=mix(c,vec3(.97,.95,.90),tip*smoothstep(uGw*2.2,uGw*.4,s.g.x)*.85);
 return c;}`

export const shortBreath: RevealKind = {
  id: "short-breath",
  duration: 1.15,
  room: () => 1,
  shaders: {
    light: breathLight({
      cut: [".034", ".305"],
      br: "float br=sat((k-.19)/.78);br=mix(br,br*br*(3.-2.*br),.7);",
      thin: "",
      tint: "hueL(.76,.8),.38",
      // Grains lifted at the front of the breath.
      lifted: ` float sw=exp(-sq((f-.02)/.11))*step(.213,k)*(1.-ss_(.80,.91,k));
 c=mix(c,powder*1.25,sw*.34*smoothstep(.56,.80,noise(s.p*vec2(17.,30.)-vec2(k*23.,k*7.)+uSeed))*(1.-in_));
`,
      rest: ".91,.97",
      glint: ".69,.87,.91,.975",
    }),
    common: BUMP,
    above: `vec4 above(vec2 p,float d){vec4 a=base_above(p,d);float k=uK;if(k<.23||k>=.975)return a;float t=(k-.23)/.75;
 vec2 dir=normalize(vec2(.90,.32)),per=vec2(-dir.y,dir.x);float go=1.-(1.-t)*(1.-t);vec2 q=p-dir*(go*1.5-.15);
 float w=exp(-sq(dot(q,dir)/(.32+.25*t)))*exp(-sq(dot(p,per)/(.55+.20*t)));
 float n=fbm(vec2(dot(p,dir)*2.4-go*4.,dot(p,per)*5.)+uSeed,3);
 float g=smoothstep(.66,.80,noise(vec2(dot(p,dir)*15.-go*22.,dot(p,per)*24.)+uSeed));
 float v=sat(smoothstep(.40,.78,n)*.50+g*.55)*w*(1.-t)*ss_(0.,.12,t)*smoothstep(1.82,1.2,length(p));
 vec3 c=enc(vec3(.62,.58,.51));return vec4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}`,
  },
}

export const shortEmber: RevealKind = {
  id: "short-ember",
  duration: 1.35,
  room: (k) => 1 - 0.55 * bump(k, 0, 0.11, 0.53, 0.97),
  shaders: {
    light: CUT + `
vec3 ember(float t){vec3 hue=hueL(.55,2.0);vec3 a=mix(vec3(0),mix(vec3(.34,.018,.004),hue*.55,.40),ss_(.02,.30,t));
 a=mix(a,mix(vec3(1.0,.22,.03),hue,.35),ss_(.28,.56,t));a=mix(a,vec3(1.,.60,.16),ss_(.56,.80,t));return mix(a,vec3(1.,.93,.74),ss_(.82,1.,t));}
vec3 light(Surf s){float k=uK;if(k>=.985)return base_light(s);
 float a=sat((k-.078)/.322);a=mix(a,a*a*(3.-2.*a),.45);float cv,tip;vec3 b=cut_(s,a,cv,tip);
 float room=1.-.40*ss_(0.,.10,k)*(1.-ss_(.55,.96,k));
 vec3 c=b*room;
 if(s.g.x<uGw*5.&&uGlyph>.5){
  float grain=noise(s.p*24.+uSeed);
  // hot until the whole sign stands there; then the quench, the first stroke first, in patches
  float born=.078+.322*sat(s.g.y);
  float q=sat((k-(.467+.09*s.g.y+.10*(grain-.5)))/.356);
  float T=cv*step(born-.02,k)*(.74+.26*exp(-max(k-born,0.)*8.1))*pow(1.-q,1.5);
  float in_=smoothstep(uGw*1.22,uGw*.62,s.g.x);
  float rr=sat(s.g.x/(uGw*1.15));
  // the heat lives in the metal of the groove: hottest on its bed, its own grain still showing
  // only the cutting point goes white: behind it the bed keeps its grain
  vec3 hot=ember(min(T*(1.04-.30*rr*rr+.30*(grain-.5)),mix(.86,1.2,tip)))*(.85+.35*noise(s.p*52.+uSeed));
  // the wall on the lamp side stands dark over the heat
  float e=.007;vec2 gg=vec2(glyphAt(s.p+vec2(e,0.)).x-s.g.x,glyphAt(s.p+vec2(0.,e)).x-s.g.x);gg/=max(length(gg),1e-4);
  float wall=smoothstep(.40,.95,rr)*sat(mix(dot(gg,normalize(vec2(-.80,.60))),wallFace(s.p,s.g.x,normalize(vec2(-.80,.60))),closeUp())*2.)*(1.-smoothstep(uGw*1.3,uGw*1.6,s.g.x));
  c=mix(c,hot,in_*sat(T*2.6));
  // the lips take a little of it, no further
  float lip=exp(-max(s.g.x-uGw*1.1,0.)/(uGw*.75))*(1.-in_);
  c+=(b*ember(T*.75)*3.2+ember(T*.55)*.10)*lip*sat(T*1.6)*(.4+.6*s.ao);
  // applied last, so neither the heat nor its glow on the lips fills that wall back in
  c*=1.-.78*wall*sat(T*2.5);
  c+=vec3(1.,.92,.74)*tip*exp(-sq(s.g.x/(uGw*.9)))*1.1;
  // cold: the gold catches the lamp once
  c*=1.+.50*in_*ss_(.76,.86,k)*(1.-ss_(.88,.98,k));}
 return c;}`,
  },
}

export const shortDawn: RevealKind = {
  id: "short-dawn",
  duration: 1.45,
  room: (k) => 1 - 0.68 * (1 - smoothstep(0.42, 0.9, k)),
  shaders: {
    light: CUT + `
vec3 light(Surf s){float k=uK;if(k>=.985)return base_light(s);
 float a=sat((k-.10)/.28);a=mix(a,a*a*(3.-2.*a),.45);float cv,tip;vec3 b=cut_(s,a,cv,tip);
 // before sunrise, from the first frame: the stone is there, low, its own colour still in it
 vec3 pre=b*vec3(.25,.18,.22);
 // then the lamp climbs from the horizon: the relief that faces it catches first, the calm field last
 float up=sat((k-.34)/.50);
 vec3 low=normalize(vec3(-.86,.46,mix(.04,.95,up*up)));
 float graze=sat(dot(s.n,low));
 vec3 warm=mix(vec3(1.35,.74,.42),vec3(1.),ss_(.15,.95,up));
 vec3 sun=b*warm*mix(.10+1.7*graze*graze,1.,ss_(.35,1.,up));
 vec3 day=mix(pre,sun,ss_(0.,.55,up));
 vec3 c=mix(b,day,1.-ss_(.80,.965,k));
 // the first sun gets into the cut before anywhere else: the far wall takes it, the bed a little, the near wall stays dark
 if(uGlyph>.5&&s.g.x<uGw*1.4){
  float e=.007;vec2 gg=vec2(glyphAt(s.p+vec2(e,0.)).x-s.g.x,glyphAt(s.p+vec2(0.,e)).x-s.g.x);gg/=max(length(gg),1e-4);
  float rr=sat(s.g.x/(uGw*1.05)),lamp=mix(dot(gg,normalize(vec2(-.80,.60))),wallFace(s.p,s.g.x,normalize(vec2(-.80,.60))),closeUp());
  float in_=smoothstep(uGw*1.22,uGw*.92,s.g.x)*cv;
  float lit=in_*(1.-ss_(.54,.86,k));
  vec3 amber=mix(vec3(1.0,.55,.20),hueL(.74,1.3),.18);
  float grain=.60+.55*noise(s.p*42.+uSeed)+.30*(noise(s.p*11.+uSeed*2.)-.5);
  float farW=smoothstep(.55,.85,rr)*sat(-lamp*1.6+.10);
  // the near wall throws its shadow down onto the bed; the bed is the stone's own fresh cut, in that shade
  float shad=smoothstep(uGw*.75,uGw*1.0,glyphAt(s.p+normalize(vec2(-.80,.60))*uGw*.9).x);
  vec3 inner=b*amber*.30*grain;
  inner=mix(inner,(amber*.9+vec3(.16,.12,.06))*(.30+.95*grain)*(.55+.90*noise(s.p*85.+uSeed)),farW*.92); // broken by the grain of the cut, not a wire
  inner*=1.-.90*shad;
  c=mix(c,inner,lit);
  c+=vec3(1.,.90,.72)*tip*exp(-sq(s.g.x/(uGw*.75)))*.8;}
 return c;}`,
    ground: `vec4 ground(vec2 p,float d){vec4 g=base_ground(p,d);float k=uK;if(k>=.985)return g;float dark=1.-ss_(.42,.90,k);return g*(1.-.55*dark);}`,
  },
}

/** One quiet breath, for a sad small stone: thin dust, one cut, the light returns. */
export const silence: RevealKind = {
  id: "silence",
  duration: 1.5,
  room: (k) => 1 - 0.3 * bump(k, 0, 0.16, 0.55, 0.94),
  shaders: {
    light: breathLight({
      cut: [".05", ".28"],
      br: "float br=sat((k-.42)/.46);br=br*br*(3.-2.*br);",
      thin: "cover*=.7;",
      tint: "hueL(.62,.8),.70",
      lifted: "",
      rest: ".90,.97",
      glint: ".78,.88,.91,.975",
    }),
    common: BUMP,
  },
}

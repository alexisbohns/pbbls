/** The births of anger: the cut is hot, and cools into its texture under the dust. */
import { breathAt, puff } from "./common"
import type { Course, RevealKind } from "./types"

const LONG: Course = {
  before: [[0.06, 0.7]],
  cut: [0.06, 0.48],
  after: [
    [0.88, 2.2],
    [1, 0.6],
  ],
  tied: true,
}

const SHORT: Course = {
  before: [[0.078, 0.6]],
  cut: [0.078, 0.4],
  after: [
    [0.9, 1.8],
    [1, 0.4],
  ],
  tied: true,
}

/** The progress at which the tool passes a point of the sign: what `tied` promises. */
const bornAt = ({ cut: [from, to] }: Course) => `${from.toFixed(4)}+${(to - from).toFixed(4)}*sat(s.g.y)`

/** The larger stones: it cools slowly, without noise. */
export const ember: RevealKind = {
  id: "ember",
  shader: "ember",
  course: LONG,
  shaders: {
    light: `
vec3 ember(float t){ // 0 cold → 1 white-hot, bent to the emotion's hue on its way down
 vec3 hue=hueL(.55,2.0);vec3 a=mix(vec3(0),mix(vec3(.30,.015,.004),hue*.55,.45),ss_(.02,.30,t));a=mix(a,mix(vec3(1.0,.20,.03),hue,.35),ss_(.25,.55,t));a=mix(a,vec3(1.,.62,.20),ss_(.52,.78,t));return mix(a,vec3(1.,.95,.80),ss_(.78,1.,t));}
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);float cv,tip;float a=uCut;vec3 b=staged(s,a,cv,tip);gBlank=1.;Surf w=surf(s.p);gBlank=0.;b=dusted(s,w,b,cv,0.,${breathAt(.60,.88)});
 // each point of the cut has its own age
 float born=${bornAt(LONG)};float age=max(k-born,0.);
 float grain=.75+.5*noise(s.p*26.+uSeed);
 float T=cv*step(s.g.x,9.)*step(born,k)*exp(-age*5.2*grain)*(1.-ss_(.80,.97,k));
 float in_=smoothstep(uGw*1.25,uGw*.3,s.g.x);
 vec3 c=b;
 float gf=glyphFar(s.p);float reach=exp(-max(gf-uGw,0.)/(uGw*(1.6+5.*age)));
 float face=.45+.55*s.ao;
 c+=b*ember(T*.72)*reach*(1.-in_)*2.6*face+ember(T*.55)*reach*(1.-in_)*.16;
 c=mix(c,ember(T)*(.75+.5*grain*.7),in_*sat(T*3.2));
 c+=vec3(1.,.9,.7)*tip*exp(-sq(s.g.x/(uGw*1.1)))*1.3;
 return c;}`,
    above: puff(0.6, 0.88),
  },
}

/** The carving front with a soft outer edge: in low light a hard one draws a thin line round the sign. */
const CUT = `
vec3 cut_(Surf s,float a,out float cv,out float tip){vec2 c=carve(s,a);cv=c.x;tip=c.y;vec3 r=base_light(s);
 float m=(1.-cv)*smoothstep(uGw*3.15,uGw*1.6,s.g.x);if(m<.001)return r;gBlank=1.;Surf w=surf(s.p);vec3 u=base_light(w);gBlank=0.;return mix(r,u,m);}
`

export const shortEmber: RevealKind = {
  id: "short-ember",
  shader: "short-ember",
  course: SHORT,
  shaders: {
    light: CUT + `
vec3 ember(float t){vec3 hue=hueL(.55,2.0);vec3 a=mix(vec3(0),mix(vec3(.34,.018,.004),hue*.55,.40),ss_(.02,.30,t));
 a=mix(a,mix(vec3(1.0,.22,.03),hue,.35),ss_(.28,.56,t));a=mix(a,vec3(1.,.60,.16),ss_(.56,.80,t));return mix(a,vec3(1.,.93,.74),ss_(.82,1.,t));}
vec3 light(Surf s){float k=uK;if(k>=.985)return base_light(s);
 float a=uCut;float cv,tip;vec3 b=cut_(s,a,cv,tip);gBlank=1.;Surf w=surf(s.p);gBlank=0.;b=dusted(s,w,b,cv,0.,${breathAt(.60,.90)});
 vec3 c=b;
 if(s.g.x<uGw*5.&&uGlyph>.5){
  float grain=noise(s.p*24.+uSeed);
  // hot until the whole sign stands there; then the quench, the first stroke first, in patches
  float born=${bornAt(SHORT)};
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
  c+=vec3(1.,.92,.74)*tip*exp(-sq(s.g.x/(uGw*.9)))*1.1;}
 return c;}`,
    above: puff(0.6, 0.9),
  },
}

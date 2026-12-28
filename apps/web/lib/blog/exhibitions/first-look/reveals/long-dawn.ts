/**
 * The long dawn: night, then a low warm day rising from one side. The crests
 * catch first, the sign is cut in raking light, and the polish answers once.
 */
import { smoothstep } from "../math"
import type { Rgb, RevealKind } from "./types"

/** Night blue, a dusky rose, a peach, then the paper: the room's colour along the reveal. */
function sky(k: number, paper: Rgb): Rgb {
  const stops: Array<[number, Rgb]> = [
    [0, [24, 30, 54]],
    [0.22, [62, 62, 100]],
    [0.42, [150, 122, 140]],
    [0.62, [232, 196, 170]],
    [0.82, [244, 226, 200]],
    [1, paper],
  ]
  let i = 1
  while (i < stops.length - 1 && k > stops[i][0]) i++
  const [a, from] = stops[i - 1]
  const [b, to] = stops[i]
  const t = Math.max(0, Math.min(1, (k - a) / (b - a)))
  const channel = (j: number) => Math.round(from[j] + (to[j] - from[j]) * t)
  return [channel(0), channel(1), channel(2)]
}

export const longDawn: RevealKind = {
  id: "long-dawn",
  duration: 3,
  // One small nod of the light at the end; back to rest before the last frame.
  tilt: (k) => {
    const nod = smoothstep(0.64, 0.78, k) * (1 - smoothstep(0.82, 0.99, k))
    return [0.55 * nod, -0.34 * nod]
  },
  room: (k) => 1 - 0.76 * (1 - smoothstep(0.06, 0.86, k)),
  sky,
  shaders: {
    light: `
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);
 // The tool: the finished stone only shows where it has passed; everywhere else is the bare bake, down to its
 // ambient shade (the finished one already darkens around grooves that do not exist yet).
 vec2 cut=carve(s,ss_(.24,.60,k));float cv=cut.x,tip=cut.y;
 gBlank=1.;Surf w=surf(s.p);vec3 b=base_light(w);gBlank=0.;
 float m=max(cv*(1.-smoothstep(uGw*2.0,uGw*3.6,s.g.x))*step(s.g.x,9.),ss_(.60,.76,k));
 if(m>.001)b=mix(b,base_light(s),m);
 vec3 n=normalize(mix(w.n,s.n,m));float h=mix(w.h,s.h,m),cav=mix(w.cav,s.cav,m);
 vec2 Ld=normalize(keyDir().xy);
 float rake=1.-ss_(.50,.92,k);                       // how low the sun still is
 float el=mix(.13,.95,ss_(.10,.95,k));
 vec3 S=vec3(Ld*cos(el),sin(el));
 float face=dot(n.xy,Ld);                            // + a slope that looks at the sunrise
 // the horizon drops: one broad front from the sun's side, the high edges a little ahead of it
 // the front reads the bare stone only: the sign has no say in where the light goes
 float bare=dot(w.n.xy,Ld),score=.70*dot(s.p/uHalf,Ld)+.10*s.dome+.40*bare-.12*w.cav;
 // the stone's own grain, fixed: it frays the shadow line where the polish is too smooth to do it
 score+=(noise(s.p*13.+uSeed)-.5)*.10+(noise(s.p*37.+uSeed*2.)-.5)*.08+clamp(bare*3.,-1.,1.)*.05;
 float th=mix(.96,-1.34,ss_(0.,.56,k));
 // only real edges (a lip, a crystal, a bed) run ahead of the front: the swell of the polish waits for it
 float crest=smoothstep(.26,.55,bare);
 float sun=max(smoothstep(th-.16,th+.16,score),.85*crest*smoothstep(th-.62,th-.34,score))*ss_(.02,.14,k);
 gBlank=step(m,.5);float sh=reliefShadow(s.p,h,S,.09+.26*rake,1.5);gBlank=0.;
 sh=mix(1.,smoothstep(0.,.62,sh),rake);             // real walls cast long shadows; a gentle swell of the polish does not
 // night: the stone is there, blue and nearly colourless
 // night keeps the matter and loses the glints: a bright reflection in the dark would read as a lamp
 vec3 soft=b/(1.+max(lum(b)-.06,0.)*5.);
 vec3 night=mix(soft,vec3(lum(soft)),.74)*vec3(.29,.43,.86)+vec3(.003,.006,.018)*(1.-s.n.z*.5);
 // a cool rim of night sky on the side away from the sun, read on the bare stone only: the outline, not the sign
 night+=vec3(.05,.08,.20)*sat(-dot(w.n.xy,Ld))*(1.-w.n.z);
 vec3 warm=mixLab(vec3(1.,.66,.36),vec3(1.),ss_(.34,.90,k));
 float form=clamp(1.+rake*.58*face*smoothstep(.02,.30,abs(face)),.55,1.42);
 // warm light, but the stone keeps its own hue: a green must not turn to khaki
 vec3 gold=b*warm*1.08;gold=mix(gold,b*(lum(gold)/max(lum(b),.002)),.66*rake);
 // and a low sun never burns a pale bed: the top of the range is held until it is high
 vec3 lit=gold*form;float hi=lum(lit);lit*=mix(1.,(min(hi,.26)+max(hi-.26,0.)*.30)/max(hi,.002),rake);
 // the finished stone's own hue at the low sun's lightness: warmth lives in the sky and on the crests
 vec3 L=toLab(lit),B=toLab(b);L.yz=B.yz*clamp(L.x/max(B.x,.05),.8,1.15);lit=mix(lit,fromLab(L),rake);
 vec3 day=mix(night*1.15,lit,mix(.26,1.,sh));
 // gold on what the low sun grazes: crests and slopes turned to it, never the flat field
 float graze=smoothstep(.22,.50,bare)*sat((face-.10)*1.9)+.8*sat(-cav*8.-.40);
 // the crest light leans to the body's own colour, so orange on green never adds up to khaki
 day+=mix(vec3(1.,.50,.13),b/max(lum(b),.02)*vec3(.62,.46,.30),.6*sat(2.*(b.g-b.r)/max(b.g,.01)))*(.030+.40*min(lum(b),.16))*sat(graze)*sh*rake;
 vec3 c=mix(night,day,sun);
 // inside the cut: the far wall takes the first sun, the near wall keeps the night
 float gr=m*cv*(1.-smoothstep(uGw*1.15,uGw*1.75,s.g.x))*step(s.g.x,9.);
 if(gr>0.){float farW=sat((face-.02)*3.),nearW=sat((-face-.05)*1.8);float lo=1.-ss_(.62,.94,k);
  c*=1.-.45*gr*nearW*lo;
  // sunlit fresh stone in the body's own colour, broken by the grain so it never draws a second line
   c+=(b*vec3(2.4,1.5,.6)+vec3(.05,.022,.004))*(.55+.90*noise(s.p*60.+uSeed))
     *(.22+.78*smoothstep(.28,.66,noise(s.p*23.+uSeed*3.)))*mix(.74,.55,sat(2.*(b.g-b.r)/max(b.g,.01)))*gr*farW*sun*lo*mix(.45,1.,sh);}
 // freshly broken stone under the point of the tool: matter, not a flame
 c=mix(c,c*1.5+warm*.035,tip*smoothstep(uGw*1.5,uGw*.5,s.g.x)*.45*sun);
 c=mix(c,b,ss_(.62,.90,k));
 // full morning: the polish answers once, what the stone already has, and what is already bright is left alone
 float ans=ss_(.66,.78,k)*(1.-ss_(.82,.98,k));
 if(ans>0.){vec3 Hf=normalize(keyDir()+s.v);float nh=sat(dot(s.n,Hf)),rg=1.-smoothstep(.22,.60,lum(c));
  c*=1.+ans*rg*(.24+1.15*pow(nh,12.))*vec3(1.,.90,.72);
  c+=vec3(1.,.74,.40)*pow(nh,70.)*smoothstep(.60,.76,noise(s.p*41.+uSeed*5.))*ans*.75;}
 return c;}`,
    ground: `vec4 ground(vec2 p,float d){vec4 g=base_ground(p,d);float k=uK;if(k>=1.)return g;
 // the shadow on the paper: long at first light, gathering back under the stone
 vec2 Ld=normalize(keyDir().xy);float len=mix(.95,.16,ss_(.06,.94,k));float sun=ss_(.10,.40,k);
 float a=smoothstep(-.10,.14,inside(p+Ld*len*.34))*.40+smoothstep(-.20,.22,inside(p+Ld*len*.68))*.34+smoothstep(-.28,.30,inside(p+Ld*len))*.26;
 a*=.34*sun*smoothstep(1.78,1.05,length(p));
 float w=ss_(.58,.97,k);
 // the stone's own coloured pool of light has no business before the sun: shadow only
 float ga=g.a*.55;vec4 low=vec4(vec3(.005,.005,.015)*(a+ga*(1.-a)),a+ga*(1.-a));
 return mix(low,g,w);}`,
  },
}

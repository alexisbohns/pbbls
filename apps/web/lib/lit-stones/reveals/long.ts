/** The long reveals: dawn (the room goes dark, the cut opens on light), ember and breath. */
import { bump } from "../math"
import type { RevealKind } from "./types"

export const dawn: RevealKind = {
  id: "dawn",
  duration: 3.4,
  room: (k) => 1 - 0.9 * bump(k, 0.02, 0.14, 0.66, 0.96),
  shaders: {
    light: `
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);
 float room=1.-ss_(.0,.12,k)*(1.-ss_(.62,.98,k));float a=ss_(.10,.46,k),cv,tip;vec3 b=staged(s,a,cv,tip);
 float W=uGw*3.2;vec2 q=(s.p-uGbox.xy)/uHalf;float r=length(q);
 // the wave follows the matter: bright grains catch first
 float lb=lum(b);float wave=ss_(.30,.66,k)*1.75;float lit=smoothstep(wave,wave-.70,r-(lb-.25)*.55)*step(.0001,wave);
 float swell=ss_(.30,.60,k)*(1.-ss_(.66,1.,k));
 vec3 own=b*(1.15+.9*swell);
 vec3 through=mixLab(hueL(.50,1.7),hueL(.93,1.0),sat(.25+lb*1.1+.45*(1.-r)*s.dome))*mix(.35,1.,s.dome);
 float deep=smoothstep(.02,.55,lb);vec3 inner=mix(own,through*(.18+1.35*deep),.50*swell);
 vec3 dark=b*.46+vec3(.16,.20,.30)*pow(1.-s.n.z,3.)*.10; // dusk, not night: the matter stays in sight
 vec3 c=mix(dark,b,room);c=mix(c,max(inner,c),lit*(1.-ss_(.80,1.,k)));
 // the cut: a slit onto the light inside
 float open=ss_(.10,.14,k)*(1.-ss_(.62,.92,k))*cv*step(s.g.x,9.);
 float slit=smoothstep(uGw*1.15,uGw*.35,s.g.x)*open;float gf=glyphFar(s.p);float halo=exp(-gf/(uGw*2.6))*ss_(.10,.30,k)*(1.-ss_(.62,.92,k));
 vec3 hot=mix(hueL(.90,1.2),vec3(1.,.985,.95),.65);
 c+=hueL(.78,1.6)*halo*.34*(.5+.8*lb);c=mix(c,hot*1.12,slit*.94);
 c+=hot*tip*exp(-sq(s.g.x/(uGw*1.5)))*1.3;
 return c;}`,
  },
}

/** The cut is hot; it cools slowly, without noise. */
export const ember: RevealKind = {
  id: "ember",
  duration: 4,
  room: (k) => 1 - 0.62 * bump(k, 0.0, 0.12, 0.55, 0.95),
  shaders: {
    light: `
vec3 ember(float t){ // 0 cold → 1 white-hot, bent to the emotion's hue on its way down
 vec3 hue=hueL(.55,2.0);vec3 a=mix(vec3(0),mix(vec3(.30,.015,.004),hue*.55,.45),ss_(.02,.30,t));a=mix(a,mix(vec3(1.0,.20,.03),hue,.35),ss_(.25,.55,t));a=mix(a,vec3(1.,.62,.20),ss_(.52,.78,t));return mix(a,vec3(1.,.95,.80),ss_(.78,1.,t));}
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);float cv,tip;float a=ss_(.06,.48,k);vec3 b=staged(s,a,cv,tip);
 float room=1.-.40*ss_(.0,.12,k)*(1.-ss_(.52,.95,k));
 // each point of the cut has its own age
 float born=.06+.42*sat(s.g.y);float age=max(k-born,0.);
 float grain=.75+.5*noise(s.p*26.+uSeed);
 float T=cv*step(s.g.x,9.)*step(born,k)*exp(-age*5.2*grain)*(1.-ss_(.80,.97,k));
 float in_=smoothstep(uGw*1.25,uGw*.3,s.g.x);
 vec3 c=b*room;
 float gf=glyphFar(s.p);float reach=exp(-max(gf-uGw,0.)/(uGw*(1.6+5.*age)));
 float face=.45+.55*s.ao;
 c+=b*ember(T*.72)*reach*(1.-in_)*2.6*face+ember(T*.55)*reach*(1.-in_)*.16;
 c=mix(c,ember(T)*(.75+.5*grain*.7),in_*sat(T*3.2));
 c+=vec3(1.,.9,.7)*tip*exp(-sq(s.g.x/(uGw*1.1)))*1.3;
 return c;}`,
  },
}

/** The dust of the tool covers the stone; one breath, and it is there. */
export const breath: RevealKind = {
  id: "breath",
  duration: 2.8,
  room: () => 1,
  shaders: {
    light: `
float bf(vec2 p){return dot(p/uHalf,normalize(vec2(.90,.32)))+(fbm(p*2.6+uSeed,4)-.5)*.75;}
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);float cv,tip;float a=ss_(.04,.44,k);vec3 b=staged(s,a,cv,tip);
 vec3 pn=s.n;float pa=s.ao;if(cv<.999){gBlank=1.;Surf w0=surf(s.p);gBlank=0.;pn=mix(w0.n,s.n,cv);pa=mix(w0.ao,s.ao,cv);} // the dust lies on the bare stone until the tool has passed
 float pos=mix(-1.7,1.9,ss_(.50,.78,k));float gone=smoothstep(.16,-.16,bf(s.p)-pos);
 float dn=fbm(s.p*7.+uSeed,4),fine=noise(s.p*70.+uSeed);
 float near=exp(-max(s.g.x-uGw*.9,0.)/(uGw*3.))*cv*step(s.g.x,9.);
 float cover=sat(.52+.75*(dn-.5)+.30*(fine-.5)+.35*near*ss_(.05,.45,k))*(.55+.45*pn.z);cover*=1.-gone;
 cover*=mix(1.,.45,smoothstep(uGw,uGw*.5,s.g.x)*cv);
 float nl=sat(dot(normalize(pn+vec3(noise(s.p*30.)-.5,noise(s.p*30.+7.)-.5,0.)*.35),keyDir()));
 vec3 powder=mixLab(vec3(.72,.69,.63),hueL(.80,.7),.35)*(.42+.62*nl)*mix(.6,1.,pa);
 vec3 c=mix(b,powder,cover);float sw=exp(-sq((bf(s.p)-pos)/.20))*ss_(.50,.55,k)*(1.-ss_(.74,.80,k));c=mix(c,powder*1.12,sw*.45*smoothstep(.35,.7,noise(s.p*9.-vec2(k*22.,k*7.)+uSeed)));
 c=mix(c,vec3(.96,.94,.90),tip*smoothstep(uGw*2.6,uGw*.4,s.g.x)*.7);return c;}`,
    above: `vec4 above(vec2 p,float d){vec4 a=base_above(p,d);float k=uK;if(k>=1.||k<.5)return a;float t=(k-.5)/.42;if(t>1.)return a;
 vec2 dir=normalize(vec2(.90,.32));vec2 q=p-dir*t*1.25;float w=exp(-sq((dot(q/uHalf,dir)+.1)/.75))*exp(-sq(dot(p,vec2(-dir.y,dir.x))/.62));
 float n=fbm(vec2(dot(p,dir)*2.2-t*5.,dot(p,vec2(-dir.y,dir.x))*5.)+uSeed,4);float v=smoothstep(.42,.80,n)*w*(1.-t)*ss_(0.,.15,t)*.55*smoothstep(1.86,1.2,length(p));
 vec3 c=enc(vec3(.80,.77,.71));return vec4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}`,
  },
}

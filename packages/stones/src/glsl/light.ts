/** The light pass around a concept's `light`, `ground` and `above`. */

export const LIGHT_HEAD = `
struct Surf{vec2 p;float d;float dome;float h;vec3 n;vec3 v;vec3 albedo;float rough;vec3 m;float ao;float cav;vec2 g;};
#ifdef CER
uniform sampler2D tRelief0,tMat0,tGeo0;
vec4 texR(vec2 u){if(gBlank>.5)return texture(tRelief0,u);return texture(tRelief,u);}
vec4 texM(vec2 u){if(gBlank>.5)return texture(tMat0,u);return texture(tMat,u);}
vec4 texG(vec2 u){if(gBlank>.5)return texture(tGeo0,u);return texture(tGeo,u);}
#else
#define texR(u) texture(tRelief,u)
#define texM(u) texture(tMat,u)
#define texG(u) texture(tGeo,u)
#endif
// The cut of a dark stone. Nothing is laid in it: the rock itself, freshly broken, dull, in its own grey.
vec3 rawCut(vec3 c,Surf s){
 vec2 p=s.p;if(uGlyph<.5)return c;float d=signAt(p).x;if(d>uGw*3.)return c;
 float big=smoothstep(64.,130.,uPx);
 float w=uGw*mix(1.62,1.40,big)*mix(.86,.80,big)*(1.+(noise(p*8.+uSeed)-.5)*.30*big);
 vec4 v=voro(p*27.+uSeed*3.);                                            // the planes the rock broke along
 float bite=((noise(p*50.+uSeed)-.5)*.16-step(.58,v.w)*smoothstep(.55,.15,v.x)*.14)*big;
 float u=d/w+bite,aa=uAA/w;if(u>1.7)return c;
 vec2 Ld=normalize(keyDir().xy);float e=max(uAA*1.5,w*.22);
 vec2 g=vec2(signAt(p+vec2(e,0.)).x-signAt(p-vec2(e,0.)).x,signAt(p+vec2(0.,e)).x-signAt(p-vec2(0.,e)).x);
 float face=dot(g/max(length(g),1e-5),Ld);                               // +1 the wall by the lamp, -1 the far one
 float gr=(noise(p*mix(40.,88.,big)+uSeed)-.5)*mix(1.3,1.,big),pl=(v.z-.5)*big;
 vec3 k=toLab(PRI(0));vec2 own=k.yz*min(1.,.030/max(length(k.yz),1e-4));   // the rock's own tint, a step paler: its dust
 float in_=smoothstep(1.+aa,1.-aa,u);
 // what the wall by the lamp hides: a hard shadow, on that side only
 float hid=smoothstep(.80-aa,.80+aa,signAt(p+Ld*w*mix(.68,.62,big)).x/w+bite);
 float L_=mix(mix(.27,.33,big)+.20*(1.-big)*smoothstep(.42,.06,abs(face)),mix(.82,.70,big),smoothstep(mix(-.14,.10,big),mix(-.42,-.62,big),face*mix(u,smoothstep(0.,.55,u),big)));
 L_+=gr*.13+pl*.12;L_-=.16*smoothstep(.62,.80,noise(p*15.+uSeed*2.))*big;  // unevenly struck
 L_=mix(L_,mix(.08,.125,big)+gr*.04,hid);
 vec3 cut=fromLab(vec3(L_,own))*mix(1.,.86,uNight);
 // the far edge has crumbled a little and takes the lamp
 float lip=smoothstep(1.-aa,1.+aa,u)*(1.-smoothstep(1.10,1.42,u))*smoothstep(.25,.85,-face)*mix(.8,smoothstep(.35,.62,noise(p*31.+uSeed)),big);
 c+=fromLab(vec3(.46,own))*lip*mix(.30,.70,big);
 return mix(c,cut,in_);}
float H(vec2 p){return texR(p/2.3+.5).r;}
Surf surf(vec2 p){Surf s;s.p=p;vec4 sh=shapeAt(p);s.d=sh.r;s.dome=sqrt(max(sh.g,0.));vec4 a=texR(p/2.3+.5),b=texM(p/2.3+.5),c=texG(p/2.3+.5);
 s.h=a.r;s.m=a.gba;s.albedo=b.rgb;s.rough=b.a;s.n=vec3(c.rg,sqrt(max(0.,1.-dot(c.rg,c.rg))));s.ao=c.b;s.cav=c.a;s.v=vec3(0,0,1);s.g=glyphAt(p);return s;}
// Relief shadow: marches the height map toward the light, so a groove's wall shades its bed and moves with the tilt. 1 = lit.
float reliefShadow(vec2 p,float h,vec3 L,float len,float soft){float r=1.;vec2 dir=L.xy/max(L.z,.15);float st=len/10.;for(int i=1+uFrom;i<=10;i++){float t=st*(float(i)-.5*h21(p*917.));float k=(H(p+dir*t)-(h+t))/(t+.004);r=min(r,1.-sat(k*soft));}return r;}
struct Pbr{float f0;float coat;float sss;vec3 sssCol;float shadow;float envGain;};
Pbr pbrDefaults(){return Pbr(.04,0.,0.,vec3(1),1.,1.);}
// The default lit surface: soft-window key, sky/paper ambient, GGX, blurred studio reflection, optional clear coat (wet / polished) and wrap SSS.
vec3 pbr(Surf s,Pbr q){vec3 L=keyDir(),V=s.v,N=s.n,Hh=normalize(L+V);float nl=dot(N,L),nv=max(N.z,.03);
 float sh=mix(1.,reliefShadow(s.p,s.h,L,.10,2.2),q.shadow);
 vec3 wrap=q.sssCol*q.sss;vec3 dif=max((nl+wrap)/(1.+wrap),0.)*mix(vec3(sh),vec3(1),wrap*.6);
 vec3 key=vec3(1.,.95,.875)*1.18;vec3 amb=mix(mix(paper()*.26,vec3(.05,.047,.05),uNight),mix(vec3(.40,.42,.47),vec3(.15,.16,.20),uNight),N.y*.35+.5+.15*N.z);
 vec3 c=s.albedo*(key*dif*mix(1.,.72,uNight)+amb*s.ao);
 float a=max(s.rough,.04);float sp=ggx(max(dot(N,Hh),0.),a)*fres(dot(V,Hh),q.f0)*max(nl,0.)*sh*.55;
 vec3 R=reflect(-V,N);c+=key*sp*smoothstep(.10,.38,a);
 c+=env(R,a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);
 if(q.coat>0.){float f=fres(nv,.045)*q.coat;c=c*(1.-f)+env(R,.05)*f*mix(.35,1.,sh)*s.ao;}
 return c;}
// ── refraction helpers (translucent stones) ──
// March inside a dome from the surface point; returns entry-refracted direction. Use it to look up interior layers with parallax: q = p + r.xy/-r.z*depth
vec3 refr(vec3 n,float eta){return refract(vec3(0,0,-1),n,1./eta);}
// The far-side glow of a lit translucent cabochon: light entering at the key's side pools on the opposite wall.
float cabGlow(Surf s){vec3 L=keyDir();vec2 q=s.p/uHalf;return sat(.5-dot(q,normalize(L.xy))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
// ── cut gem: a convex solid bounded by uPlanes (JS builds them: kit/cuts.js) ──
// First hit seen from above. Returns plane index, z height at p.
float gemExit(vec3 o,vec3 d,out int k){float t=1e3;k=-1;for(int i=uFrom;i<48;i++){if(i>=uPlaneN)break;float dn=dot(uPlanes[i].xyz,d);if(dn<=1e-4)continue;float tt=(uPlanes[i].w-dot(uPlanes[i].xyz,o))/dn;if(tt<t){t=tt;k=i;}}return max(t,0.);}
// What a ray sees when it leaves the gem: the studio above, the paper (in the stone's own shade) below.
vec3 gemEnv(vec3 d){return env(d,.06)+ (d.z<0.?paper()*mix(.55,.2,uNight)*smoothstep(0.,-.8,d.z)*.6:vec3(0));}
// One wavelength-ish trace: absorption per unit length 'sigma' (linear RGB), index 'ior'. 5 bounces.
vec3 gemTrace(vec3 o,vec3 n,vec3 sigma,float ior,float edge){vec3 d=refract(vec3(0,0,-1),n,1./ior);vec3 T=vec3(1),c=vec3(0);
 for(int b=0;b<5;b++){int k;float t=gemExit(o,d,k);if(k<0)break;o+=d*t;T*=exp(-sigma*t);vec3 m=uPlanes[k].xyz;vec3 r=refract(d,-m,ior);float ci=dot(d,m);
  if(dot(r,r)>0.){float f=fres(sqrt(max(0.,1.-ior*ior*(1.-ci*ci))),.05);c+=T*(1.-f)*gemEnv(r);T*=f;}
  d=reflect(d,m);o+=d*1e-4;if(max(T.r,max(T.g,T.b))<.01)break;}
 return c+T*vec3(.10);}
// Dispersion: three traces at slightly different indices.
vec3 gemFire(vec3 o,vec3 n,vec3 sigma,float ior,float disp){return vec3(gemTrace(o,n,sigma,ior-disp,0.).r,gemTrace(o,n,sigma,ior,0.).g,gemTrace(o,n,sigma,ior+disp,0.).b);}
// ── default ground: contact + cast shadow on the paper. rgb premultiplied (linear), a = opacity ──
// Light and close on purpose: a dark shadow thrown far makes the stone look like a flat plate. Every matter follows it.
// through, glow: light that crossed a translucent stone and pools on the paper, tinted (0 = opaque stone).
vec4 groundShadow(vec2 p,float thick,vec3 through,float glow){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.45)*thick;
 float far=smoothstep(-.24,.20,inside(p-off)),near=smoothstep(-.07,.07,inside(p-off*.40)),con=smoothstep(-.016,.018,inside(p-off*.07));
 float a=sat(far*.15+near*.20+con*.44)*mix(1.,1.7,uNight);
 vec3 tint=mix(vec3(.060,.040,.022),vec3(0),uNight);
 float pool=smoothstep(-.02,.40,inside(p-off*1.15))*glow;
 return vec4(mix(tint,through*.8,sat(pool*.8))*a+through*pool*.16*(1.-a),sat(a+pool*.10))*.6;}
`

export const LIGHT_TAIL = `
void main(){vec2 p=vP;float d=edgeOf(p,inside(p));float cov=smoothstep(-uAA,uAA,d);vec4 g=ground(p,d);vec3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):vec3(0)))*g.a;vec4 under=vec4(c,g.a);
 vec4 col=under;if(cov>0.){Surf s=surf(p);vec3 L=light(s);vec3 e=enc(tonemap(L));col=vec4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 vec4 a=above(p,d);col=vec4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=vec4(0);}`

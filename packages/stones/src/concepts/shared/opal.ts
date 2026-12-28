/**
 * The matter the two opals share: the rock they grew in, the fire, and the cut of
 * the sign. A white opal is a pebble of milk under a pale crust; the other is a
 * sandstone crossed by seams of opal. `WHITE` says which.
 */
import { CUT_COMMON } from "./leaf-cut"
import type { StoneConcept } from "../../types"

const COMMON = `
float side(){return h11(uSeed+5.)>.5?1.:-1.;}
// the middle of the grain a point belongs to
vec2 grainOf(vec2 p,float sc){vec2 x=p*sc,n=floor(x),f=fract(x),best=vec2(0.);float md=9.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(i,j),q=g+h22(n+g);float d=dot(q-f,q-f);if(d<md){md=d;best=n+q;}}return best/sc;}
// a broken line, straight between its corners: rock cracks, it does not wave
float crank(float t,float k){float i=floor(t),f=fract(t);return mix(h11(i*1.7+k),h11((i+1.)*1.7+k),smoothstep(.12,.88,f))-.5;}
// 1 in a list, 0 as soon as a stone is looked at: there the seams must hold in a few pixels
float tiny(){return 1.-smoothstep(62.,96.,uPx);}
// one seam of opal in the sandstone. x: distance to its wall, y: across, z: along, w: number
vec4 seamRaw(vec2 p){vec4 best=vec4(9.,0.,0.,0.);
 for(int i=1+uFrom;i<4;i++){if(i>=uDataN)break;vec4 V=uData[i];if(V.w<=0.)continue;float fi=float(i),so=uSeed*1.7+fi*13.;
  float t=dot(p,vec2(-V.y,V.x)),x=dot(p,V.xy)-V.z;
  x+=crank(t*2.7+so,so)*.085+crank(t*7.3+so,so+3.)*.034+crank(t*17.+so,so+5.)*.013;
  float a=crank(t*3.3+so*2.,so+7.)+.5,b=crank(t*9.+so*3.,so+9.)+.5;
  float w=V.w*(.22+1.35*a*a+.55*b*a)+.25/uPx;w=mix(w,max(w*1.05,V.w*.42)+.62/uPx,tiny());
  float e=abs(x)-w;if(e<best.x)best=vec4(e,clamp(x/max(w,.004),-1.,1.),t+fi*3.7,fi);}
 return best;}
vec4 veinAt(vec2 p){float so=uSeed;
 vec2 q=p+(vec2(noise(p*9.+so),noise(p*9.+so+5.))-.5)*.030;
 vec2 g=mix(q,mix(grainOf(q,24.),grainOf(q,58.),.55),.84);                 // the opal took the place of whole grains
 vec4 V=seamRaw(g);
 // pieces of the rock left standing inside the wide places
 vec4 is=voro(q*10.5+so*2.);float isle=is.y/10.5-.006;
 if(tiny()<.5&&is.z>.70&&V.x<-.004)V.x=max(V.x,isle);
 return V;}
// The veins of the white opal are its own fire: it ran through the milk while the gel was soft, all one way, as the
// colour runs in marble. x: how much fire, y: the heart of the vein, z: a slow number
vec3 marble(vec2 p){float so=uSeed*1.3,a=.55+(h11(so+2.)-.5)*1.3;
 vec2 q=rot(a)*p*vec2(.60,1.55)+so;
 vec2 w=vec2(fbm(q*1.1+3.,4),fbm(q*1.1+11.,4))-.47,w2=vec2(fbm(q*2.6+w*2.+5.,4),fbm(q*2.6+w*2.+17.,4))-.47;
 q+=w*1.05+w2*.34;
 float f=noise(q*1.05+so*2.)+.22*(noise(q*2.3+so)-.5),f2=noise(q*1.9+so*4.+7.)+.22*(noise(q*4.+so)-.5);
 float d=abs(f-.5),d2=abs(f2-.5),slow=noise(p*1.6+so*5.),wd=mix(.020,.105,slow*slow*1.4);
 float one=exp(-sq(d/wd)),two=exp(-sq(d2/(wd*.50)))*smoothstep(.38,.66,noise(p*1.9+so*7.))*.85;
 if(uSize==0)two*=.4;
 return vec3(max(one,two),max(exp(-sq(d/(wd*.30))),two*exp(-sq(d2/(wd*.18)))),slow);}
// x: distance to the wall of the opal, below 0 inside it; y: 0 at the wall, 1 well inside
vec2 seamAt(vec2 p,float d){vec2 q=p/uHalf;float so=uSeed*1.3;
 float rag=(noise(p*13.+so)-.5)*.040+(noise(p*34.+so)-.5)*.020+(noise(p*80.+so)-.5)*.008;
 if(!WHITE){vec4 V=veinAt(p);return vec2(V.x,sat(-V.x/.05));}
 vec2 r=q/max(length(q),1e-3);float slow=noise(r*1.5+so),mid=noise(r*3.6+so*2.);
 float W; vec2 n=normalize(vec2(side()*.70,-.70));
 W=.012+.150*pow(sat(.5+.5*dot(r,n)+(slow-.5)*.55),2.2)+.055*mid;   // all the way round, heavy on one flank
 if(tiny()>0.)W*=1.-.26*tiny();
 float e=W-d+rag;return vec2(e,sat(-e/.10));}
// the rock the opal grew in
vec3 hostTint(out vec2 hu,out float ch){vec3 k=toLab(PRI(0));hu=k.yz/max(length(k.yz),.001);ch=min(length(k.yz),.13)*(1.-greyness());
 if(greyness()>.12&&uEmo>1){vec3 k1=toLab(PRI(1));hu=k1.yz/max(length(k1.yz),.001);ch=min(length(k1.yz),.13)*.55;}
 return WHITE?vec3(.735,mix(vec2(.012,.038),hu*ch*.40,.45)):vec3(.775,mix(vec2(.010,.030),hu*ch*.40,.55));}
`

const BAKE = `
void bake(vec2 p,float d,float dome,inout Bake b){
 float so=uSeed*.173,lod=smoothstep(40.,110.,uPx);
 float n2=noise(p*31.+so),n3=noise(p*78.+so),n4=noise(p*150.+so);
 vec4 gB=voro(p*29.+so+vec2(n3,n4)*.7),gC=voro(p*58.+so*2.);
 float h=.50*dome+(noise(p*1.35+so)-.5)*.11*smoothstep(0.,.6,dome)+(noise(p*3.1+so*2.)-.5)*.024*dome,hs=h;
 vec2 hu;float ch;vec3 host=hostTint(hu,ch);
 vec2 S=seamAt(p,d);float aa=uAA+.002,in_=smoothstep(aa,-aa,S.x);
 // ── rock: fine beds; round a white opal they follow its wall
 float ba=.35+(h11(uSeed+3.)-.5)*.7;vec2 bp=rot(ba)*p;
 float bed=noise(vec2(bp.x*1.3,bp.y*11.+fbm(p*2.4+so,3)*4.)+so),fine=noise(vec2(bp.x*3.,bp.y*34.+fbm(p*2.4+so,3)*9.)+so);
 if(WHITE){bed=noise(vec2(S.x*26.+fbm(p*4.+so,3)*3.,so));fine=noise(vec2(S.x*70.+fbm(p*5.+so,3)*6.,so+3.));}
 float m=fbm(p*2.+so*3.,4);
 vec2 c2=host.yz*(1.+.9*(.5-bed));
 vec3 a=fromLab(vec3(host.x+.10*(m-.47)+(WHITE?.17:.085)*(bed-.5)+(WHITE?.10:.045)*(fine-.5)*lod,c2));
 vec3 dark=fromLab(vec3(host.x-.24,c2*1.5)),pale=fromLab(vec3(host.x+.11,c2*.5));
 float spD=step(.80,gB.z)*smoothstep(.38,.16,gB.x+(n3-.5)*.3),spL=step(.78,gB.w)*smoothstep(.36,.14,gB.x+(n4-.5)*.3)*(1.-spD);
 a=mix(a,dark,spD*.30*lod*smoothstep(.35,.65,noise(p*3.+so*4.)));a=mix(a,pale,spL*.60*lod);
 float silt=1.+((gC.z-.5)*.20*step(.4,gC.w)+(n2-.5)*.09+(n3-.5)*.18+(n4-.5)*.16)*lod;a*=silt;
 float gh=((n3-.5)*.0042+(n4-.5)*.0026+(n2-.5)*.0030-spD*.0034+spL*.0024)*lod;
 h+=gh;if(WHITE)h+=(noise(p*17.+so)-.5)*.016*lod+(fine-.5)*.004*lod;
 vec4 v3=voro(p*9.+so*5.);float pit=step(.95,v3.z)*smoothstep(.17,.03,v3.x)*lod;h-=pit*.010;a*=1.-pit*.35;
 float rim=smoothstep(WHITE?.030:.060,.0,S.x)*(1.-in_);
 a=mix(a,fromLab(vec3(WHITE?.46:.40,mix(vec2(.032,.045),hu*ch*.6,.35))),rim*(WHITE?1.:.72)*mix(.40,.85,smoothstep(.35,.65,noise(p*13.+so))));
 // the crust has a thickness: it stands over the opal and breaks down to it
 float stand=WHITE?.034*smoothstep(-.004,.040,S.x)*(.7+.6*noise(p*7.+so)):-.012*smoothstep(0.,.05,S.x);
 h=mix(h,hs,in_)+stand;
 b.rough=mix(.90,.16,in_);
 // ── the sign, really cut: through the opal, down to a dark, polished floor
 vec2 gl=signAt(p);
 float w=uGw*mix(1.42,1.40,lod),bite=(noise(p*44.+so)-.5)*(WHITE?.10:.06)*lod-smoothstep(.74,.92,noise(p*22.+so*3.))*(in_>.5?.20:.05)*lod;
 float u=gl.x/w+bite,ga=uAA/w;
 float cut=smoothstep(1.+ga,1.-ga,u),depth=smoothstep(1.,WHITE?.60:.30,u);
 float floor_=smoothstep(.76,.60,u+(n2-.5)*.18);                       // where the floor is reached
 h-=w*(WHITE?1.05:1.30)*depth;h+=cut*((n3-.5)*.006+(n2-.5)*.008)*lod*.18;
 vec3 bed_=fromLab(vec3(.215,hu*min(ch,.045)))*(.85+.3*noise(p*24.+so*2.));
 vec3 wall=mix(a*.80,fromLab(vec3(.80,hu*.026+vec2(.004,.012)))*(.86+.28*n3),in_);
 a=mix(a,mix(wall,bed_,floor_),cut);
 if(uPx<70.)a=mix(a,bed_*mix(.80,1.,lod),smoothstep(1.,.55,u)*(1.-lod));
 b.rough=mix(b.rough,mix(.6,.50,floor_),cut);
 b.h=h;b.albedo=a;b.m=vec3(in_*(1.-cut),S.y,cut);}`

const FIRE = `
// thousands of tight grains. The hue is a slow field, so neighbours agree; only the light jumps from grain to grain.
vec3 opal(Surf s,float deep,float sh){
 vec2 p=s.p;vec3 N=s.n;vec2 par=p-N.xy*.05+uTilt*.016;float big=smoothstep(60.,130.,uPx),g=greyness();
 float a0=-.6+(h11(uSeed)-.5)*1.2;vec2 w=par+(vec2(fbm(par*3.+uSeed,3),fbm(par*3.+uSeed+7.,3))-.47)*.22;
 w+=((vec2(noise(p*62.+uSeed),noise(p*62.+uSeed+4.))-.5)*.030+(vec2(noise(p*140.+uSeed),noise(p*140.+uSeed+4.))-.5)*.016)*big;
 vec2 r=rot(a0)*w;vec4 v=voro(r*vec2(20.,36.)*mix(.60,1.,big)+uSeed),v2=voro(r*vec2(46.,58.)+uSeed*2.);
 float field=fbm(w*2.3+uSeed*3.,3),pack=fbm(r*vec2(3.2,5.6)+uSeed*1.7,4);
 float ang=clamp((field-.47)*5.2+(v.z-.5)*.55+dot(uTilt,vec2(.8,.6))*.55,-1.05,.95);
 vec3 base=PRI(0);if(uEmo>1&&fbm(w*2.8+uSeed*6.,3)+(v.w-.5)*.12>(WHITE?.47:.40))base=PRI(1);
 vec3 k0=toLab(PRI(0)),k=toLab(base);float h0=atan(k.z,k.y);vec2 hu=k0.yz/max(length(k0.yz),.001);
 float cg=mix(1.,.45,1.-sat(length(k.yz)*14.));
 float wake=.5+.5*cos(v.w*6.283+field*9.+dot(uTilt,vec2(cos(v.z*6.283),sin(v.z*6.283)))*3.6);
 float gr=mix(.42+.62*v2.z+.55*noise(p*170.+uSeed),1.,1.-big),lu=(.34+.66*wake*wake)*gr,gr1=.90+.20*noise(p*120.+uSeed);
 vec3 col=fromLab(vec3(mix(WHITE?.40:.50,WHITE?.82:.86,lu),mix(.115,.150,wake)*cg*vec2(cos(h0+ang),sin(h0+ang))));
 float milk=fbm(p*vec2(2.2,3.4)+uSeed*4.,4);
 vec3 gel=WHITE?fromLab(vec3(.86+.16*(milk-.45),hu*.020+vec2(.002,.006))):fromLab(vec3(.47+.26*(milk-.45),hu*.030+vec2(-.008,-.020)));
 // toward its wall the opal loses its fire: a band of plain grey-blue jelly, in fine layers
 if(WHITE)gel=mix(fromLab(vec3(.62+.14*noise(vec2(deep*9.+fbm(p*5.+uSeed,2)*2.,uSeed)),hu*.018+vec2(-.004,-.010))),gel,smoothstep(.0,.62,deep));
 float cover=WHITE?smoothstep(.40,.62,pack+(v.z-.5)*.30)*(.55+.45*noise(p*90.+uSeed))*smoothstep(.10,.55,deep):smoothstep(.34,.52,pack+(v.z-.5)*.26)*smoothstep(.0,.34,deep);
 if(WHITE){float f=length((p-uGbox.xy)/(uGbox.zw+.10));cover*=1.-.62*uGlyph*(1.-smoothstep(.55,1.10,f));}
 if(WHITE){vec3 M=marble(p-N.xy*.04+uTilt*.010+(vec2(noise(p*85.+uSeed),noise(p*85.+uSeed+4.))-.5)*.007*big)*smoothstep(.0,.34,deep);
  if(uSize==0)M*=.55;                                                                // a small one keeps its fire scattered
  float calm=mix(1.,smoothstep(uGw*1.3,uGw*5.,signAt(p).x),uGlyph);                 // it thins out beside the sign
  M.xy*=mix(.30,1.,calm);
  // Two layers share the lamp. Lean the stone one way and the deep fire wakes; the other way, the veins do. The light
  // passes from one to the other grain by grain, and sweeps across the face; at rest each holds its own places.
  float turn=dot(uTilt,vec2(.80,-.60))*1.25+(fbm(p*1.5+uSeed*2.3,3)-.47)*2.1+(v.z-.5)*.45,k_=smoothstep(-.75,.85,turn);
  float grain=(v.z-.5)*.20+(pack-.47)*.55,loose=cover*mix(1.,.46,k_*k_)*(1.-.55*M.x*k_*k_);
  float full=smoothstep(.34,.66,M.x+grain);
  cover=max(loose,full*mix(.22,1.,k_)*(.62+.38*noise(p*90.+uSeed))*smoothstep(.10,.50,deep));
  vec2 hv=vec2(cos(h0+ang*.8),sin(h0+ang*.8));
  gel=mix(gel,fromLab(vec3(.79,mix(.014,.060,cg)*hv)),smoothstep(.05,.75,M.x)*mix(.22,.84,k_));                      // the milk takes its colour round it
  gel=mix(gel,fromLab(vec3(.60+.08*(gr1-1.),mix(.02,.105,cg)*hv)),M.y*mix(.42,.84,k_)*(1.-tiny()));                              // and the vein keeps a clear heart, even where it is a hair
  col=mix(col,fromLab(vec3(mix(.36,.76,lu),.140*cg*vec2(cos(h0+ang),sin(h0+ang)))),M.y*.6*k_);}
 if(!WHITE){float y=tiny();cover=mix(cover,.55+.45*cover,y);col=mix(col,fromLab(vec3(mix(.56,.80,lu),.150*cg*vec2(cos(h0+ang),sin(h0+ang)))),y*.8);}
 // in a list: the milk stays as it is, and the fire burns in clean facets, deep ones beside bright ones
 float fire=0.;
 if(WHITE&&tiny()>0.){float y=tiny();
  vec2 fl=rot(a0)*(p+(vec2(fbm(p*2.6+uSeed,3),fbm(p*2.6+uSeed+7.,3))-.47)*.55);
  float calm=mix(1.,smoothstep(uGw*1.2,uGw*6.5,signAt(p).x),uGlyph);                 // it gathers round the sign and leaves it be
  float run_=1.-abs(noise(fl*vec2(1.15,2.5)+uSeed*2.6)+.30*(noise(fl*vec2(2.6,5.4)+uSeed)-.5)-.5)*2.;
  float spots=run_+(calm-1.)*.42+(v.z-.5)*.07;
  fire=smoothstep(.735,.80,spots)*smoothstep(.02,.22,deep)*y;
  gel=mix(gel,fromLab(vec3(.80,.060*cg*vec2(cos(h0+ang),sin(h0+ang)))),smoothstep(.52,.80,spots)*y*.75);   // its colour bleeds into the milk
  float h=h0+clamp((field-.47)*6.0+(v.z-.5)*.30+dot(uTilt,vec2(.8,.6))*.55,-1.15,1.05);
  vec3 gem=fromLab(vec3(mix(.67,.86,wake),mix(.142,.118,wake)*cg*vec2(cos(h),sin(h))));
  col=mix(col,gem,y);cover=mix(cover*mix(1.,.45,y),.90,fire);}
 float nl=max(dot(N,keyDir()),0.),dif=WHITE?.74+.36*nl:.62+.55*nl;dif*=mix(.52,1.,sh);
  vec3 c=mix(gel*dif,col*(.62+.42*dif),cover*(WHITE?mix(.80,.96,fire):.94));
 c+=col*cover*pow(wake,WHITE?5.:3.)*gr*(WHITE?.40:.55)*mix(.6,1.,sh);
 if(fire>0.)c+=(col*.35+.27)*fire*smoothstep(.90,1.,wake)*smoothstep(.35,.65,v.z);                 // a few facets catch the lamp whole
 c=mix(c,fromLab(vec3(.80,hu*.02))*dif,smoothstep(.60,.78,milk)*.30);
 return c;}
// the floor of a polished cut: dark opal crossed by threads of the feelings' own colours
vec3 inlay(vec3 c,Surf s,float cut,float sh){
 vec2 p=s.p;float big=smoothstep(56.,120.,uPx),w=uGw*1.40,u=s.g.x/w,fl=smoothstep(.80,.56,u)*cut;if(fl<.01)return c;
 vec2 q=p+(vec2(fbm(p*4.+uSeed,3),fbm(p*4.+uSeed+7.,3))-.47)*.22+(vec2(noise(p*70.+uSeed),noise(p*70.+uSeed+4.))-.5)*.022*big;
 vec4 g=voro(rot(.6)*q*vec2(24.,40.)+uSeed);
 float n1=noise(q*7.5+uSeed*2.)+(g.z-.5)*.10,pick=fbm(p*2.6+uSeed*4.,3)+(g.w-.5)*.05;
 float v1=smoothstep(mix(.62,.46,big),mix(.10,.16,big),abs(n1-.5)*2.);
 vec3 A=toLab(PRI(0)),B=toLab(uEmo>1?PRI(1):PRI(0));
 float ha=atan(A.z,A.y)+(uEmo>1?(g.z-.5)*.5:(pick-.47)*3.4),hb=uEmo>1?atan(B.z,B.y)+(g.z-.5)*.5:ha;
 float ca=mix(.045,.140,sat(length(A.yz)*14.)),cb=mix(.045,.140,sat(length(B.yz)*14.));
 float wake=.5+.5*cos(g.w*6.283+dot(uTilt,vec2(cos(g.z*6.283),sin(g.z*6.283)))*3.6),Lv=mix(.44,.74,wake)*mix(.62,1.,big)*(1.+.22*(noise(p*170.+uSeed)-.5)*big);
 vec3 a=fromLab(vec3(Lv,ca*vec2(cos(ha),sin(ha)))),b=fromLab(vec3(Lv,cb*vec2(cos(hb),sin(hb))));
 vec3 vein=mix(a,b,smoothstep(.44,.52,pick));
 float lit=mix(.45,1.,sh),y=tiny();
 if(y>0.){float st=noise(p*5.2+uSeed*2.),hp=(st-.5)*1.5,sd=smoothstep(.42,.58,noise(p*3.6+uSeed*5.));
  float h1=atan(A.z,A.y)+(uEmo>1?hp*.4:hp),h2=uEmo>1?atan(B.z,B.y)+hp*.4:h1;
  vec3 s1=fromLab(vec3(WHITE?.43:.47,ca*1.12*vec2(cos(h1),sin(h1)))),s2=fromLab(vec3(uEmo>1?.47:.40,cb*1.12*vec2(cos(h2),sin(h2))));
  vein=mix(vein,mix(s1,s2,sd),y);lit=mix(lit,1.,y*.7);v1=mix(v1,1.,y);fl=mix(fl,smoothstep(1.05,.62,u)*cut,y);}
 c=mix(c,vein*lit,fl*v1*mix(mix(.62,.92,y),.92,big));
 vec3 R=reflect(-s.v,s.n);c+=env(R,.34)*fres(s.n.z,.045)*.45*fl*sh;
 c+=vec3(1.,.97,.92)*pow(max(dot(s.n,normalize(keyDir()+s.v)),0.),120.)*.16*fl*sh;
 return c;}
vec3 light(Surf s){
 Pbr q=pbrDefaults();q.envGain=.55;q.f0=.032;float in_=sat(s.m.x),cut=sat(s.m.z);
 vec3 L=keyDir();float sh=reliefShadow(s.p,s.h,L,.10,2.2);
 vec3 c=pbr(s,q)*mix(1.,.93,sq(1.-s.dome));
 c*=1.+cut*clamp(dot(s.n.xy,normalize(L.xy))*.95,-.60,.42);
 c*=mix(1.,.62+.38*sh,cut);
 if(in_>.001){vec3 o=opal(s,s.m.y,sh);vec3 R=reflect(-s.v,s.n);
  o+=env(R,WHITE?.30:.14)*fres(s.n.z,.05)*.75*mix(.3,1.,sh);
  o+=vec3(1.,.96,.90)*pow(max(dot(s.n,normalize(L+s.v)),0.),160.)*.55*sh;
  o*=mix(.72,1.,smoothstep(0.,.14,s.d));o*=mix(1.,.86,uNight);
  c=mix(c,o,in_);}
 c=inlay(c,s,cut,sh);
 // the far lip of the cut takes the lamp
 float w=uGw*1.40,u=s.g.x/w,far=smoothstep(.0,.6,-wallFace(s.p,s.g.x,normalize(L.xy)));
 if(uGlyph>.5)c+=vec3(1.,.97,.92)*far*smoothstep(.96,1.04,u)*(1.-smoothstep(1.06,1.24,u))*mix(.10,.20,smoothstep(.35,.65,noise(s.p*31.+uSeed)));
 return c;}`

const GROUND = `
vec4 ground(vec2 p,float d){if(d>uAA*2.)return vec4(0);return groundShadow(p,.12,vec3(0),0.);}`

export function opalShaders(white: boolean): StoneConcept["shaders"] {
  return { common: `#define WHITE ${white}\n${CUT_COMMON}${COMMON}`, bake: BAKE, light: FIRE, ground: GROUND }
}

// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
#include "StoneShared.h"
#define PI 3.14159265
#define U24 (1./16777216.)
#define PRI(i) U_.uPal[(i)*5]
#define SEC(i) U_.uPal[(i)*5+1]
#define LIT(i) U_.uPal[(i)*5+2]
#define SHA(i) U_.uPal[(i)*5+3]
#define DRK(i) U_.uPal[(i)*5+4]
#define FAMP(f) fam(f,0)
#define ZS 0.55
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace veined_pebble_cut_light_ns { 
struct Pass {
constant StoneUniforms& U_; texture2d<float> tShape; texture2d<float> tGlyph; texture2d<float> tRelief; texture2d<float> tMat; texture2d<float> tGeo; texture2d<float> tRelief0; texture2d<float> tMat0; texture2d<float> tGeo0; float2 vP_; StoneVertex v_; float4 o0, o1;

float sat(float x){return clamp(x,0.,1.);} float3 sat3(float3 x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
float2x2 rot(float a){float c=cos(a),s=sin(a);return float2x2(c,-s,s,c);}
uint3 pcg(uint3 v){v=v*1664525u+1013904223u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;v^=v>>16u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;return v>>8u;}
uint sn(float x){return uint(int(floor(x*64.+.5)));}
float h11(float p){return float(pcg(uint3(sn(p),11u,101u)).x)*U24;}
float h21(float2 p){return float(pcg(uint3(sn(p.x),sn(p.y),211u)).x)*U24;}
float2 h22(float2 p){return float2(pcg(uint3(sn(p.x),sn(p.y),223u)).xy)*U24;}
float h31(float3 p){return float(pcg(uint3(sn(p.x),sn(p.y),sn(p.z))).x)*U24;}
float3 h33(float3 p){return float3(pcg(uint3(sn(p.x),sn(p.y),sn(p.z))+7u))*U24;}
float2 g2(float2 i){float a=h21(i)*6.2831853;return float2(cos(a),sin(a));}
float noise(float2 p){float2 i=floor(p),f=fract(p),u=f*f*f*(f*(f*6.-15.)+10.);  
 float4 c;for(int k=U_.uFrom;k<4;k++){float2 o=float2(k&1,k>>1);c[k]=dot(g2(i+o),f-o);}  
 return sat(.5+mix(mix(c.x,c.y,u.x),mix(c.z,c.w,u.x),u.y)*.78);}
float noise3(float3 p){float3 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);
 float4 a,b;for(int k=U_.uFrom;k<4;k++){float3 o=float3(k&1,k>>1,0);a[k]=h31(i+o);o.z=1.;b[k]=h31(i+o);}
 a=mix(a,b,f.z);return mix(mix(a.x,a.y,f.x),mix(a.z,a.w,f.x),f.y);}
float fbm(float2 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*noise(p);p=float2x2(1.6,1.2,-1.2,1.6)*p+7.3;a*=.5;}return s;}   
float fbm3(float3 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*noise3(p);p=p*2.02+float3(5.2,1.3,8.1);a*=.5;}return s;}
float ridge(float2 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*(1.-abs(2.*noise(p)-1.));p=float2x2(1.6,1.2,-1.2,1.6)*p+3.1;a*=.5;}return s;}
float4 voro(float2 x){float2 n=floor(x),f=fract(x),mg,mr;float md=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+U_.uFrom;j<=2;j++)for(int i=-2+U_.uFrom;i<=2;i++){float2 g=mg+float2(i,j),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return float4(sqrt(md),b,h22(n+mg+17.));}
float4 shapeAt(float2 p){return SAMPLE(tShape,p/3.2+.5);}
float inside(float2 p){return shapeAt(p).r;}
float dome(float2 p){return sqrt(max(shapeAt(p).g,0.));}              
float gBlank=0.; 
float2 signAt(float2 p){if(U_.uGlyph<.5)return float2(9.,0.);float2 q=(p-U_.uGbox.xy)/U_.uGs*.5+.5,e=clamp(q,.002,.998);float2 t=SAMPLE(tGlyph,e).rg;t.r*=U_.uGs/1.18;
 if(any(q!=e)){const float h=.004;float2 k=clamp(q,.008,.992);float2 g=float2(SAMPLE(tGlyph,k+float2(h,0)).r-SAMPLE(tGlyph,k-float2(h,0)).r,SAMPLE(tGlyph,k+float2(0,h)).r-SAMPLE(tGlyph,k-float2(0,h)).r);
  t.r=length((q-e)*2.*U_.uGs+g/max(length(g),1e-5)*t.r);}if(gBlank+U_.uBlank>.5)t.r=max(t.r,U_.uGw*3.6);return t;} 
float2 glyphAt(float2 p){float2 t=signAt(p);if(U_.uPol<0)t.x=max(t.x,U_.uGw*4.8);return t;}
float closeUp(){return smoothstep(280.,560.,U_.uPx);}
float wallFace(float2 p,float d,float2 Ld){float e=U_.uAA*1.5;float2 g=float2(glyphAt(p+float2(e,0)).x,glyphAt(p+float2(0,e)).x)-d;float f=dot(g/max(length(g),1e-5),Ld);
 float z=closeUp();if(z>0.){float r=max(U_.uGw*.6,e);float2 w=float2(glyphAt(p+float2(r,0)).x-glyphAt(p-float2(r,0)).x,glyphAt(p+float2(0,r)).x-glyphAt(p-float2(0,r)).x)/(2.*r);
  f=mix(f,dot(w/max(length(w),1.),Ld),z);}
 return f;}
float softDist(float2 p,float d){float z=closeUp();if(z<=0.)return d;float r=U_.uGw*.8;
 return mix(d,.25*(glyphAt(p+float2(r,r*.4)).x+glyphAt(p-float2(r,r*.4)).x+glyphAt(p+float2(-r*.4,r)).x+glyphAt(p-float2(-r*.4,r)).x),z);}
float swell(float2 p,float2 at){float n=noise(at);float z=closeUp();return z>0.?mix(n,noise(p*11.+U_.uSeed*.37),z):n;}
float cutV(float d,float w){return sat(1.-d/w);}                      
float cutU(float d,float w){return sqrt(sat(1.-sq(d/w)));}            
float cutFlat(float d,float w,float wall){return 1.-smoothstep(w-wall,w,d);} 
int gemTop(float2 p,thread float& z){z=1e3;int k=-1;for(int i=U_.uFrom;i<48;i++){if(i>=U_.uPlaneN)break;float4 P=U_.uPlanes[i];if(P.z<=.001)continue;float t=(P.w-dot(P.xy,p))/P.z;if(t<z){z=t;k=i;}}return k;}
float3 fam(int f,int slot){return U_.uFam[f*5+slot];}
float lum(float3 c){return dot(c,float3(.2126,.7152,.0722));}
float3 toLab(float3 c){float l=.4122214708*c.r+.5363325363*c.g+.0514459929*c.b,m=.2119034982*c.r+.6806995451*c.g+.1073969566*c.b,s=.0883024619*c.r+.2817188376*c.g+.6299787005*c.b;
 l=pow(max(l,0.),1./3.);m=pow(max(m,0.),1./3.);s=pow(max(s,0.),1./3.);return float3(.2104542553*l+.7936177850*m-.0040720468*s,1.9779984951*l-2.4285922050*m+.4505937099*s,.0259040371*l+.7827717662*m-.8086757660*s);}
float3 fromLab(float3 c){float l=c.x+.3963377774*c.y+.2158037573*c.z,m=c.x-.1055613458*c.y-.0638541728*c.z,s=c.x-.0894841775*c.y-1.2914855480*c.z;l=l*l*l;m=m*m*m;s=s*s*s;
 return max(float3(4.0767416621*l-3.3077115913*m+.2309699292*s,-1.2684380046*l+2.6097574011*m-.3413193965*s,-.0041960863*l-.7034186147*m+1.7076147010*s),0.);}
float3 mixLab(float3 a,float3 b,float t){return fromLab(mix(toLab(a),toLab(b),t));}
float3 dulled(float3 c){float3 k=toLab(max(c,float3(0)));k.x-=max(k.x-.30,0.)*.46;k.yz*=.46;return fromLab(k);}
float3 tone(float3 c,float L,float chroma){float3 k=toLab(c);k.x=L;k.yz*=chroma;return fromLab(k);}
float3x3 tiltM(){float2 t=U_.uTilt*.42;float cx=cos(t.y),sx=sin(t.y),cy=cos(t.x),sy=sin(t.x);return float3x3(cy,sx*sy,-cx*sy,0.,cx,sx,sy,-sx*cy,cx*cy);}
float3 keyDir(){return normalize(tiltM()*normalize(float3(-.52,.66,.72)));}
float3 paper(){return mix(float3(.855,.825,.75),float3(.012,.012,.014),U_.uNight);}
float3 env(float3 d,float rough){d=d*tiltM();  
 float r=rough*.9+.02;
 float3 sky=mix(float3(.42,.43,.46),float3(.10,.105,.125),U_.uNight),low=mix(paper()*.55,float3(.03,.028,.03),U_.uNight);
 float3 c=mix(low,sky,smoothstep(-.7-r,.7+r,d.y*.75+d.z*.35));
 float3 K=normalize(float3(-.50,.66,.62)),X=normalize(cross(float3(0,1,0),K)),Y=cross(K,X);
 float a=dot(d,K);float2 q=float2(dot(d,X),dot(d,Y))/max(a,.05);
 q=rot((h11(U_.uSeed+3.)-.5)*.5)*q;float e=.05+r*1.1;float2 w=float2(.30+.10*h11(U_.uSeed),.36+.12*h11(U_.uSeed+1.));
 float win=smoothstep(w.x+e,w.x-e,abs(q.x))*smoothstep(w.y+e,w.y-e,abs(q.y))*step(0.,a);
 c+=float3(1.,.965,.90)*win*mix(.28,1.,smoothstep(-.5,.42,q.y+q.x*.35))*mix(6.2,1.3,sqrt(r)); 
 float3 S=normalize(float3(.86,.05,.35));float sa=dot(d,S);float2 sp=float2(dot(d,normalize(cross(float3(0,1,0),S))),d.y);
 c+=float3(.80,.90,1.)*smoothstep(.10+e,.10-e,abs(sp.x))*smoothstep(.6+e,.6-e,abs(sp.y))*step(0.,sa)*mix(1.8,.35,sqrt(r));
 return c;}
float fresR(float c,float f0,float r){return f0+(max(1.-r,f0)-f0)*pow(1.-sat(c),5.);}
float fres(float c,float f0){return f0+(1.-f0)*pow(1.-sat(c),5.);}
float ggx(float nh,float a){a*=a;float k=nh*nh*(a*a-1.)+1.;return a*a/(PI*k*k);}
float3 spectrum(float t){return sat3(float3(1.-abs(t*4.-3.)*.9+ .55*sat(1.-abs(t*8.-.4)),1.3-abs(t*4.-2.),1.25-abs(t*4.-.95)));}
float3 tonemap(float3 c){c=max(c,0.);return mix(c,.62+.38*(1.-exp(-(c-.62)/.38)),step(.62,c));} 
float3 enc(float3 c){return mix(1.055*pow(max(c,0.),float3(1./2.4))-.055,12.92*c,step(c,float3(.0031308)));}
struct Surf{float2 p;float d;float dome;float h;float3 n;float3 v;float3 albedo;float rough;float3 m;float ao;float cav;float2 g;};
float4 texR(float2 u){if(gBlank>.5)return SAMPLE(tRelief0,u);return SAMPLE(tRelief,u);}
float4 texM(float2 u){if(gBlank>.5)return SAMPLE(tMat0,u);return SAMPLE(tMat,u);}
float4 texG(float2 u){if(gBlank>.5)return SAMPLE(tGeo0,u);return SAMPLE(tGeo,u);}
float3 rawCut(float3 c,Surf s){
 float2 p=s.p;if(U_.uGlyph<.5)return c;float d=signAt(p).x;if(d>U_.uGw*3.)return c;
 float big=smoothstep(64.,130.,U_.uPx);
 float w=U_.uGw*mix(1.62,1.40,big)*mix(.86,.80,big)*(1.+(noise(p*8.+U_.uSeed)-.5)*.30*big);
 float4 v=voro(p*27.+U_.uSeed*3.);                                            
 float bite=((noise(p*50.+U_.uSeed)-.5)*.16-step(.58,v.w)*smoothstep(.55,.15,v.x)*.14)*big;
 float u=d/w+bite,aa=U_.uAA/w;if(u>1.7)return c;
 float2 Ld=normalize(keyDir().xy);float e=max(U_.uAA*1.5,w*.22);
 float2 g=float2(signAt(p+float2(e,0.)).x-signAt(p-float2(e,0.)).x,signAt(p+float2(0.,e)).x-signAt(p-float2(0.,e)).x);
 float face=dot(g/max(length(g),1e-5),Ld);                               
 float gr=(noise(p*mix(40.,88.,big)+U_.uSeed)-.5)*mix(1.3,1.,big),pl=(v.z-.5)*big;
 float3 k=toLab(PRI(0));float2 own=k.yz*min(1.,.030/max(length(k.yz),1e-4));   
 float in_=smoothstep(1.+aa,1.-aa,u);
 float hid=smoothstep(.80-aa,.80+aa,signAt(p+Ld*w*mix(.68,.62,big)).x/w+bite);
 float L_=mix(mix(.27,.33,big)+.20*(1.-big)*smoothstep(.42,.06,abs(face)),mix(.82,.70,big),smoothstep(mix(-.14,.10,big),mix(-.42,-.62,big),face*mix(u,smoothstep(0.,.55,u),big)));
 L_+=gr*.13+pl*.12;L_-=.16*smoothstep(.62,.80,noise(p*15.+U_.uSeed*2.))*big;  
 L_=mix(L_,mix(.08,.125,big)+gr*.04,hid);
 float3 cut=fromLab(float3(L_,own))*mix(1.,.86,U_.uNight);
 float lip=smoothstep(1.-aa,1.+aa,u)*(1.-smoothstep(1.10,1.42,u))*smoothstep(.25,.85,-face)*mix(.8,smoothstep(.35,.62,noise(p*31.+U_.uSeed)),big);
 c+=fromLab(float3(.46,own))*lip*mix(.30,.70,big);
 return mix(c,cut,in_);}
float H(float2 p){return texR(p*U_.uBake.xy+U_.uBake.zw).r;}
Surf surf(float2 p){Surf s;s.p=p;float4 sh=shapeAt(p);s.d=sh.r;s.dome=sqrt(max(sh.g,0.));float4 a=texR(p*U_.uBake.xy+U_.uBake.zw),b=texM(p*U_.uBake.xy+U_.uBake.zw),c=texG(p*U_.uBake.xy+U_.uBake.zw);
 s.h=a.r;s.m=a.gba;s.albedo=b.rgb;s.rough=b.a;s.n=float3(c.rg,sqrt(max(0.,1.-dot(c.rg,c.rg))));s.ao=c.b;s.cav=c.a;s.v=float3(0,0,1);s.g=glyphAt(p);return s;}
float reliefShadow(float2 p,float h,float3 L,float len,float soft){float r=1.;float2 dir=L.xy/max(L.z,.15);float st=len/10.;for(int i=1+U_.uFrom;i<=10;i++){float t=st*(float(i)-.5*h21(p*917.));float k=(H(p+dir*t)-(h+t))/(t+.004);r=min(r,1.-sat(k*soft));}return r;}
struct Pbr{float f0;float coat;float sss;float3 sssCol;float shadow;float envGain;};
Pbr pbrDefaults(){return Pbr{.04,0.,0.,float3(1),1.,1.};}
float3 pbr(Surf s,Pbr q){float3 L=keyDir(),V=s.v,N=s.n,Hh=normalize(L+V);float nl=dot(N,L),nv=max(N.z,.03);
 float sh=mix(1.,reliefShadow(s.p,s.h,L,.10,2.2),q.shadow);
 float3 wrap=q.sssCol*q.sss;float3 dif=max((nl+wrap)/(1.+wrap),0.)*mix(float3(sh),float3(1),wrap*.6);
 float3 key=float3(1.,.95,.875)*1.18;float3 amb=mix(mix(paper()*.26,float3(.05,.047,.05),U_.uNight),mix(float3(.40,.42,.47),float3(.15,.16,.20),U_.uNight),N.y*.35+.5+.15*N.z);
 float3 c=s.albedo*(key*dif*mix(1.,.72,U_.uNight)+amb*s.ao);
 float a=max(s.rough,.04);float sp=ggx(max(dot(N,Hh),0.),a)*fres(dot(V,Hh),q.f0)*max(nl,0.)*sh*.55;
 float3 R=reflect(-V,N);c+=key*sp*smoothstep(.10,.38,a);
 c+=env(R,a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);
 if(q.coat>0.){float f=fres(nv,.045)*q.coat;c=c*(1.-f)+env(R,.05)*f*mix(.35,1.,sh)*s.ao;}
 return c;}
float3 refr(float3 n,float eta){return refract(float3(0,0,-1),n,1./eta);}
float cabGlow(Surf s){float3 L=keyDir();float2 q=s.p/U_.uHalf;return sat(.5-dot(q,normalize(L.xy))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
float gemExit(float3 o,float3 d,thread int& k){float t=1e3;k=-1;for(int i=U_.uFrom;i<48;i++){if(i>=U_.uPlaneN)break;float dn=dot(U_.uPlanes[i].xyz,d);if(dn<=1e-4)continue;float tt=(U_.uPlanes[i].w-dot(U_.uPlanes[i].xyz,o))/dn;if(tt<t){t=tt;k=i;}}return max(t,0.);}
float3 gemEnv(float3 d){return env(d,.06)+ (d.z<0.?paper()*mix(.55,.2,U_.uNight)*smoothstep(0.,-.8,d.z)*.6:float3(0));}
float3 gemTrace(float3 o,float3 n,float3 sigma,float ior,float edge){float3 d=refract(float3(0,0,-1),n,1./ior);float3 T=float3(1),c=float3(0);
 for(int b=0;b<5;b++){int k;float t=gemExit(o,d,k);if(k<0)break;o+=d*t;T*=exp(-sigma*t);float3 m=U_.uPlanes[k].xyz;float3 r=refract(d,-m,ior);float ci=dot(d,m);
  if(dot(r,r)>0.){float f=fres(sqrt(max(0.,1.-ior*ior*(1.-ci*ci))),.05);c+=T*(1.-f)*gemEnv(r);T*=f;}
  d=reflect(d,m);o+=d*1e-4;if(max(T.r,max(T.g,T.b))<.01)break;}
 return c+T*float3(.10);}
float3 gemFire(float3 o,float3 n,float3 sigma,float ior,float disp){return float3(gemTrace(o,n,sigma,ior-disp,0.).r,gemTrace(o,n,sigma,ior,0.).g,gemTrace(o,n,sigma,ior+disp,0.).b);}
float4 groundShadow(float2 p,float thick,float3 through,float glow){float3 L=keyDir();float2 off=-L.xy/max(L.z,.45)*thick;
 float far=smoothstep(-.24,.20,inside(p-off)),near=smoothstep(-.07,.07,inside(p-off*.40)),con=smoothstep(-.016,.018,inside(p-off*.07));
 float a=sat(far*.15+near*.20+con*.44)*mix(1.,1.7,U_.uNight);
 float3 tint=mix(float3(.060,.040,.022),float3(0),U_.uNight);
 float pool=smoothstep(-.02,.40,inside(p-off*1.15))*glow;
 return float4(mix(tint,through*.8,sat(pool*.8))*a+through*pool*.16*(1.-a),sat(a+pool*.10))*.6;}
float edgeOf(float2 p,float d){return d;}
float3 tc(float3 c,float L,float k){float3 a=toLab(c);float C=length(a.yz);return fromLab(float3(L,a.yz*min(k,.135/max(C,.001))));}
float greyness(float3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
float stoneL(float3 c){float3 k=toLab(c);float h=gatan(k.z,k.y);
 if(greyness(c)>.5)return .50;
 if(h>.9&&h<1.7)return .76;            
 if(h>=0.&&h<=.9)return .54;           
 if(h>1.7)return .68;                  
 if(h<-1.35)return .66;                
 if(h<-.75)return .57;                 
 return .70;}                          
float4 base_ground(float2 p,float d){if(d>U_.uAA*2.)return float4(0);return groundShadow(p,.12,float3(0),0.);}
float softShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=7;i++){float t=.085*float(i)/7.;o=max(o,(H(p+dir*t)-(h+t)-.0012)/(t+.006));}return 1.-sat(o*2.0);}
float3 pbrFlat(Surf s,Pbr q){float3 L=keyDir(),N=s.n,Hh=normalize(L+s.v);float nl=dot(N,L),nv=max(N.z,.03);
 float3 key=float3(1.,.95,.875)*1.18;float3 amb=mix(mix(paper()*.26,float3(.05,.047,.05),U_.uNight),mix(float3(.40,.42,.47),float3(.15,.16,.20),U_.uNight),N.y*.35+.5+.15*N.z);
 float3 c=s.albedo*(key*max(nl,0.)*mix(1.,.72,U_.uNight)+amb*s.ao);
 float a=max(s.rough,.04);c+=key*ggx(max(dot(N,Hh),0.),a)*fres(dot(s.v,Hh),q.f0)*max(nl,0.)*.55*smoothstep(.10,.38,a);
 return c+env(reflect(-s.v,N),a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);}
float3 matter_light(Surf s){Pbr q=pbrDefaults();
 float qz=sat(s.m.x),cut=sat(s.m.z),third=sat(-s.m.z);
 q.envGain=mix(.5,.95,sat(qz*1.4));q.f0=mix(.03,.048,qz);
 float3 c=pbrFlat(s,q);
 float3 L=keyDir(),Hh=normalize(L+float3(0,0,1));
 float wall=dot(s.n.xy,normalize(L.xy));
 c*=1.+cut*clamp(wall*1.15,-.66,.55);
 float lit=softShadow(s.p,s.h,L);
 c*=1.-(1.-lit)*.50;
 c*=mix(1.,.80,sq(1.-s.dome));
 float lean=smoothstep(0.,.8,length(U_.uTilt)),fq=s.m.y;
 float bed=noise(s.p*5.5+U_.uSeed*3.)+.35*(noise(s.p*17.+U_.uSeed)-.5);   
 float ang=fract(fq*9.13)*6.2832+bed*1.6;
 float wake=.5+.5*cos(ang+dot(U_.uTilt,float2(1.6,1.2)));
 float band=pow(wake,5.),wide=smoothstep(.15,.95,wake);
 float3 tint=s.albedo/max(max(s.albedo.r,max(s.albedo.g,s.albedo.b)),.04);
 float3 gc=mix(float3(1.,.97,.93),tint,.20);
 float big=smoothstep(40.,120.,U_.uPx);
 if(qz>.01){
  float far=sat(.45-dot(s.p/U_.uHalf,normalize(L.xy))*.7);
  c+=s.albedo*qz*(.09+.28*far+.26*wide)*mix(1.,.65,U_.uNight);
  float f=s.m.y;float2 dir=float2(cos(f*39.7),sin(f*39.7))*(.12+.55*fract(f*13.7));
  float3 nf=normalize(s.n+float3(dir,0));float gl=pow(max(dot(nf,Hh),0.),55.);
  c+=gc*gl*qz*smoothstep(.45,.8,fract(f*5.31))*1.8*big;
  c*=1.-qz*(1.-wide)*(.18+.20*lean);
  c=mix(c,mix(gc,tint,.10)*(1.05+.6*smoothstep(.35,.9,fract(f*7.7))),sat(qz*band*(.42+.24*lean))*mix(1.,.6,1.-big));
  c+=tint*qz*wide*lean*.14;
 }else if(third>.3){
  float f=s.m.y;float2 dir=float2(cos(f*39.7),sin(f*39.7))*(.15+.6*fract(f*13.7));
  float3 nf=normalize(s.n+float3(dir,0));
  c+=s.albedo*(.18+1.6*pow(max(dot(nf,Hh),0.),14.)+.6*band)*third;
  c+=gc*pow(max(dot(nf,Hh),0.),70.)*.8*third*big;
 }else if(cut<.01){
  c*=1.+clamp(dot(s.n.xy,U_.uTilt)*1.7,-.42,.65);   
  if(s.m.y>.02){float f=s.m.y;float2 dir=float2(cos(f*47.),sin(f*47.))*(.15+.6*fract(f*17.));
   c+=gc*(pow(max(dot(normalize(s.n+float3(dir,0)),Hh),0.),120.)*1.3+pow(max(0.,cos(fract(f*5.3)*6.2832+dot(U_.uTilt,float2(4.2,3.1)))),20.)*.20);}
 }
 float few=1.-smoothstep(48.,110.,U_.uPx);
 if(few>.01&&U_.uGlyph>.5){float2 Ld=normalize(L.xy);float w=U_.uGw*1.55;float lip=(1.-smoothstep(w*.55,w*1.15,glyphAt(s.p+Ld*w*1.05).x))*(1.-sat(cut*1.6));
  c*=1.-.55*few*cut;c=mixLab(c,sqrt(max(s.albedo,float3(.02)))*mix(1.02,.86,U_.uNight),lip*few*.72);}
 return c;}
float3 base_light(Surf s){s.g=glyphAt(s.p);return matter_light(s);}
float ss_(float a,float b,float x){float t=sat((x-a)/(b-a));return t*t*(3.-2.*t);}
float easeO(float t){t=sat(t);return 1.-pow(1.-t,3.);}
float glyphFar(float2 p){if(U_.uGlyph<.5)return 9.;float2 h=float2(U_.uGs*.98),c=clamp(p,U_.uGbox.xy-h,U_.uGbox.xy+h);return signAt(c).x+length(p-c);}
float2 carve(Surf s,float a){float W=U_.uGw*3.2;if(s.g.x>W*1.3||U_.uGlyph<.5)return float2(1.,0.);float q=a*(1.+2.*U_.uSoft)-U_.uSoft;return float2(smoothstep(q+U_.uSoft,q-U_.uSoft,s.g.y),exp(-sq((s.g.y-q)/(U_.uSoft*1.1)))*step(.001,a)*step(a,.999));}
void lights(Surf s,bool bare,bool whole,thread Surf& w,thread float3& u,thread float3& c){w=s;u=float3(0);c=float3(0);
 for(int i=U_.uFrom;i<2;i++){bool first=i==0;if(first?!bare:!whole)continue;Surf q=s;if(first){gBlank=1.;q=surf(s.p);w=q;}
  float3 l=base_light(q);gBlank=0.;if(first)u=l;else c=l;}}
float3 between(Surf s,float m,thread Surf& w){float3 u,c;lights(s,m<1.,m>.001,w,u,c);return m>=1.?c:m>.001?mix(u,c,m):u;}
float3 staged(Surf s,float a,thread float& cv,thread float& tip){float2 c=carve(s,a);cv=c.x;tip=c.y;Surf w;return between(s,U_.uK>=1.||cv>.999?1.:cv,w);}
float3 hueL(float L,float C){return tone(PRI(0),L,C);}
float breathFront(float2 p,float br){return dot(p/U_.uHalf,normalize(float2(.90,.32)))+(fbm(p*2.6+U_.uSeed,4)-.5)*.75-mix(-1.7,1.9,br*br*(3.-2.*br));}
float3 dusted(Surf s,Surf w,float3 b,float cv,float tip,float br){if(U_.uCut<=0.||br>=1.||U_.uGlyph<.5)return b;
 float left=br<=0.?1.:1.-smoothstep(.16,-.16,breathFront(s.p,br));if(left<=0.)return b;
 float3 pn=mix(w.n,s.n,cv);float pa=mix(w.ao,s.ao,cv);
 float2 up=s.p+float2(-.012,.038),h=float2(U_.uGs*.98),at=clamp(up,U_.uGbox.xy-h,U_.uGbox.xy+h),g=signAt(at);g.x+=length(up-at);
 float age=U_.uCut*1.12-g.y,pile=exp(-max(g.x-U_.uGw*.5,0.)/(U_.uGw*mix(1.8,5.,sat(age*1.6))))*smoothstep(0.,.12,age);
 float clump=smoothstep(.36,.68,fbm(s.p*5.2+U_.uSeed*1.7,3)),fine=noise(s.p*70.+U_.uSeed),grit=noise(s.p*31.+U_.uSeed*3.);
 float cover=pile*(.22+.50*clump)+U_.uCut*U_.uCut*(.02+.24*clump)+.16*(1.-pa)*U_.uCut;
 cover=min(cover*(.55+.55*fine+.35*grit),.60)*(.45+.55*pn.z)*(U_.uPol<0?.62:U_.uPol>0?.72:1.);
 cover*=left;
 float nl=sat(dot(normalize(pn+float3(noise(s.p*30.)-.5,noise(s.p*30.+7.)-.5,0.)*.35),keyDir()));
 float3 powder=mixLab(float3(.70,.67,.61),hueL(.78,.8),.45)*(.42+.62*nl)*mix(.6,1.,pa)*(1.-.25*U_.uNight);
 b=mix(b,powder,cover);
 return mix(b,powder*1.05,tip*smoothstep(U_.uGw*2.2,U_.uGw*.4,s.g.x)*.40);}
float4 ground(float2 p,float d){return base_ground(p,d);}float4 base_above(float2 p,float d){return float4(0);}float4 above(float2 p,float d){float4 a=base_above(p,d);float t=(U_.uK-0.54)/0.3000;if(t<=0.||t>=1.||U_.uGlyph<.5)return a;
 float2 dir=normalize(float2(.90,.32)),per=float2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/U_.uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(float2(al*1.7-pos*1.5,ac*3.2)+U_.uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 float3 c=enc(float3(.72,.69,.63));return float4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
float3 light(Surf s){s.g=signAt(s.p);float k=U_.uK;
 float2 cut=carve(s,U_.uCut);float cv=cut.x;
 float m=max(cv*(1.-smoothstep(U_.uGw*2.0,U_.uGw*3.6,s.g.x))*step(s.g.x,9.),ss_(.50,.60,k));
 Surf w;float3 b=between(s,k>=1.?1.:m,w);if(k>=1.)return b;
 return dusted(s,w,b,cv,cut.y,sat((k-0.54)/0.3000));}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 veined_pebble_cut_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]], texture2d<float> tRelief0 [[texture(5)]], texture2d<float> tMat0 [[texture(6)]], texture2d<float> tGeo0 [[texture(7)]]) {
  veined_pebble_cut_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, tRelief0, tMat0, tGeo0, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef PI
#undef U24
#undef PRI
#undef SEC
#undef LIT
#undef SHA
#undef DRK
#undef FAMP
#undef ZS
#undef SAMPLE
#undef NEAREST
#undef FETCH

#define PI 3.14159265
#define U24 (1./16777216.)
#define PRI(i) U_.uPal[(i)*5]
#define SEC(i) U_.uPal[(i)*5+1]
#define LIT(i) U_.uPal[(i)*5+2]
#define SHA(i) U_.uPal[(i)*5+3]
#define DRK(i) U_.uPal[(i)*5+4]
#define FAMP(f) fam(f,0)
#define ZS 0.55
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace veined_pebble_quartz_growing_bake_ns { 
struct Pass {
constant StoneUniforms& U_; texture2d<float> tShape; texture2d<float> tGlyph; float2 vP_; StoneVertex v_; float4 o0, o1;

float sat(float x){return clamp(x,0.,1.);} float3 sat3(float3 x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
float2x2 rot(float a){float c=cos(a),s=sin(a);return float2x2(c,-s,s,c);}
uint3 pcg(uint3 v){v=v*1664525u+1013904223u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;v^=v>>16u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;return v>>8u;}
uint sn(float x){return uint(int(floor(x*64.+.5)));}
float h11(float p){return float(pcg(uint3(sn(p),11u,101u)).x)*U24;}
float h21(float2 p){return float(pcg(uint3(sn(p.x),sn(p.y),211u)).x)*U24;}
float2 h22(float2 p){return float2(pcg(uint3(sn(p.x),sn(p.y),223u)).xy)*U24;}
float h31(float3 p){return float(pcg(uint3(sn(p.x),sn(p.y),sn(p.z))).x)*U24;}
float3 h33(float3 p){return float3(pcg(uint3(sn(p.x),sn(p.y),sn(p.z))+7u))*U24;}
float2 g2(float2 i){float a=h21(i)*6.2831853;return float2(cos(a),sin(a));}
float noise(float2 p){float2 i=floor(p),f=fract(p),u=f*f*f*(f*(f*6.-15.)+10.);  
 float4 c;for(int k=U_.uFrom;k<4;k++){float2 o=float2(k&1,k>>1);c[k]=dot(g2(i+o),f-o);}  
 return sat(.5+mix(mix(c.x,c.y,u.x),mix(c.z,c.w,u.x),u.y)*.78);}
float noise3(float3 p){float3 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);
 float4 a,b;for(int k=U_.uFrom;k<4;k++){float3 o=float3(k&1,k>>1,0);a[k]=h31(i+o);o.z=1.;b[k]=h31(i+o);}
 a=mix(a,b,f.z);return mix(mix(a.x,a.y,f.x),mix(a.z,a.w,f.x),f.y);}
float fbm(float2 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*noise(p);p=float2x2(1.6,1.2,-1.2,1.6)*p+7.3;a*=.5;}return s;}   
float fbm3(float3 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*noise3(p);p=p*2.02+float3(5.2,1.3,8.1);a*=.5;}return s;}
float ridge(float2 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*(1.-abs(2.*noise(p)-1.));p=float2x2(1.6,1.2,-1.2,1.6)*p+3.1;a*=.5;}return s;}
float4 voro(float2 x){float2 n=floor(x),f=fract(x),mg,mr;float md=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+U_.uFrom;j<=2;j++)for(int i=-2+U_.uFrom;i<=2;i++){float2 g=mg+float2(i,j),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return float4(sqrt(md),b,h22(n+mg+17.));}
float4 shapeAt(float2 p){float2 q=(p/3.2+.5)*256.-.5,i=floor(q),f=q-i;float2 w0=(1.-f)*(1.-f)*(1.-f)/6.,w1=(4.-6.*f*f+3.*f*f*f)/6.,w3=f*f*f/6.,w2=1.-w0-w1-w3;float4 s=float4(0);
 for(int y=U_.uFrom;y<4;y++){float wy=y==0?w0.y:y==1?w1.y:y==2?w2.y:w3.y;for(int x=U_.uFrom;x<4;x++){float wx=x==0?w0.x:x==1?w1.x:x==2?w2.x:w3.x;s+=wx*wy*FETCH(tShape,clamp(int2(i)+int2(x-1,y-1),int2(0),int2(255)),0);}}return s;}
float inside(float2 p){return shapeAt(p).r;}
float dome(float2 p){return sqrt(max(shapeAt(p).g,0.));}              
float gBlank=0.; 
float2 signAt(float2 p){if(U_.uGlyph<.5)return float2(9.,0.);float2 q=(p-U_.uGbox.xy)/U_.uGs*.5+.5,e=clamp(q,.002,.998);float2 t=SAMPLE(tGlyph,e).rg;t.r*=U_.uGs/1.18;
 if(any(q!=e)){const float h=.004;float2 k=clamp(q,.008,.992);float2 g=float2(SAMPLE(tGlyph,k+float2(h,0)).r-SAMPLE(tGlyph,k-float2(h,0)).r,SAMPLE(tGlyph,k+float2(0,h)).r-SAMPLE(tGlyph,k-float2(0,h)).r);
  t.r=length((q-e)*2.*U_.uGs+g/max(length(g),1e-5)*t.r);}if(gBlank+U_.uBlank>.5)t.r=max(t.r,U_.uGw*3.6);return t;} 
float2 glyphAt(float2 p){float2 t=signAt(p);if(U_.uPol<0)t.x=max(t.x,U_.uGw*4.8);return t;}
float closeUp(){return smoothstep(280.,560.,U_.uPx);}
float wallFace(float2 p,float d,float2 Ld){float e=U_.uAA*1.5;float2 g=float2(glyphAt(p+float2(e,0)).x,glyphAt(p+float2(0,e)).x)-d;float f=dot(g/max(length(g),1e-5),Ld);
 float z=closeUp();if(z>0.){float r=max(U_.uGw*.6,e);float2 w=float2(glyphAt(p+float2(r,0)).x-glyphAt(p-float2(r,0)).x,glyphAt(p+float2(0,r)).x-glyphAt(p-float2(0,r)).x)/(2.*r);
  f=mix(f,dot(w/max(length(w),1.),Ld),z);}
 return f;}
float softDist(float2 p,float d){float z=closeUp();if(z<=0.)return d;float r=U_.uGw*.8;
 return mix(d,.25*(glyphAt(p+float2(r,r*.4)).x+glyphAt(p-float2(r,r*.4)).x+glyphAt(p+float2(-r*.4,r)).x+glyphAt(p-float2(-r*.4,r)).x),z);}
float swell(float2 p,float2 at){float n=noise(at);float z=closeUp();return z>0.?mix(n,noise(p*11.+U_.uSeed*.37),z):n;}
float cutV(float d,float w){return sat(1.-d/w);}                      
float cutU(float d,float w){return sqrt(sat(1.-sq(d/w)));}            
float cutFlat(float d,float w,float wall){return 1.-smoothstep(w-wall,w,d);} 
int gemTop(float2 p,thread float& z){z=1e3;int k=-1;for(int i=U_.uFrom;i<48;i++){if(i>=U_.uPlaneN)break;float4 P=U_.uPlanes[i];if(P.z<=.001)continue;float t=(P.w-dot(P.xy,p))/P.z;if(t<z){z=t;k=i;}}return k;}
float3 fam(int f,int slot){return U_.uFam[f*5+slot];}
float lum(float3 c){return dot(c,float3(.2126,.7152,.0722));}
float3 toLab(float3 c){float l=.4122214708*c.r+.5363325363*c.g+.0514459929*c.b,m=.2119034982*c.r+.6806995451*c.g+.1073969566*c.b,s=.0883024619*c.r+.2817188376*c.g+.6299787005*c.b;
 l=pow(max(l,0.),1./3.);m=pow(max(m,0.),1./3.);s=pow(max(s,0.),1./3.);return float3(.2104542553*l+.7936177850*m-.0040720468*s,1.9779984951*l-2.4285922050*m+.4505937099*s,.0259040371*l+.7827717662*m-.8086757660*s);}
float3 fromLab(float3 c){float l=c.x+.3963377774*c.y+.2158037573*c.z,m=c.x-.1055613458*c.y-.0638541728*c.z,s=c.x-.0894841775*c.y-1.2914855480*c.z;l=l*l*l;m=m*m*m;s=s*s*s;
 return max(float3(4.0767416621*l-3.3077115913*m+.2309699292*s,-1.2684380046*l+2.6097574011*m-.3413193965*s,-.0041960863*l-.7034186147*m+1.7076147010*s),0.);}
float3 mixLab(float3 a,float3 b,float t){return fromLab(mix(toLab(a),toLab(b),t));}
float3 dulled(float3 c){float3 k=toLab(max(c,float3(0)));k.x-=max(k.x-.30,0.)*.46;k.yz*=.46;return fromLab(k);}
float3 tone(float3 c,float L,float chroma){float3 k=toLab(c);k.x=L;k.yz*=chroma;return fromLab(k);}
float3x3 tiltM(){float2 t=U_.uTilt*.42;float cx=cos(t.y),sx=sin(t.y),cy=cos(t.x),sy=sin(t.x);return float3x3(cy,sx*sy,-cx*sy,0.,cx,sx,sy,-sx*cy,cx*cy);}
float3 keyDir(){return normalize(tiltM()*normalize(float3(-.52,.66,.72)));}
float3 paper(){return mix(float3(.855,.825,.75),float3(.012,.012,.014),U_.uNight);}
float3 env(float3 d,float rough){d=d*tiltM();  
 float r=rough*.9+.02;
 float3 sky=mix(float3(.42,.43,.46),float3(.10,.105,.125),U_.uNight),low=mix(paper()*.55,float3(.03,.028,.03),U_.uNight);
 float3 c=mix(low,sky,smoothstep(-.7-r,.7+r,d.y*.75+d.z*.35));
 float3 K=normalize(float3(-.50,.66,.62)),X=normalize(cross(float3(0,1,0),K)),Y=cross(K,X);
 float a=dot(d,K);float2 q=float2(dot(d,X),dot(d,Y))/max(a,.05);
 q=rot((h11(U_.uSeed+3.)-.5)*.5)*q;float e=.05+r*1.1;float2 w=float2(.30+.10*h11(U_.uSeed),.36+.12*h11(U_.uSeed+1.));
 float win=smoothstep(w.x+e,w.x-e,abs(q.x))*smoothstep(w.y+e,w.y-e,abs(q.y))*step(0.,a);
 c+=float3(1.,.965,.90)*win*mix(.28,1.,smoothstep(-.5,.42,q.y+q.x*.35))*mix(6.2,1.3,sqrt(r)); 
 float3 S=normalize(float3(.86,.05,.35));float sa=dot(d,S);float2 sp=float2(dot(d,normalize(cross(float3(0,1,0),S))),d.y);
 c+=float3(.80,.90,1.)*smoothstep(.10+e,.10-e,abs(sp.x))*smoothstep(.6+e,.6-e,abs(sp.y))*step(0.,sa)*mix(1.8,.35,sqrt(r));
 return c;}
float fresR(float c,float f0,float r){return f0+(max(1.-r,f0)-f0)*pow(1.-sat(c),5.);}
float fres(float c,float f0){return f0+(1.-f0)*pow(1.-sat(c),5.);}
float ggx(float nh,float a){a*=a;float k=nh*nh*(a*a-1.)+1.;return a*a/(PI*k*k);}
float3 spectrum(float t){return sat3(float3(1.-abs(t*4.-3.)*.9+ .55*sat(1.-abs(t*8.-.4)),1.3-abs(t*4.-2.),1.25-abs(t*4.-.95)));}
float3 tonemap(float3 c){c=max(c,0.);return mix(c,.62+.38*(1.-exp(-(c-.62)/.38)),step(.62,c));} 
float3 enc(float3 c){return mix(1.055*pow(max(c,0.),float3(1./2.4))-.055,12.92*c,step(c,float3(.0031308)));}
struct Bake{float h;float3 m;float3 albedo;float rough;};
float edgeOf(float2 p,float d){return d;}
float3 tc(float3 c,float L,float k){float3 a=toLab(c);float C=length(a.yz);return fromLab(float3(L,a.yz*min(k,.135/max(C,.001))));}
float greyness(float3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
float stoneL(float3 c){float3 k=toLab(c);float h=gatan(k.z,k.y);
 if(greyness(c)>.5)return .50;
 if(h>.9&&h<1.7)return .76;            
 if(h>=0.&&h<=.9)return .54;           
 if(h>1.7)return .68;                  
 if(h<-1.35)return .66;                
 if(h<-.75)return .57;                 
 return .70;}                          
float endDist(float2 p){float m=9.;for(int i=10+U_.uFrom;i<32;i++){if(i>=U_.uDataN)break;m=min(m,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}return m;}
void veinAt(int k,float3 Q,thread float& s,thread float& t,thread float& w){float4 A=U_.uData[2*k],B=U_.uData[2*k+1];
 s=dot(A.xyz,Q)-A.w;float3 T=normalize(cross(A.xyz,float3(0,0,1)));t=dot(Q,T);
 float sw=noise(float2(t*2.3+B.y,B.y*.7)),sw2=noise(float2(t*7.+B.y*2.,3.1));
 float var=U_.uEmo>1&&k==0?.55:1.;
 w=B.x*(1.+var*(-.50+.95*sw+.34*(sw2-.5)));
 s+=(noise(float2(t*3.7+B.y,9.))-.5)*min(B.x,.05)*.9;}
void bake(float2 p,float d,float dome,thread Bake& b){
 float so=U_.uSeed*.173,aa=U_.uAA*.9+.0018;
 bool tiny=U_.uPx<60.;float lod=smoothstep(40.,110.,U_.uPx);
 float h=.50*dome;
 h+=(noise(p*1.35+so)-.5)*.11*smoothstep(0.,.6,dome)+(noise(p*3.1+so*2.)-.5)*.022*dome;
 float3 P=float3(p,ZS*dome);
 float3 Q=P+float3(noise3(P*2.4+so)-.5,noise3(P*2.4+so+7.)-.5,noise3(P*2.4+so+13.)-.5)*.080
          +float3(noise3(P*8.+so)-.5,noise3(P*8.+so+5.)-.5,noise3(P*8.+so+9.)-.5)*.030*lod;
 float n2=noise(p*31.+so),n3=noise(p*78.+so),n4=noise(p*150.+so);
 int nv=U_.uBlank>.5?0:int(U_.uData[8].x);
 float4 gA=voro(p*13.+so*3.+float2(n2,n3)*.55),gB=voro(p*29.+so+float2(n3,n4)*.7),gC=voro(p*61.+so*2.);
 float patch_=noise(p*2.6+so*5.);                      
 float hs=0.,cov=0.,U=0.,T=0.,W=1.,halo=9.,side=0.,edge=9.,sm=9.,tm=0.,wm=1.;
 float s1=-1.,t1,w1;if(nv>1)veinAt(1,Q,s1,t1,w1);
 for(int k=U_.uFrom;k<3;k++){if(k>=nv)break;float s,t,w;
  float3 Qk=Q;if(k==0&&nv>1){float4 A=U_.uData[0];Qk+=A.xyz*(.055*smoothstep(-.004,.004,s1));}
  veinAt(k,Qk,s,t,w);
  float rag=((noise(float2(t*19.+float(k)*9.,sign(s)*3.+so))-.5)*.34+(noise(float2(t*55.,sign(s)*7.+so))-.5)*.20)*min(w,.06)*lod
    +((gB.z-.5)*.016+(gC.z-.5)*.008)*lod             
    +((noise(float2(t*6.5+float(k)*5.,sign(s)*3.+so))-.5)*.95+(noise(float2(t*15.,sign(s)+so))-.5)*.45)*min(w,.09)*(1.-lod);
  float e=abs(s)-w+rag;
  if(k==0){sm=s;tm=t;wm=w;}
  float br=U_.uData[2*k+1].z,t0=U_.uData[2*k+1].w;
  if(br>0.){float tt=t-t0;if(tt>0.){float off=br*tt*(1.-.45*tt)+(noise(float2(t*6.,so))-.5)*.035;
     float wb=min(w,.08)*.46*smoothstep(.85,.1,tt)*smoothstep(0.,.05,tt);float sb=s-off;float eb=abs(sb)-wb+rag*.7;
     if(eb<e&&wb>.003){e=eb;s=sb;w=max(wb,.004);}}
    float tb=t0-.22-t;if(tb>0.&&k==0){float off=br*.8*tb;float wb=min(w,.08)*.30*smoothstep(.5,.05,tb)*smoothstep(0.,.05,tb);float sb=s-off;float eb=abs(sb)-wb+rag*.6;
     if(eb<e&&wb>.003){e=eb;s=sb;w=max(wb,.004);}}}
  float c=smoothstep(aa,-aa,e);
  if(c>.01&&c>=cov*.6){cov=max(cov,c);U=clamp(s/max(w,.003),-1.,1.);T=t+float(k)*3.7;W=w;side=float(k);edge=e;}
  if(e<halo){halo=e;hs=sign(s)*dot(normalize(U_.uData[2*k].xy+float2(1e-5,0)),float2(-.62,.79));}
 }
 if(U_.uSize==2&&!tiny&&U_.uBlank<.5){float s,t,w;veinAt(0,Q,s,t,w);
  for(int i=U_.uFrom;i<5;i++){float fi=float(i);float tc0=U_.uData[9].x+(fi-2.)*.20+(h11(so+fi)-.5)*.12;float s0=w+.040+.040*h11(so*2.+fi);
   float2 r=rot(.55)*float2(t-tc0,s-s0);float L=.07+.07*h11(so+fi*3.);
   float e=abs(r.y+(noise(float2(r.x*20.,fi))-.5)*.014)-.012*sqrt(sat(1.-sq(r.x/L)));if(abs(r.x)>L)e=1.;
   float c=smoothstep(aa,-aa,e);if(c>cov){cov=c;U=clamp(r.y/.013,-1.,1.);T=t*2.+fi;W=.012;edge=e;}halo=min(halo,e);}}
 float g=greyness(PRI(0));
 float m1=fbm(p*1.7+so*3.,4),m2=fbm(p*5.2+so,4);
 float L0=.505,K=.90;
 float hue=gatan(toLab(PRI(0)).z,toLab(PRI(0)).y);
 float joy=smoothstep(.55,.8,hue)*(1.-smoothstep(1.35,1.6,hue))*(1.-g);
 float anger=(1.-smoothstep(.5,.72,hue))*smoothstep(.15,.3,hue)*(1.-g);
 L0+=joy*.135-anger*.03-g*.01;K+=joy*.14+anger*.50;
 if(tiny)L0+=.05*(1.-joy);
 K*=.42;   
 float3 base=tc(PRI(0),L0+.095*(m1-.5),K),deep=tc(SHA(0),L0-.12,K),pale=tc(SEC(0),L0+.14,K*.7);
 if(g>.01){base=mix(base,fromLab(float3(L0-.02+.09*(m1-.5),.006,.010)),g);deep=mix(deep,fromLab(float3(L0-.15,.000,-.008)),g);pale=mix(pale,fromLab(float3(L0+.15,.006,.018)),g);}
 if(joy>0.){float3 k=toLab(base);k.yz=rot(-.10*joy)*k.yz;base=fromLab(k);k=toLab(deep);k.yz=rot(-.10*joy)*k.yz;deep=fromLab(k);k=toLab(pale);k.yz=rot(-.10*joy)*k.yz;pale=fromLab(k);}
 float pink=smoothstep(-.75,-.45,hue)*(1.-smoothstep(-.05,.30,hue))*(1.-g);   
 if(pink>0.){float3 k=toLab(base);k.x+=.07*pink;k.yz=rot(-.62*pink)*k.yz;base=fromLab(k);k=toLab(deep);k.x+=.05*pink;k.yz=rot(-.62*pink)*k.yz;deep=fromLab(k);k=toLab(pale);k.x+=.04*pink;k.yz=rot(-.62*pink)*k.yz;pale=fromLab(k);}
 float3 a=mixLab(base,deep,smoothstep(.44,.70,m2)*.75);
 float3 ash=mixLab(tc(PRI(0),L0+.05,.25),fromLab(float3(L0+.05,.004,.014)),(1.-joy)*.7);
 float cl=step(.76,gA.z)*smoothstep(.015,.07,gA.y)*smoothstep(.35,.62,patch_)*lod;
 float3 clC=gA.w<.35?deep*.82:gA.w<.7?mixLab(ash,pale,.5):mixLab(a,pale,.6);
 a=mix(a,clC*(.92+.16*n3),cl*.50*(1.-.45*joy));
 a=mix(a,fromLab(float3(.36,.008,.030)),joy*step(.70,gB.w)*smoothstep(.34,.14,gB.x+(n3-.5)*.3)*.75*lod);
 float spD=step(.76,gB.z)*smoothstep(.40,.18,gB.x+(n3-.5)*.3),spL=step(.80,gB.w)*smoothstep(.36,.14,gB.x+(n4-.5)*.3)*(1.-spD);
 a=mix(a,deep*.55,spD*.6*lod);a=mix(a,ash*1.12,spL*.65*lod*(1.-.4*joy));
 a*=1.+((gC.z-.5)*.20*step(.45,gC.w)+(n2-.5)*.10+(n3-.5)*.17+(n4-.5)*.15)*lod*(1.3-.6*patch_);
 float bd=noise(float2(dot(Q,normalize(float3(.3,.9,.4)))*9.+so,so));a=mixLab(a,pale,smoothstep(.55,.85,bd)*.20*lod);
 float grainH=((n3-.5)*.0036+(n4-.5)*.0022+(n2-.5)*.0026-spD*.0034+spL*.0022+cl*(gA.w-.4)*.0050)*lod;h+=grainH;
 float4 v3=voro(p*11.+so*5.);float pit=step(.93,v3.z)*smoothstep(.16,.03,v3.x)*lod;h-=pit*.008;a*=1.-pit*.3;
 a=mix(a,pale,smoothstep(.07,.0,halo)*(1.-cov)*(U_.uEmo>1?.10:.22)*smoothstep(.3,.7,noise(p*9.+so)));
 float sel=smoothstep(.024,.003,halo)*(1.-cov);a=mix(a,deep*.66,sel*.62*smoothstep(.28,.62,noise(p*13.+so*4.)));
 float rough=.86-.06*m1;
 float facet=0.,qz=0.,third=0.;float k0=side;
 float lift=(U_.uEmo>1?.014:.018)*smoothstep(.040,-.035,halo)*min(1.,.45+W*8.);
 h+=lift;
 if(cov>0.){
  float au=abs(U);
  float2 cq=float2(T*(W>.07?13.:22.)+U*1.3+(noise(float2(T*9.,U*2.))-.5)*1.2,U*clamp(W*17.,1.2,3.2)+(noise(float2(T*14.,3.))-.5)*.9);
  float4 cr=voro(cq+so),cr2=voro(p*19.+so*7.+float2(n2,n3));
  facet=fract(cr.z*7.13+cr.w*3.7)*.96+.02;
  float clear=smoothstep(.45,.80,noise(float2(T*4.+so,U*1.4))*.65+cr.w*.5-.08);
  float milk=fbm(float2(T*10.,U*clamp(W*20.,1.4,4.))+so,4);
  float3 white=float3(.80,.775,.71),body=float3(.47,.465,.44),glass=mixLab(a,float3(.28,.29,.30),.55);
  if(U_.uEmo>1){float L=stoneL(PRI(1));float gr=greyness(PRI(1));
    white=tc(PRI(1),L+.13,.85);body=tc(PRI(1),L-.02,1.9);glass=tc(PRI(1),L-.19,1.9);
    if(gr>.01){white=mix(white,fromLab(float3(.69,.004,.012)),gr);body=mix(body,fromLab(float3(.50,.006,.014)),gr);glass=mix(glass,fromLab(float3(.33,.008,.012)),gr);}}
  float3 q=mix(body,white,smoothstep(.42,.70,milk+(cr.z-.5)*.40));
  q=mix(q,glass,clear*.82);
  float deepm=fbm(float2(T*17.,U*3.4)+so*5.+float2(cr2.z*.8),3);q=mix(q,white*1.08,smoothstep(.54,.74,deepm)*.55);
  q=mix(q,glass*.72,smoothstep(.48,.28,deepm)*.55);
  q*=1.-.14*smoothstep(.07,.0,cr.y)*lod*smoothstep(.3,.6,cr.z);      
  float fx=abs(fract(T*4.3+(noise(float2(T*3.,U*1.7+so))-.5)*1.6)-.5);q=mix(q,white*1.1,smoothstep(.030,.0,fx)*.40*lod*step(.45,noise(float2(T*6.,so))));
  q*=.93+.14*n3;
  if(U_.uEmo<2)q=mix(q,white,smoothstep(.55,.95,au)*.40);
  if(U_.uEmo>1){float cu=abs(U+(noise(float2(T*6.,so+4.))-.5)*.75+(noise(float2(T*21.,U*2.+so))-.5)*.35);
    float core=smoothstep(.44,.20,cu+(cr.z-.5)*.30)*(k0>.5?0.:1.)*(W>.03?1.:.5);
    q=mix(q,mix(white,float3(.80,.775,.72),.62)*(.86+.2*milk),core*.82);}
  float rust=smoothstep(.58,.76,noise(float2(T*8.+so*3.,U*3.)))*smoothstep(.45,.95,au)*lod;
  q=mix(q,float3(.30,.16,.055),rust*.40*(U_.uEmo>1?.3:1.));
  if(W>.06){float med=smoothstep(.13,.02,abs(U+(noise(float2(T*13.,so))-.5)*.55))*smoothstep(.40,.68,noise(float2(T*4.,so*2.)));
    q=mix(q,mix(a,glass,.5),med*.65);}
  float thin=smoothstep(.20,1.,au+(gB.z-.5)*.55+(noise(p*14.+so)-.5)*.5);
  float3 under=a*1.55+q*.18;
  q=mix(q,U_.uEmo>1?mix(under,glass*.9,.55):under,thin*.66*lod);
  q=mix(q,a*1.3,(spD*.45+cl*.18)*smoothstep(.3,.9,au)*lod);          
  float qh=(cr.z-.5)*.0022*lod*(1.-thin)+((n3-.5)*.0016+(n4-.5)*.001)*lod-smoothstep(.05,.0,cr.y)*.0012*lod;
  if(tiny){float tc_=smoothstep(.62,.08,abs(U+(noise(float2(T*6.5,so+4.))-.5)*1.3))*smoothstep(.30,.65,noise(float2(T*4.3,so+8.)));
    q=U_.uEmo>1?mix(body,white,.25+.60*tc_):white*.82;
    if(U_.uEmo>1){float cu=abs(U+(noise(float2(T*6.,so+4.))-.5)*.75);float core=smoothstep(.62,.20,cu)*(k0>.5?0.:1.);q=mix(q,mix(white,float3(.80,.775,.72),.72),core*.85);}q=mix(q,a,.08);clear=0.;}
  h+=qh*cov-grainH*cov*.45;
  a=mix(a,q,cov*(tiny?1.:.97));
  rough=mix(rough,mix(.38,.14,clear),cov*(1.-.6*thin));
  qz=cov*(.55+.45*clear)*(1.-.4*thin);
 }
 if(U_.uBlank<.5&&!tiny){
  float band=smoothstep(max(.016,3.2/U_.uPx),.0,halo)*(1.-cov)*(.55+.45*smoothstep(.2,.7,noise(p*11.+so*2.)));
  a*=hs>0.?1.-.46*band:1.+.24*band;
  float seam=abs(U+(noise(float2(T*9.,so+3.))-.5)*1.1+(noise(float2(T*37.,so))-.5)*.35);
  a*=1.-.38*cov*smoothstep(max(.17,1.6/(U_.uPx*max(W,.02))),.02,seam)*smoothstep(.54,.70,noise(float2(T*6.5,so+4.)));
 }
 if(U_.uEmo>2&&U_.uBlank<.5){
  float R=max(.112,5.2/U_.uPx);
  float2 r=float2((tm-U_.uData[9].x)/1.55,sm-wm*.35);
  float sc=tiny?7.:19.;
  float4 cz=voro(float2(tm*.85,sm*1.2)*sc+so*6.+(float2(n2,n3)-.5)*.25);
  float e3=length(r)-R+(noise(float2(tm*11.+so,sm*11.))-.5)*R*.85*(tiny?.4:1.)+(tiny?0.:(cz.z-.5)*.032);
  third=smoothstep(aa,-aa,e3);
  a*=1.-(tiny?.55:.62)*smoothstep(tiny?.6/U_.uPx*2.:.040,.0,e3)*(1.-third);          
  if(third>0.){
   float3 c3=PRI(2);
   float dark=(U_.uEmo>1&&stoneL(PRI(1))>.62)?1.:0.;
   float L=(dark>.5?.43:.66)+(fract(cz.z*5.7)-.5)*(tiny?0.:.46);
   float3 m3=tc(c3,L,2.3);
   if(greyness(c3)>.5)m3=fromLab(float3((dark>.5?.28:.84)+(cz.z-.5)*.20,.002,.006));
   float gap=smoothstep(.13,.01,cz.y)*lod;
   m3*=1.-.62*gap;
   m3=mix(m3,float3(.82,.81,.77),smoothstep(.62,.9,fract(cz.w*4.3))*smoothstep(-R*.35,-R*.8,e3+R*.2)*.0+step(.84,fract(cz.w*4.3))*.45*lod);
   m3*=1.-.60*smoothstep(-.045,-.004,e3)*sat(.5+r.y/R)*lod;                
   a=mix(a,m3,third);rough=mix(rough,.22+.3*gap,third);facet=mix(facet,fract(cz.w*9.1)*.96+.02,step(.5,third));
   h+=third*(-.022+(.55-min(cz.x,.55))*.060*lod-gap*.009);}
 }
 float mica=0.;if(cov<.01&&lod>.5){float4 mv=voro(p*38.+so*13.);if(mv.z>.90&&mv.x<.20)mica=fract(mv.w*5.)*.9+.05;}
 float2 gl=glyphAt(p);float e=endDist(p);
 float dn=U_.uData[8].y;
 float w=U_.uGw*mix(1.55,1.18,dn)*(.86+.28*noise(float2(gl.y*17.,so)));
 w*=mix(.42,1.,smoothstep(0.,.14-.05*dn,e));
 w=mix(U_.uGw*mix(1.36,.76,dn),w,lod);
 float dd=gl.x+((noise(p*52.+so)-.5)*.12-smoothstep(.72,.90,noise(p*21.+so*3.))*.20)*w*lod;
 float c=sat(1.-dd/w);
 float cut=smoothstep(0.,.10,c);
 float depth=w*1.75*smoothstep(0.,.48,c)*(.9+.2*noise(float2(gl.y*29.,so+2.)));
 h-=depth;
 float3 floorC=mix(tc(SHA(0),mix(.175,.27,joy),1.0),tc(deep,L0-.30,.9),.25);
 floorC=mix(floorC,fromLab(float3(.165,.000,-.006)),g);
 float2 eg=float2(glyphAt(p+float2(.006,0)).x-glyphAt(p-float2(.006,0)).x,glyphAt(p+float2(0,.006)).x-glyphAt(p-float2(0,.006)).x);
 float far=dot(eg/max(length(eg),1e-5),float2(.55,-.83));
 float3 wallC=mix(a*.55,floorC,.45);
 float3 farC=mix(tc(PRI(0),L0+.12,K),pale,.10);farC=mix(farC,fromLab(float3(L0+.16,.004,.012)),g);
 wallC=mix(wallC,farC*(.82+.36*n3),smoothstep(-.05,.55,far));
 float3 cutC=mix(wallC,floorC*(.9+.2*n4),smoothstep(.34,.60,c));
 a=mix(a,cutC,cut*smoothstep(.0,.16,c));
 if(tiny)a=mix(a,floorC*.55,smoothstep(.02,.45,c)*.94);
 rough=mix(rough,.95,cut);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=float3(qz*(1.-third),cov>0.||third>0.?facet:mica,cut>0.?cut:-third);
}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo veined_pebble_quartz_growing_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  veined_pebble_quartz_growing_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
#undef PI
#undef U24
#undef PRI
#undef SEC
#undef LIT
#undef SHA
#undef DRK
#undef FAMP
#undef ZS
#undef SAMPLE
#undef NEAREST
#undef FETCH

#define PI 3.14159265
#define U24 (1./16777216.)
#define PRI(i) U_.uPal[(i)*5]
#define SEC(i) U_.uPal[(i)*5+1]
#define LIT(i) U_.uPal[(i)*5+2]
#define SHA(i) U_.uPal[(i)*5+3]
#define DRK(i) U_.uPal[(i)*5+4]
#define FAMP(f) fam(f,0)
#define ZS 0.55
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace veined_pebble_quartz_growing_light_ns { 
struct Pass {
constant StoneUniforms& U_; texture2d<float> tShape; texture2d<float> tGlyph; texture2d<float> tRelief; texture2d<float> tMat; texture2d<float> tGeo; texture2d<float> tRelief0; texture2d<float> tMat0; texture2d<float> tGeo0; float2 vP_; StoneVertex v_; float4 o0, o1;

float sat(float x){return clamp(x,0.,1.);} float3 sat3(float3 x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
float2x2 rot(float a){float c=cos(a),s=sin(a);return float2x2(c,-s,s,c);}
uint3 pcg(uint3 v){v=v*1664525u+1013904223u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;v^=v>>16u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;return v>>8u;}
uint sn(float x){return uint(int(floor(x*64.+.5)));}
float h11(float p){return float(pcg(uint3(sn(p),11u,101u)).x)*U24;}
float h21(float2 p){return float(pcg(uint3(sn(p.x),sn(p.y),211u)).x)*U24;}
float2 h22(float2 p){return float2(pcg(uint3(sn(p.x),sn(p.y),223u)).xy)*U24;}
float h31(float3 p){return float(pcg(uint3(sn(p.x),sn(p.y),sn(p.z))).x)*U24;}
float3 h33(float3 p){return float3(pcg(uint3(sn(p.x),sn(p.y),sn(p.z))+7u))*U24;}
float2 g2(float2 i){float a=h21(i)*6.2831853;return float2(cos(a),sin(a));}
float noise(float2 p){float2 i=floor(p),f=fract(p),u=f*f*f*(f*(f*6.-15.)+10.);  
 float4 c;for(int k=U_.uFrom;k<4;k++){float2 o=float2(k&1,k>>1);c[k]=dot(g2(i+o),f-o);}  
 return sat(.5+mix(mix(c.x,c.y,u.x),mix(c.z,c.w,u.x),u.y)*.78);}
float noise3(float3 p){float3 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);
 float4 a,b;for(int k=U_.uFrom;k<4;k++){float3 o=float3(k&1,k>>1,0);a[k]=h31(i+o);o.z=1.;b[k]=h31(i+o);}
 a=mix(a,b,f.z);return mix(mix(a.x,a.y,f.x),mix(a.z,a.w,f.x),f.y);}
float fbm(float2 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*noise(p);p=float2x2(1.6,1.2,-1.2,1.6)*p+7.3;a*=.5;}return s;}   
float fbm3(float3 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*noise3(p);p=p*2.02+float3(5.2,1.3,8.1);a*=.5;}return s;}
float ridge(float2 p,int o){float a=.5,s=0.;for(int i=U_.uFrom;i<8;i++){if(i>=o)break;s+=a*(1.-abs(2.*noise(p)-1.));p=float2x2(1.6,1.2,-1.2,1.6)*p+3.1;a*=.5;}return s;}
float4 voro(float2 x){float2 n=floor(x),f=fract(x),mg,mr;float md=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+U_.uFrom;j<=2;j++)for(int i=-2+U_.uFrom;i<=2;i++){float2 g=mg+float2(i,j),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return float4(sqrt(md),b,h22(n+mg+17.));}
float4 shapeAt(float2 p){return SAMPLE(tShape,p/3.2+.5);}
float inside(float2 p){return shapeAt(p).r;}
float dome(float2 p){return sqrt(max(shapeAt(p).g,0.));}              
float gBlank=0.; 
float2 signAt(float2 p){if(U_.uGlyph<.5)return float2(9.,0.);float2 q=(p-U_.uGbox.xy)/U_.uGs*.5+.5,e=clamp(q,.002,.998);float2 t=SAMPLE(tGlyph,e).rg;t.r*=U_.uGs/1.18;
 if(any(q!=e)){const float h=.004;float2 k=clamp(q,.008,.992);float2 g=float2(SAMPLE(tGlyph,k+float2(h,0)).r-SAMPLE(tGlyph,k-float2(h,0)).r,SAMPLE(tGlyph,k+float2(0,h)).r-SAMPLE(tGlyph,k-float2(0,h)).r);
  t.r=length((q-e)*2.*U_.uGs+g/max(length(g),1e-5)*t.r);}if(gBlank+U_.uBlank>.5)t.r=max(t.r,U_.uGw*3.6);return t;} 
float2 glyphAt(float2 p){float2 t=signAt(p);if(U_.uPol<0)t.x=max(t.x,U_.uGw*4.8);return t;}
float closeUp(){return smoothstep(280.,560.,U_.uPx);}
float wallFace(float2 p,float d,float2 Ld){float e=U_.uAA*1.5;float2 g=float2(glyphAt(p+float2(e,0)).x,glyphAt(p+float2(0,e)).x)-d;float f=dot(g/max(length(g),1e-5),Ld);
 float z=closeUp();if(z>0.){float r=max(U_.uGw*.6,e);float2 w=float2(glyphAt(p+float2(r,0)).x-glyphAt(p-float2(r,0)).x,glyphAt(p+float2(0,r)).x-glyphAt(p-float2(0,r)).x)/(2.*r);
  f=mix(f,dot(w/max(length(w),1.),Ld),z);}
 return f;}
float softDist(float2 p,float d){float z=closeUp();if(z<=0.)return d;float r=U_.uGw*.8;
 return mix(d,.25*(glyphAt(p+float2(r,r*.4)).x+glyphAt(p-float2(r,r*.4)).x+glyphAt(p+float2(-r*.4,r)).x+glyphAt(p-float2(-r*.4,r)).x),z);}
float swell(float2 p,float2 at){float n=noise(at);float z=closeUp();return z>0.?mix(n,noise(p*11.+U_.uSeed*.37),z):n;}
float cutV(float d,float w){return sat(1.-d/w);}                      
float cutU(float d,float w){return sqrt(sat(1.-sq(d/w)));}            
float cutFlat(float d,float w,float wall){return 1.-smoothstep(w-wall,w,d);} 
int gemTop(float2 p,thread float& z){z=1e3;int k=-1;for(int i=U_.uFrom;i<48;i++){if(i>=U_.uPlaneN)break;float4 P=U_.uPlanes[i];if(P.z<=.001)continue;float t=(P.w-dot(P.xy,p))/P.z;if(t<z){z=t;k=i;}}return k;}
float3 fam(int f,int slot){return U_.uFam[f*5+slot];}
float lum(float3 c){return dot(c,float3(.2126,.7152,.0722));}
float3 toLab(float3 c){float l=.4122214708*c.r+.5363325363*c.g+.0514459929*c.b,m=.2119034982*c.r+.6806995451*c.g+.1073969566*c.b,s=.0883024619*c.r+.2817188376*c.g+.6299787005*c.b;
 l=pow(max(l,0.),1./3.);m=pow(max(m,0.),1./3.);s=pow(max(s,0.),1./3.);return float3(.2104542553*l+.7936177850*m-.0040720468*s,1.9779984951*l-2.4285922050*m+.4505937099*s,.0259040371*l+.7827717662*m-.8086757660*s);}
float3 fromLab(float3 c){float l=c.x+.3963377774*c.y+.2158037573*c.z,m=c.x-.1055613458*c.y-.0638541728*c.z,s=c.x-.0894841775*c.y-1.2914855480*c.z;l=l*l*l;m=m*m*m;s=s*s*s;
 return max(float3(4.0767416621*l-3.3077115913*m+.2309699292*s,-1.2684380046*l+2.6097574011*m-.3413193965*s,-.0041960863*l-.7034186147*m+1.7076147010*s),0.);}
float3 mixLab(float3 a,float3 b,float t){return fromLab(mix(toLab(a),toLab(b),t));}
float3 dulled(float3 c){float3 k=toLab(max(c,float3(0)));k.x-=max(k.x-.30,0.)*.46;k.yz*=.46;return fromLab(k);}
float3 tone(float3 c,float L,float chroma){float3 k=toLab(c);k.x=L;k.yz*=chroma;return fromLab(k);}
float3x3 tiltM(){float2 t=U_.uTilt*.42;float cx=cos(t.y),sx=sin(t.y),cy=cos(t.x),sy=sin(t.x);return float3x3(cy,sx*sy,-cx*sy,0.,cx,sx,sy,-sx*cy,cx*cy);}
float3 keyDir(){return normalize(tiltM()*normalize(float3(-.52,.66,.72)));}
float3 paper(){return mix(float3(.855,.825,.75),float3(.012,.012,.014),U_.uNight);}
float3 env(float3 d,float rough){d=d*tiltM();  
 float r=rough*.9+.02;
 float3 sky=mix(float3(.42,.43,.46),float3(.10,.105,.125),U_.uNight),low=mix(paper()*.55,float3(.03,.028,.03),U_.uNight);
 float3 c=mix(low,sky,smoothstep(-.7-r,.7+r,d.y*.75+d.z*.35));
 float3 K=normalize(float3(-.50,.66,.62)),X=normalize(cross(float3(0,1,0),K)),Y=cross(K,X);
 float a=dot(d,K);float2 q=float2(dot(d,X),dot(d,Y))/max(a,.05);
 q=rot((h11(U_.uSeed+3.)-.5)*.5)*q;float e=.05+r*1.1;float2 w=float2(.30+.10*h11(U_.uSeed),.36+.12*h11(U_.uSeed+1.));
 float win=smoothstep(w.x+e,w.x-e,abs(q.x))*smoothstep(w.y+e,w.y-e,abs(q.y))*step(0.,a);
 c+=float3(1.,.965,.90)*win*mix(.28,1.,smoothstep(-.5,.42,q.y+q.x*.35))*mix(6.2,1.3,sqrt(r)); 
 float3 S=normalize(float3(.86,.05,.35));float sa=dot(d,S);float2 sp=float2(dot(d,normalize(cross(float3(0,1,0),S))),d.y);
 c+=float3(.80,.90,1.)*smoothstep(.10+e,.10-e,abs(sp.x))*smoothstep(.6+e,.6-e,abs(sp.y))*step(0.,sa)*mix(1.8,.35,sqrt(r));
 return c;}
float fresR(float c,float f0,float r){return f0+(max(1.-r,f0)-f0)*pow(1.-sat(c),5.);}
float fres(float c,float f0){return f0+(1.-f0)*pow(1.-sat(c),5.);}
float ggx(float nh,float a){a*=a;float k=nh*nh*(a*a-1.)+1.;return a*a/(PI*k*k);}
float3 spectrum(float t){return sat3(float3(1.-abs(t*4.-3.)*.9+ .55*sat(1.-abs(t*8.-.4)),1.3-abs(t*4.-2.),1.25-abs(t*4.-.95)));}
float3 tonemap(float3 c){c=max(c,0.);return mix(c,.62+.38*(1.-exp(-(c-.62)/.38)),step(.62,c));} 
float3 enc(float3 c){return mix(1.055*pow(max(c,0.),float3(1./2.4))-.055,12.92*c,step(c,float3(.0031308)));}
struct Surf{float2 p;float d;float dome;float h;float3 n;float3 v;float3 albedo;float rough;float3 m;float ao;float cav;float2 g;};
float4 texR(float2 u){if(gBlank>.5)return SAMPLE(tRelief0,u);return SAMPLE(tRelief,u);}
float4 texM(float2 u){if(gBlank>.5)return SAMPLE(tMat0,u);return SAMPLE(tMat,u);}
float4 texG(float2 u){if(gBlank>.5)return SAMPLE(tGeo0,u);return SAMPLE(tGeo,u);}
float3 rawCut(float3 c,Surf s){
 float2 p=s.p;if(U_.uGlyph<.5)return c;float d=signAt(p).x;if(d>U_.uGw*3.)return c;
 float big=smoothstep(64.,130.,U_.uPx);
 float w=U_.uGw*mix(1.62,1.40,big)*mix(.86,.80,big)*(1.+(noise(p*8.+U_.uSeed)-.5)*.30*big);
 float4 v=voro(p*27.+U_.uSeed*3.);                                            
 float bite=((noise(p*50.+U_.uSeed)-.5)*.16-step(.58,v.w)*smoothstep(.55,.15,v.x)*.14)*big;
 float u=d/w+bite,aa=U_.uAA/w;if(u>1.7)return c;
 float2 Ld=normalize(keyDir().xy);float e=max(U_.uAA*1.5,w*.22);
 float2 g=float2(signAt(p+float2(e,0.)).x-signAt(p-float2(e,0.)).x,signAt(p+float2(0.,e)).x-signAt(p-float2(0.,e)).x);
 float face=dot(g/max(length(g),1e-5),Ld);                               
 float gr=(noise(p*mix(40.,88.,big)+U_.uSeed)-.5)*mix(1.3,1.,big),pl=(v.z-.5)*big;
 float3 k=toLab(PRI(0));float2 own=k.yz*min(1.,.030/max(length(k.yz),1e-4));   
 float in_=smoothstep(1.+aa,1.-aa,u);
 float hid=smoothstep(.80-aa,.80+aa,signAt(p+Ld*w*mix(.68,.62,big)).x/w+bite);
 float L_=mix(mix(.27,.33,big)+.20*(1.-big)*smoothstep(.42,.06,abs(face)),mix(.82,.70,big),smoothstep(mix(-.14,.10,big),mix(-.42,-.62,big),face*mix(u,smoothstep(0.,.55,u),big)));
 L_+=gr*.13+pl*.12;L_-=.16*smoothstep(.62,.80,noise(p*15.+U_.uSeed*2.))*big;  
 L_=mix(L_,mix(.08,.125,big)+gr*.04,hid);
 float3 cut=fromLab(float3(L_,own))*mix(1.,.86,U_.uNight);
 float lip=smoothstep(1.-aa,1.+aa,u)*(1.-smoothstep(1.10,1.42,u))*smoothstep(.25,.85,-face)*mix(.8,smoothstep(.35,.62,noise(p*31.+U_.uSeed)),big);
 c+=fromLab(float3(.46,own))*lip*mix(.30,.70,big);
 return mix(c,cut,in_);}
float H(float2 p){return texR(p*U_.uBake.xy+U_.uBake.zw).r;}
Surf surf(float2 p){Surf s;s.p=p;float4 sh=shapeAt(p);s.d=sh.r;s.dome=sqrt(max(sh.g,0.));float4 a=texR(p*U_.uBake.xy+U_.uBake.zw),b=texM(p*U_.uBake.xy+U_.uBake.zw),c=texG(p*U_.uBake.xy+U_.uBake.zw);
 s.h=a.r;s.m=a.gba;s.albedo=b.rgb;s.rough=b.a;s.n=float3(c.rg,sqrt(max(0.,1.-dot(c.rg,c.rg))));s.ao=c.b;s.cav=c.a;s.v=float3(0,0,1);s.g=glyphAt(p);return s;}
float reliefShadow(float2 p,float h,float3 L,float len,float soft){float r=1.;float2 dir=L.xy/max(L.z,.15);float st=len/10.;for(int i=1+U_.uFrom;i<=10;i++){float t=st*(float(i)-.5*h21(p*917.));float k=(H(p+dir*t)-(h+t))/(t+.004);r=min(r,1.-sat(k*soft));}return r;}
struct Pbr{float f0;float coat;float sss;float3 sssCol;float shadow;float envGain;};
Pbr pbrDefaults(){return Pbr{.04,0.,0.,float3(1),1.,1.};}
float3 pbr(Surf s,Pbr q){float3 L=keyDir(),V=s.v,N=s.n,Hh=normalize(L+V);float nl=dot(N,L),nv=max(N.z,.03);
 float sh=mix(1.,reliefShadow(s.p,s.h,L,.10,2.2),q.shadow);
 float3 wrap=q.sssCol*q.sss;float3 dif=max((nl+wrap)/(1.+wrap),0.)*mix(float3(sh),float3(1),wrap*.6);
 float3 key=float3(1.,.95,.875)*1.18;float3 amb=mix(mix(paper()*.26,float3(.05,.047,.05),U_.uNight),mix(float3(.40,.42,.47),float3(.15,.16,.20),U_.uNight),N.y*.35+.5+.15*N.z);
 float3 c=s.albedo*(key*dif*mix(1.,.72,U_.uNight)+amb*s.ao);
 float a=max(s.rough,.04);float sp=ggx(max(dot(N,Hh),0.),a)*fres(dot(V,Hh),q.f0)*max(nl,0.)*sh*.55;
 float3 R=reflect(-V,N);c+=key*sp*smoothstep(.10,.38,a);
 c+=env(R,a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);
 if(q.coat>0.){float f=fres(nv,.045)*q.coat;c=c*(1.-f)+env(R,.05)*f*mix(.35,1.,sh)*s.ao;}
 return c;}
float3 refr(float3 n,float eta){return refract(float3(0,0,-1),n,1./eta);}
float cabGlow(Surf s){float3 L=keyDir();float2 q=s.p/U_.uHalf;return sat(.5-dot(q,normalize(L.xy))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
float gemExit(float3 o,float3 d,thread int& k){float t=1e3;k=-1;for(int i=U_.uFrom;i<48;i++){if(i>=U_.uPlaneN)break;float dn=dot(U_.uPlanes[i].xyz,d);if(dn<=1e-4)continue;float tt=(U_.uPlanes[i].w-dot(U_.uPlanes[i].xyz,o))/dn;if(tt<t){t=tt;k=i;}}return max(t,0.);}
float3 gemEnv(float3 d){return env(d,.06)+ (d.z<0.?paper()*mix(.55,.2,U_.uNight)*smoothstep(0.,-.8,d.z)*.6:float3(0));}
float3 gemTrace(float3 o,float3 n,float3 sigma,float ior,float edge){float3 d=refract(float3(0,0,-1),n,1./ior);float3 T=float3(1),c=float3(0);
 for(int b=0;b<5;b++){int k;float t=gemExit(o,d,k);if(k<0)break;o+=d*t;T*=exp(-sigma*t);float3 m=U_.uPlanes[k].xyz;float3 r=refract(d,-m,ior);float ci=dot(d,m);
  if(dot(r,r)>0.){float f=fres(sqrt(max(0.,1.-ior*ior*(1.-ci*ci))),.05);c+=T*(1.-f)*gemEnv(r);T*=f;}
  d=reflect(d,m);o+=d*1e-4;if(max(T.r,max(T.g,T.b))<.01)break;}
 return c+T*float3(.10);}
float3 gemFire(float3 o,float3 n,float3 sigma,float ior,float disp){return float3(gemTrace(o,n,sigma,ior-disp,0.).r,gemTrace(o,n,sigma,ior,0.).g,gemTrace(o,n,sigma,ior+disp,0.).b);}
float4 groundShadow(float2 p,float thick,float3 through,float glow){float3 L=keyDir();float2 off=-L.xy/max(L.z,.45)*thick;
 float far=smoothstep(-.24,.20,inside(p-off)),near=smoothstep(-.07,.07,inside(p-off*.40)),con=smoothstep(-.016,.018,inside(p-off*.07));
 float a=sat(far*.15+near*.20+con*.44)*mix(1.,1.7,U_.uNight);
 float3 tint=mix(float3(.060,.040,.022),float3(0),U_.uNight);
 float pool=smoothstep(-.02,.40,inside(p-off*1.15))*glow;
 return float4(mix(tint,through*.8,sat(pool*.8))*a+through*pool*.16*(1.-a),sat(a+pool*.10))*.6;}
float edgeOf(float2 p,float d){return d;}
float3 tc(float3 c,float L,float k){float3 a=toLab(c);float C=length(a.yz);return fromLab(float3(L,a.yz*min(k,.135/max(C,.001))));}
float greyness(float3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
float stoneL(float3 c){float3 k=toLab(c);float h=gatan(k.z,k.y);
 if(greyness(c)>.5)return .50;
 if(h>.9&&h<1.7)return .76;            
 if(h>=0.&&h<=.9)return .54;           
 if(h>1.7)return .68;                  
 if(h<-1.35)return .66;                
 if(h<-.75)return .57;                 
 return .70;}                          
float4 base_ground(float2 p,float d){if(d>U_.uAA*2.)return float4(0);return groundShadow(p,.12,float3(0),0.);}
float softShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=7;i++){float t=.085*float(i)/7.;o=max(o,(H(p+dir*t)-(h+t)-.0012)/(t+.006));}return 1.-sat(o*2.0);}
float3 pbrFlat(Surf s,Pbr q){float3 L=keyDir(),N=s.n,Hh=normalize(L+s.v);float nl=dot(N,L),nv=max(N.z,.03);
 float3 key=float3(1.,.95,.875)*1.18;float3 amb=mix(mix(paper()*.26,float3(.05,.047,.05),U_.uNight),mix(float3(.40,.42,.47),float3(.15,.16,.20),U_.uNight),N.y*.35+.5+.15*N.z);
 float3 c=s.albedo*(key*max(nl,0.)*mix(1.,.72,U_.uNight)+amb*s.ao);
 float a=max(s.rough,.04);c+=key*ggx(max(dot(N,Hh),0.),a)*fres(dot(s.v,Hh),q.f0)*max(nl,0.)*.55*smoothstep(.10,.38,a);
 return c+env(reflect(-s.v,N),a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);}
float3 matter_light(Surf s){Pbr q=pbrDefaults();
 float qz=sat(s.m.x),cut=sat(s.m.z),third=sat(-s.m.z);
 q.envGain=mix(.5,.95,sat(qz*1.4));q.f0=mix(.03,.048,qz);
 float3 c=pbrFlat(s,q);
 float3 L=keyDir(),Hh=normalize(L+float3(0,0,1));
 float wall=dot(s.n.xy,normalize(L.xy));
 c*=1.+cut*clamp(wall*1.15,-.66,.55);
 float lit=softShadow(s.p,s.h,L);
 c*=1.-(1.-lit)*.50;
 c*=mix(1.,.80,sq(1.-s.dome));
 float lean=smoothstep(0.,.8,length(U_.uTilt)),fq=s.m.y;
 float bed=noise(s.p*5.5+U_.uSeed*3.)+.35*(noise(s.p*17.+U_.uSeed)-.5);   
 float ang=fract(fq*9.13)*6.2832+bed*1.6;
 float wake=.5+.5*cos(ang+dot(U_.uTilt,float2(1.6,1.2)));
 float band=pow(wake,5.),wide=smoothstep(.15,.95,wake);
 float3 tint=s.albedo/max(max(s.albedo.r,max(s.albedo.g,s.albedo.b)),.04);
 float3 gc=mix(float3(1.,.97,.93),tint,.20);
 float big=smoothstep(40.,120.,U_.uPx);
 if(qz>.01){
  float far=sat(.45-dot(s.p/U_.uHalf,normalize(L.xy))*.7);
  c+=s.albedo*qz*(.09+.28*far+.26*wide)*mix(1.,.65,U_.uNight);
  float f=s.m.y;float2 dir=float2(cos(f*39.7),sin(f*39.7))*(.12+.55*fract(f*13.7));
  float3 nf=normalize(s.n+float3(dir,0));float gl=pow(max(dot(nf,Hh),0.),55.);
  c+=gc*gl*qz*smoothstep(.45,.8,fract(f*5.31))*1.8*big;
  c*=1.-qz*(1.-wide)*(.18+.20*lean);
  c=mix(c,mix(gc,tint,.10)*(1.05+.6*smoothstep(.35,.9,fract(f*7.7))),sat(qz*band*(.42+.24*lean))*mix(1.,.6,1.-big));
  c+=tint*qz*wide*lean*.14;
 }else if(third>.3){
  float f=s.m.y;float2 dir=float2(cos(f*39.7),sin(f*39.7))*(.15+.6*fract(f*13.7));
  float3 nf=normalize(s.n+float3(dir,0));
  c+=s.albedo*(.18+1.6*pow(max(dot(nf,Hh),0.),14.)+.6*band)*third;
  c+=gc*pow(max(dot(nf,Hh),0.),70.)*.8*third*big;
 }else if(cut<.01){
  c*=1.+clamp(dot(s.n.xy,U_.uTilt)*1.7,-.42,.65);   
  if(s.m.y>.02){float f=s.m.y;float2 dir=float2(cos(f*47.),sin(f*47.))*(.15+.6*fract(f*17.));
   c+=gc*(pow(max(dot(normalize(s.n+float3(dir,0)),Hh),0.),120.)*1.3+pow(max(0.,cos(fract(f*5.3)*6.2832+dot(U_.uTilt,float2(4.2,3.1)))),20.)*.20);}
 }
 float few=1.-smoothstep(48.,110.,U_.uPx);
 if(few>.01&&U_.uGlyph>.5){float2 Ld=normalize(L.xy);float w=U_.uGw*1.55;float lip=(1.-smoothstep(w*.55,w*1.15,glyphAt(s.p+Ld*w*1.05).x))*(1.-sat(cut*1.6));
  c*=1.-.55*few*cut;c=mixLab(c,sqrt(max(s.albedo,float3(.02)))*mix(1.02,.86,U_.uNight),lip*few*.72);}
 return c;}
float3 base_light(Surf s){s.g=glyphAt(s.p);return matter_light(s);}
float ss_(float a,float b,float x){float t=sat((x-a)/(b-a));return t*t*(3.-2.*t);}
float easeO(float t){t=sat(t);return 1.-pow(1.-t,3.);}
float glyphFar(float2 p){if(U_.uGlyph<.5)return 9.;float2 h=float2(U_.uGs*.98),c=clamp(p,U_.uGbox.xy-h,U_.uGbox.xy+h);return signAt(c).x+length(p-c);}
float2 carve(Surf s,float a){float W=U_.uGw*3.2;if(s.g.x>W*1.3||U_.uGlyph<.5)return float2(1.,0.);float q=a*(1.+2.*U_.uSoft)-U_.uSoft;return float2(smoothstep(q+U_.uSoft,q-U_.uSoft,s.g.y),exp(-sq((s.g.y-q)/(U_.uSoft*1.1)))*step(.001,a)*step(a,.999));}
void lights(Surf s,bool bare,bool whole,thread Surf& w,thread float3& u,thread float3& c){w=s;u=float3(0);c=float3(0);
 for(int i=U_.uFrom;i<2;i++){bool first=i==0;if(first?!bare:!whole)continue;Surf q=s;if(first){gBlank=1.;q=surf(s.p);w=q;}
  float3 l=base_light(q);gBlank=0.;if(first)u=l;else c=l;}}
float3 between(Surf s,float m,thread Surf& w){float3 u,c;lights(s,m<1.,m>.001,w,u,c);return m>=1.?c:m>.001?mix(u,c,m):u;}
float3 staged(Surf s,float a,thread float& cv,thread float& tip){float2 c=carve(s,a);cv=c.x;tip=c.y;Surf w;return between(s,U_.uK>=1.||cv>.999?1.:cv,w);}
float3 hueL(float L,float C){return tone(PRI(0),L,C);}
float breathFront(float2 p,float br){return dot(p/U_.uHalf,normalize(float2(.90,.32)))+(fbm(p*2.6+U_.uSeed,4)-.5)*.75-mix(-1.7,1.9,br*br*(3.-2.*br));}
float3 dusted(Surf s,Surf w,float3 b,float cv,float tip,float br){if(U_.uCut<=0.||br>=1.||U_.uGlyph<.5)return b;
 float left=br<=0.?1.:1.-smoothstep(.16,-.16,breathFront(s.p,br));if(left<=0.)return b;
 float3 pn=mix(w.n,s.n,cv);float pa=mix(w.ao,s.ao,cv);
 float2 up=s.p+float2(-.012,.038),h=float2(U_.uGs*.98),at=clamp(up,U_.uGbox.xy-h,U_.uGbox.xy+h),g=signAt(at);g.x+=length(up-at);
 float age=U_.uCut*1.12-g.y,pile=exp(-max(g.x-U_.uGw*.5,0.)/(U_.uGw*mix(1.8,5.,sat(age*1.6))))*smoothstep(0.,.12,age);
 float clump=smoothstep(.36,.68,fbm(s.p*5.2+U_.uSeed*1.7,3)),fine=noise(s.p*70.+U_.uSeed),grit=noise(s.p*31.+U_.uSeed*3.);
 float cover=pile*(.22+.50*clump)+U_.uCut*U_.uCut*(.02+.24*clump)+.16*(1.-pa)*U_.uCut;
 cover=min(cover*(.55+.55*fine+.35*grit),.60)*(.45+.55*pn.z)*(U_.uPol<0?.62:U_.uPol>0?.72:1.);
 cover*=left;
 float nl=sat(dot(normalize(pn+float3(noise(s.p*30.)-.5,noise(s.p*30.+7.)-.5,0.)*.35),keyDir()));
 float3 powder=mixLab(float3(.70,.67,.61),hueL(.78,.8),.45)*(.42+.62*nl)*mix(.6,1.,pa)*(1.-.25*U_.uNight);
 b=mix(b,powder,cover);
 return mix(b,powder*1.05,tip*smoothstep(U_.uGw*2.2,U_.uGw*.4,s.g.x)*.40);}
float4 ground(float2 p,float d){return base_ground(p,d);}float4 base_above(float2 p,float d){return float4(0);}float4 above(float2 p,float d){float4 a=base_above(p,d);float t=(U_.uK-0.9)/0.0800;if(t<=0.||t>=1.||U_.uGlyph<.5)return a;
 float2 dir=normalize(float2(.90,.32)),per=float2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/U_.uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(float2(al*1.7-pos*1.5,ac*3.2)+U_.uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 float3 c=enc(float3(.72,.69,.63));return float4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
float3 Tv3(int i){return normalize(cross(U_.uData[2*i].xyz,float3(0,0,1)));}
void cvVein(int k,float3 Q,thread float& s,thread float& t,thread float& w){float4 A=U_.uData[2*k],B=U_.uData[2*k+1];
 s=dot(A.xyz,Q)-A.w;float3 T=normalize(cross(A.xyz,float3(0,0,1)));t=dot(Q,T);
 float sw=noise(float2(t*2.3+B.y,B.y*.7)),sw2=noise(float2(t*7.+B.y*2.,3.1));
 float var=U_.uEmo>1&&k==0?.55:1.;
 w=B.x*(1.+var*(-.50+.95*sw+.34*(sw2-.5)));
 s+=(noise(float2(t*3.7+B.y,9.))-.5)*min(B.x,.05)*.9;}
float3 light(Surf s){s.g=signAt(s.p);float k=U_.uK;Surf b0;float3 before,after;lights(s,k<.985,k>.30,b0,before,after);if(k>=.985)return after;if(k<=.30)after=before;
 float so=U_.uSeed*.173,aa=U_.uAA*1.1+.0012,px=2./U_.uPx;bool tiny=U_.uPx<60.;
 float3 P=float3(s.p,ZS*s.dome);
 float3 Qf=float3(noise3(P*8.+so)-.5,noise3(P*8.+so+5.)-.5,noise3(P*8.+so+9.)-.5)*.030*smoothstep(40.,110.,U_.uPx);
 float3 Q=P+float3(noise3(P*2.4+so)-.5,noise3(P*2.4+so+7.)-.5,noise3(P*2.4+so+13.)-.5)*.080+Qf;
 int nv=int(U_.uData[8].x);
 float s1=-1.,t1,w1;if(nv>1)cvVein(1,Q,s1,t1,w1);
 float E=9.,S=0.,T=0.,W=.03,K=0.;float2 N=float2(1,0),Tv=float2(0,-1);
 for(int i=0;i<3;i++){if(i>=nv)break;float vs,vt,vw;float3 Qi=Q;if(i==0&&nv>1)Qi+=U_.uData[0].xyz*(.055*smoothstep(-.004,.004,s1));
  cvVein(i,Qi,vs,vt,vw);float e=abs(vs)-vw;if(e<E){E=e;S=vs;T=vt;W=vw;K=float(i);N=normalize(U_.uData[2*i].xy+float2(1e-5,0));
   Tv=normalize(cross(U_.uData[2*i].xyz,float3(0,0,1))).xy;}}
 float dir=fract(U_.uSeed*.37)<.5?-1.:1.,along=T*dir;
 float lag=K*.028;
 float third=k>.30?sat(-s.m.z*1.4-.3):0.,qz=k>.30?smoothstep(.04,.26,s.m.x)*(1.-third):0.;
 float open_=U_.uGlyph<.5?1.:smoothstep(U_.uGw*2.4,U_.uGw*3.2,s.g.x);   
 float3 c=before;
 float3 keyL=keyDir(),Hh=normalize(keyL+float3(0,0,1));float2 Ld=normalize(keyL.xy);
 float nightK=mix(1.,.6,U_.uNight);
 float t0=tiny?.06:.09;
 float front=mix(-1.45,1.45,ss_(0.,.19,k-t0-lag));
 float ran=smoothstep(0.,.35,front-along);
 float open=ss_(t0+.07,t0+.23,k-lag);
 float zig=(noise(float2(T*13.,so+K*5.))-.5)*.020+(noise(float2(T*41.,so))-.5)*.010;
 float hair=max(.0028,px*(tiny?.9:.42))*(.45+.55*noise(float2(T*7.,so+2.)));
 float sideW=sign(S+zig*(1.-open));
 float pinch=smoothstep(.22,.72,noise(float2(T*7.5+K*3.,so+11.)));
 float wide=W*(tiny?.55:.08+.32*pinch);
 float bite=((noise(float2(T*26.,sideW*3.+so))-.5)*.85+(noise(float2(T*67.,sideW*5.+so))-.5)*.45)*min(W,.07)*(tiny?0.:.22);
 float half_=mix(hair,max(max(wide+bite,tiny?px*1.6:.0035),hair),open);
 float sc=S+zig*(1.-open*.7);
 float live=step(.001,ran)*step(along,front)*step(t0+lag,k);
 float gap=smoothstep(aa,-aa,abs(sc)-half_)*live*min(1.,.35+ran);
 float side=sign(sc+1e-6);
 float facing=-side*dot(N,Ld);                                   
 float x=sat(abs(sc)/max(half_,.001));
 float3 slot=before*.42;
 if(gap>0.&&k<.74){
 float4 br=voro(float2(T*38.,sc*70.)+so*3.);
 float grain=.72+.56*br.z+.45*(noise(s.p*62.+so)-.5);
 float3 litW=before*(1.02*grain)+float3(.030,.028,.026)*grain;
 float3 shW=before*(.20+.16*br.w)+float3(.003);
 slot=mix(shW,litW,smoothstep(-.35,.35,facing+(br.z-.5)*.35));
 float lens=smoothstep(.45,.85,pinch);                            
 slot=mix(mix(before*.46,before*.15+float3(.003),lens),slot,smoothstep(.04,.62,x+(br.w-.5)*.34));
 if(tiny)slot=mix(before*.12,before*.75,smoothstep(-.3,.5,facing)*x);
 slot=mix(before*.6,slot,open);
 }
 if(k<.74){
  c=mix(c,slot,gap);
  float out_=abs(sc)-half_;
  float lip=exp(-sq((out_-px*.6)/(px*.7)))*ran*live*(1.-ss_(.40,.56,k));
  c*=1.+lip*(facing>0.?-.20:.24)*(tiny?1.4:1.);
 }
 int iv=int(K+.5);float T0=dot(P,Tv3(iv));
 float cs=sc>0.?1.:-1.;                                          
 float sp=max(.021,px*3.1);
 float4 cr=float4(.3,.2,.5,.5),cf=cr;
 float3 stain=U_.uEmo>1?tone(PRI(1),.80,1.5):float3(.80,.80,.77);
 float settle=ss_(.50,.60,k);                                    
 if(k>.29&&k<.61&&E<.09){
  float2 cq=float2(T0/sp,sc/(sp*.80));
  cq+=(float2(noise(cq*.9+so),noise(cq*.9+so+5.))-.5)*.75;
  if(!tiny){cr=voro(cq+so*3.+cs*11.);cf=voro(cq*2.15+so*5.);}
  float half0=max(half_,px);
  float inward=sat((half0-abs(sc))/half0),outward=sat((abs(sc)-half0)/max(W*1.05-half0,.012));
  float tau=(abs(sc)<half0?.06+.86*inward:.10+.55*outward)
    +(noise(float2(T0*3.5,so+K))-.5)*.55                          
    +(noise(float2(T0*7.+cs*4.7,so+K))-.5)*.50+(noise(float2(T0*23.+cs*1.9,so+cs))-.5)*.30
    +(tiny?0.:(cr.z-.5)*.30+(cr.x-.45)*.34+(cf.z-.5)*.10);
  float tg=sat((k-.315-lag)/.285);
  float g=mix(tg,tg*tg*(3.-2.*tg),.5)*1.34+ss_(.52,.59,k-lag*.4)*1.3;
  float alive=smoothstep(-.012,.012,g-tau)*step(.315+lag,k);
  float where=max(gap,qz*ss_(.34,.50,k-lag)*smoothstep(.034,.008,E));   
  float cov=alive*where;
  c*=1.-.45*smoothstep(-.16,0.,g-tau)*(1.-alive)*gap*step(.315+lag,k);
  if(cov>0.){
   float age=sat((g-tau)/.55);                                   
   float3 nm=normalize(float3((fract(cr.z*7.7)-.5)*1.7+(fract(cf.z*5.1)-.5)*.6,(fract(cr.w*5.3)-.5)*1.7+(fract(cf.w*3.3)-.5)*.6,.72));
   nm=normalize(mix(nm,float3(0,0,1),.55*ss_(.25,1.,age)));
   float lm=.30+.86*sat(dot(nm,keyL));
   float3 base_=mix(float3(.60,.62,.62),stain*.80,.25);
   float3 own=base_*lm*nightK;
   own=mix(own,slot*1.3+own*.55,.34);                             
   float facet=mix((.34+.90*sat(dot(nm,keyL)))/(.34+.90*sat(keyL.z*.9+.1)),1.,settle);
   float fade=1.-settle;
   float3 q=after*facet;
   q=mix(q,own,(1.-ss_(.0,.55,age))*.85*fade);
   if(!tiny){q*=1.-fade*(.34-.16*age)*smoothstep(.11,.0,cr.y);                   
    q*=1.-.16*fade*smoothstep(.09,.0,cf.y);
    q+=fade*float3(.14)*exp(-sq((cr.y-.11)/.05))*step(.55,fract(cr.z*3.9))*lm;
    q+=fade*float3(.40)*pow(sat(dot(nm,Hh)),34.)*step(.66,fract(cf.w*7.3));}
   q+=fade*float3(.12)*(1.-ss_(.0,.14,g-tau))*(.4+.6*fract(cf.z*13.));   
   c=mix(c,q,cov);
  }
 }
 float nearV=smoothstep(.10,.045,E);
 float off=smoothstep(.012,.030,E);
 c=mix(c,after,ss_(.48,.595,k-lag*.4)*nearV*max(open_,qz));
 if(qz*off>0.){float seed_=k>.60?1.:k<.45?0.:ss_(.0,.018,k-(.45+.12*voro(s.p*(tiny?9.:24.)+so*3.).z));
  c=mix(c,after,qz*off*seed_);}
 c=mix(c,after,ss_(.56,.61,k)*max(nearV,qz)*max(open_,qz));
 if(third>0.){float4 v=voro(s.p*(tiny?7.:19.)+so*4.);c=mix(c,after,third*ss_(-.006,.012,k-(.51+.07*v.z)));}
 {float onV=max(qz*smoothstep(.035,.0,E),third);
  if(onV>.0&&k>.625&&k<.71){
   float4 vr=voro(float2(T0,S)/(sp*1.6)+so*1.7);
   float tc=.645+.040*fract(vr.w*5.3+vr.z*2.1);
   float fl=exp(-sq((k-tc)/.009));
   float pt=smoothstep(.52,.16,vr.x);
   c+=float3(.55,.53,.47)*pt*fl*onV*step(U_.uSize==0?.94:.982,fract(vr.w*11.7))*mix(1.,.7,U_.uNight);}}
 float a=U_.uCut;
 float Wg=U_.uGw*3.2;
 if(k>.79&&s.g.x<Wg&&U_.uGlyph>.5){float2 cv=carve(s,a);
  c=mix(c,mix(before,after,cv.x),smoothstep(Wg,Wg*.8,s.g.x)*smoothstep(.0,.02,E));
  float4 tc_=voro(s.p/max(.012,px*.9)+so);
  c=mix(c,before*1.5+float3(.05),cv.y*step(.55,tc_.z)*smoothstep(U_.uGw*1.6,U_.uGw*1.0,s.g.x)*smoothstep(.0,.08,tc_.y));}
 c=mix(c,after,ss_(.90,.93,k));
 c=dusted(s,b0,c,k>.79?carve(s,a).x:0.,0.,sat((k-0.9)/0.0800));
 if(k>.80&&U_.uGlyph>.5){
  for(int L=0;L<2;L++){float fl=float(L);
   float cell=max(L==0?.068:.042,px*(L==0?3.4:2.4));
   float col=floor(s.p.x/cell+fl*.5);
   float h=h21(float2(col,fl*9.+so));
   float ft=max(k-(.885+.045*h),0.);
   float2 q=s.p+float2(0.,ft*ft*(20.+14.*h));
   float2 id=float2(col,floor(q.y/cell)+fl*31.);float2 r=h22(id+so);
   float2 ctr=float2(col-fl*.5+.30+.40*r.x,floor(q.y/cell)+.30+.40*r.y)*cell;
   float2 gl=signAt(ctr+float2(0.,U_.uGw*2.1));
   if(gl.x>U_.uGw*1.7)continue;
   if(h21(id*1.7+so)<.30)continue;
   if(a*1.04-.02<gl.y)continue;
   float rad=max(cell*(L==0?.20+.14*r.y:.17+.12*r.x),px*.75);
   float2 dq=rot(r.x*6.283)*(q-ctr)*float2(1.,1.25+.5*r.y);
   float pl=max(max(dq.y,-.5*dq.y+.866*dq.x),-.5*dq.y-.866*dq.x)*1.35;
   pl=max(pl,dot(dq,float2(.6,.8))*1.05);
   float m=smoothstep(aa,-aa,pl-rad*.8);
   float vis=(1.-ss_(.085,.120,ft))*(1.-ss_(.962,.984,k));
   float sh=smoothstep(rad*1.25,rad*.55,length(q-ctr-float2(.55,-.85)*rad*.75))*(1.-m);
   c*=1.-sh*.55*vis;
   float face=dot(dq,float2(.5,.87))>rad*(r.y-.6)*.5?1.45:.72;
   float3 dust=(before*1.35+float3(.045,.042,.038))*face*nightK;
   c=mix(c,dust,m*vis);}
 }
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 veined_pebble_quartz_growing_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]], texture2d<float> tRelief0 [[texture(5)]], texture2d<float> tMat0 [[texture(6)]], texture2d<float> tGeo0 [[texture(7)]]) {
  veined_pebble_quartz_growing_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, tRelief0, tMat0, tGeo0, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef PI
#undef U24
#undef PRI
#undef SEC
#undef LIT
#undef SHA
#undef DRK
#undef FAMP
#undef ZS
#undef SAMPLE
#undef NEAREST
#undef FETCH

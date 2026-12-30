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
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace hot_crack_ember_light_ns { 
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
float4 fisD(float2 p){int n=int(U_.uData[16].x);float best=9.,at=0.,side=1.,wk=1.;
 for(int i=U_.uFrom;i<15;i++){if(i>=n-1)break;float4 A=U_.uData[17+i/2],B=U_.uData[17+(i+1)/2];float2 a=(i&1)==0?A.xy:A.zw,b=((i+1)&1)==0?B.xy:B.zw;
  float2 v=b-a,w=p-a;float k=clamp(dot(w,v)/dot(v,v),0.,1.);float2 q=w-v*k;float d=length(q);
  if(d<best){best=d;at=(float(i)+k)/float(n-1);side=v.x*q.y-v.y*q.x<0.?-1.:1.;if(v.x<0.)side=-side;}}
 int nb=int(U_.uData[16].z);
 for(int i=U_.uFrom;i<3;i++){if(i>=nb-1)break;float4 A=U_.uData[23+i/2],B=U_.uData[23+(i+1)/2];float2 a=(i&1)==0?A.xy:A.zw,b=((i+1)&1)==0?B.xy:B.zw;
  float2 v=b-a,w=p-a;float k=clamp(dot(w,v)/dot(v,v),0.,1.);float2 q=w-v*k;
  float u=(float(i)+k)/float(nb-1);float k2=(U_.uSize==1?1.05:.68)-(U_.uSize==1?.55:.44)*u;float d=length(q)/k2;
  if(d*k2<best&&d<max(best/wk,.001)){best=d*k2;wk=k2;at=.60+.25*u;side=v.x*q.y-v.y*q.x<0.?-1.:1.;}}
 return float4(best,at,side,wk);}
float2 fisWarp(float2 p){return p+(float2(noise(p*4.2+U_.uSeed),noise(p*4.2+U_.uSeed+31.))-.5)*float2(.07,.085)+(abs(float2(noise(p*11.+U_.uSeed),noise(p*11.+U_.uSeed+7.))-.5)-.08)*.105+(float2(noise(p*31.+U_.uSeed),noise(p*31.+U_.uSeed+3.))-.5)*.022;}
float fisW(float at){float w=U_.uData[16].y,pk=U_.uData[28].x;
 float r=U_.uData[28].y<0.?1.-at:at;
 float prof=U_.uSize==2?.62+1.05*exp(-sq((at-pk)/.17)):U_.uSize==1?.12+1.0*smoothstep(0.,.55,r):1.30*pow(max(sin(3.14159*at),0.),.65);
 return w*prof*(.80+.40*noise(float2(at*9.+U_.uSeed,3.)));}
void crack(float2 p,thread float& s,thread float& w,thread float& at){float4 f=fisD(fisWarp(p));s=f.x*f.z;at=f.y;w=fisW(f.y)*f.w;}
float edgeOf(float2 p,float d){d-=noise(p*9.+U_.uSeed)*.028+noise(p*26.+U_.uSeed)*.011+sq(noise(p*3.2+U_.uSeed*2.))*.020;
 if(d>.17)return d;
 float s,w,at;crack(p,s,w,at);
 d-=.028*sat(1.-abs(s)/(w*.85+.001))*smoothstep(.035,.115,w);
 return d;}
float3 lch(float L,float C,float h){return fromLab(float3(L,C*cos(h),C*sin(h)));}
float3 famOf(){float3 k=toLab(PRI(0));if(length(k.yz)<.025)return float3(.33,.010,1.134);
 float h=gatan(k.z,k.y)*57.29578;if(h<0.)h+=360.;
 float3 f=h<45.?float3(.33,.108,25.):h<112.?float3(.54,.135,84.):h<210.?float3(.33,.066,154.):h<286.?float3(.34,.060,266.):h<322.?float3(.33,.082,307.):float3(.34,.104,345.);
 f.z*=.0174533;f.x*=.86;f.y*=.38;return f;}   
float4 cells(float2 x){float2 n=floor(x),f=fract(x),mr=float2(0),mg=float2(0);float m1=8.,m2=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<m1){m2=m1;m1=d;mr=r;mg=g;}else if(d<m2)m2=d;}
 return float4(-mr,sqrt(m2)-sqrt(m1),h21(n+mg+17.));}
float facet(float4 c,float bev){float2 g=float2(fract(c.w*13.7),fract(c.w*71.3))-.5;return dot(g,c.xy)*smoothstep(0.,bev,c.z);}
float2 warpR(float2 p){return p+(float2(noise(p*6.+U_.uSeed*3.),noise(p*6.+U_.uSeed*3.+9.))-.5)*.14;}
float crustH(float2 p,float dome){
 float sm=1.-smoothstep(56.,120.,U_.uPx);float2 q=warpR(p);
 float h=(ridge(p*1.6+U_.uSeed,3)-.55)*.050*smoothstep(.02,.30,dome);
 h+=facet(cells(q*2.7+U_.uSeed),.22)*.170*smoothstep(.0,.2,dome);
 h+=facet(cells(q*7.+U_.uSeed*2.3),.42)*.044*(1.-.7*sm);
 h+=(ridge(p*9.+U_.uSeed*3.,3)-.55)*.016*(1.-sm);
 h+=(fbm(p*30.+U_.uSeed,3)-.5)*.0105*(1.-sm);
 return h;}
float chasm(float u,float uE){return smoothstep(uE+.05,uE-.05,u)*smoothstep(-1.34,-.64,u);}
float deep(){return U_.uSize==0?.13:U_.uSize==1?.155:.19;}
float3 metalOf(int e){float3 k=toLab(e==1?PRI(1):PRI(0));float h=gatan(k.z,k.y)*57.29578;if(h<0.)h+=360.;
 if(length(k.yz)<.04)return float3(.750,.004,1.57);      
 if(h<45.)return float3(.625,.140,.700);                 
 if(h<112.)return float3(.790,.140,1.501);               
 if(h<210.)return float3(.745,.120,2.147);               
 if(h<286.)return float3(.690,.092,4.350);               
 if(h<322.)return float3(.625,.160,5.271);               
 return float3(.670,.175,6.090);}                        
float3 metalAt(float3 m,float dL){return fromLab(float3(m.x+dL,m.y*cos(m.z),m.y*sin(m.z)));}
bool isJoy(float3 m){return abs(m.z-1.501)<.01;}
float4 base_ground(float2 p,float d){return groundShadow(p,.11,float3(0),0.);}
float shade4(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=3;i++){float t=.135*float(i)/3.-.022;o=max(o,(H(p+dir*t)-(h+t)-.0012)/(t+.006));}return 1.-sat(o*2.4);}
float3 heat(float t){float3 lab=toLab(PRI(0));float grey=1.-smoothstep(.015,.04,length(lab.yz));
 float3 dull=mix(float3(.085,.006,.002),mix(tone(PRI(0),.34,1.3),float3(.070,.030,.025),grey),.30);
 float3 c=float3(0);
 c=mix(c,dull,smoothstep(.08,.30,t));
 c=mix(c,float3(.34,.012,.002),smoothstep(.30,.52,t));
 c=mix(c,float3(.86,.085,.002),smoothstep(.52,.73,t));
 c=mix(c,float3(1.18,.29,.005),smoothstep(.72,.91,t));
 c=mix(c,float3(1.36,.74,.09),smoothstep(.92,1.04,t));
 c=mix(c,float3(1.60,1.36,.70),smoothstep(1.05,1.15,t));
 return c;}
float3 matter_light(Surf s){float sm=1.-smoothstep(56.,120.,U_.uPx);float3 L=keyDir(),N=s.n,V=s.v;
 float T=s.m.x,sp=max(s.m.y,0.);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.42;q.f0=.04;float3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.50,1.22,smoothstep(.10,.95,lam));
 float turn=dot(N.xy,U_.uTilt);c*=1.+clamp(turn*1.7,-.45,.80);
 c*=1.-(1.-shade4(s.p,s.h,L))*.62;
 float3 F=famOf();
 float2 ld=normalize(float2(-.52,.66));
 float3 M=metalOf(U_.uEmo>1?1:0);bool ember=abs(M.z-.700)<.01;
 if(U_.uGlyph>.5&&s.g.x<U_.uGw*3.){
  float ed=9.;for(int i=1+U_.uFrom;i<16;i++){ed=min(ed,min(length(s.p-U_.uData[i].xy),length(s.p-U_.uData[i].zw)));}
  float gw=U_.uGw*1.48*mix(.50,1.,smoothstep(0.,.15,ed))*(.84+.32*swell(s.p,float2(s.g.y*17.,U_.uSeed)));
  gw=mix(gw,U_.uGw*1.36,sm);
  float chip=((noise(s.p*26.+U_.uSeed)-.5)*.30+(noise(s.p*70.+U_.uSeed)-.5)*.18)*smoothstep(90.,200.,U_.uPx);
  float u=s.g.x/gw+chip,aa=U_.uAA/gw*1.4,cold=1.-smoothstep(.05,.2,T),in_c=smoothstep(1.+aa,1.-aa,u)*cold;
  float face=wallFace(s.p,s.g.x,ld),prox=sat(-s.m.y),z=closeUp();
  if(in_c>0.){
   float x=u*clamp(face*mix(2.2,1.3,z),-1.,1.);   
   float gr=noise(s.p*85.+U_.uSeed)*.65+noise(s.p*33.)*.35;
   float4 v=voro(s.p*31.+U_.uSeed*3.);
   float plane=mix(.62+.62*v.z+.34*(gr-.5),.93,max(sm,.65*z));
   float hot=smoothstep(.16,.80,prox)*(1.-.45*sm);
   float3 far_=lch(mix(.83,.69,hot),mix(.058,.160,hot),mix(1.15,.72,hot))*plane;
   float3 floor_=lch(mix(.31,.35,hot),mix(.025,.095,hot),mix(1.0,.55,hot))*mix(.45+1.1*gr,1.,sm);
   if(ember){far_=lch(mix(.75,.65,hot),mix(.110,.170,hot),mix(.86,.60,hot))*plane;
    floor_=lch(mix(.33,.37,hot),mix(.045,.105,hot),mix(.75,.50,hot))*mix(.45+1.1*gr,1.,sm);}
   else{
    float3 heat_=lch(M.x-.04,.150,.75);
    far_=mixLab(metalAt(M,.01),heat_,hot*.26)*mix(plane,1.,.30);
    floor_=mixLab(metalAt(float3(M.x,M.y*.80,M.z),-.30),heat_*.25,hot*.25)*mix(.55+.90*gr,1.,sm);}
   floor_=mix(floor_,far_,.45*sm);
   floor_=mix(floor_,far_*.80,1.-smoothstep(mix(.18,0.,z),mix(.55,.95,z),abs(face)));
   float3 near_=lch(.062,.014,.6)*(.6+.8*gr);
   float rag=(noise(s.p*44.+U_.uSeed)-.5)*.30*(1.-sm);
   float farW=smoothstep(mix(-.20,.14,sm)+.05,mix(-.20,.14,sm)-.09,x+rag);
   float nearW=smoothstep(mix(-.04,.05,sm),mix(.16,.30,sm),x+rag*.5);
   float3 cc=mix(floor_,near_,nearW);
   cc=mix(cc,far_,farW);
   cc=mix(cc,far_*1.22,farW*smoothstep(.70,.92,u)*step(.34,v.w)*(1.-sm));
   cc*=mix(1.,mix(.66,1.10,smoothstep(.12,.82,u)),farW*(1.-sm));
   cc*=1.+clamp(dot(N.xy,U_.uTilt)*1.6+dot(U_.uTilt,float2(.10,-.08)),-.24,.20)*(1.-.5*hot);
   c=mix(c,dulled(cc),in_c);}
  if(u>.9){float out_=smoothstep(.9,1.05,u)*cold;
   float nl=(1.-smoothstep(1.14+.76*sm,1.38+1.07*sm,u))*smoothstep(-.1,.6,face)*out_;c=mix(c,lch(.06,.015,.6),nl*(.72+.23*sm));
   float fl=exp(-sq((u-1.14)/.11))*smoothstep(.3,.9,-face)*(1.-sm)*cold;c=mixLab(c,ember?lch(.64,.085,mix(.95,.66,prox)):dulled(metalAt(M,-.06)),fl*.42*smoothstep(.3,.7,noise(s.p*41.+U_.uSeed)));}
 }
 if(sp>.002){float3 Lg=normalize(float3(cos(s.m.z),sin(s.m.z),.06));
  float nd=max(dot(N,Lg),0.);nd*=nd*(.4+.6*nd);nd*=1.15;
  c+=float3(1.0,.27,.035)*sp*nd*(s.albedo*11.+.020)*(1.+.3*sm)*1.8*(1.-smoothstep(.1,.3,T));}
 float on=smoothstep(.06,.18,T);
 c=c*(1.-smoothstep(.22,.55,T))+heat(T+sm*.05)*on;
 float un=max(-T,0.);c=mix(c,c*float3(1.7,.66,.30)+float3(.34,.070,.004)*(.25+.75*max(-N.y*1.6+.45,0.)),sat(un*.80));
 return rawCut(c,s);}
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
float4 ground(float2 p,float d){return base_ground(p,d);}float4 base_above(float2 p,float d){return float4(0);}float4 above(float2 p,float d){float4 a=base_above(p,d);float t=(U_.uK-0.6)/0.2800;if(t<=0.||t>=1.||U_.uGlyph<.5)return a;
 float2 dir=normalize(float2(.90,.32)),per=float2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/U_.uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(float2(al*1.7-pos*1.5,ac*3.2)+U_.uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 float3 c=enc(float3(.72,.69,.63));return float4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
float3 ember(float t){ 
 float3 hue=hueL(.55,2.0);float3 a=mix(float3(0),mix(float3(.30,.015,.004),hue*.55,.45),ss_(.02,.30,t));a=mix(a,mix(float3(1.0,.20,.03),hue,.35),ss_(.25,.55,t));a=mix(a,float3(1.,.62,.20),ss_(.52,.78,t));return mix(a,float3(1.,.95,.80),ss_(.78,1.,t));}
float3 light(Surf s){s.g=signAt(s.p);float k=U_.uK;float cv,tip;float a=U_.uCut;float3 b=staged(s,a,cv,tip);if(k>=1.)return b;gBlank=1.;Surf w=surf(s.p);gBlank=0.;b=dusted(s,w,b,cv,0.,sat((k-0.6)/0.2800));
 float born=0.0600+0.4200*sat(s.g.y);float age=max(k-born,0.);
 float grain=.75+.5*noise(s.p*26.+U_.uSeed);
 float T=cv*step(s.g.x,9.)*step(born,k)*exp(-age*5.2*grain)*(1.-ss_(.80,.97,k));
 float in_=smoothstep(U_.uGw*1.25,U_.uGw*.3,s.g.x);
 float3 c=b;
 float gf=glyphFar(s.p);float reach=exp(-max(gf-U_.uGw,0.)/(U_.uGw*(1.6+5.*age)));
 float face=.45+.55*s.ao;
 c+=b*ember(T*.72)*reach*(1.-in_)*2.6*face+ember(T*.55)*reach*(1.-in_)*.16;
 c=mix(c,ember(T)*(.75+.5*grain*.7),in_*sat(T*3.2));
 c+=float3(1.,.9,.7)*tip*exp(-sq(s.g.x/(U_.uGw*1.1)))*1.3;
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 hot_crack_ember_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]], texture2d<float> tRelief0 [[texture(5)]], texture2d<float> tMat0 [[texture(6)]], texture2d<float> tGeo0 [[texture(7)]]) {
  hot_crack_ember_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, tRelief0, tMat0, tGeo0, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef PI
#undef U24
#undef PRI
#undef SEC
#undef LIT
#undef SHA
#undef DRK
#undef FAMP
#undef SAMPLE
#undef NEAREST
#undef FETCH

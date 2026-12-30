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
namespace mended_basalt_cut_light_ns { 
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
float bite(float2 p,float2 a,float2 dir,float w){float2 q=p-a+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(float2 p,float d){float tiny=1.-smoothstep(46.,66.,U_.uPx);
 d-=(noise(p*7.+U_.uSeed)*.030+noise(p*24.+U_.uSeed)*.012+sq(noise(p*3.+U_.uSeed*2.))*.022)*(1.-tiny*.7);
 if(U_.uData[16].x>0.)d=min(d,bite(p,U_.uData[10].xy,U_.uData[10].zw,U_.uData[16].x));
 if(U_.uData[16].y>0.)d=min(d,bite(p,U_.uData[15].zw,-U_.uData[10].zw,U_.uData[16].y));
 float tn=0.;
 if(U_.uEmo<2&&U_.uSize==1&&U_.uData[16].x>0.){float2 q=p-U_.uData[10].xy,u=U_.uData[10].zw;float len=U_.uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(float2(dot(q,u)*5.,U_.uSeed))-.5)*.16*sat(k*3.);float w=2.4/U_.uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,float2(-u.y,u.x))-jg)-w);}
 return d;}
float endDist(float2 p){float m=9.;for(int i=1+U_.uFrom;i<32;i++){if(i>=U_.uDataN)break;m=min(m,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}return m;}
float dens(){return U_.uData[0].x;}
float smallness(){return 1.-smoothstep(56.,120.,U_.uPx);}
float greyOf(float3 b){return 1.-smoothstep(.015,.045,length(toLab(b).yz));}
float3 hueAt(float3 base,float L,float C){float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(h>.75&&h<1.45&&c>.05){float k2=smoothstep(.07,.34,L);h=1.25;L=mix(L*1.10,L*1.55+.09,k2);c*=mix(1.10,1.62,k2);}
 if(h>.2&&h<.6){h=.50;c*=1.08;}
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float satOf(float3 b){float3 k=toLab(b);float h=gatan(k.z,k.y);
 if(h>.75&&h<1.45)return 1.07;if(h>.2&&h<.75)return 1.80;if(h<.2&&h>-.6)return 1.36;if(h<=-.6&&h>-1.3)return 1.62;if(h<=-1.3&&h>-2.6)return 1.80;return 1.52;}
float3 stoneHue(float L,float C,float warm){L*=.86;C*=.30;float g=greyOf(PRI(0));float3 b=toLab(PRI(0));float h=gatan(b.z,b.y);
 if(h>.75&&h<1.45)L*=.62;   
 float3 a=hueAt(PRI(0),L,C*satOf(PRI(0))),n=fromLab(float3(L*1.02,mix(.001,.008,warm),mix(.001,.022,warm)));return mix(a,n,g);}
float3 gemHue(int i,float L,float C){float3 base=PRI(i);float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04){return fromLab(float3(L*1.12,-.006,-.008));}                                    
 if(h>.75&&h<1.45){h=1.28;L*=1.24;c=max(c,.13)*1.10;}                                    
 else if(h>.2&&h<.75){h=.57;c=max(c,.13)*1.18;L*=.85;}                                   
 else if(h<0.&&h>-1.){c=max(c,.11)*1.10;L*=1.06;}                     
 if(h<-1.&&h>-2.6){c=max(c,.075)*1.35;L*=1.08;}                                          
 if(h>2.){c=max(c,.085)*1.25;L*=1.14;}                                                   
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float tinyF(){return 1.-smoothstep(56.,66.,U_.uPx);}
int sgnFam(){float3 k=toLab(PRI(U_.uEmo>1?1:0));if(length(k.yz)<.035)return 4;float h=gatan(k.z,k.y);
 if(h>1.9||h<-2.3)return 6;if(h>.8)return 0;if(h>.07)return 2;if(h>-.61)return 1;if(h>-1.27)return 3;return 5;}
float3 sgnMetal(float L,float k){int f=sgnFam();
 float3 m=float3(.035,.132,1.45);                  
 if(f==1)m=float3(.000,.168,6.12);               
 if(f==2)m=float3(-.005,.145,.72);               
 if(f==3)m=float3(-.010,.150,5.24);              
 if(f==4)m=float3(.035,.004,4.40);               
 if(f==5)m=float3(.000,.100,4.36);               
 if(f==6)m=float3(.025,.118,2.34);               
 float l=L+m.x,C=m.y*k;
 if(f==0)m.z+=(L-.70)*1.5;                       
return fromLab(float3(l,C*cos(m.z),C*sin(m.z)));}
float3 sgnTone(float3 g){int f=sgnFam();if(f==0)return g;
 float2 m=float2(1.20,6.12);                        
 if(f==2)m=float2(1.12,.72);                      
 if(f==3)m=float2(1.08,5.24);                     
 if(f==4)m=float2(.04,4.40);                      
 if(f==5)m=float2(.78,4.36);                      
 if(f==6)m=float2(.85,2.34);                      
 float3 k=toLab(g);float C=length(k.yz)*m.x;return max(fromLab(float3(k.x,C*cos(m.y),C*sin(m.y))),0.);}
float4 base_ground(float2 p,float d){float2 o=-normalize(keyDir().xy)*.0225+float2(0.,-.006);
 float con=smoothstep(-.045,.030,inside(p-o*.55)),soft=smoothstep(-.19,.13,inside(p-o*2.3));
 float low=mix(.40,1.,smoothstep(.55,-.65,p.y/U_.uHalf.y));
 float a=sat((con*.24+soft*.17)*low)*mix(1.,1.8,U_.uNight);float3 t=mix(float3(.022,.018,.016),float3(0),U_.uNight);return float4(t*a,a)*.6;}
float cutShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
float3 matter_light(Surf s){float3 L=keyDir(),N=s.n,V=s.v;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.32;q.f0=.035;float3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.62,1.15,smoothstep(.16,.95,lam));
 float turn=dot(N.xy,U_.uTilt);c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*sat(s.m.y));
 float gold=sat(s.m.x),mend=sat(-s.m.x),cut=sat(s.m.y);
 float sh=1.;if(cut>.02||abs(s.m.x)>.02)sh=cutShadow(s.p,s.h,L);
 float2 lx=normalize(L.xy);
 float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.15,-.72,.45);
 c*=mix(1.,.30,(1.-sh)*cut);
 c+=sat(s.m.z)*stoneHue(.62,.35,1.)*.035*(.75+.25*noise(s.p*30.));
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3+s.p.x*.7);float f=pow(max(0.,cos(ph*6.2832+U_.uTilt.x*4.2+U_.uTilt.y*3.1)),24.);c+=f*mix(float3(.75),s.albedo*2.8,.5)*.9*smoothstep(.05,.3,lt);
  float band=exp(-sq((dot(s.p,float2(.80,.60))-U_.uTilt.x*.9-U_.uTilt.y*.6-.35)/.13));c+=band*(s.albedo*2.2+.035)*smoothstep(.05,.45,lt);}
 float head=.46+U_.uTilt.x*.42+U_.uTilt.y*.26;
 float amber=0.;{float3 b0=toLab(PRI(0));float hb=gatan(b0.z,b0.y);amber=step(.75,hb)*step(hb,1.45)*step(.05,length(b0.yz));}
 if(U_.uGlyph>.5&&sm>0.&&s.g.x<U_.uGw*4.6){float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float side_=smoothstep(-.35,.6,dot(gg/max(length(gg),1e-4),lx));
  float wall=smoothstep(U_.uGw*mix(2.6,4.2,amber),U_.uGw*mix(1.7,2.2,amber),s.g.x)*(1.-gold);
  c*=1.-sm*wall*mix(.55*side_*cut,.63+.20*side_,amber);
  gold*=1.-sm*.55*side_*smoothstep(U_.uGw*.75,U_.uGw*1.05,s.g.x);}
 if(gold>.0){
  float wr=noise(s.p*24.+U_.uSeed)-.5,wr2=noise(s.p*70.+U_.uSeed+4.)-.5;
  float tone_=sat(.55+(wr*1.0+wr2*.45)*(1.-sm)+dot(U_.uTilt,lx)*.35);
  float3 lo=sgnTone(float3(.36,.17,.018)),md=sgnTone(float3(.66,.36,.040)),hi=sgnTone(float3(1.0,.66,.13)),wh=sgnTone(float3(1.0,.88,.52));
  float3 m=mix(lo,md,smoothstep(.15,.55,tone_));m=mix(m,hi,smoothstep(.55,.92,tone_)*.75);
  float dg=s.g.y-head;float run=sat(exp(-sq(dg/.10))+exp(-sq((dg+.48)/.045))*.6);
  float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float farF=smoothstep(-.3,.7,dot(gg/max(length(gg),1e-4),-lx));
  m=mix(m,mix(hi*1.15,wh,.6),run*mix(farF,1.,sm*.6)*.9);
  m*=mix(.30,1.,sh);
  m*=1.-.66*smoothstep(.40,.95,glyphAt(s.p+normalize(float2(-.52,.66))*U_.uGw*.85).x/(U_.uGw*1.45))*closeUp();
  m=mix(m,sgnTone(float3(.66,.36,.040))*mix(.55,.775,sh)*(1.+.12*run)/sq(1.+.20*U_.uNight*tiny),sm*.82);
  m*=mix(1.,.95,U_.uNight)/(1.+.20*U_.uNight*tiny*(1.-sm*.82));
  c=mix(c,dulled(m),gold);}
 if(mend>0.){
  float t=dot(s.p-U_.uData[10].xy,U_.uData[10].zw)/max(U_.uData[9].w,.1);
  float run=exp(-sq((t-head)/.09));
  float wr=noise(s.p*22.+U_.uSeed)-.5,wr2=noise(s.p*64.+U_.uSeed+7.)-.5;
  float tone_=sat(.50+(wr*1.25+wr2*.6)*(1.-tiny)+dot(U_.uTilt,lx)*.35+dot(N.xy,lx)*.7);
  float3 m=mix(sgnTone(float3(.10,.046,.006)),sgnTone(float3(.30,.155,.020)),smoothstep(.12,.55,tone_));m=mix(m,sgnTone(float3(.50,.27,.030)),smoothstep(.62,.95,tone_));
  m=mix(m,sgnTone(float3(.84,.50,.085)),run*.6);
  m*=mix(.42,1.,sh);m=mix(m,sgnTone(float3(.30,.155,.020))*(1.+.5*run)*mix(.75,1.15,sh)/sq(1.+.25*U_.uNight),tiny);
  c=mix(c,m,mend);}
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=U_.uNight*smoothstep(max(.020,U_.uAA*1.6),.0,e)*hueAt(PRI(0),.72,.55)*(.02+.22*up*up)*mix(1.35,.55,smoothstep(.08,.30,lum(PRI(0))));
 c*=1.+U_.uNight*tiny*.25;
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
fragment float4 mended_basalt_cut_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]], texture2d<float> tRelief0 [[texture(5)]], texture2d<float> tMat0 [[texture(6)]], texture2d<float> tGeo0 [[texture(7)]]) {
  mended_basalt_cut_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, tRelief0, tMat0, tGeo0, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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
namespace mended_basalt_short_ember_light_ns { 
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
float bite(float2 p,float2 a,float2 dir,float w){float2 q=p-a+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(float2 p,float d){float tiny=1.-smoothstep(46.,66.,U_.uPx);
 d-=(noise(p*7.+U_.uSeed)*.030+noise(p*24.+U_.uSeed)*.012+sq(noise(p*3.+U_.uSeed*2.))*.022)*(1.-tiny*.7);
 if(U_.uData[16].x>0.)d=min(d,bite(p,U_.uData[10].xy,U_.uData[10].zw,U_.uData[16].x));
 if(U_.uData[16].y>0.)d=min(d,bite(p,U_.uData[15].zw,-U_.uData[10].zw,U_.uData[16].y));
 float tn=0.;
 if(U_.uEmo<2&&U_.uSize==1&&U_.uData[16].x>0.){float2 q=p-U_.uData[10].xy,u=U_.uData[10].zw;float len=U_.uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(float2(dot(q,u)*5.,U_.uSeed))-.5)*.16*sat(k*3.);float w=2.4/U_.uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,float2(-u.y,u.x))-jg)-w);}
 return d;}
float endDist(float2 p){float m=9.;for(int i=1+U_.uFrom;i<32;i++){if(i>=U_.uDataN)break;m=min(m,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}return m;}
float dens(){return U_.uData[0].x;}
float smallness(){return 1.-smoothstep(56.,120.,U_.uPx);}
float greyOf(float3 b){return 1.-smoothstep(.015,.045,length(toLab(b).yz));}
float3 hueAt(float3 base,float L,float C){float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(h>.75&&h<1.45&&c>.05){float k2=smoothstep(.07,.34,L);h=1.25;L=mix(L*1.10,L*1.55+.09,k2);c*=mix(1.10,1.62,k2);}
 if(h>.2&&h<.6){h=.50;c*=1.08;}
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float satOf(float3 b){float3 k=toLab(b);float h=gatan(k.z,k.y);
 if(h>.75&&h<1.45)return 1.07;if(h>.2&&h<.75)return 1.80;if(h<.2&&h>-.6)return 1.36;if(h<=-.6&&h>-1.3)return 1.62;if(h<=-1.3&&h>-2.6)return 1.80;return 1.52;}
float3 stoneHue(float L,float C,float warm){L*=.86;C*=.30;float g=greyOf(PRI(0));float3 b=toLab(PRI(0));float h=gatan(b.z,b.y);
 if(h>.75&&h<1.45)L*=.62;   
 float3 a=hueAt(PRI(0),L,C*satOf(PRI(0))),n=fromLab(float3(L*1.02,mix(.001,.008,warm),mix(.001,.022,warm)));return mix(a,n,g);}
float3 gemHue(int i,float L,float C){float3 base=PRI(i);float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04){return fromLab(float3(L*1.12,-.006,-.008));}                                    
 if(h>.75&&h<1.45){h=1.28;L*=1.24;c=max(c,.13)*1.10;}                                    
 else if(h>.2&&h<.75){h=.57;c=max(c,.13)*1.18;L*=.85;}                                   
 else if(h<0.&&h>-1.){c=max(c,.11)*1.10;L*=1.06;}                     
 if(h<-1.&&h>-2.6){c=max(c,.075)*1.35;L*=1.08;}                                          
 if(h>2.){c=max(c,.085)*1.25;L*=1.14;}                                                   
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float tinyF(){return 1.-smoothstep(56.,66.,U_.uPx);}
int sgnFam(){float3 k=toLab(PRI(U_.uEmo>1?1:0));if(length(k.yz)<.035)return 4;float h=gatan(k.z,k.y);
 if(h>1.9||h<-2.3)return 6;if(h>.8)return 0;if(h>.07)return 2;if(h>-.61)return 1;if(h>-1.27)return 3;return 5;}
float3 sgnMetal(float L,float k){int f=sgnFam();
 float3 m=float3(.035,.132,1.45);                  
 if(f==1)m=float3(.000,.168,6.12);               
 if(f==2)m=float3(-.005,.145,.72);               
 if(f==3)m=float3(-.010,.150,5.24);              
 if(f==4)m=float3(.035,.004,4.40);               
 if(f==5)m=float3(.000,.100,4.36);               
 if(f==6)m=float3(.025,.118,2.34);               
 float l=L+m.x,C=m.y*k;
 if(f==0)m.z+=(L-.70)*1.5;                       
return fromLab(float3(l,C*cos(m.z),C*sin(m.z)));}
float3 sgnTone(float3 g){int f=sgnFam();if(f==0)return g;
 float2 m=float2(1.20,6.12);                        
 if(f==2)m=float2(1.12,.72);                      
 if(f==3)m=float2(1.08,5.24);                     
 if(f==4)m=float2(.04,4.40);                      
 if(f==5)m=float2(.78,4.36);                      
 if(f==6)m=float2(.85,2.34);                      
 float3 k=toLab(g);float C=length(k.yz)*m.x;return max(fromLab(float3(k.x,C*cos(m.y),C*sin(m.y))),0.);}
float4 base_ground(float2 p,float d){float2 o=-normalize(keyDir().xy)*.0225+float2(0.,-.006);
 float con=smoothstep(-.045,.030,inside(p-o*.55)),soft=smoothstep(-.19,.13,inside(p-o*2.3));
 float low=mix(.40,1.,smoothstep(.55,-.65,p.y/U_.uHalf.y));
 float a=sat((con*.24+soft*.17)*low)*mix(1.,1.8,U_.uNight);float3 t=mix(float3(.022,.018,.016),float3(0),U_.uNight);return float4(t*a,a)*.6;}
float cutShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
float3 matter_light(Surf s){float3 L=keyDir(),N=s.n,V=s.v;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.32;q.f0=.035;float3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.62,1.15,smoothstep(.16,.95,lam));
 float turn=dot(N.xy,U_.uTilt);c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*sat(s.m.y));
 float gold=sat(s.m.x),mend=sat(-s.m.x),cut=sat(s.m.y);
 float sh=1.;if(cut>.02||abs(s.m.x)>.02)sh=cutShadow(s.p,s.h,L);
 float2 lx=normalize(L.xy);
 float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.15,-.72,.45);
 c*=mix(1.,.30,(1.-sh)*cut);
 c+=sat(s.m.z)*stoneHue(.62,.35,1.)*.035*(.75+.25*noise(s.p*30.));
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3+s.p.x*.7);float f=pow(max(0.,cos(ph*6.2832+U_.uTilt.x*4.2+U_.uTilt.y*3.1)),24.);c+=f*mix(float3(.75),s.albedo*2.8,.5)*.9*smoothstep(.05,.3,lt);
  float band=exp(-sq((dot(s.p,float2(.80,.60))-U_.uTilt.x*.9-U_.uTilt.y*.6-.35)/.13));c+=band*(s.albedo*2.2+.035)*smoothstep(.05,.45,lt);}
 float head=.46+U_.uTilt.x*.42+U_.uTilt.y*.26;
 float amber=0.;{float3 b0=toLab(PRI(0));float hb=gatan(b0.z,b0.y);amber=step(.75,hb)*step(hb,1.45)*step(.05,length(b0.yz));}
 if(U_.uGlyph>.5&&sm>0.&&s.g.x<U_.uGw*4.6){float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float side_=smoothstep(-.35,.6,dot(gg/max(length(gg),1e-4),lx));
  float wall=smoothstep(U_.uGw*mix(2.6,4.2,amber),U_.uGw*mix(1.7,2.2,amber),s.g.x)*(1.-gold);
  c*=1.-sm*wall*mix(.55*side_*cut,.63+.20*side_,amber);
  gold*=1.-sm*.55*side_*smoothstep(U_.uGw*.75,U_.uGw*1.05,s.g.x);}
 if(gold>.0){
  float wr=noise(s.p*24.+U_.uSeed)-.5,wr2=noise(s.p*70.+U_.uSeed+4.)-.5;
  float tone_=sat(.55+(wr*1.0+wr2*.45)*(1.-sm)+dot(U_.uTilt,lx)*.35);
  float3 lo=sgnTone(float3(.36,.17,.018)),md=sgnTone(float3(.66,.36,.040)),hi=sgnTone(float3(1.0,.66,.13)),wh=sgnTone(float3(1.0,.88,.52));
  float3 m=mix(lo,md,smoothstep(.15,.55,tone_));m=mix(m,hi,smoothstep(.55,.92,tone_)*.75);
  float dg=s.g.y-head;float run=sat(exp(-sq(dg/.10))+exp(-sq((dg+.48)/.045))*.6);
  float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float farF=smoothstep(-.3,.7,dot(gg/max(length(gg),1e-4),-lx));
  m=mix(m,mix(hi*1.15,wh,.6),run*mix(farF,1.,sm*.6)*.9);
  m*=mix(.30,1.,sh);
  m*=1.-.66*smoothstep(.40,.95,glyphAt(s.p+normalize(float2(-.52,.66))*U_.uGw*.85).x/(U_.uGw*1.45))*closeUp();
  m=mix(m,sgnTone(float3(.66,.36,.040))*mix(.55,.775,sh)*(1.+.12*run)/sq(1.+.20*U_.uNight*tiny),sm*.82);
  m*=mix(1.,.95,U_.uNight)/(1.+.20*U_.uNight*tiny*(1.-sm*.82));
  c=mix(c,dulled(m),gold);}
 if(mend>0.){
  float t=dot(s.p-U_.uData[10].xy,U_.uData[10].zw)/max(U_.uData[9].w,.1);
  float run=exp(-sq((t-head)/.09));
  float wr=noise(s.p*22.+U_.uSeed)-.5,wr2=noise(s.p*64.+U_.uSeed+7.)-.5;
  float tone_=sat(.50+(wr*1.25+wr2*.6)*(1.-tiny)+dot(U_.uTilt,lx)*.35+dot(N.xy,lx)*.7);
  float3 m=mix(sgnTone(float3(.10,.046,.006)),sgnTone(float3(.30,.155,.020)),smoothstep(.12,.55,tone_));m=mix(m,sgnTone(float3(.50,.27,.030)),smoothstep(.62,.95,tone_));
  m=mix(m,sgnTone(float3(.84,.50,.085)),run*.6);
  m*=mix(.42,1.,sh);m=mix(m,sgnTone(float3(.30,.155,.020))*(1.+.5*run)*mix(.75,1.15,sh)/sq(1.+.25*U_.uNight),tiny);
  c=mix(c,m,mend);}
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=U_.uNight*smoothstep(max(.020,U_.uAA*1.6),.0,e)*hueAt(PRI(0),.72,.55)*(.02+.22*up*up)*mix(1.35,.55,smoothstep(.08,.30,lum(PRI(0))));
 c*=1.+U_.uNight*tiny*.25;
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
float4 ground(float2 p,float d){return base_ground(p,d);}float4 base_above(float2 p,float d){return float4(0);}float4 above(float2 p,float d){float4 a=base_above(p,d);float t=(U_.uK-0.6)/0.3000;if(t<=0.||t>=1.||U_.uGlyph<.5)return a;
 float2 dir=normalize(float2(.90,.32)),per=float2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/U_.uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(float2(al*1.7-pos*1.5,ac*3.2)+U_.uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 float3 c=enc(float3(.72,.69,.63));return float4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
float3 cut_(Surf s,float a,thread float& cv,thread float& tip){float2 c=carve(s,a);cv=c.x;tip=c.y;
 float m=(1.-cv)*smoothstep(U_.uGw*3.15,U_.uGw*1.6,s.g.x);Surf w;return between(s,U_.uK>=.985||m<.001?1.:1.-m,w);}
float3 ember(float t){float3 hue=hueL(.55,2.0);float3 a=mix(float3(0),mix(float3(.34,.018,.004),hue*.55,.40),ss_(.02,.30,t));
 a=mix(a,mix(float3(1.0,.22,.03),hue,.35),ss_(.28,.56,t));a=mix(a,float3(1.,.60,.16),ss_(.56,.80,t));return mix(a,float3(1.,.93,.74),ss_(.82,1.,t));}
float3 light(Surf s){s.g=signAt(s.p);float k=U_.uK;
 float a=U_.uCut;float cv,tip;float3 b=cut_(s,a,cv,tip);if(k>=.985)return b;gBlank=1.;Surf w=surf(s.p);gBlank=0.;b=dusted(s,w,b,cv,0.,sat((k-0.6)/0.3000));
 float3 c=b;
 if(s.g.x<U_.uGw*5.&&U_.uGlyph>.5){
  float grain=noise(s.p*24.+U_.uSeed);
  float born=0.0780+0.3220*sat(s.g.y);
  float q=sat((k-(.467+.09*s.g.y+.10*(grain-.5)))/.356);
  float T=cv*step(born-.02,k)*(.74+.26*exp(-max(k-born,0.)*8.1))*pow(1.-q,1.5);
  float in_=smoothstep(U_.uGw*1.22,U_.uGw*.62,s.g.x);
  float rr=sat(s.g.x/(U_.uGw*1.15));
  float3 hot=ember(min(T*(1.04-.30*rr*rr+.30*(grain-.5)),mix(.86,1.2,tip)))*(.85+.35*noise(s.p*52.+U_.uSeed));
  float e=.007;float2 gg=float2(signAt(s.p+float2(e,0.)).x-s.g.x,signAt(s.p+float2(0.,e)).x-s.g.x);gg/=max(length(gg),1e-4);
  float wall=smoothstep(.40,.95,rr)*sat(mix(dot(gg,normalize(float2(-.80,.60))),wallFace(s.p,s.g.x,normalize(float2(-.80,.60))),closeUp())*2.)*(1.-smoothstep(U_.uGw*1.3,U_.uGw*1.6,s.g.x));
  c=mix(c,hot,in_*sat(T*2.6));
  float lip=exp(-max(s.g.x-U_.uGw*1.1,0.)/(U_.uGw*.75))*(1.-in_);
  c+=(b*ember(T*.75)*3.2+ember(T*.55)*.10)*lip*sat(T*1.6)*(.4+.6*s.ao);
  c*=1.-.78*wall*sat(T*2.5);
  c+=float3(1.,.92,.74)*tip*exp(-sq(s.g.x/(U_.uGw*.9)))*1.1;}
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 mended_basalt_short_ember_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]], texture2d<float> tRelief0 [[texture(5)]], texture2d<float> tMat0 [[texture(6)]], texture2d<float> tGeo0 [[texture(7)]]) {
  mended_basalt_short_ember_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, tRelief0, tMat0, tGeo0, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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
namespace mended_basalt_break_bake_ns { 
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
float brokenE(){
 return U_.uBlank>.5?0.:1.;
}
float bite(float2 p,float2 a,float2 dir,float w){float2 q=p-a+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(float2 p,float d){float tiny=1.-smoothstep(46.,66.,U_.uPx);
 d-=(noise(p*7.+U_.uSeed)*.030+noise(p*24.+U_.uSeed)*.012+sq(noise(p*3.+U_.uSeed*2.))*.022)*(1.-tiny*.7);
 if(U_.uData[16].x>0.)d=min(d,bite(p,U_.uData[10].xy,U_.uData[10].zw,U_.uData[16].x)+(1.-brokenE())*.3);
 if(U_.uData[16].y>0.)d=min(d,bite(p,U_.uData[15].zw,-U_.uData[10].zw,U_.uData[16].y)+(1.-brokenE())*.3);
 float tn=0.;
 if(U_.uEmo<2&&U_.uSize==1&&U_.uData[16].x>0.){float2 q=p-U_.uData[10].xy,u=U_.uData[10].zw;float len=U_.uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(float2(dot(q,u)*5.,U_.uSeed))-.5)*.16*sat(k*3.);float w=2.4/U_.uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,float2(-u.y,u.x))-jg)-w);}
 return d;}
float endDist(float2 p){float m=9.;for(int i=1+U_.uFrom;i<32;i++){if(i>=U_.uDataN)break;m=min(m,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}return m;}
float dens(){return U_.uData[0].x;}
float smallness(){return 1.-smoothstep(56.,120.,U_.uPx);}
float greyOf(float3 b){return 1.-smoothstep(.015,.045,length(toLab(b).yz));}
float3 hueAt(float3 base,float L,float C){float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(h>.75&&h<1.45&&c>.05){float k2=smoothstep(.07,.34,L);h=1.25;L=mix(L*1.10,L*1.55+.09,k2);c*=mix(1.10,1.62,k2);}
 if(h>.2&&h<.6){h=.50;c*=1.08;}
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float satOf(float3 b){float3 k=toLab(b);float h=gatan(k.z,k.y);
 if(h>.75&&h<1.45)return 1.07;if(h>.2&&h<.75)return 1.80;if(h<.2&&h>-.6)return 1.36;if(h<=-.6&&h>-1.3)return 1.62;if(h<=-1.3&&h>-2.6)return 1.80;return 1.52;}
float3 stoneHue(float L,float C,float warm){L*=.86;C*=.30;float g=greyOf(PRI(0));float3 b=toLab(PRI(0));float h=gatan(b.z,b.y);
 if(h>.75&&h<1.45)L*=.62;   
 float3 a=hueAt(PRI(0),L,C*satOf(PRI(0))),n=fromLab(float3(L*1.02,mix(.001,.008,warm),mix(.001,.022,warm)));return mix(a,n,g);}
float3 gemHue(int i,float L,float C){float3 base=PRI(i);float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04){return fromLab(float3(L*1.12,-.006,-.008));}                                    
 if(h>.75&&h<1.45){h=1.28;L*=1.24;c=max(c,.13)*1.10;}                                    
 else if(h>.2&&h<.75){h=.57;c=max(c,.13)*1.18;L*=.85;}                                   
 else if(h<0.&&h>-1.){c=max(c,.11)*1.10;L*=1.06;}                     
 if(h<-1.&&h>-2.6){c=max(c,.075)*1.35;L*=1.08;}                                          
 if(h>2.){c=max(c,.085)*1.25;L*=1.14;}                                                   
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float tinyF(){return 1.-smoothstep(56.,66.,U_.uPx);}
int sgnFam(){float3 k=toLab(PRI(U_.uEmo>1?1:0));if(length(k.yz)<.035)return 4;float h=gatan(k.z,k.y);
 if(h>1.9||h<-2.3)return 6;if(h>.8)return 0;if(h>.07)return 2;if(h>-.61)return 1;if(h>-1.27)return 3;return 5;}
float3 sgnMetal(float L,float k){int f=sgnFam();
 float3 m=float3(.035,.132,1.45);                  
 if(f==1)m=float3(.000,.168,6.12);               
 if(f==2)m=float3(-.005,.145,.72);               
 if(f==3)m=float3(-.010,.150,5.24);              
 if(f==4)m=float3(.035,.004,4.40);               
 if(f==5)m=float3(.000,.100,4.36);               
 if(f==6)m=float3(.025,.118,2.34);               
 float l=L+m.x,C=m.y*k;
 if(f==0)m.z+=(L-.70)*1.5;                       
return fromLab(float3(l,C*cos(m.z),C*sin(m.z)));}
float3 sgnTone(float3 g){int f=sgnFam();if(f==0)return g;
 float2 m=float2(1.20,6.12);                        
 if(f==2)m=float2(1.12,.72);                      
 if(f==3)m=float2(1.08,5.24);                     
 if(f==4)m=float2(.04,4.40);                      
 if(f==5)m=float2(.78,4.36);                      
 if(f==6)m=float2(.85,2.34);                      
 float3 k=toLab(g);float C=length(k.yz)*m.x;return max(fromLab(float3(k.x,C*cos(m.y),C*sin(m.y))),0.);}
float facetH(float2 p){float m=9.;for(int i=17+U_.uFrom;i<26;i++){float4 F=U_.uData[i];if(F.z>5.)continue;float t=(F.z-dot(F.xy,p))*F.w+.06;m=min(m,t);}return m;}
float3 fracAt(float2 p){ 
 float m=9.,t=0.,sd=1.;if(U_.uData[16].x<=0.)return float3(9.,0.,1.);
 float2 q=p+((float2(noise(p*13.+U_.uSeed),noise(p*13.+U_.uSeed+5.))-.5)*.040+(float2(noise(p*37.),noise(p*37.+3.))-.5)*.014)*(1.-tinyF());
 for(int i=U_.uFrom;i<11;i++){float4 A=U_.uData[26+i/2],B=U_.uData[26+(i+1)/2];float2 a=(i%2==0)?A.xy:A.zw,b=((i+1)%2==0)?B.xy:B.zw;
  float2 v=b-a,w=q-a;float k=clamp(dot(w,v)/(dot(v,v)+1e-6),0.,1.);float d=length(w-v*k);if(d<m){m=d;t=(float(i)+k)/11.;sd=sign(v.x*w.y-v.y*w.x);}}
 return float3(m,t,sd);}
float woundAt(float2 p,float3 fr){if(U_.uEmo<2)return -9.;float2 C=U_.uData[0].zw,n=U_.uData[9].xy,t=float2(-n.y,n.x);
 float wob=(noise(p*4.3+U_.uSeed*3.)-.5)*.17+(noise(p*13.+U_.uSeed)-.5)*.055;
 if(U_.uSize==0){float2 q=p-C-n*(U_.uData[14].x-.10);float2 e=float2(dot(q,t)/.74,dot(q,n)/.47);return (1.-length(e))*.45+wob*.8;}
 if(U_.uSize==1){float k=fr.y/U_.uData[16].z;float w=mix(.31,.03,smoothstep(.0,1.,k))*(1.+.2*tinyF());float wid=w-fr.x+wob*sat(1.-k*.8);return k>.985?-1.:wid;}
 float w=.135+.045*sq(2.*fr.y-1.)+.012*tinyF();return w-fr.x+wob;}
void bubbles(float2 p,float f,float keep,float rmin,float rmax,float calm,thread float& h,thread float& inner,thread float& rim,thread float& id,thread float& wallS){
 float2 q=rot(h11(U_.uSeed+2.)*3.)*p;q*=float2(.82,1.12); q+=(float2(noise(p*f*1.7),noise(p*f*1.7+7.))-.5)*.40/f;
 float4 v=voro(q*f+U_.uSeed*1.7+f);if(v.w<keep)return;float r=mix(rmin,rmax,v.z*v.z)*(1.-calm);if(r<.05)return;
 float u=v.x/r;if(u<1.){float side=clamp((voro(q*f+U_.uSeed*1.7+f+rot(h11(U_.uSeed+2.)*3.)*float2(-.62,.78)*.06).x-v.x)/.06,-1.,1.);float k=sqrt(1.-u*u*.92);h-=(k-.10)*r/f*1.5*sat((1.-u)*7.);float in_=smoothstep(1.,.82,u);if(in_>inner){inner=in_;id=fract(v.z*7.31+v.w*3.);wallS=side*smoothstep(.15,.75,u);}}
 rim=max(rim,exp(-sq((u-1.04)/.10)));}
void teeth(float s,float t,float freq,float len,float seed,thread float& best,thread float3& info){
 float x=s*freq+(noise(float2(s*freq*.8,seed))-.5)*.8;float i=floor(x);
 for(int j=-1+U_.uFrom;j<=1;j++){float id=i+float(j);float r1=h11(id*7.13+seed),r2=h11(id*3.71+seed*1.7),r3=h11(id*5.33+seed*.3+2.);
  float hw=(.24+.95*r2*r2)/freq,L=len*(.30+1.20*r3*r3);
  float c=(x-id-.15-.7*r1)/freq-(r1-.5)*.9*t;
  float side=hw-abs(c),tip=(L-t)*.80-abs(c)*.45;
  float v=min(side,tip)+(r2-.5)*.012;
  if(v>best){best=v;info=float3(r1,r3,tip<side?0.:sign(c));}}}
void bake(float2 p,float d,float dome,thread Bake& b){
 float e=edgeOf(p,d),tiny=tinyF(),sm=max(smallness(),tiny);
 float2 g=glyphAt(p);float D=dens();
 float warp=(fbm(p*3.1+U_.uSeed,3)-.5);
 float dm=.40*pow(sat(dome),.62);
 float fc=facetH(p+float2(warp*.15+(noise(p*11.+U_.uSeed)-.5)*.065+(noise(p*28.+U_.uSeed)-.5)*.022,(noise(p*5.+U_.uSeed)-.5)*.17+(noise(p*19.+U_.uSeed)-.5)*.035));
 float top=.338+dot(p,float2(-.035,.04))+(fbm(p*1.6+U_.uSeed*.3,3)-.5)*.11;
 float broken=smoothstep(.012,-.012,fc-min(dm,top));
 float h=min(min(dm,top),fc)*smoothstep(-.014,.05,e);
 float2 bq=(p-U_.uGbox.xy)/(U_.uGbox.zw+U_.uGw*4.);float box=1.-smoothstep(1.0,1.45,length(bq));
 float2 gq=abs(p-U_.uGbox.xy)/U_.uGs;float gin=1.-smoothstep(.62,.96,max(gq.x,gq.y));
 float calm=max(max(smoothstep(U_.uGw*9.,U_.uGw*2.8,g.x)*gin,box*.55),sm*.6);
 float rimz=smoothstep(.46,.08,d);
 h+=(ridge(p*4.2+U_.uSeed,4)-.55)*(.046*broken+.009)*(1.-.75*calm)*smoothstep(.0,.2,dome);
 float gr=fbm(p*31.+U_.uSeed,3);
 h+=(gr-.5)*.0105*(1.-.55*calm)*(1.-sm);
 float inner=0.,rim=0.,vid=0.,wallS=0.;
 float drift=smoothstep(.30,.66,fbm(p*1.5+U_.uSeed*4.,3));
 if(tiny<.5){
  float shy=(1.-(1.-smoothstep(U_.uGw*3.,U_.uGw*8.,g.x))*gin)*(1.-.75*box);
  bubbles(p,3.2,.57-.14*drift-.06*rimz,.14,.40,1.-shy,h,inner,rim,vid,wallS);
  bubbles(p,8.5,.66-.30*drift,.15,.38,calm*.85,h,inner,rim,vid,wallS);
  if(sm<.5)bubbles(p,21.,.72-.25*drift,.15,.34,calm*.65,h,inner,rim,vid,wallS);}
 float mt=fbm(p*2.3+U_.uSeed*1.3,4),mt2=fbm(p*6.+U_.uSeed*2.9,4);
 float3 mass=stoneHue(.245,.48,.1),mass2=stoneHue(.325,.64,.4);
 float3 a=mixLab(mass,mass2,smoothstep(.40,.62,mt));
 a*=.74+.52*gr;
 float crust=smoothstep(.50,.63,mt*.55+mt2*.45+.07*rimz+.07*broken*(noise(p*2.+U_.uSeed)-.3)*3.);
 float3 skin=stoneHue(.43,.76,.9)*(.62+.76*fbm(p*19.+U_.uSeed,3));
 a=mix(a,skin,crust*.85*(1.-.35*calm)*smoothstep(.25,.62,noise(p*29.+U_.uSeed)+crust*.3));
 float fresh=broken*smoothstep(.50,.62,noise(p*1.4+U_.uSeed*7.));
 a=mix(a,stoneHue(.23,.55,0.)*(.8+.4*gr),fresh*.85);
 float rough=mix(.68,.55,fresh);
 float lath=0.;
 if(sm<.7){float2 c=p*23.+U_.uSeed;float2 i=floor(c),f=fract(c)-.5;float2 r=h22(i);if(r.x>.86){float2 q=rot(r.y*6.28)*(f-(h22(i+9.)-.5)*.4);lath=smoothstep(.34,.20,abs(q.x))*smoothstep(.090,.03,abs(q.y));}
  a=mix(a,stoneHue(.58,.45,.3),lath*.68*(1.-calm*.7));lath*=.3+.7*h11(dot(i,float2(7.,13.)));
  float4 v=voro(p*13.+U_.uSeed*3.);float ol=step(.85,v.w)*smoothstep(.24,.11,v.x+(noise(p*60.)-.5)*.16);
  float fa=step(.5,fract(v.x*23.+dot(p,float2(19.,11.))));
  a=mix(a,stoneHue(.57,1.08,.7)*(.65+.65*fa),ol*.9*(1.-calm*.85));lath=max(lath,ol*(.4+.5*v.z)*fa*(1.-calm));}
 if(inner>0.){float filled=step(.92,vid),lined=step(.52,vid);
  float3 dk=stoneHue(.13,.6,0.);
  float3 lin=mix(dk,stoneHue(.47,.92,.8)*(.55+.9*noise(p*85.)),lined*(.35+.55*noise(p*24.+U_.uSeed)));
  float3 fill=stoneHue(.55,.65,.6)*(.55+.9*noise(p*30.));
  float3 cav=lin*clamp(1.-wallS*1.5,.22,2.1);a=mix(a,mix(cav,fill,filled),inner);
  if(filled>.5){h+=inner*.012;}
  lath=max(lath,inner*step(.66,noise(p*75.+U_.uSeed))*lined);rough=mix(rough,mix(.8,.45,filled),inner);}
 a=mix(a,a*1.5+.008,rim*(1.-inner)*.6*(1.-sm));
 float3 flatc=stoneHue(.375,.94,.5)*(.70+.60*mt2)*(.9+.2*gr);
 a=mix(a,flatc,sm*.75);
 { float3 pl=toLab(PRI(0));float hh=gatan(pl.z,pl.y);if(hh>.75&&hh<1.45&&length(pl.yz)>.05)a*=1.-mix(.28,.40,sm)*smoothstep(U_.uGw*mix(9.,6.,sm),U_.uGw*2.,g.x)*gin; }
 float gold=0.,cutm=0.,lip=0.;
 float3 fr=fracAt(p);float wd=woundAt(p,fr);
 float2 wn=U_.uData[9].xy;
 if(U_.uBlank>.5){}else if(U_.uEmo<2){
  float px=2./U_.uPx;
  if(U_.uSize==2){ 
   float piece=fr.x<.16?step(.0,fr.z*sign(U_.uData[10].z*wn.y-U_.uData[10].w*wn.x)):step(0.,dot(p-U_.uData[10].xy,wn));
   h+=piece*.038*smoothstep(-.014,.05,e)*(1.-.5*box);
   a*=mix(1.,1.12+.45*tiny,piece);
   float pool=.7*smoothstep(.58,.84,noise(float2(fr.y*6.,U_.uSeed+9.)))*(1.-tiny);
   float w=max(U_.uGw*.74,px*1.05)*(.60+.85*noise(float2(fr.y*12.,U_.uSeed)))*(1.+1.0*pool);
   w=mix(w,px*1.5,tiny);
   float x=fr.x+((noise(p*30.+U_.uSeed*8.)-.5)*.55+(noise(p*11.+U_.uSeed*2.)-.5)*.35)*w*(1.-tiny);
   float u=x/w;
   float cut=smoothstep(1.55,1.05,u);
   h-=mix(w*1.15,.03,tiny)*sat((1.55-u)/.65);
   float leaf=smoothstep(mix(1.12,.82,tiny),mix(.94,.50,tiny),u);
   leaf*=1.-.8*smoothstep(.68,.76,noise(p*13.+U_.uSeed*5.))*(1.-tiny)*(1.-pool);
   a=mix(a,stoneHue(.11,.5,0.),smoothstep(1.9,1.2,u));
   float hb=abs(fr.x-.62*max(0.,abs(fr.y-.52)-.03)-.008)+(noise(p*40.)-.5)*.010;
   float hair=smoothstep(max(.012,px*.6),.003,hb)*step(.30,fr.y)*step(fr.y,.72)*step(0.,fr.z*sign(U_.uData[10].z*wn.y-U_.uData[10].w*wn.x))*(1.-tiny);
   h-=hair*.014;a=mix(a,stoneHue(.10,.5,0.),hair);
   gold=min(gold,-max(leaf,hair*.8));cutm=max(cutm,max(cut,hair)*(1.-tiny*.6));
   lip=max(lip,exp(-sq((u-1.6)/.22))*step(0.,-fr.z)*.45*(1.-tiny));
  }else if(U_.uSize==1){ 
   float k=sat(fr.y/U_.uData[16].z);
   float w=mix(max(U_.uGw*1.05,px*1.1)*pow(sat(1.-k*k*k),.7)*(.7+.6*noise(float2(fr.y*17.,U_.uSeed))),px*1.5*(1.-.45*k*k),tiny);
   float c=sat(1.-fr.x/(w+1e-4))*step(fr.y,U_.uData[16].z-.002);
   h-=mix(w*2.2,.04,tiny)*smoothstep(0.,.8,c);h+=fr.z*.010*smoothstep(.12,0.,fr.x)*(1.-k)*(1.-tiny);cutm=max(cutm,smoothstep(.0,.3,c)*(1.-tiny));
   a=mix(a,stoneHue(.09,.6,0.),smoothstep(0.,.3,c));
   float l=smoothstep(w*.7,w*1.1,fr.x)*smoothstep(mix(w*2.2,w+px*1.1,tiny),w*1.3,fr.x)*step(fr.z,0.)*(1.-k)*step(fr.y,U_.uData[16].z-.002);
   a=mix(a,stoneHue(.68,.45,.8),l*.62*(1.-.7*tiny));lip=max(lip,l*.5);}
 }else if(wd>-.12){ 
  float in_=smoothstep(-.005,.007+.012*tiny,wd);
  float lipw=smoothstep(mix(-.050,-.035,tiny),-.010,wd)*(1.-in_);
  a=mix(a,stoneHue(.40,.45,.6)*(.65+.8*gr),lipw*.85);h-=lipw*.012;
  cutm=max(cutm,lipw*.7);
  float2 ld=float2(-.52,.66);
  float shad=1.-smoothstep(-.025,.035,woundAt(p+ld*mix(.065,.05,tiny),fracAt(p+ld*mix(.065,.05,tiny))));
  if(in_>0.){
   float s,side=1.;
   if(U_.uSize==0){float2 q=p-U_.uData[0].zw-wn*(U_.uData[14].x-.10);s=gatan(dot(q,float2(-wn.y,wn.x))/.74,-dot(q,wn)/.47)*.56;}
   else{side=fr.z;s=dot(p-U_.uData[10].xy,U_.uData[10].zw)+side*3.7;}
   float t=max(wd,0.);
   float best=0.;float3 info=float3(0);
   float freq=mix(7.6,4.2,tiny);
   float len=U_.uSize==0?.30:U_.uSize==1?.24:.20;
   teeth(s,t,freq,len*mix(1.,1.3,tiny),U_.uSeed*.13+side*11.,best,info);
   if(tiny<.5)teeth(s+.37,t,freq*2.3,len*.62,U_.uSeed*.31+side*5.+40.,best,info);
   float dz=noise(p*46.+U_.uSeed),dz2=noise(p*17.+U_.uSeed*2.);
   float floorH=h-mix(.085,.05,tiny)*smoothstep(0.,.05,wd);
   float druse=(dz-.5)*.020*(1.-tiny);
   float xt=sat(best/.010);
   float hc=floorH+druse*(1.-xt)+min(best,.07)*mix(.95,.45,tiny);
   hc=min(hc,h-.008);
   h=mix(h,hc,in_);
   float3 bed=gemHue(1,.25+.36*tiny+(dz2-.5)*.18,1.0);bed=mix(bed,gemHue(1,.72,.7),smoothstep(.72,.86,dz)*(1.-tiny)*.8);
   float val=mix(.54,.66,tiny)+(info.x-.5)*mix(.34,.14,tiny);
   val*=info.z==0.?1.08:info.z<0.?1.0:.76;
   float3 gem=gemHue(1,min(val,.86),1.0);
   gem=mix(gem,gemHue(1,min(val*1.3,.90),.55),smoothstep(.55,.95,t/(len*(.28+1.15*info.y*info.y)+1e-3))*.42*(1.-tiny));   
   gem=mix(gemHue(1,val*.6,1.1),gem,smoothstep(.004,.055,t));                                                        
   float3 col=mix(bed,gem,xt);
   col*=1.-.42*exp(-sq((best-.002)/.005))*(1.-tiny)*step(.0005,best);
   col*=1.-shad*mix(.62,.25,tiny);
   col*=1.+(noise(p*70.+U_.uSeed)-.5)*.30*(1.-tiny);
   a=mix(a,col,in_);rough=mix(rough,.78,in_);
   lath=mix(lath,xt*(1.-shad)*fract(info.x*3.7+info.z*.31)*step(.3,info.y)*(1.-tiny*.6),in_);
   cutm=max(cutm,in_*shad*.8);}
  lip=max(lip,exp(-sq((wd+.012)/.010))*(1.-shad)*.20*(1.-tiny));}
 if(U_.uEmo>2&&U_.uBlank<.5){for(int i=11+U_.uFrom;i<13;i++){float4 C=U_.uData[i];if(C.z>5.)continue;float2 dir=float2(cos(C.w),sin(C.w));float2 q=p-C.xy;float L=C.z;
   float al=dot(q,dir),c=dot(q,float2(-dir.y,dir.x))+((noise(p*14.+U_.uSeed)-.5)*.012+(noise(p*44.+U_.uSeed)-.5)*.006)*(1.-tiny);
   float w=L*mix(.25,.34,tiny)*(1.-.10*sat(al/L));
   float side=w-abs(c),tip=(L-al)*.78-abs(c)*.50+(c>0.?.012:-.008),root=al+.03+(noise(p*26.+U_.uSeed)-.5)*.09*(1.-tiny);
   float v=min(min(side,tip),root);
   if(v>-.035){
    float shadow=exp(-sq(min(v,0.)/.020))*step(v,0.)*(.45+.55*step(0.,dot(q-dir*L*.4,float2(.52,-.66))));
    a*=1.-.82*shadow*smoothstep(-.11,-.08,wd);a=mix(a,gemHue(2,.18,.8),(1.-smoothstep(.004,.012,abs(v)))*.75*smoothstep(-.11,-.08,wd)*step(.0,al)*(1.-tiny));
    float cr=smoothstep(-.004,.006+.008*tiny,v);
    cr*=smoothstep(-.11,-.08,wd);
    if(cr>0.){float face=tip<side?0.:(c>w*.34?1.:c<-w*.30?-1.:.35);
     h=mix(h,h+.030+min(v,w*.55)*1.10,cr);
     float val=face==0.?.76:face<0.?.68:face>.9?.36:.54;
     float3 col=gemHue(2,val,1.0)*mix(.46,1.,smoothstep(-.02,L*.50,al));col*=1.-.30*smoothstep(.55,.75,noise(p*float2(23.,31.)+U_.uSeed))*(1.-tiny);
     col*=1.+.65*exp(-sq((c-w*.34)/.005))*step(.0,tip-.012)*(1.-tiny)+.45*exp(-sq((tip-side)/.006))*(1.-tiny);col*=1.-.45*exp(-sq((c+w*.30)/.005))*step(.0,tip-.012)*(1.-tiny);
     col=mix(col,a,smoothstep(L*.22,-.02,al)*.45*(1.-tiny));col*=1.+(noise(p*70.+U_.uSeed+9.)-.5)*.22*(1.-tiny);a=mix(a,col,cr);rough=mix(rough,.66,cr);lath=mix(lath,.2+.3*step(face,.1),cr);gold*=1.-cr;cutm*=1.-cr*.7;lip*=1.-cr;}}}}
 float e0=9.;for(int i=1+U_.uFrom;i<9;i++){e0=min(e0,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}
 float W=U_.uGw*mix(1.62,1.08,D)*mix(.52,1.,smoothstep(0.,.15-.07*D,e0));
 W=mix(W,U_.uGw*mix(1.75,1.22,D),sm);
 W*=1.+.16*(noise(float2(g.y*mix(17.,31.,D),U_.uSeed))-.5)*(1.-sm);
 float dd=g.x+((noise(p*48.+U_.uSeed)-.5)*.09+(noise(p*17.+U_.uSeed)-.5)*.08)*W*(1.-sm);
 float u=dd/W;
 float BED=mix(.57,.63,sm);
 float wall=sat((1.-u)/(1.-BED));
 if(u<1.6&&U_.uGlyph>.5){
  float depth=W*mix(1.35,.8,sm);
  float chisel=(noise(float2(g.y*mix(70.,120.,D),g.x*40.))-.5)*W*.16*wall*(1.-wall)*(1.-sm);
  float flat0=min(min(dm,top),.37)*smoothstep(-.014,.05,e);
  h=mix(h,max(h,flat0),smoothstep(1.5,1.05,u));
  h-=depth*wall+chisel*2.;
  float inCut=smoothstep(1.06,.96,u);
  float3 raw=mixLab(stoneHue(.29,.72,.4),stoneHue(.38,.70,.5),noise(float2(g.y*90.,g.x*55.)))*(.8+.4*gr);
  a=mix(a,raw,inCut*(1.-sm*.6));a=mix(a,stoneHue(.20,.7,0.),inCut*sm*.8);
  float tear=(noise(p*31.+U_.uSeed*5.)-.5)*.12+(noise(p*85.)-.5)*.08;
  float leaf=smoothstep(BED+.05,BED-.05,u+tear*(1.-sm));
  float loss=smoothstep(.68,.73,fbm(p*9.+U_.uSeed*9.,3))*smoothstep(.45,.6,noise(p*30.))*(1.-sm);
  a=mix(a,stoneHue(.15,.6,0.),smoothstep(BED+.18,BED,u)*inCut);
  if(inCut>0.){gold=max(gold*(1.-inCut),leaf*(1.-loss));}
  cutm=max(cutm,inCut);
  float k=.006;float2 gr2=float2(glyphAt(p+float2(k,0)).x-glyphAt(p-float2(k,0)).x,glyphAt(p+float2(0,k)).x-glyphAt(p-float2(0,k)).x);
  gr2/=max(length(gr2),1e-4);
  float far=smoothstep(.0,.8,dot(gr2,normalize(float2(.52,-.66))));
  lip=max(lip,exp(-sq((u-1.08)/.085))*far*(1.-sat(gold))*.4*(1.-sm));
  rough=mix(rough,.82,inCut);lath*=1.-inCut;}
 gold*=smoothstep(.0,.02,e);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=float3(gold,cutm,lip>.04?lip:-lath*(1.-sat(gold)));}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo mended_basalt_break_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  mended_basalt_break_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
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
namespace mended_basalt_break_light_ns { 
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
float brokenE(){
 return step(.186,U_.uK);
}
float bite(float2 p,float2 a,float2 dir,float w){float2 q=p-a+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(float2 p,float d){float tiny=1.-smoothstep(46.,66.,U_.uPx);
 d-=(noise(p*7.+U_.uSeed)*.030+noise(p*24.+U_.uSeed)*.012+sq(noise(p*3.+U_.uSeed*2.))*.022)*(1.-tiny*.7);
 if(U_.uData[16].x>0.)d=min(d,bite(p,U_.uData[10].xy,U_.uData[10].zw,U_.uData[16].x)+(1.-brokenE())*.3);
 if(U_.uData[16].y>0.)d=min(d,bite(p,U_.uData[15].zw,-U_.uData[10].zw,U_.uData[16].y)+(1.-brokenE())*.3);
 float tn=0.;
 if(U_.uEmo<2&&U_.uSize==1&&U_.uData[16].x>0.){float2 q=p-U_.uData[10].xy,u=U_.uData[10].zw;float len=U_.uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(float2(dot(q,u)*5.,U_.uSeed))-.5)*.16*sat(k*3.);float w=2.4/U_.uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,float2(-u.y,u.x))-jg)-w);}
 return d;}
float endDist(float2 p){float m=9.;for(int i=1+U_.uFrom;i<32;i++){if(i>=U_.uDataN)break;m=min(m,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}return m;}
float dens(){return U_.uData[0].x;}
float smallness(){return 1.-smoothstep(56.,120.,U_.uPx);}
float greyOf(float3 b){return 1.-smoothstep(.015,.045,length(toLab(b).yz));}
float3 hueAt(float3 base,float L,float C){float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(h>.75&&h<1.45&&c>.05){float k2=smoothstep(.07,.34,L);h=1.25;L=mix(L*1.10,L*1.55+.09,k2);c*=mix(1.10,1.62,k2);}
 if(h>.2&&h<.6){h=.50;c*=1.08;}
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float satOf(float3 b){float3 k=toLab(b);float h=gatan(k.z,k.y);
 if(h>.75&&h<1.45)return 1.07;if(h>.2&&h<.75)return 1.80;if(h<.2&&h>-.6)return 1.36;if(h<=-.6&&h>-1.3)return 1.62;if(h<=-1.3&&h>-2.6)return 1.80;return 1.52;}
float3 stoneHue(float L,float C,float warm){L*=.86;C*=.30;float g=greyOf(PRI(0));float3 b=toLab(PRI(0));float h=gatan(b.z,b.y);
 if(h>.75&&h<1.45)L*=.62;   
 float3 a=hueAt(PRI(0),L,C*satOf(PRI(0))),n=fromLab(float3(L*1.02,mix(.001,.008,warm),mix(.001,.022,warm)));return mix(a,n,g);}
float3 gemHue(int i,float L,float C){float3 base=PRI(i);float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04){return fromLab(float3(L*1.12,-.006,-.008));}                                    
 if(h>.75&&h<1.45){h=1.28;L*=1.24;c=max(c,.13)*1.10;}                                    
 else if(h>.2&&h<.75){h=.57;c=max(c,.13)*1.18;L*=.85;}                                   
 else if(h<0.&&h>-1.){c=max(c,.11)*1.10;L*=1.06;}                     
 if(h<-1.&&h>-2.6){c=max(c,.075)*1.35;L*=1.08;}                                          
 if(h>2.){c=max(c,.085)*1.25;L*=1.14;}                                                   
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float tinyF(){return 1.-smoothstep(56.,66.,U_.uPx);}
int sgnFam(){float3 k=toLab(PRI(U_.uEmo>1?1:0));if(length(k.yz)<.035)return 4;float h=gatan(k.z,k.y);
 if(h>1.9||h<-2.3)return 6;if(h>.8)return 0;if(h>.07)return 2;if(h>-.61)return 1;if(h>-1.27)return 3;return 5;}
float3 sgnMetal(float L,float k){int f=sgnFam();
 float3 m=float3(.035,.132,1.45);                  
 if(f==1)m=float3(.000,.168,6.12);               
 if(f==2)m=float3(-.005,.145,.72);               
 if(f==3)m=float3(-.010,.150,5.24);              
 if(f==4)m=float3(.035,.004,4.40);               
 if(f==5)m=float3(.000,.100,4.36);               
 if(f==6)m=float3(.025,.118,2.34);               
 float l=L+m.x,C=m.y*k;
 if(f==0)m.z+=(L-.70)*1.5;                       
return fromLab(float3(l,C*cos(m.z),C*sin(m.z)));}
float3 sgnTone(float3 g){int f=sgnFam();if(f==0)return g;
 float2 m=float2(1.20,6.12);                        
 if(f==2)m=float2(1.12,.72);                      
 if(f==3)m=float2(1.08,5.24);                     
 if(f==4)m=float2(.04,4.40);                      
 if(f==5)m=float2(.78,4.36);                      
 if(f==6)m=float2(.85,2.34);                      
 float3 k=toLab(g);float C=length(k.yz)*m.x;return max(fromLab(float3(k.x,C*cos(m.y),C*sin(m.y))),0.);}
float4 base_ground(float2 p,float d){float2 o=-normalize(keyDir().xy)*.0225+float2(0.,-.006);
 float con=smoothstep(-.045,.030,inside(p-o*.55)),soft=smoothstep(-.19,.13,inside(p-o*2.3));
 float low=mix(.40,1.,smoothstep(.55,-.65,p.y/U_.uHalf.y));
 float a=sat((con*.24+soft*.17)*low)*mix(1.,1.8,U_.uNight);float3 t=mix(float3(.022,.018,.016),float3(0),U_.uNight);return float4(t*a,a)*.6;}
float cutShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
float3 matter_light(Surf s){float3 L=keyDir(),N=s.n,V=s.v;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.32;q.f0=.035;float3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.62,1.15,smoothstep(.16,.95,lam));
 float turn=dot(N.xy,U_.uTilt);c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*sat(s.m.y));
 float gold=sat(s.m.x),mend=sat(-s.m.x),cut=sat(s.m.y);
 float sh=1.;if(cut>.02||abs(s.m.x)>.02)sh=cutShadow(s.p,s.h,L);
 float2 lx=normalize(L.xy);
 float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.15,-.72,.45);
 c*=mix(1.,.30,(1.-sh)*cut);
 c+=sat(s.m.z)*stoneHue(.62,.35,1.)*.035*(.75+.25*noise(s.p*30.));
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3+s.p.x*.7);float f=pow(max(0.,cos(ph*6.2832+U_.uTilt.x*4.2+U_.uTilt.y*3.1)),24.);c+=f*mix(float3(.75),s.albedo*2.8,.5)*.9*smoothstep(.05,.3,lt);
  float band=exp(-sq((dot(s.p,float2(.80,.60))-U_.uTilt.x*.9-U_.uTilt.y*.6-.35)/.13));c+=band*(s.albedo*2.2+.035)*smoothstep(.05,.45,lt);}
 float head=.46+U_.uTilt.x*.42+U_.uTilt.y*.26;
 float amber=0.;{float3 b0=toLab(PRI(0));float hb=gatan(b0.z,b0.y);amber=step(.75,hb)*step(hb,1.45)*step(.05,length(b0.yz));}
 if(U_.uGlyph>.5&&sm>0.&&s.g.x<U_.uGw*4.6){float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float side_=smoothstep(-.35,.6,dot(gg/max(length(gg),1e-4),lx));
  float wall=smoothstep(U_.uGw*mix(2.6,4.2,amber),U_.uGw*mix(1.7,2.2,amber),s.g.x)*(1.-gold);
  c*=1.-sm*wall*mix(.55*side_*cut,.63+.20*side_,amber);
  gold*=1.-sm*.55*side_*smoothstep(U_.uGw*.75,U_.uGw*1.05,s.g.x);}
 if(gold>.0){
  float wr=noise(s.p*24.+U_.uSeed)-.5,wr2=noise(s.p*70.+U_.uSeed+4.)-.5;
  float tone_=sat(.55+(wr*1.0+wr2*.45)*(1.-sm)+dot(U_.uTilt,lx)*.35);
  float3 lo=sgnTone(float3(.36,.17,.018)),md=sgnTone(float3(.66,.36,.040)),hi=sgnTone(float3(1.0,.66,.13)),wh=sgnTone(float3(1.0,.88,.52));
  float3 m=mix(lo,md,smoothstep(.15,.55,tone_));m=mix(m,hi,smoothstep(.55,.92,tone_)*.75);
  float dg=s.g.y-head;float run=sat(exp(-sq(dg/.10))+exp(-sq((dg+.48)/.045))*.6);
  float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float farF=smoothstep(-.3,.7,dot(gg/max(length(gg),1e-4),-lx));
  m=mix(m,mix(hi*1.15,wh,.6),run*mix(farF,1.,sm*.6)*.9);
  m*=mix(.30,1.,sh);
  m*=1.-.66*smoothstep(.40,.95,glyphAt(s.p+normalize(float2(-.52,.66))*U_.uGw*.85).x/(U_.uGw*1.45))*closeUp();
  m=mix(m,sgnTone(float3(.66,.36,.040))*mix(.55,.775,sh)*(1.+.12*run)/sq(1.+.20*U_.uNight*tiny),sm*.82);
  m*=mix(1.,.95,U_.uNight)/(1.+.20*U_.uNight*tiny*(1.-sm*.82));
  c=mix(c,dulled(m),gold);}
 if(mend>0.){
  float t=dot(s.p-U_.uData[10].xy,U_.uData[10].zw)/max(U_.uData[9].w,.1);
  float run=exp(-sq((t-head)/.09));
  float wr=noise(s.p*22.+U_.uSeed)-.5,wr2=noise(s.p*64.+U_.uSeed+7.)-.5;
  float tone_=sat(.50+(wr*1.25+wr2*.6)*(1.-tiny)+dot(U_.uTilt,lx)*.35+dot(N.xy,lx)*.7);
  float3 m=mix(sgnTone(float3(.10,.046,.006)),sgnTone(float3(.30,.155,.020)),smoothstep(.12,.55,tone_));m=mix(m,sgnTone(float3(.50,.27,.030)),smoothstep(.62,.95,tone_));
  m=mix(m,sgnTone(float3(.84,.50,.085)),run*.6);
  m*=mix(.42,1.,sh);m=mix(m,sgnTone(float3(.30,.155,.020))*(1.+.5*run)*mix(.75,1.15,sh)/sq(1.+.25*U_.uNight),tiny);
  c=mix(c,m,mend);}
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=U_.uNight*smoothstep(max(.020,U_.uAA*1.6),.0,e)*hueAt(PRI(0),.72,.55)*(.02+.22*up*up)*mix(1.35,.55,smoothstep(.08,.30,lum(PRI(0))));
 c*=1.+U_.uNight*tiny*.25;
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
float4 ground(float2 p,float d){return base_ground(p,d);}float4 base_above(float2 p,float d){return float4(0);}float4 chips(float2 p,float d){float4 o=base_above(p,d);float k=U_.uK;if(k<.174||k>.335||U_.uData[16].x<=0.)return o;
 float2 A=U_.uData[10].xy,B=U_.uData[15].zw,u=U_.uData[10].zw,n=U_.uData[9].xy;
 float3 col=float3(0);float al=0.;
 float3 body=stoneHue(.43,.72,.3),L=keyDir();
 for(int i=0;i<10;i++){if(U_.uSize==1&&(i>7||(i>2&&i<6)))continue;float fi=float(i);
  float t=(k-(i<6?.178+.004*gmod(fi,3.):.212+.016*(fi-6.)))/.048;if(t<=0.||t>=1.)continue;float ft=1.-(1.-t)*(1.-t);
  float3 r=h33(float3(fi*3.1+1.,U_.uSeed*.37,7.));
  bool atB=U_.uSize==2&&i>2;float2 E=atB?B:A;float2 out_=atB?u:-u;
  if(i>5){E=U_.uData[21+i].xy;out_=n*(i%2==0?1.:-1.);}
  float2 c=E+out_*(.020+(.040+(i>5?.26:.090)*(.4+r.x))*ft)+float2(-out_.y,out_.x)*((gmod(fi,3.)-1.)*(.026+.056*ft)+(r.y-.5)*.02)+float2(0.,-.06*t*t*(.4+r.z));
  float sz=(.030+.030*r.z*r.z)*(gmod(fi,3.)==0.?1.15:.82)*(i>5?1.25:1.)*(1.-smoothstep(.72,1.,t));
  if(sz<.002||length(p-c)>sz*1.9)continue;
  float an=r.y*6.28+ft*(r.x-.5)*4.;
  float2 v=(rot(an)*(p-c))*float2(.82,1.18)+(float2(noise(p*48.+fi*7.),noise(p*48.+fi*7.+3.))-.5)*sz*.30;
  float e=-9.,eT=-9.;float2 ed=float2(1,0);float2 vt=v+float2(-.008,.011)*(sz/.04);
  for(int j=0;j<5;j++){float fj=float(j);float g=fj*1.2566+(h11(fi*13.+fj*3.7+U_.uSeed)-.5)*.9;float2 m=float2(cos(g),sin(g));
   float rad=sz*(.40+.38*h11(fi*5.+fj*11.+U_.uSeed));float q=dot(v,m)-rad;if(q>e){e=q;ed=m;}eT=max(eT,dot(vt,m)-rad);}
  float es=smoothstep(.010,-.006,length(p-c-float2(.014,-.022))-sz*.62)*.30;col=col*(1.-es)+float3(.02,.016,.014)*es;al=al*(1.-es)+es;
  float side=smoothstep(U_.uAA,-U_.uAA,eT);col=col*(1.-side)+body*.10*side;al=al*(1.-side)+side;
  float a=smoothstep(U_.uAA,-U_.uAA,e);
  float bev=smoothstep(-sz*.24-U_.uAA,-sz*.24+U_.uAA,e);
  float2 wd=rot(-an)*ed;
  float3 nn=normalize(mix(float3((r.xy-.5)*.7,.75),float3(wd*1.1,.45),bev));
  float nl=sat(dot(nn,L));
  float3 cc=body*(i>5?1.7:1.)*(.10+1.5*nl*nl)*(.55+.9*noise(p*95.+fi*3.))*(1.-.35*smoothstep(.62,.80,noise(p*52.+fi*9.)));
  cc+=body*2.2*smoothstep(.76,.90,noise(p*130.+fi))*nl;
  col=col*(1.-a)+cc*a;al=al*(1.-a)+a;}
 float td=sat((k-.182)/.085);
 if(td>0.&&td<1.){float dd=length(p-A-(-u)*.05*td);if(U_.uSize==2)dd=min(dd,length(p-B-u*.05*td));
  float cl=fbm(p*17.+U_.uSeed,3);float du=exp(-dd/(.035+.07*sqrt(td)))*smoothstep(.38,.68,cl)*(1.-td)*(1.-td)*.75;
  float3 dc=mix(float3(.30,.27,.23),float3(.45,.43,.40),U_.uNight*.3);col=col*(1.-du)+dc*du;al=al*(1.-du)+du;}
 if(al<=0.)return o;
 float3 e=enc(col/al);return float4(o.rgb*(1.-al)+e*al,o.a*(1.-al)+al);}
float4 above(float2 p,float d){float4 a=chips(p,d);float t=(U_.uK-0.82)/0.1400;if(t<=0.||t>=1.||U_.uGlyph<.5)return a;
 float2 dir=normalize(float2(.90,.32)),per=float2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/U_.uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(float2(al*1.7-pos*1.5,ac*3.2)+U_.uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 float3 c=enc(float3(.72,.69,.63));return float4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
float2 gDir=float2(1,0);
float3 crkAt(float2 p){float m=9.,t=0.,sd=1.;gDir=float2(1,0);if(U_.uData[16].x<=0.)return float3(9.,0.,1.);
 float2 q=p+((float2(noise(p*13.+U_.uSeed),noise(p*13.+U_.uSeed+5.))-.5)*.040+(float2(noise(p*37.),noise(p*37.+3.))-.5)*.014)*smoothstep(56.,66.,U_.uPx);
 for(int i=0;i<11;i++){float4 A=U_.uData[26+i/2],B=U_.uData[26+(i+1)/2];float2 a=(i%2==0)?A.xy:A.zw,b=((i+1)%2==0)?B.xy:B.zw;
  float2 v=b-a,w=q-a;float k=clamp(dot(w,v)/(dot(v,v)+1e-6),0.,1.);float d=length(w-v*k);if(d<m){m=d;t=(float(i)+k)/11.;sd=sign(v.x*w.y-v.y*w.x);gDir=(w-v*k)/max(d,1e-4);}}
 return float3(m,t,sd);}
float3 light(Surf s){s.g=signAt(s.p);float k=U_.uK;
 float tiny=1.-smoothstep(56.,66.,U_.uPx),aa=U_.uAA;
 bool line=U_.uData[16].x>0.;
 float2 n=U_.uData[9].xy;float3 fr=crkAt(s.p);float2 dir=gDir;float stop=max(U_.uData[16].z,.5),t=fr.y/stop;
 float hd=sat((k-.160)/.032)*1.30;bool ran=line&&t+fr.x*.55+(noise(s.p*24.+U_.uSeed)-.5)*.04<hd;
 float at=k-mix(.195,.235,sat(t));float4 v=voro(s.p*9.+U_.uSeed*5.);
 float reach=mix(-.10,.50,sat(at/.095)),far=(line?fr.x:abs(dot(s.p-U_.uData[0].zw,n)))+(v.w-.5)*.17;
 bool opened=k>.335||(at>0.&&far<reach);
 float crust=k>.335?1.:mix(.42,1.,ss_(0.,.05,reach-far));
 float gz=U_.uGlyph>.5?step(s.g.x,U_.uGw*3.6):0.;
 float x=fr.x;
 bool bare=k<1.&&(!opened||gz>.5);Surf f;float3 c,whole;lights(s,bare,!bare||gz>.5,f,c,whole);if(k>=1.)return whole;if(!bare)c=whole;
 float2 cw=gz>.5?carve(s,U_.uCut):float2(0);
 if(gz>.5)c=mix(c,whole,max(cw.x*(1.-smoothstep(U_.uGw*2.,U_.uGw*3.6,s.g.x)),ss_(.80,.84,k)));
 if(opened&&gz<.5)c*=crust;
 float3 L=keyDir();
 if(ran&&!opened){
  float past=U_.uSize==1?step(fr.y,U_.uData[16].z-.004):1.;
  float tip=sat((hd-t)/.14);
  float gw=.012*(U_.uSize==1?1.-.6*sq(t):1.)*tip*past;
  if(gw>.0008){
   float core=smoothstep(gw+aa,gw-aa,x);
   float lit=step(dot(dir,L.xy),0.);
   float lipW=mix(.010,2.4/U_.uPx,tiny)*mix(sat(noise(s.p*13.+U_.uSeed+7.)*3.2-1.1),1.,tiny)*(.5+1.1*noise(s.p*31.+U_.uSeed));
   float lip=smoothstep(gw-aa,gw+aa,x)*smoothstep(gw+lipW+aa,gw+lipW-aa,x);
   float3 pale=mix(float3(.09,.083,.078),float3(.34,.32,.30),noise(s.p*55.+U_.uSeed+2.));
   pale=mix(pale,float3(.46,.44,.41)*(1.-.3*U_.uNight),tiny);
   c=mix(c,pale,lip*lit*.92);c*=1.-.55*lip*(1.-lit);
   c=mix(c,float3(.0025,.0018,.0015),core);}}
 c=dusted(s,f,c,cw.x,cw.y,sat((k-0.82)/0.1400));
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 mended_basalt_break_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]], texture2d<float> tRelief0 [[texture(5)]], texture2d<float> tMat0 [[texture(6)]], texture2d<float> tGeo0 [[texture(7)]]) {
  mended_basalt_break_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, tRelief0, tMat0, tGeo0, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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
namespace mended_basalt_ember_light_ns { 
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
float bite(float2 p,float2 a,float2 dir,float w){float2 q=p-a+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(float2 p,float d){float tiny=1.-smoothstep(46.,66.,U_.uPx);
 d-=(noise(p*7.+U_.uSeed)*.030+noise(p*24.+U_.uSeed)*.012+sq(noise(p*3.+U_.uSeed*2.))*.022)*(1.-tiny*.7);
 if(U_.uData[16].x>0.)d=min(d,bite(p,U_.uData[10].xy,U_.uData[10].zw,U_.uData[16].x));
 if(U_.uData[16].y>0.)d=min(d,bite(p,U_.uData[15].zw,-U_.uData[10].zw,U_.uData[16].y));
 float tn=0.;
 if(U_.uEmo<2&&U_.uSize==1&&U_.uData[16].x>0.){float2 q=p-U_.uData[10].xy,u=U_.uData[10].zw;float len=U_.uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(float2(dot(q,u)*5.,U_.uSeed))-.5)*.16*sat(k*3.);float w=2.4/U_.uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,float2(-u.y,u.x))-jg)-w);}
 return d;}
float endDist(float2 p){float m=9.;for(int i=1+U_.uFrom;i<32;i++){if(i>=U_.uDataN)break;m=min(m,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}return m;}
float dens(){return U_.uData[0].x;}
float smallness(){return 1.-smoothstep(56.,120.,U_.uPx);}
float greyOf(float3 b){return 1.-smoothstep(.015,.045,length(toLab(b).yz));}
float3 hueAt(float3 base,float L,float C){float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(h>.75&&h<1.45&&c>.05){float k2=smoothstep(.07,.34,L);h=1.25;L=mix(L*1.10,L*1.55+.09,k2);c*=mix(1.10,1.62,k2);}
 if(h>.2&&h<.6){h=.50;c*=1.08;}
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float satOf(float3 b){float3 k=toLab(b);float h=gatan(k.z,k.y);
 if(h>.75&&h<1.45)return 1.07;if(h>.2&&h<.75)return 1.80;if(h<.2&&h>-.6)return 1.36;if(h<=-.6&&h>-1.3)return 1.62;if(h<=-1.3&&h>-2.6)return 1.80;return 1.52;}
float3 stoneHue(float L,float C,float warm){L*=.86;C*=.30;float g=greyOf(PRI(0));float3 b=toLab(PRI(0));float h=gatan(b.z,b.y);
 if(h>.75&&h<1.45)L*=.62;   
 float3 a=hueAt(PRI(0),L,C*satOf(PRI(0))),n=fromLab(float3(L*1.02,mix(.001,.008,warm),mix(.001,.022,warm)));return mix(a,n,g);}
float3 gemHue(int i,float L,float C){float3 base=PRI(i);float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04){return fromLab(float3(L*1.12,-.006,-.008));}                                    
 if(h>.75&&h<1.45){h=1.28;L*=1.24;c=max(c,.13)*1.10;}                                    
 else if(h>.2&&h<.75){h=.57;c=max(c,.13)*1.18;L*=.85;}                                   
 else if(h<0.&&h>-1.){c=max(c,.11)*1.10;L*=1.06;}                     
 if(h<-1.&&h>-2.6){c=max(c,.075)*1.35;L*=1.08;}                                          
 if(h>2.){c=max(c,.085)*1.25;L*=1.14;}                                                   
 return fromLab(float3(L,c*C*cos(h),c*C*sin(h)));}
float tinyF(){return 1.-smoothstep(56.,66.,U_.uPx);}
int sgnFam(){float3 k=toLab(PRI(U_.uEmo>1?1:0));if(length(k.yz)<.035)return 4;float h=gatan(k.z,k.y);
 if(h>1.9||h<-2.3)return 6;if(h>.8)return 0;if(h>.07)return 2;if(h>-.61)return 1;if(h>-1.27)return 3;return 5;}
float3 sgnMetal(float L,float k){int f=sgnFam();
 float3 m=float3(.035,.132,1.45);                  
 if(f==1)m=float3(.000,.168,6.12);               
 if(f==2)m=float3(-.005,.145,.72);               
 if(f==3)m=float3(-.010,.150,5.24);              
 if(f==4)m=float3(.035,.004,4.40);               
 if(f==5)m=float3(.000,.100,4.36);               
 if(f==6)m=float3(.025,.118,2.34);               
 float l=L+m.x,C=m.y*k;
 if(f==0)m.z+=(L-.70)*1.5;                       
return fromLab(float3(l,C*cos(m.z),C*sin(m.z)));}
float3 sgnTone(float3 g){int f=sgnFam();if(f==0)return g;
 float2 m=float2(1.20,6.12);                        
 if(f==2)m=float2(1.12,.72);                      
 if(f==3)m=float2(1.08,5.24);                     
 if(f==4)m=float2(.04,4.40);                      
 if(f==5)m=float2(.78,4.36);                      
 if(f==6)m=float2(.85,2.34);                      
 float3 k=toLab(g);float C=length(k.yz)*m.x;return max(fromLab(float3(k.x,C*cos(m.y),C*sin(m.y))),0.);}
float4 base_ground(float2 p,float d){float2 o=-normalize(keyDir().xy)*.0225+float2(0.,-.006);
 float con=smoothstep(-.045,.030,inside(p-o*.55)),soft=smoothstep(-.19,.13,inside(p-o*2.3));
 float low=mix(.40,1.,smoothstep(.55,-.65,p.y/U_.uHalf.y));
 float a=sat((con*.24+soft*.17)*low)*mix(1.,1.8,U_.uNight);float3 t=mix(float3(.022,.018,.016),float3(0),U_.uNight);return float4(t*a,a)*.6;}
float cutShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
float3 matter_light(Surf s){float3 L=keyDir(),N=s.n,V=s.v;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.32;q.f0=.035;float3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.62,1.15,smoothstep(.16,.95,lam));
 float turn=dot(N.xy,U_.uTilt);c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*sat(s.m.y));
 float gold=sat(s.m.x),mend=sat(-s.m.x),cut=sat(s.m.y);
 float sh=1.;if(cut>.02||abs(s.m.x)>.02)sh=cutShadow(s.p,s.h,L);
 float2 lx=normalize(L.xy);
 float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.15,-.72,.45);
 c*=mix(1.,.30,(1.-sh)*cut);
 c+=sat(s.m.z)*stoneHue(.62,.35,1.)*.035*(.75+.25*noise(s.p*30.));
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3+s.p.x*.7);float f=pow(max(0.,cos(ph*6.2832+U_.uTilt.x*4.2+U_.uTilt.y*3.1)),24.);c+=f*mix(float3(.75),s.albedo*2.8,.5)*.9*smoothstep(.05,.3,lt);
  float band=exp(-sq((dot(s.p,float2(.80,.60))-U_.uTilt.x*.9-U_.uTilt.y*.6-.35)/.13));c+=band*(s.albedo*2.2+.035)*smoothstep(.05,.45,lt);}
 float head=.46+U_.uTilt.x*.42+U_.uTilt.y*.26;
 float amber=0.;{float3 b0=toLab(PRI(0));float hb=gatan(b0.z,b0.y);amber=step(.75,hb)*step(hb,1.45)*step(.05,length(b0.yz));}
 if(U_.uGlyph>.5&&sm>0.&&s.g.x<U_.uGw*4.6){float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float side_=smoothstep(-.35,.6,dot(gg/max(length(gg),1e-4),lx));
  float wall=smoothstep(U_.uGw*mix(2.6,4.2,amber),U_.uGw*mix(1.7,2.2,amber),s.g.x)*(1.-gold);
  c*=1.-sm*wall*mix(.55*side_*cut,.63+.20*side_,amber);
  gold*=1.-sm*.55*side_*smoothstep(U_.uGw*.75,U_.uGw*1.05,s.g.x);}
 if(gold>.0){
  float wr=noise(s.p*24.+U_.uSeed)-.5,wr2=noise(s.p*70.+U_.uSeed+4.)-.5;
  float tone_=sat(.55+(wr*1.0+wr2*.45)*(1.-sm)+dot(U_.uTilt,lx)*.35);
  float3 lo=sgnTone(float3(.36,.17,.018)),md=sgnTone(float3(.66,.36,.040)),hi=sgnTone(float3(1.0,.66,.13)),wh=sgnTone(float3(1.0,.88,.52));
  float3 m=mix(lo,md,smoothstep(.15,.55,tone_));m=mix(m,hi,smoothstep(.55,.92,tone_)*.75);
  float dg=s.g.y-head;float run=sat(exp(-sq(dg/.10))+exp(-sq((dg+.48)/.045))*.6);
  float2 k=float2(.008,0);float2 gg=float2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float farF=smoothstep(-.3,.7,dot(gg/max(length(gg),1e-4),-lx));
  m=mix(m,mix(hi*1.15,wh,.6),run*mix(farF,1.,sm*.6)*.9);
  m*=mix(.30,1.,sh);
  m*=1.-.66*smoothstep(.40,.95,glyphAt(s.p+normalize(float2(-.52,.66))*U_.uGw*.85).x/(U_.uGw*1.45))*closeUp();
  m=mix(m,sgnTone(float3(.66,.36,.040))*mix(.55,.775,sh)*(1.+.12*run)/sq(1.+.20*U_.uNight*tiny),sm*.82);
  m*=mix(1.,.95,U_.uNight)/(1.+.20*U_.uNight*tiny*(1.-sm*.82));
  c=mix(c,dulled(m),gold);}
 if(mend>0.){
  float t=dot(s.p-U_.uData[10].xy,U_.uData[10].zw)/max(U_.uData[9].w,.1);
  float run=exp(-sq((t-head)/.09));
  float wr=noise(s.p*22.+U_.uSeed)-.5,wr2=noise(s.p*64.+U_.uSeed+7.)-.5;
  float tone_=sat(.50+(wr*1.25+wr2*.6)*(1.-tiny)+dot(U_.uTilt,lx)*.35+dot(N.xy,lx)*.7);
  float3 m=mix(sgnTone(float3(.10,.046,.006)),sgnTone(float3(.30,.155,.020)),smoothstep(.12,.55,tone_));m=mix(m,sgnTone(float3(.50,.27,.030)),smoothstep(.62,.95,tone_));
  m=mix(m,sgnTone(float3(.84,.50,.085)),run*.6);
  m*=mix(.42,1.,sh);m=mix(m,sgnTone(float3(.30,.155,.020))*(1.+.5*run)*mix(.75,1.15,sh)/sq(1.+.25*U_.uNight),tiny);
  c=mix(c,m,mend);}
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=U_.uNight*smoothstep(max(.020,U_.uAA*1.6),.0,e)*hueAt(PRI(0),.72,.55)*(.02+.22*up*up)*mix(1.35,.55,smoothstep(.08,.30,lum(PRI(0))));
 c*=1.+U_.uNight*tiny*.25;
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
fragment float4 mended_basalt_ember_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]], texture2d<float> tRelief0 [[texture(5)]], texture2d<float> tMat0 [[texture(6)]], texture2d<float> tGeo0 [[texture(7)]]) {
  mended_basalt_ember_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, tRelief0, tMat0, tGeo0, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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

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
namespace night_opal_bake_ns { 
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
float edgeOf(float2 p,float d){
 float fine=mix(.75,1.,smoothstep(40.,110.,U_.uPx));
 float2 q=p+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+4.))-.5)*.055*fine;
 for(int i=20+U_.uFrom;i<28;i++){float4 F=U_.uData[i];if(F.z<5.)d=min(d,F.z+.045*(1.-fine)/.65-dot(F.xy,q));}
 d-=(noise(p*7.+U_.uSeed)*.022+noise(p*23.+U_.uSeed)*.012+sq(noise(p*3.3+U_.uSeed*2.))*.030+noise(p*61.)*.003)*fine;
 return d;}
float smallness(){return 1.-smoothstep(48.,110.,U_.uPx);}
float greyness(){return 1.-sat(length(toLab(PRI(0)).yz)*14.);}
float warmness(){float3 k=toLab(PRI(0));return sat(k.z*11.)*sat(1.-abs(k.y)*9.);}   
float crazeLine(float2 p,float k){
 float a=h11(U_.uSeed+31.+k*7.)*6.283;float2 rad=float2(cos(a),sin(a));
 float2 q=p-rad*U_.uHalf*.90;
 float b=a+3.1416+(h11(U_.uSeed+32.+k*7.)-.5)*2.0;float2 dir=float2(cos(b),sin(b));
 float t=dot(q,dir),x=dot(q,float2(-dir.y,dir.x));
 x+=(noise(p*7.+U_.uSeed+k*5.)-.5)*.085+(noise(p*27.+U_.uSeed+k*9.)-.5)*.022;
 float run=smoothstep(.34,.08,abs(t-.04));
 float w=max(.0042*run,U_.uAA*.35);
 return (1.-smoothstep(w*.4,w+U_.uAA*.6,abs(x)))*run;}
float crazeAt(float2 p){if(U_.uPx<90.)return 0.;
 float c=max(crazeLine(p,0.),crazeLine(p,1.)*.85);
 if(h11(U_.uSeed+47.)>.45)c=max(c,crazeLine(p,2.)*.7);
 return c;}
float seamAng(){return .60+(h11(U_.uSeed)-.5)*.24;}                 
float2 seamUV(float2 p){float a=seamAng();float2 u=float2(cos(a),sin(a));return float2(dot(p,u),dot(p,float2(u.y,-u.x)));}  
float tinyF(){return 1.-smoothstep(58.,72.,U_.uPx);}
float3 fireOf(int e,float turn,float L){float3 base=PRI(0);if(e==1)base=PRI(1);if(e==2)base=PRI(2);
 float3 k=toLab(base);float a=gatan(k.z,k.y)+turn,C=.19;
 float grey=1.-sat(length(k.yz)*14.);
 if(grey>.5){a=1.25+turn*.6;C=.022;L+=.06;}                                  
 else{float warm=sat(k.z*11.)*sat(1.-abs(k.y)*9.);if(warm>.3){L+=.07;C=.17;a+=.06;}}
 return fromLab(float3(L,C*cos(a),C*sin(a)));}
float3 potch(float L,float C){C*=.45;float3 k=toLab(PRI(0));return fromLab(float3(L,k.y*C,k.z*C));}
float3 depthOf(float L){float3 k=toLab(PRI(0));float c=length(k.yz);float2 h=k.yz/max(c,1e-4);
 float warm=smoothstep(.3,.8,warmness()),on=sat(c*16.);h=normalize(h+float2(-h.y,h.x)*.22*warm);
 return fromLab(float3(L+.10*warm,h*on*L*(.31-.02*warm)*.55));}
float faceAt(float2 p,float e){
 float tiny=tinyF();
 float w=(U_.uSize==0?.100:(U_.uSize==1?.112:.122))+.15*sq(noise(p*1.9+U_.uSeed*3.))-.035;
 float ch=abs(noise(p*5.2+U_.uSeed)-.5)*.11+abs(noise(p*16.+U_.uSeed+2.)-.5)*.055+(ridge(p*3.4+U_.uSeed*5.,2)-.55)*.055;
 float f=e-(w*mix(1.,.95,tiny))-ch*mix(1.,.5,tiny)+.02;
 float a=h11(U_.uSeed+5.)*.9+1.9;
 f=min(f,U_.uHalf.x*(U_.uSize==0?.66:.62)-dot(p,float2(cos(a),sin(a)))+(noise(p*4.+U_.uSeed)-.5)*.20+(noise(p*14.+U_.uSeed)-.5)*.07+mix(0.,.10,tiny));
 float g=glyphAt(p).x;
 return max(f,min(U_.uGw*mix(3.4,2.4,tiny)-g+(noise(p*11.+U_.uSeed)-.5)*.05,e-.05));}
float seamV(float u){return clamp(U_.uData[17].x-(U_.uSize==0?.34:(U_.uSize==1?.37:.43)),.22,.46)+.085*sin(u*3.1+U_.uSeed)+(noise(float2(u*3.5,U_.uSeed))-.5)*.16;}
float along(float u){return (u-U_.uData[18].x)/max(U_.uData[18].y-U_.uData[18].x,.2);}
int fireEm(float2 p,float u,float j){if(U_.uEmo<2)return 0;
 float t=along(u)+((noise(p*8.+U_.uSeed+21.)-.5)*.20+(j-.5)*.20);
 return t>.63?1:0;}
float thirdAt(float2 p){
 float2 wp=p+(float2(noise(p*2.6+U_.uSeed),noise(p*2.6+U_.uSeed+7.))-.5)*.20+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+3.))-.5)*.065;
 float2 s=seamUV(wp);s.y-=seamV(s.x);
 s+=(float2(noise(p*34.+U_.uSeed+5.),noise(p*34.+U_.uSeed+8.))-.5)*.020;
 float u3=mix(U_.uData[18].x,U_.uData[18].y,.34),m=0.;
 for(int i=U_.uFrom;i<5;i++){float k=float(i),h=h11(U_.uSeed+61.+k*3.7),h2=h11(U_.uSeed+83.+k*5.3);
  float2 q=rot(h*6.283)*(s-float2(u3+(k-2.)*.078+(h2-.5)*.045,(fract(h*7.31)-.5)*.105));
  q.x*=.80;
  float d=max(max(abs(q.x),q.x*.5+q.y*.87),q.x*.5-q.y*.87);
  float r=(.019+.015*h2)*(U_.uSize==2?1.12:1.);
  m=max(m,smoothstep(r+U_.uAA,r-U_.uAA,d));}
 return m;}
float2 trailAt(float2 p){
 float tiny=0.;                                   
 float2 wp=p+(float2(noise(p*2.6+U_.uSeed),noise(p*2.6+U_.uSeed+7.))-.5)*.20+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+3.))-.5)*.065*(1.-tiny);
 float2 s=seamUV(wp);float u=s.x;
 float v0=seamV(u);
 float wmax=(U_.uSize==0?.122:(U_.uSize==1?.142:.180))*mix(1.,1.55,tiny);
 float lo=U_.uSize==0?-.46:(U_.uSize==1?-.72:-1.3),hi=U_.uSize==0?.62:(U_.uSize==1?.84:1.3);
 float ends=smoothstep(lo,lo+.48,u)*smoothstep(hi,hi-.40,u);
 float w=wmax*(.55+.95*noise(float2(u*3.1+4.,U_.uSeed*.7)))*(.25+.75*ends);
 float r=abs(s.y-v0)/max(w,1e-3);
 r+=((noise(float2(u*9.,s.y*14.)+U_.uSeed)-.5)*.9+(noise(float2(u*24.,s.y*40.)+U_.uSeed)-.5)*.55)*(1.-tiny);
 float t=sat((1.30-r)/mix(.80,.45,tiny))*smoothstep(0.,.25,ends);
 if(U_.uSize==2){ 
  float k=sat((u+.05)/.75);float v1=v0-.05-.34*k*k+(noise(float2(u*9.,U_.uSeed+2.))-.5)*.07;
  t=max(t,.85*sat((1.3-abs(s.y-v1)/(.040*(1.-k)+.010))/.7)*step(-.05,u)*step(u,.66)*(1.-tiny));}
 return float2(t,u);}
void bake(float2 p,float d,float dome,thread Bake& b){
 float tiny=tinyF();float e=edgeOf(p,d);
 float f=faceAt(p,e),face=smoothstep(-.006,.006,f);
 float dm=sat(dome);
 float hf=.30*pow(dm,.55)+(noise(p*2.4+U_.uSeed)-.5)*.009;
 float br=(ridge(p*3.6+U_.uSeed,4)-.55),gr=fbm(p*26.+U_.uSeed,3)-.5;
 float4 pv=voro(p*13.+(float2(noise(p*19.),noise(p*19.+3.))-.5)*1.3+U_.uSeed*2.);float pit=step(.80,pv.z)*smoothstep(.12+.40*sq(pv.w),.03,pv.x);
 float hm=hf-.028-.11*sat(-f*5.)+br*.105+gr*.030+(ridge(p*11.+U_.uSeed+4.,3)-.55)*.030*(1.-tiny)-pit*.014*(1.-tiny);
 b.h=mix(hm,hf,face)*smoothstep(-.012,.06,e);
 float cl=fbm(p*1.7+U_.uSeed*2.,4);
 float3 blk=potch(.072+.038*smoothstep(.38,.74,cl),.56-.34*warmness());
 float grey=greyness();
 float band=fbm(rot(seamAng()+.2)*p*float2(2.2,6.5)+U_.uSeed,3);
 float3 mx=potch(.355+.24*(band-.5)+.16*(noise(p*5.+U_.uSeed+9.)-.5),mix(.30,.30,grey)-.15*warmness());
 mx=mix(mx,fromLab(float3(.42,.010,.022)),smoothstep(.66,.84,noise(p*3.4+U_.uSeed+11.))*.45);       
 float gold=smoothstep(.3,.8,warmness());
 mx=mix(mx,fromLab(float3(.495+.28*(band-.5)+.20*(noise(p*5.+U_.uSeed+9.)-.5),.006,.042)),gold*.94);
 mx*=mix(.72+.56*noise(p*31.+U_.uSeed),1.,tiny*.5);
 mx=mix(mx,mix(potch(.50+.14*(band-.5),.34-.14*warmness()),fromLab(float3(.60+.14*(band-.5),.007,.045)),gold),tiny*.22);
 float4 gv=voro(p*29.+U_.uSeed);mx=mix(mx,potch(.62,.30),step(.93,gv.z)*smoothstep(.55*gv.w+.05,.06,gv.x)*.60*(1.-tiny));
 mx*=1.-pit*.55*(1.-tiny);
 b.albedo=mix(mx,blk,face);
 b.rough=sat(.5+f*5.);
 float2 T=trailAt(p);
 float2 wp=p+(float2(noise(p*7.+U_.uSeed),noise(p*7.+U_.uSeed+5.))-.5)*.10;
 wp+=(float2(noise(p*21.+U_.uSeed),noise(p*21.+U_.uSeed+5.))-.5)*.055;
 float4 v=voro(float2(seamUV(wp).x*6.0,seamUV(wp).y*19.)*(U_.uSize==0?1.12:1.)+U_.uSeed);
 float fill=mix(smoothstep(.00,.30,v.y),1.,tiny);
 float keep=mix(.25+.75*smoothstep(.12,.55,fract(v.w*7.7)),1.,tiny);
 float inT=T.x*face*smoothstep(.0,.05,f+.02);
 b.m=float3(inT*mix(.45,1.,fill)*keep,fract(v.z*.983+v.w*.317),inT);}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo night_opal_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  night_opal_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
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
#define texR(u) SAMPLE(tRelief,u)
#define texM(u) SAMPLE(tMat,u)
#define texG(u) SAMPLE(tGeo,u)
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace night_opal_light_ns { 
struct Pass {
constant StoneUniforms& U_; texture2d<float> tShape; texture2d<float> tGlyph; texture2d<float> tRelief; texture2d<float> tMat; texture2d<float> tGeo; float2 vP_; StoneVertex v_; float4 o0, o1;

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
float edgeOf(float2 p,float d){
 float fine=mix(.75,1.,smoothstep(40.,110.,U_.uPx));
 float2 q=p+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+4.))-.5)*.055*fine;
 for(int i=20+U_.uFrom;i<28;i++){float4 F=U_.uData[i];if(F.z<5.)d=min(d,F.z+.045*(1.-fine)/.65-dot(F.xy,q));}
 d-=(noise(p*7.+U_.uSeed)*.022+noise(p*23.+U_.uSeed)*.012+sq(noise(p*3.3+U_.uSeed*2.))*.030+noise(p*61.)*.003)*fine;
 return d;}
float smallness(){return 1.-smoothstep(48.,110.,U_.uPx);}
float greyness(){return 1.-sat(length(toLab(PRI(0)).yz)*14.);}
float warmness(){float3 k=toLab(PRI(0));return sat(k.z*11.)*sat(1.-abs(k.y)*9.);}   
float crazeLine(float2 p,float k){
 float a=h11(U_.uSeed+31.+k*7.)*6.283;float2 rad=float2(cos(a),sin(a));
 float2 q=p-rad*U_.uHalf*.90;
 float b=a+3.1416+(h11(U_.uSeed+32.+k*7.)-.5)*2.0;float2 dir=float2(cos(b),sin(b));
 float t=dot(q,dir),x=dot(q,float2(-dir.y,dir.x));
 x+=(noise(p*7.+U_.uSeed+k*5.)-.5)*.085+(noise(p*27.+U_.uSeed+k*9.)-.5)*.022;
 float run=smoothstep(.34,.08,abs(t-.04));
 float w=max(.0042*run,U_.uAA*.35);
 return (1.-smoothstep(w*.4,w+U_.uAA*.6,abs(x)))*run;}
float crazeAt(float2 p){if(U_.uPx<90.)return 0.;
 float c=max(crazeLine(p,0.),crazeLine(p,1.)*.85);
 if(h11(U_.uSeed+47.)>.45)c=max(c,crazeLine(p,2.)*.7);
 return c;}
float seamAng(){return .60+(h11(U_.uSeed)-.5)*.24;}                 
float2 seamUV(float2 p){float a=seamAng();float2 u=float2(cos(a),sin(a));return float2(dot(p,u),dot(p,float2(u.y,-u.x)));}  
float tinyF(){return 1.-smoothstep(58.,72.,U_.uPx);}
float3 fireOf(int e,float turn,float L){float3 base=PRI(0);if(e==1)base=PRI(1);if(e==2)base=PRI(2);
 float3 k=toLab(base);float a=gatan(k.z,k.y)+turn,C=.19;
 float grey=1.-sat(length(k.yz)*14.);
 if(grey>.5){a=1.25+turn*.6;C=.022;L+=.06;}                                  
 else{float warm=sat(k.z*11.)*sat(1.-abs(k.y)*9.);if(warm>.3){L+=.07;C=.17;a+=.06;}}
 return fromLab(float3(L,C*cos(a),C*sin(a)));}
float3 potch(float L,float C){C*=.45;float3 k=toLab(PRI(0));return fromLab(float3(L,k.y*C,k.z*C));}
float3 depthOf(float L){float3 k=toLab(PRI(0));float c=length(k.yz);float2 h=k.yz/max(c,1e-4);
 float warm=smoothstep(.3,.8,warmness()),on=sat(c*16.);h=normalize(h+float2(-h.y,h.x)*.22*warm);
 return fromLab(float3(L+.10*warm,h*on*L*(.31-.02*warm)*.55));}
float faceAt(float2 p,float e){
 float tiny=tinyF();
 float w=(U_.uSize==0?.100:(U_.uSize==1?.112:.122))+.15*sq(noise(p*1.9+U_.uSeed*3.))-.035;
 float ch=abs(noise(p*5.2+U_.uSeed)-.5)*.11+abs(noise(p*16.+U_.uSeed+2.)-.5)*.055+(ridge(p*3.4+U_.uSeed*5.,2)-.55)*.055;
 float f=e-(w*mix(1.,.95,tiny))-ch*mix(1.,.5,tiny)+.02;
 float a=h11(U_.uSeed+5.)*.9+1.9;
 f=min(f,U_.uHalf.x*(U_.uSize==0?.66:.62)-dot(p,float2(cos(a),sin(a)))+(noise(p*4.+U_.uSeed)-.5)*.20+(noise(p*14.+U_.uSeed)-.5)*.07+mix(0.,.10,tiny));
 float g=glyphAt(p).x;
 return max(f,min(U_.uGw*mix(3.4,2.4,tiny)-g+(noise(p*11.+U_.uSeed)-.5)*.05,e-.05));}
float seamV(float u){return clamp(U_.uData[17].x-(U_.uSize==0?.34:(U_.uSize==1?.37:.43)),.22,.46)+.085*sin(u*3.1+U_.uSeed)+(noise(float2(u*3.5,U_.uSeed))-.5)*.16;}
float along(float u){return (u-U_.uData[18].x)/max(U_.uData[18].y-U_.uData[18].x,.2);}
int fireEm(float2 p,float u,float j){if(U_.uEmo<2)return 0;
 float t=along(u)+((noise(p*8.+U_.uSeed+21.)-.5)*.20+(j-.5)*.20);
 return t>.63?1:0;}
float thirdAt(float2 p){
 float2 wp=p+(float2(noise(p*2.6+U_.uSeed),noise(p*2.6+U_.uSeed+7.))-.5)*.20+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+3.))-.5)*.065;
 float2 s=seamUV(wp);s.y-=seamV(s.x);
 s+=(float2(noise(p*34.+U_.uSeed+5.),noise(p*34.+U_.uSeed+8.))-.5)*.020;
 float u3=mix(U_.uData[18].x,U_.uData[18].y,.34),m=0.;
 for(int i=U_.uFrom;i<5;i++){float k=float(i),h=h11(U_.uSeed+61.+k*3.7),h2=h11(U_.uSeed+83.+k*5.3);
  float2 q=rot(h*6.283)*(s-float2(u3+(k-2.)*.078+(h2-.5)*.045,(fract(h*7.31)-.5)*.105));
  q.x*=.80;
  float d=max(max(abs(q.x),q.x*.5+q.y*.87),q.x*.5-q.y*.87);
  float r=(.019+.015*h2)*(U_.uSize==2?1.12:1.);
  m=max(m,smoothstep(r+U_.uAA,r-U_.uAA,d));}
 return m;}
float2 trailAt(float2 p){
 float tiny=0.;                                   
 float2 wp=p+(float2(noise(p*2.6+U_.uSeed),noise(p*2.6+U_.uSeed+7.))-.5)*.20+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+3.))-.5)*.065*(1.-tiny);
 float2 s=seamUV(wp);float u=s.x;
 float v0=seamV(u);
 float wmax=(U_.uSize==0?.122:(U_.uSize==1?.142:.180))*mix(1.,1.55,tiny);
 float lo=U_.uSize==0?-.46:(U_.uSize==1?-.72:-1.3),hi=U_.uSize==0?.62:(U_.uSize==1?.84:1.3);
 float ends=smoothstep(lo,lo+.48,u)*smoothstep(hi,hi-.40,u);
 float w=wmax*(.55+.95*noise(float2(u*3.1+4.,U_.uSeed*.7)))*(.25+.75*ends);
 float r=abs(s.y-v0)/max(w,1e-3);
 r+=((noise(float2(u*9.,s.y*14.)+U_.uSeed)-.5)*.9+(noise(float2(u*24.,s.y*40.)+U_.uSeed)-.5)*.55)*(1.-tiny);
 float t=sat((1.30-r)/mix(.80,.45,tiny))*smoothstep(0.,.25,ends);
 if(U_.uSize==2){ 
  float k=sat((u+.05)/.75);float v1=v0-.05-.34*k*k+(noise(float2(u*9.,U_.uSeed+2.))-.5)*.07;
  t=max(t,.85*sat((1.3-abs(s.y-v1)/(.040*(1.-k)+.010))/.7)*step(-.05,u)*step(u,.66)*(1.-tiny));}
 return float2(t,u);}
float4 ground(float2 p,float d){float3 L=keyDir();float2 off=-L.xy/max(L.z,.5)*.085;
 float2 a=p-off*.85,b=p-off*.16;
 float cast_=smoothstep(-.08,.07,edgeOf(a,inside(a))),con=smoothstep(-.03,.010,edgeOf(b,inside(b)));
 float al=sat(cast_*.22+con*.46)*mix(1.,1.6,U_.uNight);
 return float4(mix(float3(.050,.032,.018),float3(0),U_.uNight)*al,al)*.6;}float4 above(float2 p,float d){return float4(0);}
float3 seatLeaf(float3 au,float2 p,float u,float bed,float face,float3 floor_,float sm,float tip){
 float big=1.-sm;
 au*=1.-big*(.00+.18*smoothstep(.50*bed,bed,u)+.27*smoothstep(.0,.8,face)*smoothstep(bed*.1,bed*.8,u));
 float chip=smoothstep(.67-.04*tip,.73-.04*tip,noise(p*17.+U_.uSeed*7.)*.74+noise(p*71.+U_.uSeed)*.26);
 float rub=smoothstep(.66,.86,noise(p*105.+U_.uSeed*2.))*.22;
 return mix(au,floor_,sat(chip*.80+rub*.8)*big);}
void seatEdge(thread float3& c,float u,float aa,float face,float sm){
 c*=1.-.55*exp(-sq((u-.94)/max(.11,aa)))*smoothstep(-.05,.70,face)*(1.-sm);}
float farWall(Surf s){float2 q=s.p/U_.uHalf;return sat(.5-dot(q,normalize(float2(-.52,.66)))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
void skin(thread float3& c,Surf s){
 float2 p=s.p;float3 N=s.n;float big=smoothstep(60.,150.,U_.uPx);
 float free_=smoothstep(U_.uGw*1.2,U_.uGw*2.4,s.g.x);
 float rimOnly=free_*big*smoothstep(.80,.30,s.dome);
 float c0=crazeAt(p),c1=crazeAt(p+float2(-.62,.78)*.007);
 float cz=c0*rimOnly;
 float own=pow(sat(.5+.5*cos(U_.uSeed*2.3+dot(U_.uTilt,float2(2.8,-2.1)))),3.);
 c*=1.-cz*.46;
 c+=tone(PRI(0),.70,1.3)*max(c1-c0,0.)*rimOnly*(.16+.34*own);
 float2 g=p*19.+U_.uSeed;float2 i=floor(g),f=fract(g)-.5-(h22(i+3.)-.5)*.6;float hh=h21(i*1.3+U_.uSeed);
 float pit=step(.925,hh)*smoothstep(.08+.11*fract(hh*37.),.03,length(f))*big*free_;
 c*=1.-pit*.52;
 c+=float3(.95,.97,1.)*pit*smoothstep(.02,.10,length(f-float2(.05,-.05)))*(.02+.18*pow(sat(.5+.5*cos(hh*190.+dot(U_.uTilt,float2(3.,2.)))),3.));
 float2 wear=(float2(noise(p*31.+U_.uSeed),noise(p*31.+U_.uSeed+5.))-.5)*.012*big+(float2(noise(p*11.+U_.uSeed),noise(p*11.+U_.uSeed+8.))-.5)*.016*big;
 float3 Nw=normalize(N+float3(wear,0.));float3 R=reflect(-s.v,Nw);
 float3 K=normalize(float3(-.58+(h11(U_.uSeed+11.)-.5)*.40,.70+(h11(U_.uSeed+12.)-.5)*.30,.42));float k=max(dot(R,K),0.);
 float2 rad=normalize(K.xy),dK=R.xy-K.xy;
 float du=dot(dK,float2(-rad.y,rad.x)),dv=dot(dK,rad);
 du+=(noise(p*23.+U_.uSeed)-.5)*.010*big;dv+=(noise(p*47.+U_.uSeed+3.)-.5)*.012*big+du*du*1.6;
 float lu=.105+1.4/U_.uPx,lv=.030+1.5/U_.uPx;
 float sh=sq(du/lu)+sq(dv/lv);
 float b1=-.030+(h11(U_.uSeed+13.)-.5)*.024,b2=.047+(h11(U_.uSeed+14.)-.5)*.020,gw=.0045+1.0/U_.uPx*.5;
 float slant=du+dv*(h11(U_.uSeed+15.)-.5)*1.8;
 float gaps=mix(1.,smoothstep(gw*.6,gw*1.5,abs(slant-b1))*smoothstep(gw*.4,gw*1.1,abs(slant-b2)),big);
 float part=slant<b1?.78:(slant<b2?1.:.64);
 float peel=mix(1.,.80+.34*smoothstep(.25,.75,noise(p*70.+U_.uSeed)),big);
 float scr=smoothstep(.55,.75,noise(float2(dot(p,float2(.8,.6))*9.,dot(p,float2(-.6,.8))*95.)+U_.uSeed));
 float core=(.82+.18*cos(dot(U_.uTilt,float2(2.2,1.6))))*smoothstep(1.25,.60,sh)*gaps*mix(1.,part,big)*peel*(1.-.30*scr*big)*(1.-.7*pit)*step(0.,dot(R,K)-.9);
 float cutFree=smoothstep(U_.uGw*1.2,U_.uGw*2.2,s.g.x);
 float3 hi=mix(float3(1.,.975,.93),tone(PRI(0),.82,1.5),.25);
 c=mix(c,hi,sat(core*.90)*mix(.5,1.,cutFree));
 c+=hi*(pow(k,900.)*.10*(.4+1.2*noise(p*55.+U_.uSeed))+pow(k,240.)*.03*(.5+noise(p*60.)))*mix(.5,1.,cutFree);
}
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
float endDist(float2 p){float m=9.;for(int i=1+U_.uFrom;i<17;i++){if(i>=U_.uDataN)break;m=min(m,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}return m;}
float2 leafSmall(float3 m){if(isJoy(m))return float2(.143,.60);float h=m.z;
 if(abs(h-1.57)<.01)return float2(.133,1.);if(abs(h-.700)<.01)return float2(.093,.70);if(abs(h-2.147)<.01)return float2(.133,.64);
 if(abs(h-4.350)<.01)return float2(.108,.66);if(abs(h-5.271)<.01)return float2(.086,.70);return float2(.108,.68);}
void leafCut4(thread float3& c,Surf s,float3 body){
 if(U_.uGlyph<.5||s.g.x>U_.uGw*2.7)return;
 float sm=smallness(),dens=U_.uData[0].x;float2 p=s.p;float2 Ld=normalize(keyDir().xy);
 float w=U_.uGw*(1.70-.46*dens)*(1.+.28*(swell(p,float2(s.g.y*24.,U_.uSeed*.37))-.5))*mix(mix(.68,.45,sm),1.,smoothstep(0.,.12,endDist(p)));
 w=mix(w,U_.uGw*(1.55-.42*dens),sm);if(U_.uPx<70.)w*=1.14;                 
 float tip=1.-smoothstep(.02,.14,endDist(p));
 float u=s.g.x/w,aa=U_.uAA/w;
 float cut=smoothstep(1.+aa,1.-aa,u);
 float face=wallFace(p,s.g.x,Ld);                     
 float grain=.84+.32*noise(p*70.+U_.uSeed);
 float3 shade=body*.05+c*.08;
 float frac=noise(p*26.+U_.uSeed*4.);
 float3 lit=(c*1.34+body*.26)*grain*(.55+.80*frac);   
 float3 wall=mix(lit,shade,smoothstep(-.85,-.10,face));
 wall=mix(wall,body*.30,sm*.75);
 float t=noise(float2(s.g.y*22.,U_.uSeed+1.));
 float hk=h21(float2(floor(s.g.y*30.),U_.uSeed))*6.283;
 float flk=cos(hk+dot(U_.uTilt,float2(3.0,2.2)))-cos(hk);
 float sweep=exp(-sq((dot(p,float2(.80,.60))+.10)/.34));
 float m=sat(.34+.75*(t-.5)+.55*sweep+.24*flk);
 float3 au=mix(float3(.36,.19,.025),float3(.80,.52,.11),smoothstep(.05,.55,m));
 au=mix(au,float3(1.,.82,.40),smoothstep(.55,1.,m));
 au*=.92+.16*noise(p*55.+U_.uSeed*2.);
 float3 M=metalOf(U_.uEmo>1?1:0);
 if(!isJoy(M))au=metalAt(M,mix(-.27,0.,smoothstep(.05,.55,m))+.11*smoothstep(.55,1.,m))*(.92+.16*noise(p*55.+U_.uSeed*2.));
 au=mix(au,isJoy(M)?float3(.74,.46,.075):metalAt(M,-.015),sm*.85);
 if(U_.uPx<70.){float3 k=toLab(au);float2 q=leafSmall(M);k.x-=q.x;k.yz*=q.y;au=fromLab(k);}
 float sh=smoothstep(.28,.72,glyphAt(p+Ld*w*.42).x/w);
 au*=1.-mix(.80,.50,sm)*sh*sat(face*1.5+.55);
 au=dulled(au)*1.38;
 float bed=mix(.43-.09*tip+(noise(p*46.+U_.uSeed)-.5)*.16,.54,sm);
 float worn=smoothstep(.80,.88,noise(p*19.+U_.uSeed*5.))*(1.-sm);
 au=mix(au,shade*3.,worn*.7);
 au=seatLeaf(au,p,u,bed,face,body*.16+float3(.016,.009,.001),sm,tip);
 wall+=potch(.50,.30)*.14*smoothstep(-.15,-.80,face)*(1.-sm);
 float3 inner=mix(wall,au*mix(1.,.93,U_.uNight),smoothstep(bed+aa,bed-aa,u));
 c=mix(c,inner,cut);
 seatEdge(c,u,aa,face,sm);
 float lip=exp(-sq((u-.98)/max(.052,aa*.8)))*smoothstep(.10,.80,-face)*(1.-sm);
 c+=mix(tone(PRI(0),.86,.6),float3(1),.4)*lip*.42*mix(.20,1.,smoothstep(.32,.68,noise(p*34.+U_.uSeed)));
}
float3 light(Surf s){
 float2 p=s.p;
 float third=U_.uEmo>2&&s.m.z>.001?thirdAt(p):0.;
 float3 L=keyDir(),N=s.n;float tiny=tinyF(),grey=greyness(),warm=warmness();
 float f=(s.rough-.5)/5.,aa=max(U_.uAA*1.2,.004);
 float face=smoothstep(-aa,aa,f);
 float sh=mix(1.,reliefShadow(p,s.h,L,.09,2.4),.85);
 float dif=max(dot(N,L),0.)*sh;
 float3 mx=s.albedo*(dif*float3(1.30,1.22,1.10)+mix(float3(.30,.32,.38),float3(.44,.37,.25),smoothstep(.3,.8,warm))*s.ao);
 {float4 k=voro(p*6.+(float2(noise(p*14.+U_.uSeed),noise(p*14.+U_.uSeed+3.))-.5)*.30+U_.uSeed);
  float3 kn=normalize(float3((k.zw-.5)*1.7,1.));
  mx*=mix(1.,clamp(1.+1.8*(dot(kn,L)-dot(kn,normalize(float3(-.52,.66,.72)))),.55,1.5),(1.-face)*(1.-.7*tiny)*smoothstep(.0,.05,k.y)*(.45+1.1*noise(p*24.+U_.uSeed)));
  mx+=potch(.62,.35)*smoothstep(.93,1.,dot(kn,normalize(L+float3(0,0,1))))*.11*step(.6,fract(k.z*7.3))*smoothstep(.0,.06,k.y)*sq(noise(p*38.+U_.uSeed)*1.6)*(1.-tiny);}
 mx*=mix(1.,1.12,U_.uNight);
 float3 c=s.albedo*(.80+.45*max(dot(N,L),0.));
 float2 sv=seamUV(p);
 {float dv=sv.y-seamV(sv.x),ta=along(sv.x);
  float near=exp(-sq(dv/.34))*smoothstep(-.55,.15,ta)*smoothstep(1.45,.85,ta);
  float2 cw=rot(seamAng()+.25)*p;float cl=fbm(cw*float2(2.4,4.4)+U_.uSeed+31.,4)+(noise(cw*float2(9.,23.)+U_.uSeed)-.5)*.16*(1.-tiny);
  float4 k=voro(p*4.2+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+6.))-.5)*.9+U_.uSeed*1.3);
  float facet=mix(1.,(.40+1.15*k.z)*(1.+.75*cos(k.w*6.283+dot(U_.uTilt,float2(2.4,-1.8)))),smoothstep(.0,.14,k.y)*(1.-tiny));
  float g=sat(near*(.16+1.30*smoothstep(.42,.64,cl))+farWall(s)*.45*smoothstep(.40,.62,cl));
  float calm=mix(.62,1.,smoothstep(U_.uGw*1.3,U_.uGw*3.0,s.g.x));
  c=mix(c,depthOf(.40)*facet*(.86+.28*noise(p*17.+U_.uSeed)),sat(g*(.68+.32*cos(dot(U_.uTilt,float2(1.9,1.5))+cl*9.)))*.80*calm);
  c+=depthOf(.30)*.10*(.4+cl);}
 float deepOn=exp(-sq((sv.y-.40)/.26))*smoothstep(.52,.74,noise(p*6.+U_.uSeed+4.))*(1.-tiny);
 c+=fireOf(0,(noise(p*4.)-.5)*.7,.45)*deepOn*(.10+.07*cos(noise(p*9.)*20.+dot(U_.uTilt,float2(3.,-2.))))*face;
 float I=s.m.x,id=s.m.y,soft=s.m.z;
 float quiet=U_.uGlyph<.5?1.:mix(mix(.45,.80,tiny),1.,smoothstep(U_.uGw*1.3,U_.uGw*3.0,s.g.x));
 if(soft>.001){
  float h2=fract(id*13.7),h3=fract(id*3.17),h5=fract(id*5.77);
  float a=seamAng()+(h3-.5)*1.5;float2 dir=float2(cos(a),sin(a));
  float turn=(h3-.5)*.62+(noise(p*5.+U_.uSeed)-.5)*.35+dot(U_.uTilt,float2(.14,-.12));
  float gain=exp((1.98+.22*sat(-toLab(PRI(0)).y*14.))*(cos(id*6.283+dot(U_.uTilt,float2(cos(id*6.283+2.),sin(id*6.283+2.)))*2.3)-cos(id*6.283)));
  float own=.5+.5*cos(h2*6.283+dot(N.xy,dir)*2.+dot(U_.uTilt,dir)*1.5);
  float blaze=exp(-sq((sv.x-.10)/.40));
  float al=sat(.10+.70*own*own+.45*blaze);
  float x=dot(p,dir),y=dot(p,float2(-dir.y,dir.x));
  float tex=mix(sat(.48+.34*sin(x*86.+noise(float2(x*11.,y*2.4)+id*31.)*4.2)+(noise(float2(x*9.,y*9.)+id*11.)-.5)*1.25+(noise(p*75.+U_.uSeed)-.5)*.75),.55,tiny*.6);
  int e=fireEm(p,sv.x,fract(id*29.3));
  if(e==1)al=sat(al+.16);
  float3 col=fireOf(e,turn,.62+.18*al);
  col=mix(col,fireOf(2,turn,.58+.18*al),third);I=max(I,third*s.m.z*.55);
  float3 fire=col*(.06+al*(.30+1.75*tex*tex))*(1.+.12*tiny);
  fire+=mix(col,float3(1),.45)*smoothstep(.66,.98,al)*smoothstep(.70,1.,tex)*.45;
  c+=fireOf(e,turn,.38)*soft*soft*.15*quiet*(.5+noise(p*13.+U_.uSeed));
  c=mix(c,fire*gain,sat(I*1.15)*quiet);
  float veil=smoothstep(.52,.82,noise(seamUV(p)*float2(3.,9.)+U_.uSeed+4.));
  c=mix(c,s.albedo,veil*.55);
 }
 if(U_.uPx>90.){float2 g=p*27.+U_.uSeed;float2 i=floor(g),q=fract(g)-.5-(h22(i+U_.uSeed)-.5)*.6;float hh=h21(i+U_.uSeed*5.);
  float near=exp(-sq((sv.y-.45)/.25));
  float on=step(.90,hh)*near*mix(pow(sat(.5+.5*cos(hh*90.)),4.),pow(sat(.5+.5*cos(hh*90.+dot(U_.uTilt,float2(3.6,2.8)))),4.),.45);
  c+=fireOf(fireEm(p,sv.x,h21(i+7.)),(h21(i)-.5)*1.1,.80)*on*smoothstep(.20,.05,length(q))*quiet;}
 if(U_.uPx>90.){float2 q=p+(float2(noise(p*4.+U_.uSeed),noise(p*4.+U_.uSeed+2.))-.5)*.10;
  float ln=smoothstep(.80,.90,noise(float2(dot(q,float2(.90,.43))*6.,dot(q,float2(-.43,.90))*115.)+U_.uSeed+3.));
  float ln2=smoothstep(.82,.91,noise(float2(dot(q,float2(.34,-.94))*7.,dot(q,float2(.94,.34))*125.)+U_.uSeed+9.));
  c+=float3(.20,.23,.30)*(ln*pow(sat(.5+.5*cos(noise(p*5.)*18.+dot(U_.uTilt,float2(3.2,2.4)))),3.)+ln2*pow(sat(.5+.5*cos(noise(p*4.+7.)*18.+dot(U_.uTilt,float2(-2.6,3.0)))),3.))*.45*smoothstep(.45,.70,noise(p*3.+U_.uSeed+8.))*smoothstep(U_.uGw*1.3,U_.uGw*2.6,s.g.x);}
 c=mix(mx,c,face);
 {float2 g=p*23.+U_.uSeed;float2 i=floor(g),q=fract(g)-.5-(h22(i+2.)-.5)*.6;float hh=h21(i+U_.uSeed*2.);
  float on=step(.91,hh)*smoothstep(.20*fract(hh*31.)+.05,.03,length(q))*(1.-tiny)*(1.-face);
  c+=float3(.90,.88,.84)*on*pow(sat(.5+.5*cos(hh*130.+dot(U_.uTilt,float2(3.4,2.6)))),6.)*.50*sh;}
 float2 out_=normalize(p+float2(1e-4));float lit=dot(out_,normalize(L.xy));
 float ar=exp(-sq(f/max(.006,U_.uAA*1.1)));
 float chip=smoothstep(.50,.78,noise(p*13.+U_.uSeed*5.));
 c+=mix(potch(.72,.35),float3(.75),.3)*ar*sat(lit*1.4)*(.02+.40*chip)*mix(1.,.6,tiny);
 c*=1.-.55*ar*sat(-lit*1.4);
 c+=potch(.40,.8)*farWall(s)*.06*face;
 leafCut4(c,s,potch(.34,.28));
 {float u=s.g.x/U_.uGw;float band=smoothstep(2.3,1.5,u)*smoothstep(.85,1.15,u)*(1.-tiny)*face;c*=1.-band*(smoothstep(.35,.70,noise(p*46.+U_.uSeed))*.50+.10);}
 float3 pol=c;skin(pol,s);c=mix(c,pol,face);
 float room=exp(-sq((f-.075)/.022))*smoothstep(.0995,.090,f)*sat(lit*1.5-.3)*smoothstep(.38,.72,noise(p*4.5+U_.uSeed+6.))*(.75+.5*noise(p*40.));
 c+=float3(.52,.62,.82)*room*face*(.06+.05*cos(dot(U_.uTilt,float2(2.6,2.0))))*mix(1.,.8,U_.uNight)*(1.-tiny)*smoothstep(U_.uGw,U_.uGw*2.5,s.g.x);
 float3 R_=reflect(-s.v,N),Rl=R_*tiltM();float Fr=fres(N.z,.05);
 c+=mix(float3(.55,.66,.86),potch(.70,1.),.45)*Fr*smoothstep(-.4,.9,Rl.y)*.20;
 float edge_=smoothstep(max(.022,U_.uAA*1.6),.004,edgeOf(p,s.d));
 c+=potch(.72,.9)*edge_*(.30*smoothstep(-.1,.9,dot(normalize(p+1e-4),normalize(float2(-.6,.75)))))*U_.uNight;
 return rawCut(c,s);}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 night_opal_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]]) {
  night_opal_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef PI
#undef U24
#undef PRI
#undef SEC
#undef LIT
#undef SHA
#undef DRK
#undef FAMP
#undef texR
#undef texM
#undef texG
#undef SAMPLE
#undef NEAREST
#undef FETCH

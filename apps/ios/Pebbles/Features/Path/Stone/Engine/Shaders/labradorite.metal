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
namespace labradorite_bake_ns { 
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
float bite(float2 p,float2 a,float2 dir,float w){float2 q=p-a+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(float2 p,float d){float tiny=1.-smoothstep(46.,66.,U_.uPx);
 d-=(noise(p*7.+U_.uSeed)*.030+noise(p*24.+U_.uSeed)*.012+sq(noise(p*3.+U_.uSeed*2.))*.022)*(1.-tiny*.25);
 if(U_.uData[16].x>0.)d=min(d,bite(p,U_.uData[10].xy,U_.uData[10].zw,U_.uData[16].x));
 if(U_.uData[16].y>0.)d=min(d,bite(p,U_.uData[15].zw,-U_.uData[10].zw,U_.uData[16].y));
 float tn=1.-smoothstep(56.,66.,U_.uPx);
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
float3 schHue(float L,float drift){float3 base=U_.uEmo>1?PRI(1):PRI(0);float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04)return fromLab(float3(L*1.05,-.006+drift*.012,-.022));
 float C=.14;
 if(h>.75&&h<1.45){h=1.12;C=.15;L*=1.04;} else if(h>.2&&h<=.75){h=.55;C=.18;L*=.94;} else if(h<=.2&&h>-.9){C=.18;}
 else if(h>2.){C=.14;L*=1.05;} else {C=.145;}
 h+=drift*.55;C*=1.-.35*smoothstep(.80,.96,L);
 return fromLab(float3(L,C*cos(h),C*sin(h)));}
float3 rockHue(float L,float C){C*=.36;float3 k=toLab(PRI(0));float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04)return fromLab(float3(L*1.02,.0015,.004));
 float ch=.072;if(h>.75&&h<1.45){h=1.52-.26*smoothstep(.20,.55,L);ch=.150;L*=1.24;} else if(h>.2&&h<=.75){h=.48;ch=.105;} else if(h<=.2&&h>-.9){ch=.105;} else if(h>2.){ch=.075;}
 return fromLab(float3(L,ch*C*cos(h),ch*C*sin(h)));}
float facetH(float2 p){float m=9.;for(int i=17+U_.uFrom;i<26;i++){float4 F=U_.uData[i];if(F.z>5.)continue;float t=(F.z-dot(F.xy,p))*F.w+.06;m=min(m,t);}return m;}
float2 cleave(){float a=-.45+(h11(U_.uSeed+5.)-.5)*.7;return float2(cos(a),sin(a));}
void faces(float2 p,float f,float keep,float amp,float calm,thread float& h,thread float& glint,thread float& on,thread float& tone){
 float2 cd=cleave();float2 q0=float2(dot(p,cd),dot(p,float2(-cd.y,cd.x)));float2 c=q0*f+U_.uSeed+f;c.x*=.62;float2 i=floor(c),fr=fract(c)-.5;float2 r=h22(i);if(r.x<keep)return;
 float2 o=(h22(i+9.)-.5)*.30;float2 q=fr-o;q.x+=q.y*(r.y-.5)*.9;q+=(float2(noise(p*f*2.3),noise(p*f*2.3+4.))-.5)*.22;
 float s=max(abs(q.x)*(1.+.5*h11(r.y*31.)),abs(q.y)*(1.5+1.3*h11(r.x*17.)));float m=smoothstep(.36,.29,s);if(m<=0.)return;
 float2 sl=h22(i+23.)-.5;h+=m*(dot(q,sl)*amp+(r.y-.45)*amp*.25)/f*(1.-calm);
 on=max(on,m*(1.-calm));glint=mix(glint,fract(r.x*13.7+r.y*5.3),m);tone=mix(tone,h11(r.y*9.+2.),m);}
float skinAt(float2 p,float sd,int sz){
 if(sz<1)return -9.;float t=1.-tinyF();if(t<.5)return sd;
 float2 w=p+(float2(noise(p*15.+U_.uSeed),noise(p*15.+U_.uSeed+3.))-.5)*.075;
 float4 v=voro(w*(sz==2?5.6:8.)+U_.uSeed*5.7);
 if(v.w>.66&&sd<(sz==2?.13:.08))sd=min(sd,(.10+.12*v.z-v.y)/(sz==2?5.6:8.));
 return sd;}
void bake(float2 p,float d,float dome,thread Bake& b){
 float e=edgeOf(p,d),tiny=tinyF(),sm=max(smallness(),tiny);
 float2 g=glyphAt(p);float D=dens();float2 cd=cleave(),cn=float2(-cd.y,cd.x);
 float warp=(fbm(p*3.1+U_.uSeed,3)-.5);
 float dm=.40*pow(sat(dome),.62);
 float fc=facetH(p+float2(warp*.15+(noise(p*11.+U_.uSeed)-.5)*.065+(noise(p*28.+U_.uSeed)-.5)*.022,(noise(p*5.+U_.uSeed)-.5)*.17+(noise(p*19.+U_.uSeed)-.5)*.035));
 float top=.338+dot(p,float2(-.035,.04))+(fbm(p*1.6+U_.uSeed*.3,3)-.5)*.11;
 float broken=smoothstep(.012,-.012,fc-min(dm,top));
 float h=min(min(dm,top),fc)*smoothstep(-.014,.05,e);
 float2 bq=(p-U_.uGbox.xy)/(U_.uGbox.zw+U_.uGw*4.);float box=1.-smoothstep(1.0,1.45,length(bq));
 float2 gq=abs(p-U_.uGbox.xy)/U_.uGs;float gin=1.-smoothstep(.62,.96,max(gq.x,gq.y));
 float calm=max(max(smoothstep(U_.uGw*9.,U_.uGw*2.8,g.x)*gin,box*.55),sm*.6);
 h+=(ridge(p*4.2+U_.uSeed,4)-.55)*(.050*broken+.014)*(1.-.75*calm)*smoothstep(.0,.2,dome);
 float gr=fbm(p*34.+U_.uSeed,3),gr2=noise(p*88.+U_.uSeed*3.);
 h+=((gr-.5)*.0100+(gr2-.5)*.0022)*(1.-.5*calm)*(1.-sm);
 float chipE=0.,chipIn=0.;
 if(tiny<.5){float2 w=p+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+2.))-.5)*.09;float4 v=voro(w*float2(4.6,6.2)+U_.uSeed*2.3);
  if(v.w>.80){float k=(1.-.85*calm);chipIn=smoothstep(.02,.07,v.y)*k;h-=chipIn*(.010+.014*v.z)*(.4+1.2*sat(.5+dot(fract(w*4.6)-.5,cn)));chipE=exp(-sq((v.y-.025)/.018))*k;}}
 float4 vc=voro(float2(dot(p,cd)*5.5,dot(p,cn)*9.5)+U_.uSeed+(float2(noise(p*12.),noise(p*12.+3.))-.5)*.7);
 float mt=fbm(p*2.3+U_.uSeed*1.3,4);
 float3 a=mixLab(rockHue(.150,.50),rockHue(.260,.74),smoothstep(.36,.66,mt*.6+vc.z*.4));
 a*=.70+.60*gr;
 a=mix(a,rockHue(.46,.75),smoothstep(.70,.86,gr2)*.45*(1.-sm));       
 a=mix(a,rockHue(.12,.6),smoothstep(.70,.82,noise(p*41.+U_.uSeed*5.))*.7*(1.-sm)); 
 float sat_=smoothstep(.43,.57,fbm(p*2.9+U_.uSeed*6.,3));
 float rough=mix(.80,.40,sat_);
 a=mix(a*1.10+.0022,a*.86,sat_);
 float fresh=broken*smoothstep(.45,.60,noise(p*1.4+U_.uSeed*7.));
 rough=mix(rough,.42,fresh);
 a=mix(a,a*1.5+.010,chipE*.6*(1.-sm));a*=1.-.12*chipIn;
 float glint=0.,on=0.,tn=.5;
 if(sm<.7){faces(p,8.,.52,.90,calm,h,glint,on,tn);faces(p+3.7,17.,.58,.9,calm*.8,h,glint,on,tn);
  a=mix(a,rockHue(mix(.14,.41,tn*tn),1.05)*(.45+1.1*gr)*(.55+.9*gr2),on*.55);rough=mix(rough,.40,on*.7);}
 float lath=on*step(.30,glint)*glint;
 float3 pits=float3(0);
 if(sm<.5){float4 v=voro(p*17.+U_.uSeed*4.);if(v.w>.86){float k=smoothstep(.16*v.z+.07,.03,v.x)*(1.-calm*.8);h-=k*.012;a*=1.-.6*k;}}
 a=mix(a,rockHue(.262,1.05)*(.75+.5*mt)*(.9+.2*gr),sm*.75);
 float sch=0.,dom=smoothstep(.34,.66,fbm(float2(dot(p,cd)*1.6,dot(p,cn)*3.2)+U_.uSeed*2.,3)),cutm=0.,lip=0.;
 float2 u_=float2(dot(p,cd),dot(p,cn));
 float wav=(noise(p*3.3+U_.uSeed)-.5)*.10+(noise(p*11.+U_.uSeed+2.)-.5)*.035;
 float smoke=fbm(float2(u_.x*2.2,(u_.y+wav*1.6)*5.5)+U_.uSeed*3.+(noise(p*5.+U_.uSeed)-.5)*.8,4);
 float2 bw=float2(u_.x*4.6,(u_.y+wav*.8)*11.5)+U_.uSeed*1.9+(float2(noise(p*17.),noise(p*17.+5.))-.5)*.55;
 float4 bk=voro(bw);float seam_=smoothstep(.075,.010,bk.y)*smoothstep(.32,.62,noise(p*9.+U_.uSeed+7.));
 float lam=noise(float2(u_.x*1.3+U_.uSeed,(u_.y+wav*.12)*44.));
 float line_=smoothstep(.31,.19,lam)*smoothstep(.22,.48,noise(float2(u_.x*4.,u_.y*10.)+U_.uSeed));
 float line2=smoothstep(.72,.86,noise(float2(u_.x*5.+9.,(u_.y+wav*.4)*78.)));
 float2 nq=rot(.9+(bk.w-.5)*.9)*u_*float2(8.,30.);float2 ni=floor(nq),nf=fract(nq)-.5;float2 nr=h22(ni+U_.uSeed);
 float needle=step(.91,nr.x)*smoothstep(.17,.05,abs(nf.y-(nr.y-.5)*.4))*smoothstep(.50,.22,abs(nf.x));
 float spot=smoothstep(.66,.80,noise(p*27.+U_.uSeed*3.));
 float tex=(1.-.80*line_*(1.-sm))*(1.-.75*needle*(1.-sm))*(1.+.40*line2*(1.-sm))*(1.-.30*seam_*(1.-sm))*(1.-.60*spot*(1.-sm)*(1.-.7*step(.001,dot(p-U_.uData[10].xy,U_.uData[9].xy))*step(.5,float(U_.uSize))))
   *mix((.55+.90*gr)*(.68+.64*bk.z),1.,sm)*(1.+.45*smoothstep(.74,.9,gr2)*(1.-sm));
 float texF=tex*(1.-.55*line_*(1.-sm))/(1.-.80*line_*(1.-sm));
  float bkH=(dot(fract(bw)-.5,h22(floor(bw)+3.)-.5)*.012+(bk.w-.5)*.009)-seam_*.004;
 float2 LD=float2(-.62,.78);
 int sz=U_.uSize;float2 wn=U_.uData[9].xy,A=U_.uData[10].xy,au=U_.uData[10].zw;float len=max(U_.uData[9].w,.1);
 float along=dot(p-A,au)/len;
 float side=0.;float in_=0.,edgeW=9.;
 if(sz>0){
  float k=along;
  float jag=(noise(float2(k*7.,U_.uSeed+1.))-.5)*.11+(noise(float2(k*19.,U_.uSeed+2.))-.5)*.05;
  if(sz==2)jag+=min(0.,noise(float2(k*3.1+2.,U_.uSeed+11.))-.52)*.42;
  float sd=dot(p-A,wn)+jag+(noise(p*23.+U_.uSeed)-.5)*.030*(1.-tiny)+(sz==2?.040:-.030)+(sz==1?.055*tiny:.035*tiny);
  float span=sz==2?1.:smoothstep(.98,.55,abs(k-.40)*2.);
  if(sz==1)sd-=(1.-span)*.22;
  float bay_=((noise(p*4.4+U_.uSeed*2.7)-.5)*(sz==2?.24:.09)+(noise(p*11.+U_.uSeed*1.3)-.5)*.065*(1.-tiny));sd+=bay_;
  float ex_=skinAt(p,sd,sz);
  in_=smoothstep(-.004,.006+.01*tiny,ex_);edgeW=sd-bay_*.70;
  float sdL=sd+dot(wn,LD)*.055;
  float lipSh=(1.-smoothstep(-.012,.030,skinAt(p+LD*.055,sdL,sz)));
  if(in_>0.){
   float st=(u_.y+wav*.6)*7.5+noise(p*4.+U_.uSeed)*1.3;float fs=fract(st),id=floor(st);
   float terr=(smoothstep(.0,.10,fs)-fs)*.024+(h11(id+U_.uSeed)-.5)*.018+dot(u_,float2((h11(id*3.1)-.5)*.05,0.));
   float pan=noise(p*3.6+U_.uSeed*4.1);
   float floorH=h-(sz==2?.070:.048)*(.55+1.1*pan)*smoothstep(0.,.030,ex_)*smoothstep(-.01,.14,e)+(ridge(p*8.+U_.uSeed,3)-.55)*.036*(1.-smoothstep(.03,.16,e))*(1.-tiny)+terr*1.3+(bkH+(gr-.5)*.015)*(1.-tiny);
   h=mix(h,floorH,in_);
   float kc=.46+(h11(U_.uSeed+8.)-.5)*.16;
   float dep=sat(sd/(sz==2?.40:.21));
   float wobble=(noise(p*4.7+U_.uSeed)-.5)*.55+(noise(p*11.+U_.uSeed+4.)-.5)*.22;
   float ex=(along-kc)*len/(sz==2?.80:.44);
   float rimfade=smoothstep(.01,.30,e+wobble*.12);
   float heart=exp(-sq(ex+wobble*.4)*1.25)*smoothstep(.0,.26,dep+wobble*.2)*(1.-.80*smoothstep(.56,1.12,dep+wobble*.45))*mix(.05,1.,rimfade);
   float fold=noise(float2(along*len*7.5+(smoke-.5)*3.+sd*2.2+U_.uSeed,sd*1.3));
   float amp=heart*(.30+.75*smoothstep(.25,.75,fold)+.65*(smoke-.5))*1.22*(.62+.76*smoothstep(.3,.7,pan));
   amp*=mix(1.,(.42+.66*smoothstep(.34,.66,fold))*(.74+.36*smoothstep(.36,.64,pan)),tiny);
   amp*=(sz==2?1.14:1.05)*(1.-.88*lipSh);
   amp=max(amp,0.);
   float3 deep=mix(rockHue(.085,.6),schHue(.30,0.)*.55,exp(-sq(ex)*.6)*.35*(1.-dep));
   a=mix(a,deep*(.6+.8*gr)*min(tex,1.3)*(1.-.7*lipSh),in_);rough=mix(rough,.46+.3*step(.6,bk.w),in_);
   lath=mix(lath,step(.62,bk.z)*bk.w*.30*(1.-tiny)*(1.-lipSh),in_);
   sch=mix(sch,amp*tex,in_);
   cutm=max(cutm,in_*max(1.-smoothstep(.0,.05,ex_),lipSh)*.95);}
  float lw=smoothstep(-.026,-.006,ex_)*(1.-in_)*(sz==1?span:1.);
  h+=lw*.022*(1.-tiny);a=mix(a,rockHue(.40,.7)*(.6+.8*gr),lw*smoothstep(.42,.70,noise(p*21.+U_.uSeed))*.65*(1.-sm*.5));
  lip=max(lip,exp(-sq((ex_+.012)/.010))*(sz==1?span:1.)*smoothstep(.35,.7,noise(p*16.+U_.uSeed))*(.35+.45*step(.0,dot(wn,float2(.5,-.7))))*(1.-tiny));}
 if(U_.uEmo>2){float s0=sz==0?-.22:.16,s1=sz==0?.56:.62;
  float sd;if(sz==0){sd=dot(p-A,wn)+(noise(float2(along*6.,U_.uSeed))-.5)*.10+(noise(p*19.)-.5)*.025;}else sd=edgeW+.006;
  float k=(along-s0)/(s1-s0);float w=mix(.029,.060,tiny)*sqrt(sat(1.-sq(2.*k-1.)))*mix(.55+.85*noise(float2(along*23.,U_.uSeed+3.)),1.,tiny);
  float c=sat((w-abs(sd-.004))/.012+.3*tiny)*step(0.,k)*step(k,1.)*step(.004,w);
  float gap=smoothstep(w+.030,w+.004,abs(sd-.004+(noise(p*37.+U_.uSeed)-.5)*.022))*step(0.,k)*step(k,1.)*smoothstep(.0,.012,w)*(1.-tiny);
  float clear_=smoothstep(U_.uGw*1.6,U_.uGw*3.2,g.x);gap*=clear_;c*=clear_;
  h-=gap*.030;a*=1.-.78*gap;sch*=1.-.8*gap;cutm=max(cutm,gap*.8);
  if(c>0.){float cell=floor(along*len*17.+noise(p*14.)*1.4);float r=h11(cell+U_.uSeed);
   float4 sv=voro(p*26.+U_.uSeed);float3 col=gemHue(2,mix(.30,.80,sv.z*sv.z+.15*r),1.05);col*=1.-.55*smoothstep(.07,.0,sv.y)*(1.-tiny);col=mix(col,float3(.62,.60,.66),step(.74,sv.w)*.40*(1.-tiny));h+=c*(sv.w-.5)*.020*(1.-tiny);if(tiny>.5)col=gemHue(2,.70,1.2);
   col*=1.-.45*smoothstep(.62,.80,gr2)*(1.-tiny);
   h+=c*(.008+dot(p-A,au*(r-.5)*.5+wn*(h11(cell*3.7)-.5)*.5)*.06*(1.-tiny));
   a*=1.-.5*smoothstep(0.,.4,c)*(1.-c);a=mix(a,col,c);rough=mix(rough,.30,c);sch*=1.-c;lath=mix(lath,.3+.7*r,c);cutm*=1.-c;}}
 float e0=9.;for(int i=1+U_.uFrom;i<9;i++){e0=min(e0,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}
 float W=U_.uGw*mix(1.92,1.28,D)*mix(.60,1.,smoothstep(0.,.15-.07*D,e0));
 W=mix(W,U_.uGw*mix(1.80,1.26,D),sm);
 W*=1.+.20*(noise(float2(g.y*mix(17.,31.,D),U_.uSeed))-.5)*(1.-sm);
 float4 cv=voro(p*19.+U_.uSeed*5.);float nick=step(.55,cv.w)*(1.-sm);
 float4 sc=voro(p*10.5+U_.uSeed*3.3);
 float dd=g.x+((noise(p*48.+U_.uSeed)-.5)*.20+(noise(p*17.+U_.uSeed)-.5)*.17)*W*(1.-sm);
 dd-=W*.30*step(.56,sc.w)*smoothstep(.62,.25,sc.x)*(1.-sm); 
 float u=dd/W;
 float BED=mix(.68,.60,sm);
 float wall=sat((1.-u)/(1.-BED));
 if(u<1.9&&U_.uGlyph>.5){
  float depth=W*mix(1.40,.8,sm);
  float flat0=min(min(dm,top),.37)*smoothstep(-.014,.05,e);
  h=mix(h,max(h,flat0),smoothstep(1.5,1.05,u));
  float bite_=nick*smoothstep(1.75,1.2,u)*smoothstep(.95,1.1,u)*smoothstep(.02,.09,cv.y);
  h-=bite_*W*.42;a=mix(a,rockHue(.43,.7)*(.7+.6*gr),bite_*.7);
  float floorT=smoothstep(.12,-.02,u-BED);
  float st=(u_.y+wav*.6)*24.+noise(p*9.+U_.uSeed)*1.5;float terr=(smoothstep(0.,.14,fract(st))-fract(st))*.005+(gr-.5)*.009;
  h-=depth*wall-(terr+bkH*1.1)*floorT*(1.-sm);
  float inCut=smoothstep(1.06,.96,u);
  float3 raw=rockHue(.33,.85)*(.55+.9*gr);
  a=mix(a,raw,inCut*(1.-sm*.6));a=mix(a,rockHue(.11,.7),inCut*sm*.85);
  float tear=(noise(p*31.+U_.uSeed*5.)-.5)*.16+(noise(p*85.)-.5)*.10;
  float fl=smoothstep(BED+.09,BED-.05,u+tear*(1.-sm));
  a=mix(a,rockHue(.06,.5),smoothstep(BED+.26,BED+.04,u)*inCut*(1.-fl));
  if(inCut>0.){
   float reach=W*mix(.58,.52,sm)*(1.+.45*closeUp());   
   float shU=(glyphAt(p+LD*reach).x+((noise(p*34.+U_.uSeed)-.5)*.30+(noise(p*13.+U_.uSeed+9.)-.5)*.22)*W*(1.-sm))/W;
   float shad=smoothstep(BED-.10,BED+.20,shU);
   float o=g.y+(noise(p*5.+U_.uSeed*2.)-.5)*.16;
   float ga=.20+.22*h11(U_.uSeed+21.),gb=.70+.20*h11(U_.uSeed+22.);
   float live=max(exp(-sq((o-ga)/.17)),.85*exp(-sq((o-gb)/.12)));
   live=max(live,.9*smoothstep(.56,.72,noise(p*3.1+U_.uSeed*6.)));
   float2 cq=rot(1.15)*u_;
   float crack=smoothstep(.30,.12,noise(float2(cq.x*1.6+U_.uSeed,(cq.y+wav*.3)*26.)))*(1.-sm);
   float2 mq=rot(-.55)*u_*float2(5.,21.);float2 mi=floor(mq),mf=fract(mq)-.5;float2 mr=h22(mi+U_.uSeed+4.);
   float ndl=step(.80,mr.x)*smoothstep(.20,.07,abs(mf.y-(mr.y-.5)*.5+mf.x*(mr.x-.8)*.8))*smoothstep(.52,.30,abs(mf.x))*(1.-sm);
   float cell=mix(.52+.96*bk.z,1.,.6*closeUp());   
   float amp=(.66+.16*D+(.60-.16*D)*live)*mix(texF,max(texF,.45),.5)*mix(cell,1.,sm)*(1.-.45*crack)*(1.-.70*ndl)*(1.-.80*shad*(1.-sm*.15))*1.45;
   amp*=mix(.66,1.,smoothstep(0.,.20,e0));
   amp=mix(amp,mix(.76,.92,live)*(1.-.78*shad),sm*.80);
   amp=max(amp,.56*(1.-.45*shad)*(1.-sm));      
   sch=sch*(1.-inCut)+fl*amp;
   a=mix(a,schHue(.21,0.)*.45*min(tex,1.3)*(1.-.92*shad*(1.-sm*.5))*(1.-.6*max(crack,ndl)),fl);rough=mix(rough,.58,inCut);
   a*=1.-.80*shad*inCut*(1.-fl)*(1.-sm*.5);
   lath=mix(lath,step(.45,bk.z)*bk.w*fl*.42*(1.-sm)*(1.-shad),inCut);}
  cutm=max(cutm*(1.-inCut),inCut);
  float k=.006;float2 gr_=float2(glyphAt(p+float2(k,0)).x-glyphAt(p-float2(k,0)).x,glyphAt(p+float2(0,k)).x-glyphAt(p-float2(0,k)).x);
  gr_/=max(length(gr_),1e-4);
  float far=smoothstep(.0,.8,dot(gr_,normalize(float2(.52,-.66))));
  lip=max(lip,exp(-sq((u-1.10)/.12))*far*(1.-inCut)*smoothstep(.24,.66,noise(p*27.))*1.5*(1.-sm*.6));
  }
 sch*=smoothstep(.0,.02,e);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=float3(sch,sat(cutm),lip>.04?lip:-lath);}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo labradorite_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  labradorite_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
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
namespace labradorite_light_ns { 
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
float bite(float2 p,float2 a,float2 dir,float w){float2 q=p-a+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(float2 p,float d){float tiny=1.-smoothstep(46.,66.,U_.uPx);
 d-=(noise(p*7.+U_.uSeed)*.030+noise(p*24.+U_.uSeed)*.012+sq(noise(p*3.+U_.uSeed*2.))*.022)*(1.-tiny*.25);
 if(U_.uData[16].x>0.)d=min(d,bite(p,U_.uData[10].xy,U_.uData[10].zw,U_.uData[16].x));
 if(U_.uData[16].y>0.)d=min(d,bite(p,U_.uData[15].zw,-U_.uData[10].zw,U_.uData[16].y));
 float tn=1.-smoothstep(56.,66.,U_.uPx);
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
float3 schHue(float L,float drift){float3 base=U_.uEmo>1?PRI(1):PRI(0);float3 k=toLab(base);float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04)return fromLab(float3(L*1.05,-.006+drift*.012,-.022));
 float C=.14;
 if(h>.75&&h<1.45){h=1.12;C=.15;L*=1.04;} else if(h>.2&&h<=.75){h=.55;C=.18;L*=.94;} else if(h<=.2&&h>-.9){C=.18;}
 else if(h>2.){C=.14;L*=1.05;} else {C=.145;}
 h+=drift*.55;C*=1.-.35*smoothstep(.80,.96,L);
 return fromLab(float3(L,C*cos(h),C*sin(h)));}
float3 rockHue(float L,float C){C*=.36;float3 k=toLab(PRI(0));float c=length(k.yz),h=gatan(k.z,k.y);
 if(c<.04)return fromLab(float3(L*1.02,.0015,.004));
 float ch=.072;if(h>.75&&h<1.45){h=1.52-.26*smoothstep(.20,.55,L);ch=.150;L*=1.24;} else if(h>.2&&h<=.75){h=.48;ch=.105;} else if(h<=.2&&h>-.9){ch=.105;} else if(h>2.){ch=.075;}
 return fromLab(float3(L,ch*C*cos(h),ch*C*sin(h)));}
float4 ground(float2 p,float d){float2 o=-normalize(keyDir().xy)*.0225+float2(0.,-.006);
 float con=smoothstep(-.045,.030,inside(p-o*.55)),soft=smoothstep(-.19,.13,inside(p-o*2.3));
 float low=mix(.40,1.,smoothstep(.55,-.65,p.y/U_.uHalf.y));
 float a=sat((con*.24+soft*.17)*low)*mix(1.,1.8,U_.uNight);float3 t=mix(float3(.022,.018,.016),float3(0),U_.uNight);return float4(t*a,a)*.6;}float4 above(float2 p,float d){return float4(0);}
float cutShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
float3 light(Surf s){float3 L=keyDir(),N=s.n;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.34;q.f0=.040;float3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.60,1.18,smoothstep(.16,.95,lam));
 float turn=dot(N.xy,U_.uTilt);
 float2 cd=float2(cos(-.45+(h11(U_.uSeed+5.)-.5)*.7),sin(-.45+(h11(U_.uSeed+5.)-.5)*.7));
 float cut=sat(s.m.y);
 float dom=smoothstep(.34,.66,fbm(float2(dot(s.p,cd)*1.6,dot(s.p,float2(-cd.y,cd.x))*3.2)+U_.uSeed*2.,3));
 c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*cut);
 c+=rockHue(.50,1.5)*sq(sat((lam-.52)*2.2))*.030*(1.-cut)*(1.-.5*sm);
 float sch=max(s.m.x,0.);
 float sh=1.;if(cut>.02)sh=cutShadow(s.p,s.h,L);
 float2 lx=normalize(L.xy);float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.25,-.80,.55);
 c*=mix(1.,.25,(1.-sh)*cut);
 c+=sat(s.m.z)*rockHue(.70,.8)*.10*(.6+.8*noise(s.p*40.));
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3);float f=pow(max(0.,cos(ph*6.2832+U_.uTilt.x*3.6+U_.uTilt.y*2.7)),18.);float brk=smoothstep(.30,.75,noise(s.p*38.+U_.uSeed*2.));c+=f*mix(float3(.16),s.albedo*3.0+rockHue(.62,1.6)*.20,.75)*(.15+1.3*brk)*smoothstep(.05,.3,lt);}
 if(sch>.004){
  float sign_=U_.uGlyph>.5?smoothstep(U_.uGw*2.6,U_.uGw*1.8,s.g.x):0.;
  float a1=dot(U_.uTilt,float2(.90,.44)),a2=dot(U_.uTilt,float2(-.78,.62));
  float st=.5+.5*cos((s.g.y-h11(U_.uSeed+21.))*7.); 
  float wSign=.72+.74*exp(-sq((a1-mix(.56,.36,st))/.45));
  float wField=.22+1.15*exp(-sq((a2-.44+(dom-.5)*.30)/.47));
  wField=min(wField,1.25);
  float wake=mix(wField,wSign,sign_);
  wake=mix(wake,mix(mix(.92,1.02,sign_),wake,.30),sm);
  float k=sch*wake;
  k=mix(k,min(k,.80)+max(k-.80,0.)*.30,(1.-sign_)*(1.-sm));
  float drift=(noise(s.p*2.1+U_.uSeed*5.)-.5)*.9+(dom-.5)*.35;
  float Lk=clamp(.29+.45*k+.03*(1.-sm)*sign_,0.,mix(.80,.74,sign_));
  float3 col=schHue(Lk,drift)*sat(k*2.1);
  col+=schHue(.92,drift)*smoothstep(1.0,1.6,k)*.18*mix(.15,.4,sign_);
  col*=mix(1.,mix(.34,1.,sh),cut*(1.-sm*.7));
  col=mix(col,float3(lum(col)),sign_*step(length(toLab(U_.uEmo>1?PRI(1):PRI(0)).yz),.04));
  {float3 j=toLab(U_.uEmo>1?PRI(1):PRI(0));float hj=gatan(j.z,j.y);if(length(j.yz)>.04&&hj>.75&&hj<1.45){float3 k=toLab(col);k.yz=rot(-.17*sign_)*k.yz;col=fromLab(k);}}
  col=mix(col,dulled(col),sign_);c=c*(1.-.6*sat(k*1.5))+col;}
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=U_.uNight*smoothstep(max(.020,U_.uAA*1.6),.0,e)*rockHue(.70,1.3)*(.015+.19*up*up);
 float inSign=U_.uGlyph>.5?smoothstep(U_.uGw*2.6,U_.uGw*1.8,s.g.x):0.;
 c*=1.+U_.uNight*tiny*.3*(1.-inSign);
 if(U_.uNight*tiny*inSign>0.){float3 k=toLab(c);float f=1.-.052*U_.uNight*tiny*inSign;c=fromLab(k*float3(f,mix(1.,f,.5),mix(1.,f,.5)));}
 return rawCut(c,s);}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 labradorite_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]]) {
  labradorite_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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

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
namespace hot_crack_bake_ns { 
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
void bake(float2 p,float d,float dome,thread Bake& b){
 float e=edgeOf(p,d);float sm=1.-smoothstep(56.,120.,U_.uPx);float tiny=1.-smoothstep(46.,66.,U_.uPx);
 float h=.40*pow(sat(dome),.66)*smoothstep(-.012,.085,e);
 float2 g=glyphAt(p);float calm=smoothstep(U_.uGw*6.5,U_.uGw*2.2,g.x);float2 gb=abs(p-U_.uGbox.xy)/max(U_.uGs,.001);calm*=smoothstep(.99,.72,max(gb.x,gb.y));
 float s,w,at;crack(p,s,w,at);w*=mix(1.,.9,sm);
 float onW=smoothstep(.006,.035,w);
 float4 wc=cells(warpR(p)*13.+U_.uSeed*9.);
 float chip=((wc.w-.5)*.34+(noise(p*29.+U_.uSeed)-.5)*.14)*(1.-sm);
 float u=s/max(w,1e-4)+chip*(1.-smoothstep(.0,.5,abs(s/max(w,1e-4)-.2)));
 float tongue=noise(float2(p.x*5.5+U_.uSeed*3.,5.))+(noise(float2(p.x*19.,U_.uSeed))-.5)*.26;
 float uE=.96-(U_.uSize==0?.34:.62)*smoothstep(.54,.76,tongue)*(1.-.6*sm)*(1.-.75*(U_.uSize==2?exp(-sq((at-U_.uData[28].x)/.16)):0.));
 float open_=step(-1.32,u)*step(u,uE)*step(.006,w);
 float lower=open_*step(u,-.62),upper=open_*step(uE-.24,u)*(1.-lower),bed=open_*(1.-lower)*(1.-upper);
 float ch=crustH(p,dome);h+=ch*(1.-.70*calm)*(1.-.8*bed);
 float lipD=u>0.?max(u-uE,0.):max(-1.32-u,0.);
 bool lit_=w>.006&&lipD<1.3;float ang=0.;float3 between=float3(0);
 if(lit_){
  float s2,w2,a2;float ss=s>0.?1.:-1.;crack(p+float2(.014,0.),s2,w2,a2);float gx=abs(s2)-abs(s);crack(p+float2(0.,.014),s2,w2,a2);float gy=abs(s2)-abs(s);
  float2 dir=-float2(gx,gy)/(length(float2(gx,gy))+1e-5);
  if(open_>0.){float toC=u>.18?-1.:1.;dir*=-toC*ss;}
  ang=gatan(dir.y,dir.x);
  if(open_<.5){float dist=max(abs(s)-w,0.)+.02;for(int i=1+U_.uFrom;i<=3;i++)between[i-1]=.40*pow(sat(dome),.66)+crustH(p+dir*dist*(float(i)/3.)*.9,dome);}}
 h+=(s>0.?.040:.030)*exp(-sq(lipD/.55))*onW*(1.-open_);
 float pits=0.;for(int i=U_.uFrom;i<2;i++){float fr=8.+float(i)*10.;float4 v=voro(warpR(p*1.7)*fr*.62+U_.uSeed+float(i)*7.);float r=(.14+.27*v.z)*step(i==0?.72:.62,v.w);if(r>0.){float k=sat(1.-(v.x+(noise(p*34.+U_.uSeed)-.5)*.16)/r);k=sqrt(sat(1.-sq(1.-k)));float a_=k*(1.-calm)*(1.-sm)*(1.-open_);h-=a_*r/fr*.70;pits=max(pits,a_);}}
 float D=deep()*onW;
 h-=D*chasm(u,uE)*step(.006,w);
 float4 fw=cells(float2(p.x*9.,s*11.)+warpR(p)*2.+U_.uSeed*4.);
 h+=(facet(fw,.04)*.150+(fw.w-.5)*.024)*lower*(1.-.6*sm)*smoothstep(-1.32,-1.12,u)*onW;
 h+=facet(wc,.08)*.035*upper*(1.-.6*sm)*onW;
 h+=((ridge(p*34.+U_.uSeed,2)-.5)*.014+(noise(p*85.+U_.uSeed)-.5)*.006)*(lower+upper)*(1.-sm)*onW;
 float pk=U_.uData[28].x,sdR=U_.uData[28].y;
 float along=U_.uSize==2?exp(-sq((at-pk)/.28)):U_.uSize==1?max(.62,exp(-sq(((sdR<0.?at:1.-at)-.56)/.30))):max(.80,exp(-sq((at-.5)/.34)));
 along=max(along,.55*exp(-sq((at-(pk<.5?.82:.18))/.09)));
 along=sat(along+(noise(float2(at*13.+U_.uSeed,7.))-.5)*.40);
 float c0=(u-.04)/.68+(noise(p*8.+U_.uSeed*4.)-.5)*1.05+(noise(p*21.+U_.uSeed)-.5)*.30;
 float4 pl=cells((p+(float2(noise(p*22.+U_.uSeed),noise(p*22.+U_.uSeed+4.))-.5)*.030)*float2(8.5,12.5)+U_.uSeed*5.);
 float pool=U_.uSize==2?exp(-sq((at-pk)/.15)):0.;
 float cover=sat((U_.uSize==0?.62:.74)+.30*smoothstep(.15,.85,abs(c0))+.24*(1.-along)-.04*pool);
 float isP=step(pl.w,cover)*(1.-sm);
 float joint=.026+.078*along*(1.-smoothstep(.1,.8,abs(c0)))+.026*noise(p*19.+U_.uSeed)+.012*pool;
 float plate=isP*smoothstep(joint,joint+.012,pl.z);
 float grain=fbm(p*30.+U_.uSeed,3);
 float T=mix(.52,.86,along)-.22*smoothstep(.1,1.,abs(c0))+(grain-.5)*.40*(1.-sm)+(noise(p*55.+U_.uSeed)-.5)*.18*(1.-sm);
 float seam=(1.-smoothstep(.18,.70,abs(c0)))*(1.-smoothstep(joint*.40,joint*.85,pl.z));
 float hot=max(seam*(1.-sm),(1.-smoothstep(.05,.11,abs(c0)))*sm);
 T=mix(T,1.02+.17*along+(grain-.5)*.16,hot*smoothstep(.42,.84,along));
 float rope=sin(p.x*95.+noise(p*11.+U_.uSeed)*16.+s*60.);
 float rim=1.-smoothstep(joint+.012,joint+.064,pl.z);
 float skinT=.02+.16*sq(noise(p*24.+U_.uSeed))+.09*smoothstep(.3,1.,rope)*along+rim*(.20+.34*along);
 T=mix(T,min(skinT,T+.04),plate*(1.-step(1.,T)*(1.-smoothstep(joint,joint+.03,pl.z))));
 float4 rf=cells((warpR(p)+(float2(noise(p*17.+U_.uSeed),noise(p*17.+U_.uSeed+2.))-.5)*.06)*3.5+U_.uSeed*13.);
 float raft=step(fract(rf.w*5.1),.34)*(1.-sm);float raftIn=raft*smoothstep(.10,.15,rf.z);
 T=mix(T,min(T,.56),raft*smoothstep(.0,.08,rf.z)*(1.-raftIn));T=mix(T,.06+.18*sq(noise(p*26.+U_.uSeed)),raftIn);
 float ac=abs(u+.06)/.66+(noise(p*9.+U_.uSeed*2.)-.5)*.34;
 T=min(T,mix(1.30,.46,smoothstep(.40,1.10,ac)));
 float sU,wU,aU;crack(p+float2(0.,.040),sU,wU,aU);
 float under=max(smoothstep(uE-.16,uE+.10,sU/max(wU,1e-4)),smoothstep(uE-.22,uE,u));
 T*=1.-(U_.uSize==0?.66:.80)*under*(1.-.55*sm);
 T=mix(T,.18+.94*(1.-smoothstep(.09,.30,abs((u-.02)/.68+(noise(p*7.+U_.uSeed)-.5)*.22)))*(.66+.34*along),sm);
 T*=bed*onW;
 plate=max(plate,raftIn);
 h+=bed*onW*raftIn*(.030+facet(rf,.06)*.10);
 h+=bed*onW*(plate*(.040+facet(pl,.06)*.085+rope*.0030+(fbm(p*50.,2)-.5)*.008)+(1.-plate)*(grain-.5)*.012);
 float4 sl=cells((warpR(p*1.4)+float2(noise(p*15.+U_.uSeed),noise(p*15.+U_.uSeed+9.))*.07)*5.2+U_.uSeed*11.);
 float slabOn=step(fract(sl.w*7.3),(U_.uSize==0?.14:U_.uSize==1?.16:.28)-.14*pool)*(1.-sm)*bed*step(.035,w);
 float slab=slabOn*smoothstep(.085,.105,sl.z);
 float slabRim=slab*(1.-smoothstep(.105,.19,sl.z));
 T*=1.-slabOn*(1.-slab)*.0;
 T=mix(T,(.34+.24*noise(p*40.+U_.uSeed))*along*(1.-.6*under),slabRim*.9);
 T*=1.-slab*(1.-slabRim);
 h+=slab*(D*(.46+.20*fract(sl.w*3.1))+facet(sl,.05)*.16+(ridge(p*30.+U_.uSeed,2)-.5)*.016);
 plate=max(plate,slab);
 float wn=.35+1.25*sq(noise(p*26.+U_.uSeed*5.));
 T+=lower*onW*(1.-.7*sm)*.50*along*exp(-max(-.62-u,0.)/.22)*wn*(1.-.45*smoothstep(.0,.035,fw.z));
 T+=upper*onW*.40*along*smoothstep(uE-.03,uE-.15,u)*wn*(.35+1.1*sq(fract(fw.w*7.7)))*(1.-.7*sm);
 float face_=0.,crust=0.,crys=0.,sock=0.,under3=0.,shad3=0.;float3 crysC=float3(0);float grain2=0.;
 if(U_.uEmo>1){float4 A=U_.uData[25];
  float reach=length((p-A.xy)*float2(1.,1.5));
  float bandL=u>0.?max(u-uE,0.):max(-1.0-u,0.);
  float n2=noise(p*14.+U_.uSeed)*.65+noise(p*36.)*.35;
  float amt=smoothstep(.48,.10,reach)*exp(-bandL/(u>0.?.45:.85))*step(.012,w);
  crust=smoothstep(.0,.07,amt-.62*n2+.02)*(1.-bed)*(1.-slab)*(1.-calm);
  if(crust>0.){float4 v=voro(warpR(p)*24.+U_.uSeed);float knob=sqrt(sat(1.-sq(v.x*1.30)));float4 v2=voro(p*60.+U_.uSeed);
   h+=crust*(.024*knob+.011*sqrt(sat(1.-sq(v2.x*1.3))))*(1.-.4*sm);grain2=mix(sat(knob*.30+v.z*.30+v2.z*.65-.12),.62,sm);}}
 if(U_.uEmo>2){float4 K=U_.uData[26];float best=-1.;float R=K.z*(1.+.14*sm);
  float surfH=.40*pow(sat(dome),.66);float2 tg=float2(cos(K.w),sin(K.w)),nm=float2(-tg.y,tg.x);
  for(int i=U_.uFrom;i<3;i++){float fi=float(i);float ang=K.w+1.5707963+(1.-fi)*.56+(h11(U_.uSeed+fi)-.5)*.46;float2 ax=float2(cos(ang),sin(ang)),ay=float2(-ax.y,ax.x);
   float len=R*(i==1?.76+.30*h11(U_.uSeed+17.):.46+.34*h11(U_.uSeed+fi*3.)),wd=R*(i==1?.185:.135+.025*h11(U_.uSeed+fi*9.))*(1.+.35*sm);
   float2 r=p-(K.xy+tg*(fi-1.)*R*.33-nm*R*.10);float x=dot(r,ax),y=dot(r,ay);
   float tipd=(len-x)*.62-abs(y-wd*.10)*.80;float inside_=min(min(wd-abs(y),x+.03),tipd);
   float2 r2=float2(x,y)-float2(-.030,0.);shad3=max(shad3,smoothstep(-.05,.02,min(min(wd-abs(r2.y),r2.x),(len-r2.x)*.62-abs(r2.y)*.80)));
   if(inside_>0.){
    float e1=-wd*.34,e2=wd*.38;float face=y>e2?1.:y<e1?-1.:0.;
    float zS=wd*.62-max(y-e2,0.)*1.15-max(e1-y,0.)*1.15;
    float zT=wd*.62+(tipd-wd*.42)*1.15;
    float z=min(zS,zT)+x*.22+(i==1?.022:fi*.003);
    if(z>best){best=z;face_=face*(ay.y>0.?1.:-1.);crys=smoothstep(0.,.006,inside_);
     float tipF=step(zT,zS);
     float arris=(1.-smoothstep(.003,.009,min(abs(y-e1),abs(y-e2))))*(1.-tipF)*(1.-sm);
     arris=max(arris,(1.-smoothstep(.002,.007,abs(zS-zT)))*(1.-sm));
     float grow=smoothstep(.50,.66,noise(float2(x*75.+fi*9.,y*9.)))+.8*smoothstep(.60,.76,noise(p*38.+fi*5.))-.7*smoothstep(.62,.80,noise(float2(y*90.,x*9.+fi)));
     float side_=ay.y>0.?1.:-1.;
     crysC=float3(.50+.13*face*side_+tipF*(.10+.08*sign(y)*side_)-grow*.055+arris*.20,x/len,fi);}}}
  float out_=dot(p-K.xy,nm)+R*.10+(noise(p*24.+U_.uSeed)-.5)*.06;
  crys*=smoothstep(.0,.040,out_);
  if(crys>0.){h=mix(h,surfH-D*.62+best,crys);under3=crys*smoothstep(.46,.22,crysC.y+(noise(p*30.+U_.uSeed)-.5)*.34+.07*face_);}
  sock=smoothstep(R*.55,R*.10,length((p-K.xy+nm*R*.10)*float2(1.,1.6)))*(1.-crys);
  h+=sock*.040*smoothstep(.3,.8,noise(p*16.+U_.uSeed))*(1.-.5*sm);
  T*=1.-.60*shad3*(1.-crys);}
 float mt=fbm(p*2.6+U_.uSeed*1.3,4),gr=fbm(p*40.+U_.uSeed,3);
 float3 F=famOf();
 float L0=F.x-.012*smoothstep(.2,.9,dome)+.022*sm;
 float3 a=mixLab(lch(L0+.035,F.y*1.15,F.z),lch(L0-.105,F.y*.82,F.z),smoothstep(.36,.66,mt));
 a*=.66+.68*gr;
 float4 fc=cells(warpR(p)*2.7+U_.uSeed);
 a*=mix(.78+.46*fc.w,1.,sm);
 float4 sp=voro(p*62.+U_.uSeed);a=mix(a,a*.42,step(.68,sp.z)*smoothstep(.45,.22,sp.x)*(1.-sm));
 a=mix(a,a*2.1+.012,step(.90,sp.w)*smoothstep(.34,.13,sp.x)*(1.-sm));
 a=mix(a,tone(DRK(0),.14,1.),pits*.7);
 {float2 c2=p*21.+U_.uSeed;float2 i=floor(c2),ff=fract(c2)-.5;float2 r=h22(i);if(r.x>.86){float2 q=rot(r.y*6.28)*(ff-(h22(i+9.)-.5)*.4);float lath=smoothstep(.34,.20,abs(q.x))*smoothstep(.085,.03,abs(q.y))*(1.-calm*.8)*(1.-sm)*(1.-open_);a=mix(a,lch(.56,F.y*.55,F.z),lath*.6);}}
 float near_=exp(-lipD/.9)*onW*step(.006,w);
 float3 slabC=lch(F.x*.58+.025,F.y*.45,F.z)*(.50+1.0*noise(p*65.+U_.uSeed))*(.55+.9*fract(sl.w*5.7));
 a*=1.-.34*near_*(.5+.5*smoothstep(.35,.65,fbm(p*9.+U_.uSeed*2.,3)));
 float3 brk=lch(F.x*.60+.02,F.y*.28,F.z)*(.45+1.1*noise(p*75.+U_.uSeed))*(.35+1.4*sq(fract(fw.w*5.3)));
 brk=mix(brk,brk*2.6+.01,smoothstep(.035,.0,fw.z)*step(.5,fw.w)*(1.-sm));
 a=mix(a,brk,lower);
 a=mix(a,brk*.55,upper);
 a=mix(a,float3(.022,.016,.015)*(.4+1.5*gr)*(.5+1.0*pl.w),bed);
 a=mix(a,slabC,slab);
 a*=1.-.45*under*bed*(1.-.6*slab);
 float rough=mix(.56,.82,pits);rough=mix(rough,.60,0.);rough=mix(rough,.70+.25*fw.w,lower);rough=mix(rough,.60,bed);
 if(crust>0.){float3 k=toLab(PRI(1));float grey=1.-smoothstep(.015,.04,length(k.yz));
  float3 cc=fromLab(float3(mix(.385,.52,grey)+.12*sm,k.yz*.72))*(.45+.80*grain2);cc*=1.-.5*smoothstep(.34,.12,grain2)*(1.-sm);a=mix(a,cc,crust);rough=mix(rough,.97,crust);T*=1.-.92*crust;}
 if(crys>0.){float3 k=toLab(PRI(2));float grey=1.-smoothstep(.015,.04,length(k.yz));
  float3 cr=fromLab(float3((.50+(crysC.x-.50)*1.5)*mix(.55,1.08,smoothstep(.05,.80,crysC.y))+.04+.10*grey+.08*sm,k.yz*1.05))*(.60+.35*noise(p*24.+crysC.z*9.)+.50*fbm(p*46.+U_.uSeed,3));
  cr*=1.-.45*smoothstep(.62,.80,noise(p*27.+crysC.z*13.));
  a=mix(a,cr,crys);rough=mix(rough,.24+.34*smoothstep(.42,.68,noise(p*33.+U_.uSeed)),crys);T*=1.-crys;
  T-=under3*(.80+.30*along)*(face_>0.?.30:face_<0.?1.:.68)*(.55+.9*noise(p*55.+U_.uSeed));}
 a=mix(a,slabC*.8,sock*.75);
 float power=(.45+.75*along)*(U_.uSize==0?.75:U_.uSize==1?.90:1.);
 float spill=0.;
 if(lit_){
  float fall=exp(-lipD/.55)*(1.-smoothstep(.9,1.3,lipD));
  float occ=1.;
  if(open_<.5)for(int i=1+U_.uFrom;i<=3;i++){float ray=h-.012*(float(i)/3.);occ*=1.-.6*smoothstep(.002,.016,between[i-1]-ray);}
  float wallK=lower>0.?.55+.9*fw.w*fw.w:upper>0.?.75:1.;
  spill=fall*occ*power*wallK*onW*(1.-.75*pits)*(1.-crys*.6);
  if(open_>.5){float far_=max(lower>0.?-.62-u:u-.70,0.);float chips=smoothstep(.35,.75,fract(fw.w*9.7)+.25*noise(p*40.+U_.uSeed));
   spill*=(lower>0.?1.0*exp(-far_/.20):upper>0.?.55*exp(-far_/.16):1.)*(upper+lower>0.?.12+.88*chips:1.);}}
 if(open_<.5&&s>0.)spill*=.12+.55*smoothstep(.10,.45,lipD);
 float ed=9.;for(int i=1+U_.uFrom;i<16;i++){ed=min(ed,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}
 float gw=U_.uGw*1.48*mix(.50,1.,smoothstep(0.,.13,ed))*(.86+.28*noise(float2(g.y*17.,U_.uSeed)));
 gw=mix(gw,U_.uGw*1.40,sm);
 float dd=g.x+(noise(p*48.+U_.uSeed)-.5)*gw*.10*(1.-sm);
 float c=sat(1.-dd/gw);
 h-=gw*.85*min(c*1.5,1.)*(1.-open_);
 spill*=(1.-.90*crust)*(1.-crys)*(1.-.5*slab)*open_;
 a*=1.-.14*calm*(1.-open_);
 if(U_.uGlyph>.5&&open_<.5&&g.x<U_.uGw*3.4)spill=-exp(-max(abs(s)-w,0.)/.50);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=float3(T,spill,ang);}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo hot_crack_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  hot_crack_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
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
namespace hot_crack_light_ns { 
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
float4 ground(float2 p,float d){return groundShadow(p,.11,float3(0),0.);}float4 above(float2 p,float d){return float4(0);}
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
float3 light(Surf s){float sm=1.-smoothstep(56.,120.,U_.uPx);float3 L=keyDir(),N=s.n,V=s.v;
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
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 hot_crack_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]]) {
  hot_crack_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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

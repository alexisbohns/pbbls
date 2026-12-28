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
#define WHITE true
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace starry_opal_bake_ns { 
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
float smallness(){return 1.-smoothstep(48.,110.,U_.uPx);}
float greyness(){return 1.-sat(length(toLab(PRI(0)).yz)*14.);}
float warmness(){float3 k=toLab(PRI(0));return sat(k.z*11.)*sat(1.-abs(k.y)*9.);}   
float side(){return h11(U_.uSeed+5.)>.5?1.:-1.;}
float2 grainOf(float2 p,float sc){float2 x=p*sc,n=floor(x),f=fract(x),best=float2(0.);float md=9.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),q=g+h22(n+g);float d=dot(q-f,q-f);if(d<md){md=d;best=n+q;}}return best/sc;}
float crank(float t,float k){float i=floor(t),f=fract(t);return mix(h11(i*1.7+k),h11((i+1.)*1.7+k),smoothstep(.12,.88,f))-.5;}
float tiny(){return 1.-smoothstep(62.,96.,U_.uPx);}
float4 seamRaw(float2 p){float4 best=float4(9.,0.,0.,0.);
 for(int i=1+U_.uFrom;i<4;i++){if(i>=U_.uDataN)break;float4 V=U_.uData[i];if(V.w<=0.)continue;float fi=float(i),so=U_.uSeed*1.7+fi*13.;
  float t=dot(p,float2(-V.y,V.x)),x=dot(p,V.xy)-V.z;
  x+=crank(t*2.7+so,so)*.085+crank(t*7.3+so,so+3.)*.034+crank(t*17.+so,so+5.)*.013;
  float a=crank(t*3.3+so*2.,so+7.)+.5,b=crank(t*9.+so*3.,so+9.)+.5;
  float w=V.w*(.22+1.35*a*a+.55*b*a)+.25/U_.uPx;w=mix(w,max(w*1.05,V.w*.42)+.62/U_.uPx,tiny());
  float e=abs(x)-w;if(e<best.x)best=float4(e,clamp(x/max(w,.004),-1.,1.),t+fi*3.7,fi);}
 return best;}
float4 veinAt(float2 p){float so=U_.uSeed;
 float2 q=p+(float2(noise(p*9.+so),noise(p*9.+so+5.))-.5)*.030;
 float2 g=mix(q,mix(grainOf(q,24.),grainOf(q,58.),.55),.84);                 
 float4 V=seamRaw(g);
 float4 is=voro(q*10.5+so*2.);float isle=is.y/10.5-.006;
 if(tiny()<.5&&is.z>.70&&V.x<-.004)V.x=max(V.x,isle);
 return V;}
float3 marble(float2 p){float so=U_.uSeed*1.3,a=.55+(h11(so+2.)-.5)*1.3;
 float2 q=rot(a)*p*float2(.60,1.55)+so;
 float2 w=float2(fbm(q*1.1+3.,4),fbm(q*1.1+11.,4))-.47,w2=float2(fbm(q*2.6+w*2.+5.,4),fbm(q*2.6+w*2.+17.,4))-.47;
 q+=w*1.05+w2*.34;
 float f=noise(q*1.05+so*2.)+.22*(noise(q*2.3+so)-.5),f2=noise(q*1.9+so*4.+7.)+.22*(noise(q*4.+so)-.5);
 float d=abs(f-.5),d2=abs(f2-.5),slow=noise(p*1.6+so*5.),wd=mix(.020,.105,slow*slow*1.4);
 float one=exp(-sq(d/wd)),two=exp(-sq(d2/(wd*.50)))*smoothstep(.38,.66,noise(p*1.9+so*7.))*.85;
 if(U_.uSize==0)two*=.4;
 return float3(max(one,two),max(exp(-sq(d/(wd*.30))),two*exp(-sq(d2/(wd*.18)))),slow);}
float2 seamAt(float2 p,float d){float2 q=p/U_.uHalf;float so=U_.uSeed*1.3;
 float rag=(noise(p*13.+so)-.5)*.040+(noise(p*34.+so)-.5)*.020+(noise(p*80.+so)-.5)*.008;
 if(!WHITE){float4 V=veinAt(p);return float2(V.x,sat(-V.x/.05));}
 float2 r=q/max(length(q),1e-3);float slow=noise(r*1.5+so),mid=noise(r*3.6+so*2.);
 float W; float2 n=normalize(float2(side()*.70,-.70));
 W=.012+.150*pow(sat(.5+.5*dot(r,n)+(slow-.5)*.55),2.2)+.055*mid;   
 if(tiny()>0.)W*=1.-.26*tiny();
 float e=W-d+rag;return float2(e,sat(-e/.10));}
float3 hostTint(thread float2& hu,thread float& ch){float3 k=toLab(PRI(0));hu=k.yz/max(length(k.yz),.001);ch=min(length(k.yz),.13)*(1.-greyness());
 if(greyness()>.12&&U_.uEmo>1){float3 k1=toLab(PRI(1));hu=k1.yz/max(length(k1.yz),.001);ch=min(length(k1.yz),.13)*.55;}
 return WHITE?float3(.735,mix(float2(.012,.038),hu*ch*.40,.45)):float3(.775,mix(float2(.010,.030),hu*ch*.40,.55));}
void bake(float2 p,float d,float dome,thread Bake& b){
 float so=U_.uSeed*.173,lod=smoothstep(40.,110.,U_.uPx);
 float n2=noise(p*31.+so),n3=noise(p*78.+so),n4=noise(p*150.+so);
 float4 gB=voro(p*29.+so+float2(n3,n4)*.7),gC=voro(p*58.+so*2.);
 float h=.50*dome+(noise(p*1.35+so)-.5)*.11*smoothstep(0.,.6,dome)+(noise(p*3.1+so*2.)-.5)*.024*dome,hs=h;
 float2 hu;float ch;float3 host=hostTint(hu,ch);
 float2 S=seamAt(p,d);float aa=U_.uAA+.002,in_=smoothstep(aa,-aa,S.x);
 float ba=.35+(h11(U_.uSeed+3.)-.5)*.7;float2 bp=rot(ba)*p;
 float bed=noise(float2(bp.x*1.3,bp.y*11.+fbm(p*2.4+so,3)*4.)+so),fine=noise(float2(bp.x*3.,bp.y*34.+fbm(p*2.4+so,3)*9.)+so);
 if(WHITE){bed=noise(float2(S.x*26.+fbm(p*4.+so,3)*3.,so));fine=noise(float2(S.x*70.+fbm(p*5.+so,3)*6.,so+3.));}
 float m=fbm(p*2.+so*3.,4);
 float2 c2=host.yz*(1.+.9*(.5-bed));
 float3 a=fromLab(float3(host.x+.10*(m-.47)+(WHITE?.17:.085)*(bed-.5)+(WHITE?.10:.045)*(fine-.5)*lod,c2));
 float3 dark=fromLab(float3(host.x-.24,c2*1.5)),pale=fromLab(float3(host.x+.11,c2*.5));
 float spD=step(.80,gB.z)*smoothstep(.38,.16,gB.x+(n3-.5)*.3),spL=step(.78,gB.w)*smoothstep(.36,.14,gB.x+(n4-.5)*.3)*(1.-spD);
 a=mix(a,dark,spD*.30*lod*smoothstep(.35,.65,noise(p*3.+so*4.)));a=mix(a,pale,spL*.60*lod);
 float silt=1.+((gC.z-.5)*.20*step(.4,gC.w)+(n2-.5)*.09+(n3-.5)*.18+(n4-.5)*.16)*lod;a*=silt;
 float gh=((n3-.5)*.0042+(n4-.5)*.0026+(n2-.5)*.0030-spD*.0034+spL*.0024)*lod;
 h+=gh;if(WHITE)h+=(noise(p*17.+so)-.5)*.016*lod+(fine-.5)*.004*lod;
 float4 v3=voro(p*9.+so*5.);float pit=step(.95,v3.z)*smoothstep(.17,.03,v3.x)*lod;h-=pit*.010;a*=1.-pit*.35;
 float rim=smoothstep(WHITE?.030:.060,.0,S.x)*(1.-in_);
 a=mix(a,fromLab(float3(WHITE?.46:.40,mix(float2(.032,.045),hu*ch*.6,.35))),rim*(WHITE?1.:.72)*mix(.40,.85,smoothstep(.35,.65,noise(p*13.+so))));
 float stand=WHITE?.034*smoothstep(-.004,.040,S.x)*(.7+.6*noise(p*7.+so)):-.012*smoothstep(0.,.05,S.x);
 h=mix(h,hs,in_)+stand;
 b.rough=mix(.90,.16,in_);
 float2 gl=signAt(p);
 float w=U_.uGw*mix(1.42,1.40,lod),bite=(noise(p*44.+so)-.5)*(WHITE?.10:.06)*lod-smoothstep(.74,.92,noise(p*22.+so*3.))*(in_>.5?.20:.05)*lod;
 float u=gl.x/w+bite,ga=U_.uAA/w;
 float cut=smoothstep(1.+ga,1.-ga,u),depth=smoothstep(1.,WHITE?.60:.30,u);
 float floor_=smoothstep(.76,.60,u+(n2-.5)*.18);                       
 h-=w*(WHITE?1.05:1.30)*depth;h+=cut*((n3-.5)*.006+(n2-.5)*.008)*lod*.18;
 float3 bed_=fromLab(float3(.215,hu*min(ch,.045)))*(.85+.3*noise(p*24.+so*2.));
 float3 wall=mix(a*.80,fromLab(float3(.80,hu*.026+float2(.004,.012)))*(.86+.28*n3),in_);
 a=mix(a,mix(wall,bed_,floor_),cut);
 if(U_.uPx<70.)a=mix(a,bed_*mix(.80,1.,lod),smoothstep(1.,.55,u)*(1.-lod));
 b.rough=mix(b.rough,mix(.6,.50,floor_),cut);
 b.h=h;b.albedo=a;b.m=float3(in_*(1.-cut),S.y,cut);}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo starry_opal_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  starry_opal_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
#undef PI
#undef U24
#undef PRI
#undef SEC
#undef LIT
#undef SHA
#undef DRK
#undef FAMP
#undef WHITE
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
#define WHITE true
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace starry_opal_light_ns { 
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
float edgeOf(float2 p,float d){return d;}
float smallness(){return 1.-smoothstep(48.,110.,U_.uPx);}
float greyness(){return 1.-sat(length(toLab(PRI(0)).yz)*14.);}
float warmness(){float3 k=toLab(PRI(0));return sat(k.z*11.)*sat(1.-abs(k.y)*9.);}   
float side(){return h11(U_.uSeed+5.)>.5?1.:-1.;}
float2 grainOf(float2 p,float sc){float2 x=p*sc,n=floor(x),f=fract(x),best=float2(0.);float md=9.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),q=g+h22(n+g);float d=dot(q-f,q-f);if(d<md){md=d;best=n+q;}}return best/sc;}
float crank(float t,float k){float i=floor(t),f=fract(t);return mix(h11(i*1.7+k),h11((i+1.)*1.7+k),smoothstep(.12,.88,f))-.5;}
float tiny(){return 1.-smoothstep(62.,96.,U_.uPx);}
float4 seamRaw(float2 p){float4 best=float4(9.,0.,0.,0.);
 for(int i=1+U_.uFrom;i<4;i++){if(i>=U_.uDataN)break;float4 V=U_.uData[i];if(V.w<=0.)continue;float fi=float(i),so=U_.uSeed*1.7+fi*13.;
  float t=dot(p,float2(-V.y,V.x)),x=dot(p,V.xy)-V.z;
  x+=crank(t*2.7+so,so)*.085+crank(t*7.3+so,so+3.)*.034+crank(t*17.+so,so+5.)*.013;
  float a=crank(t*3.3+so*2.,so+7.)+.5,b=crank(t*9.+so*3.,so+9.)+.5;
  float w=V.w*(.22+1.35*a*a+.55*b*a)+.25/U_.uPx;w=mix(w,max(w*1.05,V.w*.42)+.62/U_.uPx,tiny());
  float e=abs(x)-w;if(e<best.x)best=float4(e,clamp(x/max(w,.004),-1.,1.),t+fi*3.7,fi);}
 return best;}
float4 veinAt(float2 p){float so=U_.uSeed;
 float2 q=p+(float2(noise(p*9.+so),noise(p*9.+so+5.))-.5)*.030;
 float2 g=mix(q,mix(grainOf(q,24.),grainOf(q,58.),.55),.84);                 
 float4 V=seamRaw(g);
 float4 is=voro(q*10.5+so*2.);float isle=is.y/10.5-.006;
 if(tiny()<.5&&is.z>.70&&V.x<-.004)V.x=max(V.x,isle);
 return V;}
float3 marble(float2 p){float so=U_.uSeed*1.3,a=.55+(h11(so+2.)-.5)*1.3;
 float2 q=rot(a)*p*float2(.60,1.55)+so;
 float2 w=float2(fbm(q*1.1+3.,4),fbm(q*1.1+11.,4))-.47,w2=float2(fbm(q*2.6+w*2.+5.,4),fbm(q*2.6+w*2.+17.,4))-.47;
 q+=w*1.05+w2*.34;
 float f=noise(q*1.05+so*2.)+.22*(noise(q*2.3+so)-.5),f2=noise(q*1.9+so*4.+7.)+.22*(noise(q*4.+so)-.5);
 float d=abs(f-.5),d2=abs(f2-.5),slow=noise(p*1.6+so*5.),wd=mix(.020,.105,slow*slow*1.4);
 float one=exp(-sq(d/wd)),two=exp(-sq(d2/(wd*.50)))*smoothstep(.38,.66,noise(p*1.9+so*7.))*.85;
 if(U_.uSize==0)two*=.4;
 return float3(max(one,two),max(exp(-sq(d/(wd*.30))),two*exp(-sq(d2/(wd*.18)))),slow);}
float2 seamAt(float2 p,float d){float2 q=p/U_.uHalf;float so=U_.uSeed*1.3;
 float rag=(noise(p*13.+so)-.5)*.040+(noise(p*34.+so)-.5)*.020+(noise(p*80.+so)-.5)*.008;
 if(!WHITE){float4 V=veinAt(p);return float2(V.x,sat(-V.x/.05));}
 float2 r=q/max(length(q),1e-3);float slow=noise(r*1.5+so),mid=noise(r*3.6+so*2.);
 float W; float2 n=normalize(float2(side()*.70,-.70));
 W=.012+.150*pow(sat(.5+.5*dot(r,n)+(slow-.5)*.55),2.2)+.055*mid;   
 if(tiny()>0.)W*=1.-.26*tiny();
 float e=W-d+rag;return float2(e,sat(-e/.10));}
float3 hostTint(thread float2& hu,thread float& ch){float3 k=toLab(PRI(0));hu=k.yz/max(length(k.yz),.001);ch=min(length(k.yz),.13)*(1.-greyness());
 if(greyness()>.12&&U_.uEmo>1){float3 k1=toLab(PRI(1));hu=k1.yz/max(length(k1.yz),.001);ch=min(length(k1.yz),.13)*.55;}
 return WHITE?float3(.735,mix(float2(.012,.038),hu*ch*.40,.45)):float3(.775,mix(float2(.010,.030),hu*ch*.40,.55));}
float4 ground(float2 p,float d){if(d>U_.uAA*2.)return float4(0);return groundShadow(p,.12,float3(0),0.);}float4 above(float2 p,float d){return float4(0);}
float3 opal(Surf s,float deep,float sh){
 float2 p=s.p;float3 N=s.n;float2 par=p-N.xy*.05+U_.uTilt*.016;float big=smoothstep(60.,130.,U_.uPx),g=greyness();
 float a0=-.6+(h11(U_.uSeed)-.5)*1.2;float2 w=par+(float2(fbm(par*3.+U_.uSeed,3),fbm(par*3.+U_.uSeed+7.,3))-.47)*.22;
 w+=((float2(noise(p*62.+U_.uSeed),noise(p*62.+U_.uSeed+4.))-.5)*.030+(float2(noise(p*140.+U_.uSeed),noise(p*140.+U_.uSeed+4.))-.5)*.016)*big;
 float2 r=rot(a0)*w;float4 v=voro(r*float2(20.,36.)*mix(.60,1.,big)+U_.uSeed),v2=voro(r*float2(46.,58.)+U_.uSeed*2.);
 float field=fbm(w*2.3+U_.uSeed*3.,3),pack=fbm(r*float2(3.2,5.6)+U_.uSeed*1.7,4);
 float ang=clamp((field-.47)*5.2+(v.z-.5)*.55+dot(U_.uTilt,float2(.8,.6))*.55,-1.05,.95);
 float3 base=PRI(0);if(U_.uEmo>1&&fbm(w*2.8+U_.uSeed*6.,3)+(v.w-.5)*.12>(WHITE?.47:.40))base=PRI(1);
 float3 k0=toLab(PRI(0)),k=toLab(base);float h0=gatan(k.z,k.y);float2 hu=k0.yz/max(length(k0.yz),.001);
 float cg=mix(1.,.45,1.-sat(length(k.yz)*14.));
 float wake=.5+.5*cos(v.w*6.283+field*9.+dot(U_.uTilt,float2(cos(v.z*6.283),sin(v.z*6.283)))*3.6);
 float gr=mix(.42+.62*v2.z+.55*noise(p*170.+U_.uSeed),1.,1.-big),lu=(.34+.66*wake*wake)*gr,gr1=.90+.20*noise(p*120.+U_.uSeed);
 float3 col=fromLab(float3(mix(WHITE?.40:.50,WHITE?.82:.86,lu),mix(.115,.150,wake)*cg*float2(cos(h0+ang),sin(h0+ang))));
 float milk=fbm(p*float2(2.2,3.4)+U_.uSeed*4.,4);
 float3 gel=WHITE?fromLab(float3(.86+.16*(milk-.45),hu*.020+float2(.002,.006))):fromLab(float3(.47+.26*(milk-.45),hu*.030+float2(-.008,-.020)));
 if(WHITE)gel=mix(fromLab(float3(.62+.14*noise(float2(deep*9.+fbm(p*5.+U_.uSeed,2)*2.,U_.uSeed)),hu*.018+float2(-.004,-.010))),gel,smoothstep(.0,.62,deep));
 float cover=WHITE?smoothstep(.40,.62,pack+(v.z-.5)*.30)*(.55+.45*noise(p*90.+U_.uSeed))*smoothstep(.10,.55,deep):smoothstep(.34,.52,pack+(v.z-.5)*.26)*smoothstep(.0,.34,deep);
 if(WHITE){float f=length((p-U_.uGbox.xy)/(U_.uGbox.zw+.10));cover*=1.-.62*U_.uGlyph*(1.-smoothstep(.55,1.10,f));}
 if(WHITE){float3 M=marble(p-N.xy*.04+U_.uTilt*.010+(float2(noise(p*85.+U_.uSeed),noise(p*85.+U_.uSeed+4.))-.5)*.007*big)*smoothstep(.0,.34,deep);
  if(U_.uSize==0)M*=.55;                                                                
  float calm=mix(1.,smoothstep(U_.uGw*1.3,U_.uGw*5.,signAt(p).x),U_.uGlyph);                 
  M.xy*=mix(.30,1.,calm);
  float turn=dot(U_.uTilt,float2(.80,-.60))*1.25+(fbm(p*1.5+U_.uSeed*2.3,3)-.47)*2.1+(v.z-.5)*.45,k_=smoothstep(-.75,.85,turn);
  float grain=(v.z-.5)*.20+(pack-.47)*.55,loose=cover*mix(1.,.46,k_*k_)*(1.-.55*M.x*k_*k_);
  float full=smoothstep(.34,.66,M.x+grain);
  cover=max(loose,full*mix(.22,1.,k_)*(.62+.38*noise(p*90.+U_.uSeed))*smoothstep(.10,.50,deep));
  float2 hv=float2(cos(h0+ang*.8),sin(h0+ang*.8));
  gel=mix(gel,fromLab(float3(.79,mix(.014,.060,cg)*hv)),smoothstep(.05,.75,M.x)*mix(.22,.84,k_));                      
  gel=mix(gel,fromLab(float3(.60+.08*(gr1-1.),mix(.02,.105,cg)*hv)),M.y*mix(.42,.84,k_)*(1.-tiny()));                              
  col=mix(col,fromLab(float3(mix(.36,.76,lu),.140*cg*float2(cos(h0+ang),sin(h0+ang)))),M.y*.6*k_);}
 if(!WHITE){float y=tiny();cover=mix(cover,.55+.45*cover,y);col=mix(col,fromLab(float3(mix(.56,.80,lu),.150*cg*float2(cos(h0+ang),sin(h0+ang)))),y*.8);}
 float fire=0.;
 if(WHITE&&tiny()>0.){float y=tiny();
  float2 fl=rot(a0)*(p+(float2(fbm(p*2.6+U_.uSeed,3),fbm(p*2.6+U_.uSeed+7.,3))-.47)*.55);
  float calm=mix(1.,smoothstep(U_.uGw*1.2,U_.uGw*6.5,signAt(p).x),U_.uGlyph);                 
  float run_=1.-abs(noise(fl*float2(1.15,2.5)+U_.uSeed*2.6)+.30*(noise(fl*float2(2.6,5.4)+U_.uSeed)-.5)-.5)*2.;
  float spots=run_+(calm-1.)*.42+(v.z-.5)*.07;
  fire=smoothstep(.735,.80,spots)*smoothstep(.02,.22,deep)*y;
  gel=mix(gel,fromLab(float3(.80,.060*cg*float2(cos(h0+ang),sin(h0+ang)))),smoothstep(.52,.80,spots)*y*.75);   
  float h=h0+clamp((field-.47)*6.0+(v.z-.5)*.30+dot(U_.uTilt,float2(.8,.6))*.55,-1.15,1.05);
  float3 gem=fromLab(float3(mix(.67,.86,wake),mix(.142,.118,wake)*cg*float2(cos(h),sin(h))));
  col=mix(col,gem,y);cover=mix(cover*mix(1.,.45,y),.90,fire);}
 float nl=max(dot(N,keyDir()),0.),dif=WHITE?.74+.36*nl:.62+.55*nl;dif*=mix(.52,1.,sh);
  float3 c=mix(gel*dif,col*(.62+.42*dif),cover*(WHITE?mix(.80,.96,fire):.94));
 c+=col*cover*pow(wake,WHITE?5.:3.)*gr*(WHITE?.40:.55)*mix(.6,1.,sh);
 if(fire>0.)c+=(col*.35+.27)*fire*smoothstep(.90,1.,wake)*smoothstep(.35,.65,v.z);                 
 c=mix(c,fromLab(float3(.80,hu*.02))*dif,smoothstep(.60,.78,milk)*.30);
 return c;}
float3 inlay(float3 c,Surf s,float cut,float sh){
 float2 p=s.p;float big=smoothstep(56.,120.,U_.uPx),w=U_.uGw*1.40,u=s.g.x/w,fl=smoothstep(.80,.56,u)*cut;if(fl<.01)return c;
 float2 q=p+(float2(fbm(p*4.+U_.uSeed,3),fbm(p*4.+U_.uSeed+7.,3))-.47)*.22+(float2(noise(p*70.+U_.uSeed),noise(p*70.+U_.uSeed+4.))-.5)*.022*big;
 float4 g=voro(rot(.6)*q*float2(24.,40.)+U_.uSeed);
 float n1=noise(q*7.5+U_.uSeed*2.)+(g.z-.5)*.10,pick=fbm(p*2.6+U_.uSeed*4.,3)+(g.w-.5)*.05;
 float v1=smoothstep(mix(.62,.46,big),mix(.10,.16,big),abs(n1-.5)*2.);
 float3 A=toLab(PRI(0)),B=toLab(U_.uEmo>1?PRI(1):PRI(0));
 float ha=gatan(A.z,A.y)+(U_.uEmo>1?(g.z-.5)*.5:(pick-.47)*3.4),hb=U_.uEmo>1?gatan(B.z,B.y)+(g.z-.5)*.5:ha;
 float ca=mix(.045,.140,sat(length(A.yz)*14.)),cb=mix(.045,.140,sat(length(B.yz)*14.));
 float wake=.5+.5*cos(g.w*6.283+dot(U_.uTilt,float2(cos(g.z*6.283),sin(g.z*6.283)))*3.6),Lv=mix(.44,.74,wake)*mix(.62,1.,big)*(1.+.22*(noise(p*170.+U_.uSeed)-.5)*big);
 float3 a=fromLab(float3(Lv,ca*float2(cos(ha),sin(ha)))),b=fromLab(float3(Lv,cb*float2(cos(hb),sin(hb))));
 float3 vein=mix(a,b,smoothstep(.44,.52,pick));
 float lit=mix(.45,1.,sh),y=tiny();
 if(y>0.){float st=noise(p*5.2+U_.uSeed*2.),hp=(st-.5)*1.5,sd=smoothstep(.42,.58,noise(p*3.6+U_.uSeed*5.));
  float h1=gatan(A.z,A.y)+(U_.uEmo>1?hp*.4:hp),h2=U_.uEmo>1?gatan(B.z,B.y)+hp*.4:h1;
  float3 s1=fromLab(float3(WHITE?.43:.47,ca*1.12*float2(cos(h1),sin(h1)))),s2=fromLab(float3(U_.uEmo>1?.47:.40,cb*1.12*float2(cos(h2),sin(h2))));
  vein=mix(vein,mix(s1,s2,sd),y);lit=mix(lit,1.,y*.7);v1=mix(v1,1.,y);fl=mix(fl,smoothstep(1.05,.62,u)*cut,y);}
 c=mix(c,vein*lit,fl*v1*mix(mix(.62,.92,y),.92,big));
 float3 R=reflect(-s.v,s.n);c+=env(R,.34)*fres(s.n.z,.045)*.45*fl*sh;
 c+=float3(1.,.97,.92)*pow(max(dot(s.n,normalize(keyDir()+s.v)),0.),120.)*.16*fl*sh;
 return c;}
float3 light(Surf s){
 Pbr q=pbrDefaults();q.envGain=.55;q.f0=.032;float in_=sat(s.m.x),cut=sat(s.m.z);
 float3 L=keyDir();float sh=reliefShadow(s.p,s.h,L,.10,2.2);
 float3 c=pbr(s,q)*mix(1.,.93,sq(1.-s.dome));
 c*=1.+cut*clamp(dot(s.n.xy,normalize(L.xy))*.95,-.60,.42);
 c*=mix(1.,.62+.38*sh,cut);
 if(in_>.001){float3 o=opal(s,s.m.y,sh);float3 R=reflect(-s.v,s.n);
  o+=env(R,WHITE?.30:.14)*fres(s.n.z,.05)*.75*mix(.3,1.,sh);
  o+=float3(1.,.96,.90)*pow(max(dot(s.n,normalize(L+s.v)),0.),160.)*.55*sh;
  o*=mix(.72,1.,smoothstep(0.,.14,s.d));o*=mix(1.,.86,U_.uNight);
  c=mix(c,o,in_);}
 c=inlay(c,s,cut,sh);
 float w=U_.uGw*1.40,u=s.g.x/w,far=smoothstep(.0,.6,-wallFace(s.p,s.g.x,normalize(L.xy)));
 if(U_.uGlyph>.5)c+=float3(1.,.97,.92)*far*smoothstep(.96,1.04,u)*(1.-smoothstep(1.06,1.24,u))*mix(.10,.20,smoothstep(.35,.65,noise(s.p*31.+U_.uSeed)));
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 starry_opal_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]]) {
  starry_opal_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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
#undef WHITE
#undef SAMPLE
#undef NEAREST
#undef FETCH

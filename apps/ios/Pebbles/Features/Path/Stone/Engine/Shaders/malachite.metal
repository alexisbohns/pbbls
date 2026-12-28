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
namespace malachite_bake_ns { constant float3 MAL[7]={float3(0,0,.02),float3(345,.150,0),float3(27,.155,-.035),float3(305,.135,0),float3(65,.012,.015),float3(264,.105,-.01),float3(158,.115,0)};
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
float chipD(float2 p){float m=9.;for(int i=29+U_.uFrom;i<32;i++){float4 C=U_.uData[i];m=min(m,length(p-C.xy)-C.z+(noise(p*11.+C.w)-.5)*.040+(noise(p*34.+C.w)-.5)*.013);}return m;}
float edgeOf(float2 p,float d){d-=.011*noise(p*7.+U_.uSeed)+.006*noise(p*23.+U_.uSeed)+.030*smoothstep(.70,.90,noise(p*3.3+U_.uSeed*3.));return min(d,chipD(p));}
float muted(){return U_.uPol==0?.42:1.;}
float ringGain(int f,int f0){return U_.uPol==0&&f!=f0?1.9:1.;}
float3 mal(int f,float L,float ch){
 float3 m=MAL[f];if(f==0)m.xy=float2(L<.45?50.:L>.82?86.:L>.64?74.:64.,L>.82?.085:L<.40?.11:.152); 
 float a=m.x*.0174533;return fromLab(float3(clamp(L+m.z,0.,.97),float2(cos(a),sin(a))*m.y*ch*muted()));}
float4 druse(float2 x){float2 n=floor(x),f=fract(x),mr=float2(0),mg=float2(0);float a=8.,b2=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<a){b2=a;a=d;mr=r;mg=g;}else b2=min(b2,d);}
 return float4(-mr,sqrt(b2)-sqrt(a),h21(n+mg+31.));}
float2 warpP(float2 p){return p+(float2(noise(p*3.1+U_.uSeed),noise(p*3.1+U_.uSeed+17.))-.5)*.075+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+5.))-.5)*.018;}
float3 bedTone(float k,int f,int f0,float ev,float third,float ws,float R,float w,float2 dir,float nearSign,float small,float mid){
 float hk=h11(k*3.71+ws+9.),hk2=h11(k*5.3+ws+4.);
 float L=ev>.5?mix(.26,.40,hk):mix(.62,.80,hk);
 if(f==0)L=ev>.5?mix(.34,.60,hk):mix(.74,.92,hk*hk);
 if(f!=f0)L=ev>.5?.40:.66+.10*hk;
 if(third>.5)L=mix(.46,.70,hk);
 L+=(ev>.5?-.03:.04)*small;
 float3 c=mal(f,L,(third>.5?.90:ev>.5?1.0:.90)*ringGain(f,f0));
 float wl=(.012+.075*sq(noise(dir*4.+k*5.+ws)))*step(.42,hk2)/max(w*R,.03)*.8;
 return mix(c,mal(f,mix(.90,.76,nearSign),.34),sat(wl*.8)*.4*(1.-mid));}
float signDist(float2 p){float m=glyphAt(p).x;for(int i=U_.uFrom;i<21;i++){float4 G=U_.uData[8+i];m=min(m,min(length(p-G.xy),length(p-G.zw)));}return m;}
float crackD(float2 p){float2 n=U_.uData[6].yz;float a=dot(p,float2(-n.y,n.x));return dot(p,n)-U_.uData[6].w+(noise(float2(a*3.7,U_.uSeed+2.))-.5)*.17+(noise(float2(a*16.,U_.uSeed+8.))-.5)*.040;}
float crackFade(float2 p){float2 n=U_.uData[6].yz;float a=dot(p,float2(-n.y,n.x))*(h11(U_.uSeed+4.)<.5?-1.:1.);return smoothstep(-.52,.12,a);}
float2 faultP(float2 p){float2 n=U_.uData[6].yz;return p+float2(-n.y,n.x)*.025*crackFade(p)*step(0.,crackD(p));}
float eyeField(float2 p,thread int& id,thread float& own,thread float& s2){
 float2 w=warpP(p);float s=1e3;s2=1e3;id=0;int n=int(U_.uData[0].x+.5);
 for(int i=U_.uFrom;i<5;i++){if(i>=n)break;float4 E=U_.uData[1+i];float2 q=w-E.xy;float l=length(q);float2 dir=q/max(l,1e-4);
  float lob=noise(dir*1.7+E.w)-.5;float lob2=pow(abs(sin(gatan(dir.y,dir.x)*(2.+floor(gmod(E.w,3.)))+E.w+noise(dir*2.3+E.w)*3.)),.6)-.65;
  float v=l/E.z*(1.-.22*lob-.075*lob2);
  if(v<s){s2=s;s=v;id=i;}else s2=min(s2,v);}
 own=s;return s;}
void bake(float2 p,float d,float dome,thread Bake& b){
 float px=2./max(U_.uPx,1.);float big=smoothstep(60.,170.,U_.uPx),mid=smoothstep(40.,90.,U_.uPx);float tiny=1.-smoothstep(56.,100.,U_.uPx);
 int f0=int(U_.uData[0].y+.5),f1=int(U_.uData[0].z+.5),f2=int(U_.uData[0].w+.5);
 float s2,own;int id;float fd=crackD(p);float2 pf=faultP(p);float sm=eyeField(pf,id,own,s2);float s=own;
 float4 E=U_.uData[1+id];float R=E.z,ws=E.w;float2 rel=warpP(pf)-E.xy;float rr=length(rel);float2 dir=rel/max(rr,1e-4);float ang=gatan(dir.y,dir.x);
 float gd=signDist(p);float nearSign=1.-smoothstep(.09,.19,gd);
 float x=s+(noise(dir*5.+s*2.+ws)-.5)*.07+(noise(p*19.+ws)-.5)*.018*big;
 float sharp=smoothstep(.56,.72,noise(dir*2.6+ws+s*1.3));
 x+=sharp*(1.-smoothstep(1.02,1.3,s))*(pow(abs(sin(ang*(R*26.)+noise(dir*4.+ws)*5.)),.45)-.65)*.055*mid;
 x+=smoothstep(.17,.06,gd)*.6; 
 float K=U_.uPx<110.?17.:40.;
 float fib=noise3(float3(dir*K+ws,rr*4.5));float fib2=noise3(float3(dir*K*2.3+ws*2.,rr*9.));
 float needle=smoothstep(.34,.70,fib*.65+fib2*.35);
 float NW=floor(9.+R*14.);float wc=(ang/6.2831853+.5)*NW+(noise3(float3(dir*4.+ws,rr*2.))-.5)*1.3+(fib-.5)*.9;
 float phase=h11(gmod(floor(wc),NW)*3.17+ws);
 float wshade=h11(gmod(floor(wc),NW)*7.9+ws+2.);
 float nb=6.5;float small=1.-smoothstep(40.,100.,U_.uPx);
 float wmin=(1.-smoothstep(80.,170.,U_.uPx))*.7*px/max(R,.2);
 float lo=0.,w=1.;float k=0.;
 float gk=0.,g0=0.;
 float pk=0.,plo=0.,pw=1.;bool found=false;float4 acc=float4(0);
 bool third_eye=U_.uEmo>2&&id==int(U_.uData[6].x+.5);float reach=.80+(noise(dir*2.2+ws+7.)-.5)*.30;
 for(int i=U_.uFrom;i<12;i++){k=float(i);float hh=h11(k*7.13+ws+1.);w=(.34+1.75*hh*hh)/nb;
  if(gmod(k-gk,2.)>.5&&lo-g0>=wmin){if(found)break;gk=k;g0=lo;acc=float4(0);}
  if(wmin>0.){ 
   float a0=clamp(lo,.30,1.),a1=clamp(i==11?1.:lo+w,.30,1.);
   float ev=1.-gmod(k+float(id),2.);int fb=(ev<.5&&U_.uEmo>1)?f1:f0;
   float cut_=third_eye&&gmod(k,2.)<.5?clamp(reach,a0,a1):a0;
   float A3=cut_*cut_-a0*a0,A=a1*a1-cut_*cut_;
   if(A3>0.)acc+=float4(toLab(bedTone(k,f2,f0,ev,1.,ws,R,w,dir,nearSign,small,mid)),1.)*A3;
   if(A>0.)acc+=float4(toLab(bedTone(k,fb,f0,ev,0.,ws,R,w,dir,nearSign,small,mid)),1.)*A;}
  if(!found&&(x<lo+w||i==11)){found=true;pk=k;plo=lo;pw=w;if(wmin<=0.)break;}
  lo+=w;}
 float fineK=pk;k=gk;lo=plo;w=pw;
 float t=sat((x-lo)/w);float hk=h11(k*3.71+ws+9.),hk2=h11(k*5.3+ws+4.);
 float even_=1.-gmod(k+float(id),2.);
 float calm=smoothstep(.995,1.008,x);
 int f=(even_<.5&&U_.uEmo>1)?f1:f0;float honey=f0==0?1.:0.;
 float third=0.;
 if(U_.uEmo>2&&id==int(U_.uData[6].x+.5)&&gmod(k,2.)<.5){float reach=.80+(noise(dir*2.2+ws+7.)-.5)*.30;if(own<reach){f=f2;third=1.;}}
 float L=even_>.5?mix(.26,.40,hk):mix(.62,.80,hk);
 if(f==0)L=even_>.5?mix(.34,.60,hk):mix(.74,.92,hk*hk);
 if(f!=f0)L=even_>.5?.40:.66+.10*hk;
 if(third>.5)L=mix(.46,.70,hk);
 L+=(even_>.5?-.03:.04)*small;
 float3 col=mal(f,L,(third>.5?.90:even_>.5?1.0:.90)*ringGain(f,f0));
 if(wmin>0.&&acc.a>1e-4)col=mix(col,fromLab(acc.rgb/acc.a-float3(f0==4?.008:.028,0.,0.)),smoothstep(0.,.02,wmin));
 col*=mix(1.,mix(.80,1.20,even_>.5?t:1.-t),mid);
 float lam=noise(float2(x*R*75.+noise(dir*6.+ws)*1.6,ws+3.));
 col=mix(col,mal(f,L+.17,.72),smoothstep(.60,.82,lam)*.65*big);
 col=mix(col,mal(f,L-.17,1.05),smoothstep(.40,.20,lam)*.6*big);
 float here=smoothstep(.36,.62,noise(dir*3.4+k*2.7+ws));
 float wl=(.012+.075*sq(noise(dir*4.+k*5.+ws)))*step(.42,hk2)/max(w*R,.03)*.8;
 float lip=(1.-smoothstep(wl*.55,wl+.02,t+(noise(p*40.)-.5)*.12*big))*mid*step(.001,wl)*(.25+.75*here);
 col=mix(col,mal(f,mix(.90,.76,nearSign),.34)*(.85+.3*noise(p*55.)),lip*.9);
 float hair=(1.-smoothstep(0.,max(.06,px/max(w*R,.03)*.6),abs(t-wl-.07)))*smoothstep(.42,.68,noise(dir*5.+k*9.+ws));
 col=mix(col,mal(f,.18,.8),hair*.7*big);
 float nk=1.;
 col*=1.+((.72+.52*needle)-1.)*nk*mid*(1.-.6*lip)*(1.-.35*tiny)*(1.-.45*honey*calm);
 float nl1=floor(3.+R*7.);
 float sc1=pow(abs(sin(ang*nl1*.5+noise(dir*2.+ws+2.)*3.4)),.55)-.68;
 float sc2=pow(abs(sin(ang*nl1*1.7+noise(dir*3.3+ws+5.)*5.)),.6)-.65;
 float y=max(rr-R*(1.+.22*(noise(dir*1.7+ws)-.5))+(noise(pf*2.3+ws)-.5)*.11,0.);
 float quiet=smoothstep(.07,.17,gd);
 float yf=max(y-(.075*sc1+.022*sc2*smoothstep(.4,.65,noise(dir*1.9+ws+y*3.)))*quiet*smoothstep(.0,.08,y),0.);
 float yy=yf*8.2+(noise(float2(yf*6.5,ws+6.))-.5)*4.2+(noise(dir*2.5+ws+4.)-.5)*.7; 
 float fk=floor(yy),ft=fract(yy);
 float edge_=smoothstep(.93,1.,ft);
 float lv=mix(h11(fk*4.7+ws)-.5,h11((fk+1.)*4.7+ws)-.5,edge_);
 float bandL=lv*(f0==4?1.25:1.);
 float cloud=fbm(pf*3.1+U_.uSeed*2.,4)-.5;
 float fL=.475+bandL*.21*quiet*(.3+.7*mid)+(wshade-.5)*.055+cloud*.16+(noise(p*9.+U_.uSeed*3.)-.5)*.05;
 if(f0==0)fL=.665+bandL*.25*quiet*(.35+.65*mid)+(wshade-.5)*.05+cloud*.17+(noise(p*9.+U_.uSeed*3.)-.5)*.06;
 float ff=noise3(float3(dir*K*2.4+ws*3.,rr*3.)),ff2=noise3(float3(dir*K*3.9+ws,rr*5.));
 float fine=smoothstep(.34,.70,ff*.6+ff2*.4);
 float3 field=mal(f0,fL,1.04);
 field=mix(field,mal(f0,fL+.11,.86),smoothstep(.55,.95,fine)*mix(.34,.20,honey)*mid);
 field=mix(field,mal(f0,fL-.11,1.0),smoothstep(.45,.10,fine)*mix(.38,.16,honey)*mid);
 float tl_=noise(float2(yy*7.+noise(dir*5.+ws)*1.2,ws+11.));
 float pack=step(.5,h11(fk*2.9+ws+5.))*quiet;
 field=mix(field,mal(f0,fL-.15,1.08),smoothstep(.40,.28,tl_)*.62*pack*big);
 field=mix(field,mal(f0,fL+.14,.8),smoothstep(.62,.74,tl_)*.5*pack*big);
 float lw=max(.035+.11*sq(noise(dir*3.+fk*3.1+ws)),px*5.);
 float run=smoothstep(.30,.52,noise(dir*3.7+fk*1.9+ws+y*4.));
 float chalk=(1.-smoothstep(lw*.6,lw,ft+(noise(p*44.)-.5)*.07))*step(mix(.52,.30,honey),h11(fk*9.1+ws))*run*quiet*mid;
 float dk=(1.-smoothstep(lw*.5,lw*.95,abs(ft-.90+(noise(p*51.)-.5)*.06)))*step(mix(.55,.35,honey),h11(fk*6.3+ws+1.))*run*quiet*mid;
 field=mix(field,mal(f0,mix(.80,.96,honey),.45),chalk*.85);
 field=mix(field,mal(f0,mix(.22,.34,honey),1.05),dk*mix(.7,.92,honey));
 col=mix(col,field,calm);
 float sut=(1.-smoothstep(0.,.045,s2-sm+(fib2-.5)*.05))*step(1.5,U_.uData[0].x)*calm*big*(1.-nearSign);
 col=mix(col,mal(f0,.24,.9),sut*mix(.8,.45,calm));
 float ow=(1.-mid)*.5*px/max(R,.2);float olip=(1.-smoothstep(.012+ow,.034+ow,abs(x-1.012)+(noise(p*31.+U_.uSeed)-.5)*.018))*mix(.7,1.,mid)*(.35+.65*smoothstep(.3,.6,noise(dir*3.+ws+8.)))*(.023/(.023+ow))*mix(.75,1.,mid);
 col=mix(col,mal(f0,mix(.88,.70,nearSign),.42)*(.88+.24*needle),olip*.9);
 col=mix(col,mal(f0,.22,.9),(1.-smoothstep(.0,.04,abs(x-1.065)))*mix(.5,.8,big)*(1.-nearSign));
 col*=1.+(noise(p*48.+U_.uSeed*9.)-.5)*.22*big+(noise(p*21.+U_.uSeed*4.)-.5)*.10*mid;
 float silk=mix((.35+.70*needle)*(1.-.6*lip),.36+.20*fine,calm);
 float glint=0.,openr=0.,open_=0.;
 float h=.235*dome;
 h+=.062*(1.-sq(min(sm,1.)))*smoothstep(0.,.22,d);
 h+=.010*(1.-smoothstep(.93,1.02,own))*smoothstep(0.,.12,d)*(1.-nearSign);
 h-=.016*(1.-smoothstep(0.,.24,s2-sm))*step(1.5,U_.uData[0].x)*smoothstep(.95,1.1,own);
 h+=(1.-calm)*mid*(-.0042*even_-.0028*hair-.0022*(1.-needle)+.0020*lip);
 h+=calm*mid*(1.-nearSign)*(.0075*bandL*quiet-.0006*(1.-fine)-.0028*chalk-.0018*dk);
 h-=.0035*(1.-smoothstep(0.,.035,abs(x-1.065)))*big*(1.-nearSign)+.004*sut;
 h+=(noise(p*5.+U_.uSeed*2.)-.5)*.007*(1.-nearSign*.7)+(noise(p*31.+U_.uSeed)-.5)*.0006*big;
 {float free_=(1.-nearSign)*mid;
  float2 ta=h22(float2(fk*1.7+3.,ws))-.5,tb=h22(float2((fk+1.)*1.7+3.,ws))-.5;
  float2 te=h22(float2(k*2.3+float(id)*11.,ws+1.))-.5;
  h+=free_*.014*mix(dot(te,pf-E.xy),dot(mix(ta,tb,edge_),pf)*.8,calm);
  float saw=mix(t-smoothstep(.88,1.,t),ft-edge_,calm);
  h+=free_*mix(.0045,.0030,calm)*saw;
  float2 cell=calm>.5?float2(fk,floor(ang*(R*8.+3.))):float2(k+20.+float(id)*13.,floor(ang*7.));
  if(h21(cell+ws)<.085)glint=.02+.98*h21(cell*3.1+ws+5.);
  glint*=free_;}
 {int kind=(id+int(U_.uSeed))%3;bool third_=U_.uEmo>2&&id==int(U_.uData[6].x+.5);
  if(third_)kind=0;
  int fc=third_?f2:f0;float free_=mix(.9,1.,mid)*(1.-nearSign);float ch_=third_?.90:1.;
  if(kind==0){
   float u=s+(noise(dir*3.+ws)-.5)*.15+(noise(dir*9.+ws)-.5)*.05;
   float cav=(1.-smoothstep(.25,.28,u))*free_,wall=(1.-smoothstep(.015,.055,abs(u-.29)))*free_,crust=(1.-smoothstep(.015,.04,abs(u-.355)))*free_;
   float4 v=druse(p*(U_.uPx<110.?13.:21.)+U_.uSeed);float2 tl=float2(h11(v.w*57.),h11(v.w*131.))-.5;float ed=smoothstep(0.,.11,v.z);
   float3 cc=mal(fc,min(.30+.44*v.w*v.w+dot(v.xy,tl)*.45,.70),.95*ch_);cc=mix(mal(fc,.14,1.),cc,ed);cc=mix(mal(fc,.36,.95*ch_),cc,mid);
   col=mix(col,mal(fc,.82,.5),crust*.8);col=mix(col,mal(fc,.17,.9),wall*.92);col=mix(col,cc,cav);
   h+=crust*.004-wall*.004+cav*(-.020+dot(v.xy,tl)/20.+ed*.009);
   openr=max(openr,cav);silk*=1.-cav;glint*=1.-cav;
   glint=mix(glint,.02+.98*v.w,cav*step(.45,h11(v.w*7.))*ed);}
  else if(kind==1){
   float2 q=rel-float2(cos(ws),sin(ws))*R*.05;float u=length(q*float2(1.,1.18))/R+(noise(q*14.+ws)-.5)*.07;
   float bt=(1.-smoothstep(.33,.35,u))*free_;
   float rn=u*13.+noise(q*9.+ws)*1.3;float ri=floor(rn),rt=fract(rn);
   float3 bc=mal(f0,mix(.34,.86,h11(ri*3.7+ws))+(noise(p*46.)-.5)*.08,.82);
   bc=mix(mal(f0,.20,.9),bc,smoothstep(.04,.17,rt));bc=mix(mal(f0,u<.17?.30:.74,.85),bc,mid);
   col=mix(col,bc,bt);col=mix(col,mal(f0,.19,.9),(1.-smoothstep(.008,.03,abs(u-.36)))*free_);
   h+=bt*(.014*sqrt(sat(1.-sq(u/.35)))-.0025*(1.-smoothstep(.0,.2,rt)));silk*=1.-.7*bt;glint*=1.-bt;}
  else{
   float2 o_=float2(cos(ws*1.7),sin(ws*1.7));float2 q=rel/R-o_*.10;float u=length(q);float2 q2=q-o_*.17;
   float cres=(1.-smoothstep(.36,.39,u+(noise(q*9.+ws)-.5)*.07))*smoothstep(.24,.28,length(q2))*free_;
   float a2=gatan(q2.y,q2.x);float fb=noise(float2(a2*11.,u*3.+ws));
   col=mix(col,mal(f0,mix(.80,mix(.45,.94,smoothstep(.30,.72,fb)),mid),.6),cres);
   float hole=(1.-smoothstep(.22,.25,length(q2)+(noise(q*7.)-.5)*.05))*(1.-smoothstep(.34,.40,u))*free_;
   col=mix(col,mal(f0,.24+.10*noise(p*40.),1.05),hole*.9);
   h+=cres*(.005+(fb-.5)*.006)-hole*.005;}}
 {float2 c1=(h22(float2(U_.uSeed,3.))-.5)*U_.uHalf*1.25,c2=(h22(float2(U_.uSeed,9.))-.5)*U_.uHalf*1.5;
  float clus=max(1.-smoothstep(.10,.30,length(p-c1)),1.-smoothstep(.06,.20,length(p-c2)))*mid*(1.-smoothstep(.0,.5,nearSign));
  float2 vq=warpP(p)*11.+U_.uSeed*7.;float4 vh=voro(vq);float hr=.14+.30*vh.w*vh.w;
  float rr_=(vh.x+(noise(p*47.)-.5)*.20)/hr;
  float on=step(.42,vh.z)*step(.25,clus);
  float hole=on*(1.-smoothstep(.86,1.04,rr_));
  float upper=clamp((voro(vq+float2(-.62,.78)*.09).x-vh.x)/.09,-1.,1.); 
  h-=hole*.020*(1.-sq(min(rr_,1.)));
  col=mix(col,mal(f0,mix(.24,.48,sat(.5-upper)*smoothstep(.35,.9,rr_)),.95),hole*.92);
  col=mix(col,mal(f0,.86,.45),on*smoothstep(.95,1.05,rr_)*(1.-smoothstep(1.12,1.30,rr_))*sat(-upper)*.7);
  open_=max(open_,hole);glint*=1.-hole;}
 {float fade=crackFade(p);float away=smoothstep(.05,.11,gd)*mid*smoothstep(.0,.35,fade);float cw=(.008+.022*sq(noise(p*4.2+U_.uSeed*6.)))*mix(1.5,1.,big)*.42*fade;
  float af=fd+(noise(p*47.+U_.uSeed)-.5)*.008;
  float fill=(1.-smoothstep(cw*.5,cw+.001,abs(af)))*away;
  float lipd=max(1.-smoothstep(.003,.010,abs(af+cw+.003)),.8*(1.-smoothstep(.002,.006,abs(af-cw-.002)))*smoothstep(.35,.6,noise(p*13.)))*away*smoothstep(.1,.7,fade);
  col=mix(col,mal(f0,mix(.80,.92,honey)-.20*noise(p*19.)-.20*smoothstep(.55,.75,noise(p*41.+U_.uSeed)),.34),fill*.9);
  col=mix(col,mal(f0,.17,.85),lipd*.9);
  h+=away*fade*(.006*smoothstep(-.004,.004,af)-.003)-.006*lipd-.002*fill*noise(p*60.);}
 float ch=chipD(p)+(noise(p*19.+U_.uSeed)-.5)*.02;
 float chip=(1.-smoothstep(.033,.040,ch))*smoothstep(30.,70.,U_.uPx);
 if(chip>0.){float4 cv=voro(p*15.+U_.uSeed*3.);float2 tl=h22(cv.zw*91.)-.5;
  float3 raw=mal(f0,.34+.48*cv.z*cv.z+(noise(p*70.)-.5)*.30+smoothstep(.0,.12,cv.y)*.06,.72);
  col=mix(col,raw,chip*.92);float brk=(1.-smoothstep(.004,.011,abs(ch-.037)))*smoothstep(30.,70.,U_.uPx);col=mix(col,mal(f0,.20,.8),brk*.7);h-=.004*brk;
  h+=chip*(-.45*max(.035-ch,0.)+dot(tl,fract(p*15.)-.5)*.010+(noise(p*40.+U_.uSeed)-.5)*.005);
  open_=max(open_,chip*.8);glint*=1.-chip;}
 silk*=(1.-open_)*(1.-openr);
 float2 g=glyphAt(p);float gw=U_.uGw*mix(mix(1.06,1.42,tiny),1.10,1.-smoothstep(34.,80.,U_.uPx))*(1.+(noise(p*11.+U_.uSeed)-.5)*.22);
 float list_=1.-step(72.,U_.uPx);
 float gx=g.x+(noise(p*30.+U_.uSeed)-.5)*.10*gw*(1.-list_)+(noise(p*60.)-.5)*.006*big;
 gx-=smoothstep(.76,.86,noise(p*14.+U_.uSeed*5.))*gw*.26*big;
 float cut=1.-smoothstep(gw*1.02,gw*1.16,gx);
 if(cut>0.){float4 cv=voro(p*55.+U_.uSeed);float2 tl=h22(cv.zw*73.)-.5;
  h-=.060*(1.-smoothstep(gw*.50,gw*1.18,gx));
  h+=cut*(1.-list_)*(dot(tl,fract(p*55.)-.5)*.005+(cv.z-.5)*.0025);
  float toward=clamp((glyphAt(p+float2(-.62,.78)*gw*.45).x-g.x)/(gw*.45),-1.,1.);
  float side=smoothstep(.24,.58,gx/gw);
  float3 lb=toLab(col);float L0=lb.x;
  lb.x=max(L0-mix(.17,.37,tiny)+(cv.z-.5)*.07-.02*smoothstep(.0,.08,.08-cv.y),.13);
  lb.yz*=mix(1.,lb.x/max(L0,.2),.35);
  lb.x=max(lb.x-.11*side*smoothstep(-.1,.7,toward),.10);
  float3 cutc=fromLab(lb);
  float lit=side*smoothstep(-.10,.45,-toward)*smoothstep(.22,.44,noise(p*19.+U_.uSeed));
  cutc=mix(cutc,mal(f0,max(mix(.74,.68,tiny),L0+.12),f0==4?.6:.55),lit*(.85+.3*cv.z)*mix(1.,.6,tiny));
  float edgeLit=(f0>=3?1.:0.)*(1.-smoothstep(.10,.24,abs(gx/gw-.93)))*smoothstep(-.05,.40,-toward)*smoothstep(.30,.48,noise(p*23.+U_.uSeed*2.))*smoothstep(90.,170.,U_.uPx);
  cutc=mix(cutc,mal(f0,.87,f0==4?.5:.45),edgeLit*.9);
  col=mix(col,cutc,sat(cut*1.3));open_=max(open_,cut*.85);silk*=1.-.8*cut;glint*=1.-cut;}
 {float sm_=1.-smoothstep(56.,110.,U_.uPx);if(sm_>0.){
  float far_=sat((g.x-glyphAt(p+float2(-.62,.78)*px*.9).x)/(px*.6));
  float wide=min(gw*.09+px*.43,gw); 
  float ring=smoothstep(gw*1.0,gw*1.12,gx)*(1.-smoothstep(gw*1.06+wide-px*.2,gw*1.06+wide+px*.2,gx));
  float pale=f0==0?.665+.125*(.35+.65*mid):.475+.105*(.3+.7*mid);
  col=mix(col,mal(f0,pale,f0==4?.6:.7),ring*far_*.36*sm_);}}
 col*=mix(.62,1.,smoothstep(0.,.055+.03*noise(p*9.),d));
 float rough=mix(.50-.17*clamp(silk,0.,1.1),.88,max(open_,openr*.8));
 b.h=h;b.albedo=col;b.rough=rough;b.m=float3(phase,sat(sm*.25),glint);}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo malachite_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  malachite_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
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
namespace malachite_light_ns { constant float3 MAL[7]={float3(0,0,.02),float3(345,.150,0),float3(27,.155,-.035),float3(305,.135,0),float3(65,.012,.015),float3(264,.105,-.01),float3(158,.115,0)};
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
float chipD(float2 p){float m=9.;for(int i=29+U_.uFrom;i<32;i++){float4 C=U_.uData[i];m=min(m,length(p-C.xy)-C.z+(noise(p*11.+C.w)-.5)*.040+(noise(p*34.+C.w)-.5)*.013);}return m;}
float edgeOf(float2 p,float d){d-=.011*noise(p*7.+U_.uSeed)+.006*noise(p*23.+U_.uSeed)+.030*smoothstep(.70,.90,noise(p*3.3+U_.uSeed*3.));return min(d,chipD(p));}
float muted(){return U_.uPol==0?.42:1.;}
float ringGain(int f,int f0){return U_.uPol==0&&f!=f0?1.9:1.;}
float3 mal(int f,float L,float ch){
 float3 m=MAL[f];if(f==0)m.xy=float2(L<.45?50.:L>.82?86.:L>.64?74.:64.,L>.82?.085:L<.40?.11:.152); 
 float a=m.x*.0174533;return fromLab(float3(clamp(L+m.z,0.,.97),float2(cos(a),sin(a))*m.y*ch*muted()));}
float4 druse(float2 x){float2 n=floor(x),f=fract(x),mr=float2(0),mg=float2(0);float a=8.,b2=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<a){b2=a;a=d;mr=r;mg=g;}else b2=min(b2,d);}
 return float4(-mr,sqrt(b2)-sqrt(a),h21(n+mg+31.));}
float2 warpP(float2 p){return p+(float2(noise(p*3.1+U_.uSeed),noise(p*3.1+U_.uSeed+17.))-.5)*.075+(float2(noise(p*9.+U_.uSeed),noise(p*9.+U_.uSeed+5.))-.5)*.018;}
float3 bedTone(float k,int f,int f0,float ev,float third,float ws,float R,float w,float2 dir,float nearSign,float small,float mid){
 float hk=h11(k*3.71+ws+9.),hk2=h11(k*5.3+ws+4.);
 float L=ev>.5?mix(.26,.40,hk):mix(.62,.80,hk);
 if(f==0)L=ev>.5?mix(.34,.60,hk):mix(.74,.92,hk*hk);
 if(f!=f0)L=ev>.5?.40:.66+.10*hk;
 if(third>.5)L=mix(.46,.70,hk);
 L+=(ev>.5?-.03:.04)*small;
 float3 c=mal(f,L,(third>.5?.90:ev>.5?1.0:.90)*ringGain(f,f0));
 float wl=(.012+.075*sq(noise(dir*4.+k*5.+ws)))*step(.42,hk2)/max(w*R,.03)*.8;
 return mix(c,mal(f,mix(.90,.76,nearSign),.34),sat(wl*.8)*.4*(1.-mid));}
float signDist(float2 p){float m=glyphAt(p).x;for(int i=U_.uFrom;i<21;i++){float4 G=U_.uData[8+i];m=min(m,min(length(p-G.xy),length(p-G.zw)));}return m;}
float crackD(float2 p){float2 n=U_.uData[6].yz;float a=dot(p,float2(-n.y,n.x));return dot(p,n)-U_.uData[6].w+(noise(float2(a*3.7,U_.uSeed+2.))-.5)*.17+(noise(float2(a*16.,U_.uSeed+8.))-.5)*.040;}
float crackFade(float2 p){float2 n=U_.uData[6].yz;float a=dot(p,float2(-n.y,n.x))*(h11(U_.uSeed+4.)<.5?-1.:1.);return smoothstep(-.52,.12,a);}
float2 faultP(float2 p){float2 n=U_.uData[6].yz;return p+float2(-n.y,n.x)*.025*crackFade(p)*step(0.,crackD(p));}
float eyeField(float2 p,thread int& id,thread float& own,thread float& s2){
 float2 w=warpP(p);float s=1e3;s2=1e3;id=0;int n=int(U_.uData[0].x+.5);
 for(int i=U_.uFrom;i<5;i++){if(i>=n)break;float4 E=U_.uData[1+i];float2 q=w-E.xy;float l=length(q);float2 dir=q/max(l,1e-4);
  float lob=noise(dir*1.7+E.w)-.5;float lob2=pow(abs(sin(gatan(dir.y,dir.x)*(2.+floor(gmod(E.w,3.)))+E.w+noise(dir*2.3+E.w)*3.)),.6)-.65;
  float v=l/E.z*(1.-.22*lob-.075*lob2);
  if(v<s){s2=s;s=v;id=i;}else s2=min(s2,v);}
 own=s;return s;}
float cutIn(float2 q){return min(inside(q),chipD(q));}
float4 ground(float2 p,float d){float3 L=keyDir();float2 off=-L.xy/max(L.z,.45)*.13;
 float far=smoothstep(-.24,.20,inside(p-off)),near=smoothstep(-.07,.07,cutIn(p-off*.40)),con=smoothstep(-.016,.018,cutIn(p-off*.07));
 float a=sat(far*.15+near*.20+con*.44)*mix(1.,1.7,U_.uNight);
 return float4(mix(float3(.060,.040,.022),float3(0),U_.uNight)*a,a)*.6;}float4 above(float2 p,float d){return float4(0);}float3 light(Surf s){
 float3 L=keyDir();
 Pbr q=pbrDefaults();q.f0=.035;q.coat=.02*(1.-smoothstep(.5,.8,s.rough));q.envGain=.14;
 float3 c=pbr(s,q);
 float cut=smoothstep(.55,.8,s.rough);
 float a=s.m.x*6.2832+U_.uTilt.x*3.6+U_.uTilt.y*2.9;
 float w=pow(max(.5+.5*cos(a),0.),2.2);
 float silk=clamp((.50-s.rough)/.17,0.,1.1)*(1.-cut);
 c*=1.+silk*(w*1.05-.30);
 c+=(s.albedo*1.0+.035)*silk*silk*pow(w,3.)*.30;
 float g=s.m.z;
 if(g>.01){float gl=pow(.5+.5*cos(g*61.+U_.uTilt.x*5.5+U_.uTilt.y*4.1),14.);
  float am=mix(.55,1.,cut); 
  c*=mix(1.,.72+.8*pow(.5+.5*cos(g*37.+U_.uTilt.x*3.+U_.uTilt.y*2.2),2.),am*mix(.45,1.,cut));
  float fib=mix(smoothstep(.46,.74,noise(s.p*47.+U_.uSeed*2.)*.6+noise(s.p*109.+U_.uSeed)*.4)*.75,1.,cut);
  c+=gl*fib*s.albedo*.9*am*smoothstep(30.,100.,U_.uPx);}
 float nh=max(dot(s.n,normalize(L+s.v)),0.);
 float br=noise(s.p*23.+U_.uSeed),br2=noise(s.p*61.+U_.uSeed*3.);
 c+=float3(1.,.95,.86)*pow(nh,55.)*.09*smoothstep(.30,.80,br)*(1.-cut);
 c+=float3(1.,.97,.92)*pow(nh,150.)*.95*smoothstep(.62,.70,br2)*smoothstep(.34,.52,br)*(1.-cut)*smoothstep(70.,150.,U_.uPx);
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 malachite_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]]) {
  malachite_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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

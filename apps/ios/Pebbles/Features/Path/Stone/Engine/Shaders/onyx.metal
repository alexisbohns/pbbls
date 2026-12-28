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
namespace onyx_bake_ns { 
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
float2 glyphAt(float2 p){if(U_.uGlyph<.5)return float2(9.,0.);float2 q=(p-U_.uGbox.xy)/U_.uGs*.5+.5,e=clamp(q,.002,.998);float2 t=SAMPLE(tGlyph,e).rg;t.r*=U_.uGs/1.18;
 if(any(q!=e)){const float h=.004;float2 k=clamp(q,.008,.992);float2 g=float2(SAMPLE(tGlyph,k+float2(h,0)).r-SAMPLE(tGlyph,k-float2(h,0)).r,SAMPLE(tGlyph,k+float2(0,h)).r-SAMPLE(tGlyph,k-float2(0,h)).r);
  t.r=length((q-e)*2.*U_.uGs+g/max(length(g),1e-5)*t.r);}if(gBlank+U_.uBlank>.5)t.r=max(t.r,U_.uGw*3.6);return t;} 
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
float edgeOf(float2 p,float d){if(d>.09)return d;float so=U_.uSeed*.37;
 float nick=smoothstep(.66,.84,noise(p*4.6+so))*.034+smoothstep(.70,.82,noise(p*15.+so*2.))*.008;
 return d-nick-noise(p*41.+so)*.0025;}
float3 tc(float3 c,float L,float k){float3 a=toLab(c);float C=length(a.yz);return fromLab(float3(L,a.yz*min(k,.14/max(C,.001))));}
float greyness(float3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
float hueOf(float3 c){float3 k=toLab(c);return gatan(k.z,k.y);}
float bodyL(float3 c){float h=hueOf(c);if(greyness(c)>.5)return .57;
 if(h>.9&&h<1.7)return .66; if(h>=.3&&h<=.9)return .48; if(h>1.7)return .53;
 if(h>-.4&&h<.3)return .50; if(h<-1.35)return .51; return .49;}
float3 calc(float3 c,float L,float k){return mix(tc(c,L,k),fromLab(float3(L,.002,.007)),greyness(c));}
float grooveW(float2 p){return U_.uGw*mix(mix(1.00,1.08,smoothstep(24.,34.,U_.uPx)),1.30,smoothstep(60.,130.,U_.uPx))*(1.+(noise(p*11.+U_.uSeed)-.5)*.28*smoothstep(40.,110.,U_.uPx));}
float signD(float2 p){float2 r=float2(U_.uGs*.99),pc=clamp(p,U_.uGbox.xy-r,U_.uGbox.xy+r);return U_.uGlyph<.5?9.:glyphAt(pc).x+length(p-pc);}
float4 grain(float2 x){float2 n=floor(x),f=fract(x),mg=float2(0),mr=float2(0);float md=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(float(i),float(j)),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+U_.uFrom;j<=2;j++)for(int i=-2+U_.uFrom;i<=2;i++){float2 g=mg+float2(float(i),float(j)),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return float4(mr,b,h21(n+mg+17.3));}
void bake(float2 p,float d,float dome,thread Bake& b){
 float so=U_.uSeed*.173,aa=U_.uAA*.9+.0016;
 bool tiny=U_.uPx<60.;float lod=smoothstep(40.,120.,U_.uPx);
 float de=edgeOf(p,d);
 float n2=noise(p*34.+so),n3=noise(p*83.+so),n4=noise(p*157.+so);
 float2 n=U_.uData[0].xy,T=float2(-n.y,n.x),C=U_.uData[2].xy;float off=U_.uData[0].z,wd=U_.uData[0].w;
 float3 c1=PRI(0),c2=U_.uEmo>1?PRI(1):PRI(0);
 float L0=bodyL(c1);
 float2 jg=float2(noise(p*24.+so),noise(p*24.+so+9.))-.5,jf=float2(n3,noise(p*83.+so+5.))-.5;
 float SA=11.,SB=32.;
 float4 gA=grain(p*SA+so*3.+jg*.55+jf*.12),gB=grain(p*SB+so+jg*.9+jf*.35);
 float2 cA=gA.xy/SA,cB=gB.xy/SB;
 float hA=gA.w,hB=gB.w;
 float calm=U_.uGlyph>.5?1.-smoothstep(U_.uGw*1.8,U_.uGw*6.5,signD(p)):0.;
 float ev_=1.-.62*calm;
 float sp0=dot(p-C,n),tp=dot(p-C,T);
 float bend=(noise(float2(tp*1.5+so,.5))-.5)*.36+(noise(float2(tp*4.+so,3.5))-.5)*.05;
 float s=sp0+bend;
 float sG=s+(dot(cA,n)*.55+dot(cB,n)*.25)*ev_;
 float quiet=(U_.uSize==0?.48:U_.uSize==1?.80:1.05)*mix(.55,1.,smoothstep(.04,.24,signD(p)));
 float band=noise(float2(sG*2.7+so*1.7,.3))-.5,fine=noise(float2(sG*11.+so,7.7))-.5;
 float cloud=fbm(p*3.2+so*2.,4)-.5;
 float light_=smoothstep(.00,.14,band+cloud*.22),dark_=smoothstep(.02,-.14,band+cloud*.2);
 float L=L0+(light_*.19-dark_*.15+fine*.09)*quiet+cloud*.05;
 float K=1.55-light_*.75*quiet+dark_*.40*quiet;
 L=mix(L,max(L,L0+.06),1.-smoothstep(.04,.24,signD(p)));
 float gv=(hA-.5)*.052+(hB-.5)*.032;
 L+=gv*(.45+.55*lod)*ev_;K*=1.+(.5-hB)*.16*ev_;
 L+=(smoothstep(.07,.0,gA.z)*.035-smoothstep(.10,.0,gB.z)*.012)*lod*step(.45,noise(p*8.+so))*ev_;
 L+=((n3-.5)*.04+(n4-.5)*.04)*lod*ev_;
 float ang=hA*23.;float2 cd=float2(cos(ang),sin(ang));
 float has=step(.55,fract(hA*5.7))*smoothstep(.02,.10,gA.z)*lod;
 float x=dot(-gA.xy,cd)*4.2+.5,st=clamp(floor(x),-1.,1.),edgeK=smoothstep(.13,.0,abs(fract(x)-.08))*step(abs(x-.5),1.5);
 L+=(edgeK*has*.10-smoothstep(.10,.0,abs(fract(x)-.93))*has*.05)*ev_;
 float h=.46*dome+(noise(p*1.5+so)-.5)*.075*smoothstep(0.,.5,dome)+(noise(p*4.2+so)-.5)*.016*dome;
 h+=((hA-.5)*.0036+(hB-.5)*.0022+st*.0022*has-smoothstep(.05,.0,gA.z)*.0010+(n3-.5)*.0016+(n4-.5)*.0009)*lod*(1.-.5*calm);
 float facet=fract(hA*7.31+step(.6,hB)*hB*3.17),rough=.62+(hB-.5)*.22,thinT=1.+dark_*.3-light_*.3,trans=0.;
 float wl=wd*(1.05+.55*noise(float2(tp*2.6+so,2.)));
 float sB=s+dot(cB,n);
 float e=abs(sB-off)-wl+(hB-.5)*.075+(hA-.5)*.060;
 float sheet=smoothstep(.006,-.006,e);
 float u=sat(abs(s-off)/max(wl,.01));
 float L2=U_.uEmo>1?bodyL(c2)+(abs(hueOf(c2)-hueOf(c1))<.3?-.13:.03):L0-.10;
 float k2=U_.uEmo>1?1.8:1.8;
 float4 pr=grain(float2((tp+bend*.4)*17.,(s-off)*6.)+so*2.+jf*.4);
 float cl=noise(float2((s-off)*9.+so,tp*4.));
 float qL=L2+(pr.w-.5)*.24+gv*.6+(L-L0)*.20+smoothstep(.55,.82,cl)*.13-smoothstep(.45,.2,cl)*.07+smoothstep(.55,1.,u)*.09+((n3-.5)*.06+(n4-.5)*.05)*lod+edgeK*has*.06;
 float qK=k2*(1.-smoothstep(.20,1.1,u)*.55)*(1.-smoothstep(.55,.82,cl)*.3);
 float al=sheet*(U_.uSize==0&&U_.uEmo<2?.55:U_.uSize==0?.90:.95)*(1.-.25*smoothstep(.6,1.,u)*step(.5,fract(hB*3.3)));
 qL+=smoothstep(.055,.008,pr.z)*.17*lod-smoothstep(.10,.055,pr.z)*smoothstep(.0,.055,pr.z)*.07*lod-smoothstep(.55,.9,noise(float2(tp*23.,(s-off)*5.+so)))*.07;
 qL=mix(qL,mix(L2,L,.45),calm*.30);al*=1.-.15*calm;
 float3 a=mix(calc(c1,L,K),calc(c2,qL,qK),al);
 float skin=smoothstep(.022,.004,abs(e+(hB-.5)*.02))*smoothstep(.35,.62,noise(float2(tp*7.+so,sign(s-off)*2.)))*(U_.uSize==0?.3:1.);
 a=mix(a,mix(calc(c1,.86,.45),calc(c2,.86,.45),.5),skin*(.40+.30*hB)*(1.-.8*calm));
 rough=mix(rough,.34+.14*pr.w,al);thinT=mix(thinT,1.3,al);trans=al;
 facet=mix(facet,fract(.18+.37*step(.5,pr.w)+pr.w*.05),step(.5,al));   
 h+=((pr.w-.5)*.0030-smoothstep(.06,.0,pr.z)*.0012)*al*lod;
 float3 pale=calc(c1,min(L0+.20,.86),.9),cream=mix(calc(c1,.88,.45),float3(.78,.72,.60),.2);
 float fr=dot(p-C,float2(cos(so*3.),sin(so*3.)))-.22+(noise(p*4.+so)-.5)*.22+(noise(p*19.+so)-.5)*.045;
 float crack=smoothstep(.0050,.0,abs(fr))*smoothstep(.45,.66,noise(p*2.3+so*7.))*(U_.uSize==0?.4:.85)*lod;
 crack*=1.-calm;a=mix(a,cream,crack*.6);h-=crack*.0022;
 float pz=smoothstep(.56,.74,noise(p*2.4+so*4.));
 float4 pv=voro(p*21.+so*5.+jg*.5);
 float prad=.05+.22*sq(pv.w);
 float pit=step(.975-.20*pz,pv.z)*smoothstep(prad,prad*.4,pv.x+(n3-.5)*.12)*lod*(1.-calm);
 h-=pit*(.006+.010*pv.w);a=mix(a,a*.42,pit*.85);rough=mix(rough,.9,pit);
 float vug=0.,cry=0.;
 if(U_.uData[1].w>.5){
  float R=max(U_.uData[1].z,5./U_.uPx);float2 r=p-U_.uData[1].xy;float2 rr=float2(dot(r,T)/1.30,dot(r,n)/.86);
  float4 jag=grain(p*27.+so*9.+jf*.4);
  float ev=length(rr)-R+(noise(p*6.+so)-.5)*R*.55+(noise(p*15.+so)-.5)*R*.22+(tiny?0.:(jag.w-.5)*.028);
  ev=max(ev,.035-de+(noise(p*11.+so)-.5)*.03);
  vug=smoothstep(aa,-aa,ev);
  float lip=smoothstep(.004,-.004,ev-.035-fract(jag.w*5.3)*.065)*(1.-vug);
  float3 lc=calc(c1,L0+.04+(fract(jag.w*7.7)-.4)*.32+(n3-.5)*.12,1.15);
  a=mix(a,lc,lip);
  h+=lip*((fract(jag.w*3.9)-.5)*.026+smoothstep(.0,.3,jag.z)*.012-.020*smoothstep(.045,0.,ev));
  facet=mix(facet,fract(jag.w*11.),step(.5,lip));rough=mix(rough,.36,lip);
  if(vug>0.){
   float3 c3=U_.uEmo>2?PRI(2):c2;
   float floorH=h-.030-.080*smoothstep(0.,.05,-ev);
   float4 dr=grain(p*30.+so+jf*.3);
   float hh=floorH+min(dr.z,.35)*.050+(dr.w-.5)*.018;
   float3 col=calc(c1,L0-.20+(dr.w-.5)*.22+min(dr.z,.3)*.25+(n3-.5)*.10,1.6);
   float fc=fract(dr.w*13.),shade=0.,rg=.45;
   for(int i=3+U_.uFrom;i<19;i++){if(i>=U_.uDataN)break;float4 X=U_.uData[i];float2 q=p-X.xy;float2 ax=float2(cos(X.z),sin(X.z));
    float Ln=max(X.w,4./U_.uPx),cu=dot(q,ax),v=dot(q,float2(-ax.y,ax.x));
    float fi=float(i),W=Ln*(.25+.05*h11(fi+so))*min(1.,(1.-sat(cu/Ln))*1.25)*(.8+.2*sat(cu/Ln*4.));
    if(cu<-.06||cu>Ln+.04||abs(v)>W+.05)continue;
    float rv=(h11(fi*3.+so)-.5)*.7*W,H0=W*.95+.004;
    float tipS=(Ln-cu)*.55,vk=v*(.55+.25*h11(fi*5.));
    float f[6];f[0]=(W-v)*1.9;f[1]=(W+v)*1.9;f[2]=H0-(v-rv)*.55;f[3]=H0+(v-rv)*.20;f[4]=tipS-vk;f[5]=tipS+vk*.8;
    float m=9.,m2=9.;int id=0;
    for(int j=U_.uFrom;j<6;j++){if(f[j]<m){m2=m;m=f[j];id=j;}else m2=min(m2,f[j]);}
    m=min(m,(cu+.035)*1.5);
    float sm=min(min(W-abs(v-.012),cu+.03),Ln-cu);
    shade=max(shade,smoothstep(-.040,.002,sm));
    if(m<=0.)continue;
    float z=floorH+.022+m+cu*(.08+.42*h11(fi+9.));
    if(z>hh){hh=z;cry=1.;
     float tu=sat(cu/Ln+(n2-.5)*.14);
     float g3=greyness(c3);
     float3 rootC=calc(c1,L0-.06,1.5),midC=calc(c1,min(L0+.14,.80),1.0);
     float3 tipC=U_.uEmo<2?calc(c1,.86,.55):calc(c3,clamp(bodyL(c3)+.09,.58,.76),2.2);
     if(g3>.5&&U_.uEmo>1)tipC=float3(.70,.70,.68);
     col=mix(rootC,midC,smoothstep(.05,.45,tu));
     col=mix(col,tipC,smoothstep(U_.uEmo>2?.24:.45,U_.uEmo>2?.55:.85,tu));
     col*=.80+.40*h11(fi*7.+float(id)*1.7);
     col*=1.+(n3-.5)*.14+(noise(float2(cu*55.+fi,v*9.))-.5)*.16*lod;
     col=mix(col,rootC*.6,smoothstep(.62,.82,noise(p*24.+so+fi))*.40);      
     col=mix(col,cream,smoothstep(.0055,.0,m2-m)*.45*lod*step(.008,m));     
     col*=mix(.55,1.,smoothstep(0.,.016,m));
     fc=fract(h11(fi*5.+float(id)*.61+so)*7.);rg=.20;shade=0.;}
   }
   col*=1.-.50*shade;
   col*=mix(1.,.55,smoothstep(R*.45,0.,-ev)*(1.-cry*.6)*sat(.5+dot(r/R,float2(-.55,.83))));    
   a=mix(a,col,vug);h=mix(h,hh,vug);rough=mix(rough,rg,vug);facet=mix(facet,fc,step(.5,vug));
   thinT=mix(thinT,cry>.5?.8:.2,vug);
  }
 }
 if(U_.uPx<60.){float3 la=toLab(a);float fl=U_.uNight>.5?.60:.53;if(la.x<fl)a=mix(a,fromLab(float3(fl,la.yz)),calm*(1.-vug));}
 float wear=smoothstep(.050,.004,de+(noise(p*23.+so)-.5)*.05)*(1.-vug);
 a=mix(a,pale*(.82+.36*hB),wear*smoothstep(.50,.72,noise(p*9.+so*3.))*.6);
 h+=wear*(hB-.5)*.014*lod;rough=mix(rough,.8,wear*.6);
 float3 base=calc(c1,L0,1.55);
 a=mix(a,base,(1.-smoothstep(48.,120.,U_.uPx))*.55*(1.-smoothstep(.06,.20,signD(p)))*(1.-vug));
 float W=grooveW(p),cd_=sat((W-glyphAt(p).x)/(W*.62));
 h-=W*1.5*cd_*(1.-vug);
 b.h=h;b.albedo=a;b.rough=rough;
 float rim=smoothstep(.105,.0,de+(hB-.5)*.05+(hA-.5)*.04);
 float thin=sat((rim*(.55+.9*hA)+sq(1.-sat(dome*1.3))*.35+.03)*thinT*(.75+.5*hB)+trans*.06);
 b.m=float3(thin,facet,vug>0.?-vug*(cry>.5?1.:.45):calm);
}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo onyx_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  onyx_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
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
namespace onyx_light_ns { 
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
float2 glyphAt(float2 p){if(U_.uGlyph<.5)return float2(9.,0.);float2 q=(p-U_.uGbox.xy)/U_.uGs*.5+.5,e=clamp(q,.002,.998);float2 t=SAMPLE(tGlyph,e).rg;t.r*=U_.uGs/1.18;
 if(any(q!=e)){const float h=.004;float2 k=clamp(q,.008,.992);float2 g=float2(SAMPLE(tGlyph,k+float2(h,0)).r-SAMPLE(tGlyph,k-float2(h,0)).r,SAMPLE(tGlyph,k+float2(0,h)).r-SAMPLE(tGlyph,k-float2(0,h)).r);
  t.r=length((q-e)*2.*U_.uGs+g/max(length(g),1e-5)*t.r);}if(gBlank+U_.uBlank>.5)t.r=max(t.r,U_.uGw*3.6);return t;} 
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
float edgeOf(float2 p,float d){if(d>.09)return d;float so=U_.uSeed*.37;
 float nick=smoothstep(.66,.84,noise(p*4.6+so))*.034+smoothstep(.70,.82,noise(p*15.+so*2.))*.008;
 return d-nick-noise(p*41.+so)*.0025;}
float3 tc(float3 c,float L,float k){float3 a=toLab(c);float C=length(a.yz);return fromLab(float3(L,a.yz*min(k,.14/max(C,.001))));}
float greyness(float3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
float hueOf(float3 c){float3 k=toLab(c);return gatan(k.z,k.y);}
float bodyL(float3 c){float h=hueOf(c);if(greyness(c)>.5)return .57;
 if(h>.9&&h<1.7)return .66; if(h>=.3&&h<=.9)return .48; if(h>1.7)return .53;
 if(h>-.4&&h<.3)return .50; if(h<-1.35)return .51; return .49;}
float3 calc(float3 c,float L,float k){return mix(tc(c,L,k),fromLab(float3(L,.002,.007)),greyness(c));}
float grooveW(float2 p){return U_.uGw*mix(mix(1.00,1.08,smoothstep(24.,34.,U_.uPx)),1.30,smoothstep(60.,130.,U_.uPx))*(1.+(noise(p*11.+U_.uSeed)-.5)*.28*smoothstep(40.,110.,U_.uPx));}
float signD(float2 p){float2 r=float2(U_.uGs*.99),pc=clamp(p,U_.uGbox.xy-r,U_.uGbox.xy+r);return U_.uGlyph<.5?9.:glyphAt(pc).x+length(p-pc);}
float4 grain(float2 x){float2 n=floor(x),f=fract(x),mg=float2(0),mr=float2(0);float md=8.;
 for(int j=-1+U_.uFrom;j<=1;j++)for(int i=-1+U_.uFrom;i<=1;i++){float2 g=float2(float(i),float(j)),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+U_.uFrom;j<=2;j++)for(int i=-2+U_.uFrom;i<=2;i++){float2 g=mg+float2(float(i),float(j)),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return float4(mr,b,h21(n+mg+17.3));}
float4 ground(float2 p,float d){if(d>U_.uAA*2.)return float4(0);float3 t=tone(PRI(0),.70,1.6);return groundShadow(p,.125,t,.22);}float4 above(float2 p,float d){return float4(0);}
float softShadow(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+U_.uFrom;i<=4;i++){float t=.09*float(i)/4.;o=max(o,(H(p+dir*t)-(h+t)-.0015)/(t+.008));}return 1.-sat(o*1.8);}
float3 light(Surf s){float3 L=keyDir(),N=s.n,Hh=normalize(L+s.v);float nl=dot(N,L),nv=max(N.z,.03);
 float thin=sat(s.m.x),calm=sat(s.m.z),vug=sat(-s.m.z),f=s.m.y;
 float W=grooveW(s.p),aw=U_.uAA*.8,cut=U_.uGlyph>.5?smoothstep(W+aw,W-aw,s.g.x)*(1.-step(.5,vug)):0.;
 float lit=softShadow(s.p,s.h,L);
 float3 key=float3(1.,.955,.88)*1.16;float3 amb=mix(mix(paper()*.27,float3(.05,.047,.05),U_.uNight),mix(float3(.40,.42,.47),float3(.17,.18,.22),U_.uNight),N.y*.35+.5+.15*N.z);
 float dif=max((nl+.10)/1.10,0.)*1.04;                                  
 float3 c=s.albedo*(key*dif*mix(.45,1.,lit)*mix(1.,.76,U_.uNight)+amb*s.ao*.92);
 float a=max(s.rough,.06);
 c+=key*ggx(max(dot(N,Hh),0.),a)*fres(dot(s.v,Hh),.04)*max(nl,0.)*lit*.30*smoothstep(.10,.40,a);
 c+=env(reflect(-s.v,N),a)*fresR(nv,.045,sqrt(a))*s.ao*(1.-a*.75)*.45;
 c*=mix(1.,.66,sq(1.-s.dome)*(1.-thin*.6));
 c*=1.-.20*sat(-dot(s.p/U_.uHalf,float2(-.55,.83)))*(1.-cut);                       
 float3 lab=toLab(s.albedo);float3 warm=fromLab(float3(min(lab.x*1.14+.03,.88),lab.yz*1.45+float2(.006,.016)*smoothstep(.01,.05,length(lab.yz))));
 float through=.90+.36*dot(L.xy,float2(.62,-.78));
 c=mix(c,warm*through*mix(1.,.8,U_.uNight),thin*.62*(1.-vug*.7));
 float2 dir=float2(cos(f*39.7),sin(f*39.7))*(.12+.55*fract(f*13.7));
 float3 nf=normalize(N+float3(dir,0));float nh=max(dot(nf,Hh),0.);
 float big=smoothstep(36.,120.,U_.uPx);
 float deepFace=(1.-cut)*(1.-vug),stir=1.-.24*calm;          
 c*=1.+(pow(nh,7.)-.50)*1.15*deepFace*stir;
 c+=mix(float3(1.,.97,.92),warm,.4)*pow(nh,45.)*.36*deepFace*stir*step(.45,fract(f*5.3))*lit;
 c+=(warm*.7+.06)*pow(nh,14.)*.22*deepFace*stir*step(.35,fract(f*3.7))*mix(.5,1.,lit);        
 c+=float3(1.,.97,.93)*pow(nh,300.)*1.2*step(.75,fract(f*9.1))*deepFace*stir*stir*big*lit;
 if(vug>.6){float g=pow(nh,10.);
  c*=.62+1.0*g;
  c+=s.albedo*(.14+.12*step(.5,fract(f*3.1)));
  c+=mix(float3(1.,.97,.93),warm,.35)*(pow(nh,55.)*.50+pow(nh,400.)*1.4*big)*lit;}
 if(U_.uGlyph>.5&&s.g.x<W*2.6&&vug<.5){
  float2 L0=float2(-.62,.785);float e=W*.45;
  float side=clamp((s.g.x-glyphAt(s.p+L0*e).x)/e,-1.,1.);            
  float many=smoothstep(40.,110.,U_.uPx);
  float turn=sat(.5+1.6*dot(L.xy-float2(-.46,.58),float2(.62,-.78)));
  float3 c1=PRI(0);
  float t=s.g.x/W,up=smoothstep(.12,.95,t);
  float gn=noise(s.p*34.+U_.uSeed*2.),gf=noise(s.p*80.+U_.uSeed);
  float4 cell=grain(s.p*30.+U_.uSeed);                                       
  float farK=sat(.5+.5*side*t);
  float flash=step(.72,fract(cell.w*7.))*smoothstep(.30,.75,turn+(fract(cell.w*3.)-.5)*.5);
  float fL=.17+((cell.w-.5)*.16+.10*(farK-.5))*many;
  fL=mix(fL,.33,flash*many);
  fL*=1.-.40*sat(-side)*up;                                             
  fL+=(smoothstep(.07,.0,cell.z)*.045+(gf-.5)*.08)*many*(1.-sat(-side)*up);
  float3 floorC=calc(c1,fL,1.25);
  float gk=noise(s.p*19.+U_.uSeed*5.);
  float crease=mix(.34,.20,many)+(gk-.5)*.30*many;                                    
  float fw=sat(side*1.9)*smoothstep(crease-.04,crease+.04,t);
  float open_=smoothstep(W*.72,W*.96,glyphAt(s.p-L0*max(W*1.15-s.g.x,0.)*1.45).x);
    float3 wallC=mix(calc(c1,.34,1.35),calc(c1,.62,1.3),smoothstep(.35,1.,t))*(.79+.44*turn)*(1.+((cell.w-.5)*(.55+.5*turn*step(.5,fract(cell.w*7.)))+(gf-.5)*.35)*many);
  wallC=mix(wallC,calc(c1,.30,1.35),(1.-open_)*.55);
  floorC=mix(floorC,wallC,fw*mix(.35,1.,many));
  float bite=(smoothstep(.09,.0,cell.z)*.10+step(.6,fract(cell.w*11.))*.05)*sat(-side*1.5)*many;
  float cutN=mix(cut,smoothstep(W*(1.+bite)+aw,W*(1.+bite)-aw,s.g.x),step(.001,bite));
  c=mix(c,floorC,cutN);
  float nl_=smoothstep(W-aw,W+aw,s.g.x)*(1.-smoothstep(W*1.12,W*1.45,s.g.x))*sat(-side*1.3)*many*(1.-cutN);
  c*=1.-.30*nl_;
  float lw=max(U_.uAA*1.4,W*mix(mix(.34,.58,smoothstep(26.,44.,U_.uPx)),.34,many))*mix(1.,.5+.9*smoothstep(.30,.70,noise(s.p*24.+U_.uSeed*3.)),many);
  float band=smoothstep(W-aw,W+aw,s.g.x)*(1.-smoothstep(W+lw-aw,W+lw+aw,s.g.x));
  float brk=mix(.85,.55+.45*step(.30,fract(cell.w*5.3))+.35*(gf-.5),many);
  float on=smoothstep(.05,.8,side);
  float3 lipC=calc(c1,mix(.93,.87,many),mix(.85,1.05,many))+float3(.09,.06,.015)*(1.-.4*many);
  lipC*=1.+(cell.w-.5)*.35*many;
  float halo=smoothstep(W+lw*.5,W+lw,s.g.x)*(1.-smoothstep(W+lw,W*2.5,s.g.x))*on;
  c*=1.+halo*.13*many*step(.45,fract(cell.w*9.));
  c=mix(c,lipC*(.82+.44*turn),sat(band*on*open_*brk*(.85+.15*turn)*mix(1.,.86,many)));
 }
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 onyx_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]]) {
  onyx_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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

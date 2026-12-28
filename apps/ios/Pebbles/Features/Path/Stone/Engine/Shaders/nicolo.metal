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
#define VAR(i,f) max(0.,2.5*noise(float2(along*(f)+float(i)*7.31+U_.uSeed*.37,float(i)*3.7+U_.uSeed*.11+t*.8))-.25)
#define LAY(at,c,H_,T_) { float m_=smoothstep((at)-e,(at)+e,t); bed=mix(bed,c,m_); hard=mix(hard,H_,m_); btr=mix(btr,T_,m_); }
#define BAND(at,c,H_) { float m_=smoothstep((at)-aa,(at)+aa,tt); bed=mix(bed,c,m_); hard=mix(hard,H_,m_); }
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace nicolo_bake_ns { 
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
 float relief(float2 p,float dome){float u=sat(dome*1.06);return 1.-pow(1.-u,1.75);}       
 float2 dipDir(){float a=1.62+(h11(U_.uSeed+2.3)-.5)*1.3;return float2(cos(a),sin(a));}
 float edgeOf(float2 p,float d){return d-(noise(p*3.3+U_.uSeed*.7))*.010-noise(p*11.+U_.uSeed)*.004;}
 float isAmber(float3 c){float3 k=toLab(c);return exp(-sq((gatan(k.z,k.y)-1.18)/.34))*smoothstep(.04,.08,length(k.yz));}
 float isGrey(float3 c){return 1.-smoothstep(.02,.06,length(toLab(c).yz));}
 float isPink(float3 c){float3 k=toLab(c);float h=gatan(k.z,k.y);return smoothstep(-.75,-.45,h)*(1.-smoothstep(-.05,.30,h))*step(.06,length(k.yz));}
 float isRed(float3 c){float3 k=toLab(c);float h=gatan(k.z,k.y);return smoothstep(.22,.36,h)*(1.-smoothstep(.68,.82,h))*step(.06,length(k.yz));}
 float3 hue(int i,float L,float ch){float3 c=PRI(i);float a=isAmber(c),g=isGrey(c);
  float3 k=toLab(tone(c,L,ch));
  k.y-=.010*a*(1.-smoothstep(.55,.8,L));k.z+=.016*a;
  k.yz+=g*mix(float2(-.001,-.006),float2(.006,.012),smoothstep(.40,.70,L));
  return fromLab(k);}
 int i2(){return U_.uEmo>1?1:0;}
 bool duo(){return U_.uEmo>1;}
 const float SKIN=.40;
 float3 skinTone(){float3 c=PRI(0);float a=isAmber(c),g=isGrey(c),pk=isPink(c),r=isRed(c);
  float L=.565+.150*a+.035*pk-.020*r+.050*g+(U_.uEmo>1?.015:0.);
  float3 k=toLab(hue(0,L,(1.22+.05*a-.24*pk+.12*r)*SKIN));
  k.yz=rot(-.42*pk)*k.yz;return fromLab(k);}   
 float3 floorTone(){return mixLab(hue(0,.25,.75),float3(.022,.019,.018),.20);}void bake(float2 p,float d,float dome,thread Bake& b){
 float k=relief(p,dome);
 float2 dir=dipDir(), tg=float2(-dir.y,dir.x);
 bool tiny=U_.uPx<60.; float fade=smoothstep(70.,170.,U_.uPx);
 int j=i2();
 float2 pw=p+float2(fbm(p*1.6+U_.uSeed,3),fbm(p*1.6+U_.uSeed+9.,3))*.26-.13;
 float warp=(fbm(pw*1.3+U_.uSeed*1.7,3)-.5)*.34+(noise(pw*6.+U_.uSeed)-.5)*.040+(noise(pw*17.+U_.uSeed)-.5)*.014*fade;
 float side=dot(dir,p/U_.uHalf), along=dot(p,tg);
 float dip=U_.uSize==0?.66:U_.uSize==1?.70:.74;
 float z=.55*k+side*dip+.30+warp*.75;
 float fx=along-(h11(U_.uSeed+4.)<.5?-1.:1.)*U_.uHalf.x*.34+(noise(p*4.+U_.uSeed)-.5)*.11+(noise(p*13.+U_.uSeed)-.5)*.035+dot(p,dir)*.62;
 if(U_.uSize>0) z+=(U_.uSize==2?.13:.085)*(smoothstep(-.004,.004,fx)-.5);
 float s0=U_.uSize==0?.25:U_.uSize==1?.45:.61;
 s0+=U_.uEmo>1?(U_.uSize==0?.08:.04):0.;
 float room=1.-smoothstep(.75,1.55,length((p-U_.uGbox.xy)/(U_.uGbox.zw+.11))+(noise(pw*3.1+U_.uSeed)-.5)*.4);
 z=mix(z,max(z,s0+.17),room*U_.uGlyph);
 float th=z-s0, t=-th;                                     
 float2 g=glyphAt(p);
 float w=U_.uGw*(U_.uPx<30.?1.08:U_.uPx<40.?1.18:tiny?1.30:1.55)*(.76+.48*noise(p*3.6+U_.uSeed*.7))*(1.+(noise(p*14.+U_.uSeed)-.5)*.16*fade);
 {float ed=9.;for(int i=1+U_.uFrom;i<32;i++){if(i>=U_.uDataN)break;ed=min(ed,min(length(p-U_.uData[i].xy),length(p-U_.uData[i].zw)));}
  w*=mix(mix(.46,.70,float(tiny)),1.,smoothstep(0.,.13,ed))*.96;}           
 float gx=g.x+((noise(p*52.+U_.uSeed)-.5)*.13-smoothstep(.72,.90,noise(p*21.+U_.uSeed*3.))*.20)*w*fade;
 float v=sat(1.-gx/w);
 float inCut=smoothstep(0.,.10,v);
 float e=max(U_.uAA*1.4,.004);
 float3 skin=skinTone();
 float3 white=mixLab(hue(0,.915,.16),hue(j,.915,.16),.4);
 float am=isAmber(PRI(j));
 float3 bDark=duo()?hue(j,.385+.24*am,1.40+.15*am):hue(0,.235+.05*am,.95);
 float3 bMid =duo()?hue(j,.505+.23*am,1.35+.2*am):hue(0,.415+.10*am,1.15);
 float3 bDeep=duo()?hue(j,.285+.22*am,1.25+.2*am):hue(0,.165+.04*am,.80);
 float3 bPale=mixLab(white,bMid,.42);
 float grain=(noise(float2(z*52.+noise(pw*3.)*1.8,U_.uSeed*.13+.5))-.5)+(noise(float2(z*140.,3.7))-.5)*.6*fade;
 float cloud=fbm(pw*2.0+U_.uSeed*3.,5), cl2=fbm(pw*5.0+U_.uSeed,4), mist=fbm(pw*9.+U_.uSeed*5.,4);
 float3 lk=toLab(skin);
 float3 lo=fromLab(float3(lk.x*.74,lk.yz*.98)), hi=fromLab(float3(min(.86,lk.x+.13),lk.yz*.72));
 float3 col=mixLab(skin,hi,smoothstep(.50,.78,cloud)*.80);
 col=mixLab(col,lo,smoothstep(.52,.26,cloud)*.75);
 col=mixLab(col,hi,smoothstep(.56,.80,cl2)*.30*fade);
 col=mixLab(col,lo,smoothstep(.54,.76,mist)*.45*fade);
 float4 vo=voro(pw*13.+U_.uSeed);
 col=mix(col,lo*.62,smoothstep(.30,.02,vo.x)*step(.80,vo.z)*.55*fade*(1.-room*.6));
 col*=1.+((noise(p*40.+U_.uSeed)-.5)*.10+(noise(p*95.+U_.uSeed)-.5)*.07)*fade;
 float3 under=duo()?mixLab(skin,bDark,.72):mixLab(bDark,skin,.20);
 float thin=1.-smoothstep(-.01,(U_.uSize==0?.26:.34),th+(cloud-.5)*.16);
 col=mixLab(col,under,thin*(duo()?.45-.2*am:.55));
 float trans=thin*.6+.25*(1.-thin);
 float3 bed=bDark; float hard=0., btr=0.;
 float a0=(U_.uSize==0?.085:U_.uSize==1?.100:.095)*(.60+.50*VAR(1,2.0));      
 float mid=1.+.8*(1.-fade);
 float a1=a0+(U_.uSize==0?.055:.042)*VAR(2,2.6)*mid;                            
 float a2=a1+.055*VAR(3,1.7);                                            
 float a3=a2+.014*VAR(4,3.5);                                            
 float a4=a3+.085*(.4+.6*VAR(5,1.5));                                    
 float a5=a4+(U_.uSize==2?.045:.032)*VAR(6,3.0)*mid;                                            
 float a6=a5+.060*VAR(7,2.2);
 LAY(a0,white*(.80+grain*.22),1.,.9)
 LAY(a1,bMid*(1.+grain*.8),0.,.35)
 if(U_.uSize>0) LAY(a2,bPale*(1.+grain*.3),1.,.7)
 LAY(a3,bDeep*(1.+grain*.9),0.,0.)
 if(U_.uSize>0){ if(U_.uSize>1) LAY(a4,white*(.70+grain*.3),1.,.8) LAY(a5,bDark*(1.+grain*.8),0.,.1) LAY(a6,bMid*(.85+grain*.9),0.,.2) }
 float unc=(U_.uSize==2?.27:.33)+(noise(float2(along*2.3,U_.uSeed*.7))-.5)*.20+(noise(float2(along*9.,U_.uSeed))-.5)*.035;
 if(U_.uSize>0){ float t2=t-unc+along*.34*(h11(U_.uSeed+6.)<.5?-1.:1.)+(noise(pw*3.+U_.uSeed+4.)-.5)*.05;
   float band=noise(float2(t2*19.,U_.uSeed*.53+2.));
   float3 old=mixLab(bDeep,bMid,smoothstep(.40,.68,band));
   old=mixLab(old,white*.75,smoothstep(.72,.79,band));
   old*=1.+grain*.7;
   float m_=smoothstep(unc-e,unc+e,t); bed=mix(bed,old,m_); hard*=1.-m_; btr*=1.-m_;
   bed=mix(bed,bPale,(1.-smoothstep(.004,.010,abs(t-unc)))*.75); }
 float2 lq=float2(along-U_.uHalf.x*(h11(U_.uSeed+12.)-.5)*.9+(noise(p*5.)-.5)*.1, t-a0*.55);
 float lens=1.-smoothstep(.8,1.1,length(lq/float2(.22,.016))+(noise(p*21.+U_.uSeed)-.5)*.5);
 bed=mix(bed,white*.82,lens*float(U_.uSize>0));
 float3 third=hue(U_.uEmo>2?2:0,.60+.10*isAmber(PRI(U_.uEmo>2?2:0)),1.65);
 if(U_.uEmo>2) bed=mix(bed,third,1.-smoothstep(.038-e,.038+e,t-(noise(float2(along*4.,U_.uSeed))-.5)*.014));
 float below=1.-smoothstep(-e,e,th);
 if(tiny){
   float aa=max(e,.55/U_.uPx);
   float tt=t+(.95/U_.uPx)*smoothstep(-.30,-.02,t);                  
   below=smoothstep(-aa,aa,tt);
   float w0=max(a0,2.0/U_.uPx), w1=w0+max(a1-a0,2.6/U_.uPx), w2=w1+max(a3-a1,3.0/U_.uPx), w3=w2+max(a5-a4,2.6/U_.uPx);
   bed=bDark; hard=0.; btr=0.;
   BAND(w0,white*(.82+grain*.12),1.)
   BAND(w1,bMid*(1.+grain*.4),0.)
   if(U_.uSize>0){ BAND(w2,white*(.74+grain*.15),1.) BAND(w3,bDark*(1.+grain*.4),0.) }
   if(U_.uEmo>2) bed=mix(bed,third,1.-smoothstep(-aa,aa,tt-max(.038,1.6/U_.uPx)));
   btr=hard*.7;
 }
 col=mix(col,bed,below);
 trans=mix(trans,btr,below); hard*=below;
 float seam=(1.-smoothstep(.003,.020,abs(th-.008)))*(tiny?0.:1.);
 col=mix(col,white*.8,seam*.55*smoothstep(.38,.70,noise(pw*5.+U_.uSeed)));
 if(U_.uSize>0&&!tiny){float fl=(1.-smoothstep(U_.uAA*.5,U_.uAA*.5+.006,abs(fx)))*(1.-smoothstep(-.02,.10,th));col=mix(col,white*.75,fl*.55*smoothstep(.35,.6,noise(p*6.))*(1.-smoothstep(-.01,.03,th)));}
 float marks=0.;
 if(U_.uPx>90.){float2 q=p*8.5+U_.uSeed*.37;float2 id=floor(q),f2=fract(q)-.5-(h22(id)-.5)*.5;
   float r=.13+.12*h21(id+3.);f2=rot(h21(id+5.)*6.28)*f2;
   float arc=1.-smoothstep(.012,.05,abs(length(f2)-r)); arc*=smoothstep(.0,.16,f2.y);
   marks=arc*step(.87,h21(id+1.))*smoothstep(.45,.7,noise(p*2.4+U_.uSeed+5.))*(1.-room)*smoothstep(.02,.2,th);}
 col=mix(col,hi,marks*.5);
 float3 flo=floorTone();
 float halo=(1.-smoothstep(w,w*2.3,g.x))*(1.-inCut)*(1.-below)*(tiny?0.:1.);
 col=mix(col,mixLab(col,under,.55),halo*.38);
 float3 ks=toLab(skin);
 float3 lipC=fromLab(float3(min(.84,ks.x+.17),ks.yz*.95));
 float3 midC=mixLab(skin,flo,.45);
 float3 wallC=mixLab(col,lipC,smoothstep(.0,.14,v)*(1.-below)*(tiny?0.:.62));
 wallC=mixLab(wallC,midC,smoothstep(.14,tiny?.22:.38,v));
 float3 cutC=mixLab(wallC,flo,tiny?smoothstep(.34,.56,v):smoothstep(.34,.72,v));
 cutC*=1.+(noise(p*70.+U_.uSeed)-.5)*.45*fade*smoothstep(.35,.6,v)+(noise(float2(v*9.+noise(p*5.),U_.uSeed))-.5)*.20*fade;
 if(!tiny){float2 eg=float2(glyphAt(p+float2(.006,0)).x-glyphAt(p-float2(.006,0)).x,glyphAt(p+float2(0,.006)).x-glyphAt(p-float2(0,.006)).x);
    float farW=smoothstep(-.05,.55,dot(eg/max(length(eg),1e-5),float2(.55,-.83)));
    float3 w5=mix(mix(col*.50,flo,.45),col*(.62+.36*noise(p*44.+U_.uSeed)),farW);
    cutC=mix(w5,flo*(.80+.50*noise(p*60.+U_.uSeed)),smoothstep(.34,.60,v));}
 col=mix(col,cutC,inCut);
 float lumps=(fbm(p*2.1+U_.uSeed,3)-.5)*.052+(noise(p*6.5+U_.uSeed)-.5)*.010;
 float ledge=(hard*.010-(1.-hard)*below*.006)*(tiny?0.:1.);
 b.h=.34*k+(lumps+ledge)*(1.-inCut)-v*w*(tiny?1.15:1.35)-marks*.003
   -(1.-smoothstep(0.,.016,abs(fx)))*.004*float(U_.uSize>0&&!tiny)*(1.-smoothstep(-.02,.10,th));
 b.albedo=col;
 b.rough=mix(mix(.39+(cl2-.5)*.30+(mist-.5)*.16,.46,below),.62,smoothstep(.45,.7,v))+marks*.2;
 float gz=.55*k+side*.34+warp*1.05+(noise(pw*2.6+U_.uSeed*2.)-.5)*.16;
 b.m=float3(inCut,sat(trans*(1.-inCut)),gz);}
void main_(){float2 p=vP_;float4 s=shapeAt(p);Bake b;b.h=0.;b.m=float3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=float4(b.h,b.m);o1=float4(max(b.albedo,0.),b.rough);
 if(U_.uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=float4(top,b.h-top,0.,0.);}}
}; }
fragment StoneTwo nicolo_bake(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]]) {
  nicolo_bake_ns::Pass s{U_, tShape, tGlyph, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
#undef PI
#undef U24
#undef PRI
#undef SEC
#undef LIT
#undef SHA
#undef DRK
#undef FAMP
#undef VAR
#undef LAY
#undef BAND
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
namespace nicolo_light_ns { 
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
 float relief(float2 p,float dome){float u=sat(dome*1.06);return 1.-pow(1.-u,1.75);}       
 float2 dipDir(){float a=1.62+(h11(U_.uSeed+2.3)-.5)*1.3;return float2(cos(a),sin(a));}
 float edgeOf(float2 p,float d){return d-(noise(p*3.3+U_.uSeed*.7))*.010-noise(p*11.+U_.uSeed)*.004;}
 float isAmber(float3 c){float3 k=toLab(c);return exp(-sq((gatan(k.z,k.y)-1.18)/.34))*smoothstep(.04,.08,length(k.yz));}
 float isGrey(float3 c){return 1.-smoothstep(.02,.06,length(toLab(c).yz));}
 float isPink(float3 c){float3 k=toLab(c);float h=gatan(k.z,k.y);return smoothstep(-.75,-.45,h)*(1.-smoothstep(-.05,.30,h))*step(.06,length(k.yz));}
 float isRed(float3 c){float3 k=toLab(c);float h=gatan(k.z,k.y);return smoothstep(.22,.36,h)*(1.-smoothstep(.68,.82,h))*step(.06,length(k.yz));}
 float3 hue(int i,float L,float ch){float3 c=PRI(i);float a=isAmber(c),g=isGrey(c);
  float3 k=toLab(tone(c,L,ch));
  k.y-=.010*a*(1.-smoothstep(.55,.8,L));k.z+=.016*a;
  k.yz+=g*mix(float2(-.001,-.006),float2(.006,.012),smoothstep(.40,.70,L));
  return fromLab(k);}
 int i2(){return U_.uEmo>1?1:0;}
 bool duo(){return U_.uEmo>1;}
 const float SKIN=.40;
 float3 skinTone(){float3 c=PRI(0);float a=isAmber(c),g=isGrey(c),pk=isPink(c),r=isRed(c);
  float L=.565+.150*a+.035*pk-.020*r+.050*g+(U_.uEmo>1?.015:0.);
  float3 k=toLab(hue(0,L,(1.22+.05*a-.24*pk+.12*r)*SKIN));
  k.yz=rot(-.42*pk)*k.yz;return fromLab(k);}   
 float3 floorTone(){return mixLab(hue(0,.25,.75),float3(.022,.019,.018),.20);}float4 ground(float2 p,float d){float3 L=keyDir();float2 off=-L.xy/max(L.z,.45)*.5;
 float con=smoothstep(-.022,.012,inside(p-off*.022+float2(0,.006))),near=smoothstep(-.07,.05,inside(p-off*.06)),far=smoothstep(-.20,.14,inside(p-off*.12));
 float a=sat(con*.52+near*.22+far*.12)*mix(1.,1.5,U_.uNight);
 return float4(mix(float3(.055,.038,.022),float3(0),U_.uNight)*a,a)*.6;}float4 above(float2 p,float d){return float4(0);}
 float shade3(float2 p,float h,float3 L){float2 dir=L.xy/max(L.z,.2);float r=1.;for(int i=1+U_.uFrom;i<=3;i++){float t=.027*float(i)-.012;float k=(H(p+dir*t)-(h+t*.9))/(t+.006);r=min(r,1.-sat(k*1.6));}return r;}
 float3 light(Surf s){Pbr q=pbrDefaults();q.shadow=0.;s.rough=mix(max(s.rough,.60),s.rough,s.m.x);q.f0=.030;q.sss=.22*(.35+s.m.y);q.sssCol=tone(PRI(0),.80,1.3*SKIN);q.envGain=.20;q.coat=.013*(1.-s.m.x);
 float3 L=keyDir();
 float3 c=pbr(s,q);
 float cut=s.m.x;
 float sh=cut>.01?shade3(s.p,s.h,L):1.;
 c*=mix(1.,.46+.54*sh,sat(cut*1.6+.20));
 float2 Lx=normalize(L.xy);
 float face=dot(s.n.xy,Lx);
 c*=1.-cut*sat(-face*1.5)*.46;
 c+=s.albedo*cut*sat(face*1.3)*(U_.uEmo>1&&isAmber(PRI(0))>.5?.55:.85);
 float lip=smoothstep(0.,.10,cut)*(1.-smoothstep(.35,.95,cut))*smoothstep(.30,.75,face);
 c+=tone(SEC(0),.93,.45)*lip*.10*mix(1.,.55,U_.uNight)*smoothstep(60.,120.,U_.uPx);
 float2 off=float2(.008,-.014);
 float gz=texR((s.p+off)*U_.uBake.xy+U_.uBake.zw).a;
 float skinM=(1.-cut)*smoothstep(.02,.28,s.dome)*(1.-.0*s.m.y);
 float ph=gz*58.+sin(gz*23.)*2.2+sin(gz*9.7)*1.1;
 float rings=smoothstep(-.35,.85,sin(ph))-.5;
 float fine=sin(ph*2.7+1.)*.22;
 float2 gd=float2(texR((s.p+off+float2(.05,0.))*U_.uBake.xy+U_.uBake.zw).a-gz,texR((s.p+off+float2(0.,.05))*U_.uBake.xy+U_.uBake.zw).a-gz);gd/=max(length(gd),.022);
 float slope=dot(gd,Lx)*.62+dot(gd,U_.uTilt)*.55+dot(s.n.xy,Lx)*.5;float band=pow(sat(.42+.58*slope),2.6);
 float show=smoothstep(40.,110.,U_.uPx);
 c*=1.+skinM*(rings+fine*.6)*(.055+band*.62)*show;
 c+=tone(SEC(0),.82,SKIN)*skinM*band*sat(rings*2.+fine)*.17*mix(1.,.65,U_.uNight)*show;
 float far=sat(.5-dot(s.p/U_.uHalf,Lx)*.8);
 c+=tone(PRI(0),.66,1.5*SKIN)*cabGlow(s)*(1.-cut)*(.10+.05*band)*mix(1.,.7,U_.uNight);
 c+=tone(SEC(0),.80,SKIN)*s.m.y*(far*.035+band*.10)*(1.-cut)*mix(1.,.55,U_.uNight);
 c=max(c,s.albedo*.62*(1.-cut)*smoothstep(.15,.55,s.dome)*mix(1.,.55,U_.uNight));
 return c;}
void main_(){float2 p=vP_;float d=edgeOf(p,inside(p));float cov=smoothstep(-U_.uAA,U_.uAA,d);float4 g=ground(p,d);float3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):float3(0)))*g.a;float4 under=float4(c,g.a);
 float4 col=under;if(cov>0.){Surf s=surf(p);float3 L=light(s);float3 e=enc(tonemap(L));col=float4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 float4 a=above(p,d);col=float4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=float4(0);}
}; }
fragment float4 nicolo_light(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tShape [[texture(0)]], texture2d<float> tGlyph [[texture(1)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tMat [[texture(3)]], texture2d<float> tGeo [[texture(4)]]) {
  nicolo_light_ns::Pass s{U_, tShape, tGlyph, tRelief, tMat, tGeo, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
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

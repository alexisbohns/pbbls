// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
#include "ClothShared.h"
#define TAU 6.28318531
#define WARM (float3(255,252,244)/255.)
#define SAMPLE(t,u) t.sample(clothLinear,(u),level(0))
#define NEAREST(t,u) t.sample(clothNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace cotton_weave_ns { 
struct Pass {
constant ClothUniforms& U_; texture2d<float> tThread; texture2d<float> tNames; float2 vP_; ClothVertex v_; float4 o0, o1;

float sq(float x){return x*x;}
float wave(float turns){return max(0.,.5+.5*cos(TAU*turns));}  
float hash(float2 p){uint h=uint(int(p.x))*374761393u+uint(int(p.y))*668265263u;h=(h^(h>>13))*1274126177u;return float(h^(h>>16))/4294967296.;}
float vn(float2 p){float2 i=floor(p),u=smoothstep(0.,1.,p-i);return mix(mix(hash(i),hash(i+float2(1,0)),u.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),u.x),u.y);}
float fb(float2 p){return .55*vn(p)+.3*vn(p*2.1+float2(9,0))+.15*vn(p*4.3+float2(0,5));}
float2 pixel(){return floor(vP_*U_.uPerPoint);}
float2 place(){return (pixel()+.5)/U_.uPerPoint;}
float2 tongueAt(float2 p){
 float side=U_.uTongue.x,u=abs(p.x-U_.uCentre.x),inside=side-u;
 if(U_.uTongue.y<=0.){
  float below=p.y-(U_.uCloth.w-side);if(below<0.)return float2(inside,below);
  return float2(side-length(float2(u,below)),(side-5.)*gatan(below,max(u,1e-4)));}
 float lean=side/length(U_.uTongue),foot=(U_.uCloth.w-U_.uTongue.y*(1.-u/side)-p.y)*lean;
 return foot<inside?float2(foot,u/lean+2.1):float2(inside,p.y-U_.uCloth.w);}
float3 edgeAt(float2 p){
 float wander=.7*(vn(float2(p.x/40.,p.y>U_.uCentre.y?4.:8.))-.5);
 if(U_.uTongue.x>0.){float2 t=tongueAt(p);return float3(t.x+wander*.6,t.x,t.y);}
 float top=p.y-U_.uCloth.y,bottom=U_.uCloth.w-p.y,inside=min(top+wander,bottom-wander);
 if(U_.uEnds>.5)inside=min(inside,min(p.x-U_.uCloth.x,U_.uCloth.z-p.x));
 return float3(inside,min(top,bottom),p.x);}
struct Sewn{float d;float along;float across;float whole;float w;float stitch;};  
Sewn sewnAt(float2 p){
 float best=1e9,w=1.,stitch=0.;int2 at=int2(-1,0);float2 from=float2(0);
 for(int m=0;m<U_.uMarkN;m++){
  float2 q=p-U_.uMarks[m].xy,beyond=abs(q)-U_.uMarks[m].zw;if(max(beyond.x,beyond.y)>U_.uReach)continue;
  int row=int(U_.uPens[m].x),count=int(U_.uPens[m].y);
  for(int i=0;i<count;i++){
   float4 s=FETCH(tThread,int2(i,row),0);float2 v=s.zw-s.xy,a=q-s.xy;
   a-=v*clamp(dot(a,v)/max(dot(v,v),1e-10),0.,1.);float d=dot(a,a);  
   if(d<best){best=d;at=int2(i,row);from=q;w=U_.uPens[m].z;stitch=U_.uPens[m].w;}}}
 if(at.x<0)return Sewn{99.,0.,0.,1.,1.,0.};
 float4 s=FETCH(tThread,at,0),way=FETCH(tThread,at+int2(0,1),0);
 float2 v=s.zw-s.xy,a=from-s.xy;float len=length(v),d=sqrt(best);float2 dir=v/max(len,1e-5);
 return Sewn{d,way.x+clamp(dot(a,dir),0.,len),dir.x*a.y-dir.y*a.x<0.?-d:d,way.y,w,stitch};}
float3 yarnAt(float t){return mix(U_.uYarn*.84,mix(U_.uYarn,WARM,.3),clamp(t,0.,1.));}
float3 cottonAt(float soft,float slub,float twill){
 return mix(U_.uDark,U_.uLight,U_.uNight>.5?.25+.3*soft+.2*slub+.25*twill:.3+.25*soft+.2*slub+.25*twill);}
float creaseAt(float2 p,float place,float k){
 float e=min(p.x-U_.uCloth.x,U_.uCloth.z-p.x),y=(p.y-U_.uCloth.y)/(U_.uCloth.w-U_.uCloth.y);if(e>38.)return 0.;
 return .5*k*exp(-sq((y-place-.0009*e*k)/.035))*(1.-smoothstep(8.,38.,e));}
void hem(float3 edge,thread float3& a,thread float& h){
 float c=gmod(edge.z,4.2),e=length(float2(max(0.,abs(c-2.1)-.95),edge.y-5.));if(e>=.45)return;
 h+=.3*sqrt(1.-sq(e/.45));a=mix(a,U_.uHem,.55);}
bool backStitch(Sewn s,thread float3& a,thread float& h){
 float n=max(1.,floor(s.whole/5.2+.5)),span=max(s.whole/n,.01),no=min(floor(s.along/span),n-1.),e=(s.along/span-no-.5)*span;
 float gap=.1*s.w+.12,lo=no<.5?0.:gap,hi=no>n-1.5?0.:gap,mid=(lo-hi)*.5,halfSpan=(span-lo-hi)*.5;
 float dx=max(0.,abs(e-mid)-max(halfSpan-s.w*.62,0.)),k=length(float2(dx*1.5,s.d))/s.w;
 h-=.34*exp(-sq(s.d/(s.w*1.5)));
 if(k>=1.){
  float joint=(e<0.?no<.5:no>n-1.5)?9.:length(float2(span*.5-abs(e),s.d));
  if(s.d<s.w&&s.whole>.4){h-=.45*exp(-sq(joint/(.55*s.w)));a*=1.-.22*exp(-sq(joint/(.5*s.w)));}
  return false;}
 float ply=wave((s.across+e*.5)/(s.w*.78)),v=hash(float2(no+floor(s.whole*7.),3.));
 h+=s.w*.8*sqrt(max(1.-k*k,0.))*(.9+.1*ply)+.07*ply;
 a=yarnAt(.2+.42*ply+.3*v);return true;}
bool stemStitch(Sewn s,float every,float ink,thread float3& a,thread float& h){
 float lean=(s.along+s.across*1.25)/every,c=fract(lean),v=hash(float2(floor(lean),9.));
 h-=.36*exp(-sq(s.d/(s.w*1.6)));if(s.d>=s.w*(.9+.1*sin(3.1416*c)))return false;
 float k=s.d/s.w,swell=pow(max(sin(3.1416*c),0.),.6),ply=wave((s.across-s.along*.35)/(s.w*.62));
 h+=s.w*.72*sqrt(max(1.-k*k,0.))*(.5+.5*swell)+.05*ply;
 a=ink*yarnAt(.02+.55*swell+.2*ply+.23*v);return true;}
bool satinStitch(Sewn s,thread float3& a,thread float& h){
 float lean=(s.along+s.across*.3)/1.02,c=fract(lean),v=hash(float2(floor(lean),11.)),w=s.w*(.93+.14*v);
 h-=.3*exp(-sq(s.d/(s.w*1.4)));if(s.d>=w)return false;
 float k=s.d/w,swell=pow(max(sin(3.1416*c),0.),.7);
 h+=s.w*.5*sqrt(max(1.-k*k,0.))+.2*swell;
 a=yarnAt(.05+.5*swell+.4*v);return true;}
bool sew(Sewn s,thread float3& a,thread float& h){
 if(s.stitch>2.5)return stemStitch(s,1.9,U_.uInk,a,h);
 if(s.stitch>1.5)return satinStitch(s,a,h);
 if(s.stitch>0.5)return stemStitch(s,3.3,1.,a,h);
 return backStitch(s,a,h);}
bool inLetter(int2 at){
 int2 q=at-int2(U_.uNames.xy),size=int2(U_.uNames.zw);
 if(q.x<0||q.y<0||q.x>=size.x||q.y>=size.y)return false;
 return FETCH(tNames,q,0).r>=.5;}
float depthAt(){
 int2 at=int2(pixel());if(!inLetter(at))return 0.;
 float depth=1.;
 for(int j=-6;j<=6;j++)for(int i=-6;i<=6;i++){
  float e=length(float2(float(i),float(j)))/U_.uPerPoint;if(e<depth&&!inLetter(at+int2(i,j)))depth=e;}
 return depth;}
bool letter(float2 p,thread float3& a,thread float& h){
 float depth=depthAt();if(depth<=0.)return false;
 float row=(p.y+p.x*.3)/1.02,st=pow(max(sin(3.1416*fract(row)),0.),.7),v=hash(float2(floor(row),5.));
 h+=.14+.34*sqrt(min(1.,depth/.8))+.17*st;
 a=U_.uInk*yarnAt(.05+.5*st+.4*v);return true;}
void main_(){
 float2 p=place();float3 edge=edgeAt(p);o0=float4(0,edge.x,0,1);o1=float4(0);if(edge.x<-.3)return;
 float twill=wave((p.x+p.y)/1.15);
 float slub=vn(float2(p.x/7.,floor(p.y/.8)*3.1))*.6+vn(float2(floor(p.x/.8)*2.3,p.y/7.))*.4;
 float soft=U_.uTongue.x>0.?fb(float2(p.x/24.+3.,p.y/70.)):fb(float2(p.x/44.+3.,p.y/22.));
 float3 a=cottonAt(soft,slub,twill);
 float h=.045*twill+.05*slub+1.5*soft+.55*(1.-smoothstep(6.2,7.6,edge.y))-.55*(1.-smoothstep(0.,1.6,edge.x));
 hem(edge,a,h);
 if(U_.uEnds>.5)h+=creaseAt(p,.3,1.)+creaseAt(p,.62,-1.)+creaseAt(p,.8,.6);
 bool up=sew(sewnAt(p),a,h);
 if(U_.uNames.w>0.&&letter(p,a,h))up=true;
 o0.x=h;o1=float4(a,up?1.:0.);}

}; }
fragment ClothTwo cotton_weave(ClothVertex v [[stage_in]], constant ClothUniforms& U_ [[buffer(0)]], texture2d<float> tThread [[texture(0)]], texture2d<float> tNames [[texture(2)]]) {
  cotton_weave_ns::Pass s{U_, tThread, tNames, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
#undef TAU
#undef WARM
#undef SAMPLE
#undef NEAREST
#undef FETCH

#define TAU 6.28318531
#define WARM (float3(255,252,244)/255.)
#define SAMPLE(t,u) t.sample(clothLinear,(u),level(0))
#define NEAREST(t,u) t.sample(clothNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace cotton_light_ns { constant float2 TOWARDS[5]={float2(1,2),float2(2,3),float2(3,5),float2(4,6),float2(5,8)};
struct Pass {
constant ClothUniforms& U_; texture2d<float> tRelief; texture2d<float> tDye; float2 vP_; ClothVertex v_; float4 o0, o1;

float sq(float x){return x*x;}
float wave(float turns){return max(0.,.5+.5*cos(TAU*turns));}  
float hash(float2 p){uint h=uint(int(p.x))*374761393u+uint(int(p.y))*668265263u;h=(h^(h>>13))*1274126177u;return float(h^(h>>16))/4294967296.;}
float vn(float2 p){float2 i=floor(p),u=smoothstep(0.,1.,p-i);return mix(mix(hash(i),hash(i+float2(1,0)),u.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),u.x),u.y);}
float fb(float2 p){return .55*vn(p)+.3*vn(p*2.1+float2(9,0))+.15*vn(p*4.3+float2(0,5));}
float2 pixel(){return floor(vP_*U_.uPerPoint);}
float2 place(){return (pixel()+.5)/U_.uPerPoint;}
float2 tongueAt(float2 p){
 float side=U_.uTongue.x,u=abs(p.x-U_.uCentre.x),inside=side-u;
 if(U_.uTongue.y<=0.){
  float below=p.y-(U_.uCloth.w-side);if(below<0.)return float2(inside,below);
  return float2(side-length(float2(u,below)),(side-5.)*gatan(below,max(u,1e-4)));}
 float lean=side/length(U_.uTongue),foot=(U_.uCloth.w-U_.uTongue.y*(1.-u/side)-p.y)*lean;
 return foot<inside?float2(foot,u/lean+2.1):float2(inside,p.y-U_.uCloth.w);}
float3 edgeAt(float2 p){
 float wander=.7*(vn(float2(p.x/40.,p.y>U_.uCentre.y?4.:8.))-.5);
 if(U_.uTongue.x>0.){float2 t=tongueAt(p);return float3(t.x+wander*.6,t.x,t.y);}
 float top=p.y-U_.uCloth.y,bottom=U_.uCloth.w-p.y,inside=min(top+wander,bottom-wander);
 if(U_.uEnds>.5)inside=min(inside,min(p.x-U_.uCloth.x,U_.uCloth.z-p.x));
 return float3(inside,min(top,bottom),p.x);}
int2 texel(){return int2(pixel()-U_.uOrigin);}
float3 slopeAt(int2 at){
 int2 last=int2(U_.uDrawn)-int2(1,1),lo=max(at-int2(1,1),int2(0,0)),hi=min(at+int2(1,1),last);
 float2 l=FETCH(tRelief,int2(lo.x,at.y),0).rg,r=FETCH(tRelief,int2(hi.x,at.y),0).rg;
 float2 t=FETCH(tRelief,int2(at.x,lo.y),0).rg,b=FETCH(tRelief,int2(at.x,hi.y),0).rg;
 return float3(float2(r.x-l.x,b.x-t.x)*U_.uPerPoint/float2(hi-lo),min(min(l.y,r.y),min(t.y,b.y)));}
float lampOn(float2 slope){return max(0.,dot(normalize(float3(-slope,1.)),float3(-.42,-.6,.68)))/.68;}
float4 over(float3 cloth,float cover,float3 shade,float dark){float under=dark*(1.-cover);return float4(cloth*cover+shade*under,cover+under);}
float shadowAt(float2 p){
 float close=smoothstep(-1.2,1.,edgeAt(p-float2(3,5)/6.).x),wide=smoothstep(-7.,3.,edgeAt(p-float2(6,18)/6.).x);
 return 1.-(1.-close*(U_.uNight>.5?.5:.24))*(1.-wide*(U_.uNight>.5?.45:.17));}
float behindThread(int2 at){
 float k=0.;
 for(int i=0;i<5;i++){int2 q=at-int2(floor(TOWARDS[i]/6.*U_.uPerPoint+.5));if(q.x>=0&&q.y>=0&&FETCH(tDye,q,0).a>.5)k+=.2;}
 return k;}
float turnAt(float x){
 float l=x-U_.uCloth.x,r=U_.uCloth.z-x;
 return (1.-.3*exp(-l/1.6))*(1.-.5*exp(-r/2.6))*(1.+.05*exp(-sq((l-7.)/4.)));}
void main_(){
 float2 p=place();int2 at=texel();float cover=smoothstep(-.16,.16,FETCH(tRelief,at,0).g);float3 c=float3(0);
 if(cover>0.){
  float4 dye=FETCH(tDye,at,0);
  float lit=.5+.5*min(1.6,lampOn(slopeAt(at).xy));
  if(dye.a<.5)lit*=1.-.2*behindThread(at);
  if(U_.uEnds>.5)lit*=turnAt(p.x);
  if(U_.uNight>.5)lit*=.84;
  c=min(float3(1),dye.rgb*lit);}
 float dark=cover<1.?shadowAt(p):0.;
 o0=over(c,cover,U_.uNight>.5?float3(0):float3(84,58,32)/255.,dark);}

}; }
fragment float4 cotton_light(ClothVertex v [[stage_in]], constant ClothUniforms& U_ [[buffer(0)]], texture2d<float> tRelief [[texture(3)]], texture2d<float> tDye [[texture(4)]]) {
  cotton_light_ns::Pass s{U_, tRelief, tDye, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef TAU
#undef WARM
#undef SAMPLE
#undef NEAREST
#undef FETCH

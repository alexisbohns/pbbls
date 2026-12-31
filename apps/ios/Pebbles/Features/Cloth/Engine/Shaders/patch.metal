// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
#include "ClothShared.h"
#define TAU 6.28318531
#define WARM (float3(255,252,244)/255.)
#define SAMPLE(t,u) t.sample(clothLinear,(u),level(0))
#define NEAREST(t,u) t.sample(clothNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace patch_weave_ns { 
struct Pass {
constant ClothUniforms& U_; texture2d<float> tThread; texture2d<float> tOutline; float2 vP_; ClothVertex v_; float4 o0, o1;

float sq(float x){return x*x;}
float wave(float turns){return max(0.,.5+.5*cos(TAU*turns));}  
float hash(float2 p){uint h=uint(int(p.x))*374761393u+uint(int(p.y))*668265263u;h=(h^(h>>13))*1274126177u;return float(h^(h>>16))/4294967296.;}
float vn(float2 p){float2 i=floor(p),u=smoothstep(0.,1.,p-i);return mix(mix(hash(i),hash(i+float2(1,0)),u.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),u.x),u.y);}
float fb(float2 p){return .55*vn(p)+.3*vn(p*2.1+float2(9,0))+.15*vn(p*4.3+float2(0,5));}
float2 pixel(){return floor(vP_*U_.uPerPoint);}
float2 place(){return (pixel()+.5)/U_.uPerPoint;}
struct Rim{float inside;float inner;float cloth;float angle;float way;};
float borderOf(){return U_.uRadius*(U_.uStitching==1?.05:.115);}
Rim rimAt(float2 q){
 float rho=length(q),angle=rho>0.?gmod(gatan(q.y,q.x)+TAU,TAU):0.,turn=angle/TAU*1440.;
 int i=min(int(turn),1440);
 float4 a=FETCH(tOutline,int2(i,0),0),b=mix(a,FETCH(tOutline,int2(min(i+1,1440),0),0),turn-float(i));
 float inside=(b.x*U_.uRadius-rho)*a.y;
 if(U_.uScallopN==0)return Rim{inside,inside-borderOf(),inside,angle,b.z};
 float cloth=inside<-.5?min(-.5,(b.w*.975*U_.uRadius-rho)*a.y):inside;
 return Rim{inside,(b.w*.875*U_.uRadius-rho)*a.y,cloth,angle,b.z};}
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
float3 shade(float3 c,float k){return k<0.?mix(c,float3(0),-k):mix(c,WARM,k);}
void embroider(float2 q,Rim r,Sewn s,thread float3& a,thread float& h){
 float R=U_.uRadius,B=R*.15,P=R*.42,up=.13;int k=0;
 if(U_.uGround==0){k=int(floor(r.angle/TAU*16.+.5))&1;up=.11*min(1.,length(q)/(R*.55));}
 if(U_.uGround==2)k=int(floor((q.y-abs(gmod(q.x+P/2.,P)-P/2.)*.72)/B+50.))&1;
 if(U_.uGround==3)k=int(floor((q.y+sin(q.x*TAU/(R*.62))*R*.055)/B+50.5))&1;
 float side=k==1?1.:-1.,row=q.x*.94+side*q.y*.34,len=q.y*.94-side*q.x*.34;
 float st=wave(row/.72),join=abs(gmod(len+floor(row/.72)*1.9,5.)-2.5);
 float clear=clamp((s.d-s.w*1.3)/(R*.16),0.,1.);
 a=shade(shade(U_.uBase,(k==1?up:-.03)*clear),-.12+.2*st-(join>2.3?.12:0.));h=1.+.13*st;}
float2 stitchAt(float way,float off){float c=gmod(way,U_.uTurns.w);return float2(length(float2(max(0.,abs(c-U_.uTurns.w/2.)-U_.uTurns.w*.27),off)),c/1.1);}
void cutEdge(Rim r,thread float3& a,thread float& h){
 h+=.5*(1.-exp(-r.inside/.9))-.4;
 float2 e=stitchAt(r.way,r.inside-U_.uRadius*.085);if(e.x>=.72)return;
 h+=.9*sqrt(1.-sq(e.x/.72));a=shade(U_.uEdge,-.15+.3*wave(e.y+r.inside/TAU));}
float3 borderThread(float way){
 if(U_.uScallopN==0)return U_.uEdge;
 int lobe=int(floor((way-U_.uRound.z)/U_.uRound.x*U_.uRound.y+.5))+2*int(U_.uRound.y);return U_.uScallop[lobe%U_.uScallopN];}
void border(Rim r,thread float3& a,thread float& h){
 float u=clamp(r.inside/(r.inside-r.inner)*2.-1.,-1.,1.),st=wave(r.way*U_.uTurns.x+u*.6),fine=wave(r.way*U_.uTurns.y+u*1.2);
 h=.5+U_.uRadius*.05*sqrt(max(0.,1.-u*u))*(.86+.14*st);a=shade(borderThread(r.way),-.26+.3*st+.12*fine);}
void sink(Rim r,thread float3& a,thread float& h){
 h-=.5*exp(-r.inner/.7);if(U_.uStitching>1)return;
 float2 e=stitchAt(r.way,r.inner-U_.uRadius*.075);if(e.x>=.72)return;
 h+=.9*sqrt(1.-sq(e.x/.72));a=shade(U_.uEdge,-.1+.25*wave(e.y));}
void innerLine(Rim r,thread float3& a,thread float& h){
 float w=U_.uRadius*.025,u=abs(r.inner-U_.uRadius*.055-w)/w;if(u>=1.)return;
 h+=.85*sqrt(1.-u*u);a=shade(U_.uEdge,-.2+.22*wave(r.way*U_.uTurns.z)+.16*(.5+.5*cos(2.*r.angle-1.7)));}
bool satin(Sewn s,float inner,float soft,thread float3& a,thread float& h){
 h-=.35*exp(-sq(s.d/(s.w*1.7)));if(s.d>=s.w*1.08||inner<=0.)return false;
 float row=s.along/.82+s.across/s.w*.34,v=hash(float2(floor(row+.5),floor(s.whole+.5))),k=s.d/(s.w*(.94+.12*v));if(k>=1.)return false;
 float st=sqrt(wave(row));
 h=1.2+soft*.25+s.w*.42*pow(max(1.-k*k,0.),.36)+.17*st;a=shade(U_.uYarn,-.34+.34*st+.12*v);return true;}
void main_(){
 float2 p=place(),q=p-U_.uCentre;Rim r=rimAt(q);o0=float4(0,r.cloth,0,1);o1=float4(0);if(r.inside<-.5)return;
 float twill=wave((q.x+q.y)/1.05),soft=fb(float2(q.x/18.+3.,q.y/18.));
 float3 a=shade(U_.uBase,-.17+.2*twill+.12*soft+.07*(hash(float2(floor((q.x+q.y)/1.05),floor((q.x-q.y)/2.6)))-.5));
 float h=.9+.11*twill+.25*soft;
 Sewn s=sewnAt(p);
 if(r.inner>0.&&U_.uStitching==4)embroider(q,r,s,a,h);
 if(U_.uStitching==1&&U_.uScallopN==0)cutEdge(r,a,h);
 else if(r.inner<0.)border(r,a,h);
 else sink(r,a,h);
 if(U_.uStitching>=3)innerLine(r,a,h);
 bool up=satin(s,r.inner,soft,a,h);
 o0.x=h;o1=float4(a,up?1.:0.);}

}; }
fragment ClothTwo patch_weave(ClothVertex v [[stage_in]], constant ClothUniforms& U_ [[buffer(0)]], texture2d<float> tThread [[texture(0)]], texture2d<float> tOutline [[texture(1)]]) {
  patch_weave_ns::Pass s{U_, tThread, tOutline, v.p, v, float4(0), float4(0)}; s.main_(); return {s.o0, s.o1}; }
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
namespace patch_light_ns { 
struct Pass {
constant ClothUniforms& U_; texture2d<float> tOutline; texture2d<float> tRelief; texture2d<float> tDye; float2 vP_; ClothVertex v_; float4 o0, o1;

float sq(float x){return x*x;}
float wave(float turns){return max(0.,.5+.5*cos(TAU*turns));}  
float hash(float2 p){uint h=uint(int(p.x))*374761393u+uint(int(p.y))*668265263u;h=(h^(h>>13))*1274126177u;return float(h^(h>>16))/4294967296.;}
float vn(float2 p){float2 i=floor(p),u=smoothstep(0.,1.,p-i);return mix(mix(hash(i),hash(i+float2(1,0)),u.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),u.x),u.y);}
float fb(float2 p){return .55*vn(p)+.3*vn(p*2.1+float2(9,0))+.15*vn(p*4.3+float2(0,5));}
float2 pixel(){return floor(vP_*U_.uPerPoint);}
float2 place(){return (pixel()+.5)/U_.uPerPoint;}
struct Rim{float inside;float inner;float cloth;float angle;float way;};
float borderOf(){return U_.uRadius*(U_.uStitching==1?.05:.115);}
Rim rimAt(float2 q){
 float rho=length(q),angle=rho>0.?gmod(gatan(q.y,q.x)+TAU,TAU):0.,turn=angle/TAU*1440.;
 int i=min(int(turn),1440);
 float4 a=FETCH(tOutline,int2(i,0),0),b=mix(a,FETCH(tOutline,int2(min(i+1,1440),0),0),turn-float(i));
 float inside=(b.x*U_.uRadius-rho)*a.y;
 if(U_.uScallopN==0)return Rim{inside,inside-borderOf(),inside,angle,b.z};
 float cloth=inside<-.5?min(-.5,(b.w*.975*U_.uRadius-rho)*a.y):inside;
 return Rim{inside,(b.w*.875*U_.uRadius-rho)*a.y,cloth,angle,b.z};}
int2 texel(){return int2(pixel()-U_.uOrigin);}
float3 slopeAt(int2 at){
 int2 last=int2(U_.uDrawn)-int2(1,1),lo=max(at-int2(1,1),int2(0,0)),hi=min(at+int2(1,1),last);
 float2 l=FETCH(tRelief,int2(lo.x,at.y),0).rg,r=FETCH(tRelief,int2(hi.x,at.y),0).rg;
 float2 t=FETCH(tRelief,int2(at.x,lo.y),0).rg,b=FETCH(tRelief,int2(at.x,hi.y),0).rg;
 return float3(float2(r.x-l.x,b.x-t.x)*U_.uPerPoint/float2(hi-lo),min(min(l.y,r.y),min(t.y,b.y)));}
float lampOn(float2 slope){return max(0.,dot(normalize(float3(-slope,1.)),float3(-.42,-.6,.68)))/.68;}
float4 over(float3 cloth,float cover,float3 shade,float dark){float under=dark*(1.-cover);return float4(cloth*cover+shade*under,cover+under);}
float shadowAt(float2 q){
 float close=smoothstep(-1.3,.8,rimAt(q-float2(5,9)/6.).cloth),wide=smoothstep(-5.5,2.5,rimAt(q-float2(9,20)/6.).cloth);
 return 1.-(1.-close*(U_.uNight>.5?.55:.34))*(1.-wide*(U_.uNight>.5?.45:.24));}
void main_(){
 float2 p=place();int2 at=texel();float inside=FETCH(tRelief,at,0).g;float3 c=float3(0);
 if(U_.uStitching>1)inside+=.12*cos((p.x+p.y)*6.6);
 float cover=smoothstep(-.16,.16,inside);
 if(cover>0.){
  float3 slope=slopeAt(at);if(slope.z<=-.4)slope=float3(0);  
  float lit=(.46+.54*min(1.7,lampOn(slope.xy)))*(U_.uNight>.5?.86:1.);
  c=min(float3(1),FETCH(tDye,at,0).rgb*lit);}
 float dark=cover<1.?shadowAt(p-U_.uCentre):0.;
 o0=over(c,cover,U_.uNight>.5?float3(0):float3(70,46,26)/255.,dark);}

}; }
fragment float4 patch_light(ClothVertex v [[stage_in]], constant ClothUniforms& U_ [[buffer(0)]], texture2d<float> tOutline [[texture(1)]], texture2d<float> tRelief [[texture(3)]], texture2d<float> tDye [[texture(4)]]) {
  patch_light_ns::Pass s{U_, tOutline, tRelief, tDye, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef TAU
#undef WARM
#undef SAMPLE
#undef NEAREST
#undef FETCH

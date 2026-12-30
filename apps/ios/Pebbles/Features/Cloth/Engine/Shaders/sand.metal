// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
#include "ClothShared.h"
#define TAU 6.28318531
#define WARM (float3(255,252,244)/255.)
#define FURROW 4.8
#define SAMPLE(t,u) t.sample(clothLinear,(u),level(0))
#define NEAREST(t,u) t.sample(clothNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace cloth_sand_ns { 
struct Pass {
constant ClothUniforms& U_; texture2d<float> tThread; float2 vP_; ClothVertex v_; float4 o0, o1;

float sq(float x){return x*x;}
float wave(float turns){return max(0.,.5+.5*cos(TAU*turns));}  
float hash(float2 p){uint h=uint(int(p.x))*374761393u+uint(int(p.y))*668265263u;h=(h^(h>>13))*1274126177u;return float(h^(h>>16))/4294967296.;}
float vn(float2 p){float2 i=floor(p),u=smoothstep(0.,1.,p-i);return mix(mix(hash(i),hash(i+float2(1,0)),u.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),u.x),u.y);}
float fb(float2 p){return .55*vn(p)+.3*vn(p*2.1+float2(9,0))+.15*vn(p*4.3+float2(0,5));}
float furrow(float x){return pow(wave(x/FURROW+.5),.8);}
float3 melt(float3 a,float3 b){float3 h=max(float3(0),9.-abs(a-b))/9.;return min(a,b)-h*h*2.25;}
void stonesAt(float2 p0,float2 p1,float2 p2,thread float3& d,thread float3& q){
 d=float3(1e6);q=float3(1e6);
 if(length(p0-180.5)<60.)return;  
 for(int i=0;i<U_.uStoneN;i++){
  float4 s=FETCH(tThread,int2(i%64,i/64),0);
  float3 e=float3(length(p0-s.xy),length(p1-s.xy),length(p2-s.xy))-s.z;
  d=melt(d,e);q=melt(q,e-FURROW*(s.w-1.));}}
float heightAt(float2 p,float d,float q){
 float r=length(p-180.5),slow=vn(p/46.+float2(7,3))-.5,mid=vn(p/19.+float2(40,11))-.5;
 float phase=q+1.4*mid,reach=2.*FURROW,fromRing=r-131.+2.2*slow,away=max(0.,d);
 float force=.17+1.03*exp(-pow(away/15.,1.25)),side=25.+16.*exp(-away/26.),band=1.-smoothstep(side*.45,side,abs(fromRing));
 bool own=phase<reach;
 float edge=own?band+(1.-band)*(1.-smoothstep(0.,reach,phase)):band;
 float words=max(smoothstep(70.,90.,r),1.-smoothstep(3.,8.,d));
 float meet=own?1.:smoothstep(0.,2.4,phase-reach);
 return force*edge*words*(furrow(own?phase:fromRing+FURROW/2.)*meet+.22*vn(p*2.6))+.02*vn(p*2.);}
float bedAt(float2 p,float d){
 float r=length(p-180.5),ring=1.-smoothstep(14.,46.,abs(r-131.)),near=1.-smoothstep(4.,26.,max(0.,d));
 return (1.-(1.-ring)*(1.-near))*max(smoothstep(66.,92.,r),1.-smoothstep(3.,12.,d));}
void main_(){
 float2 p=vP_,px=p+float2(1./3.,0),py=p+float2(0,1./3.);float3 d,q;stonesAt(p,px,py,d,q);
 float h=heightAt(p,d.x,q.x);float2 slope=float2(heightAt(px,d.y,q.y)-h,heightAt(py,d.z,q.z)-h)*3.;
 float l=dot(slope,float2(.55,.83))*bedAt(p,d.x)*(U_.uNight>.5?.95:1.425);if(U_.uNight>.5&&l>0.)l*=1.25;
 float2 border=min(p,361.-p);l*=smoothstep(0.,14.,min(border.x,border.y));
 float3 paper=U_.uPaper,lit=clamp(paper+l*(U_.uNight>.5?float3(95,90,84):float3(105,118,135))/255.,float3(0),float3(1));
 if(U_.uNight>.5)lit=mix(paper,lit,.55);
 float3 up=(lit-paper)/max(1.-paper,float3(1./255.)),down=(paper-lit)/paper;
 float a=clamp(max(max(max(up.x,up.y),up.z),max(max(down.x,down.y),down.z)),0.,1.);
 o0=float4(clamp(lit-paper*(1.-a),float3(0),float3(a)),a);}

}; }
fragment float4 cloth_sand(ClothVertex v [[stage_in]], constant ClothUniforms& U_ [[buffer(0)]], texture2d<float> tThread [[texture(0)]]) {
  cloth_sand_ns::Pass s{U_, tThread, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef TAU
#undef WARM
#undef FURROW
#undef SAMPLE
#undef NEAREST
#undef FETCH

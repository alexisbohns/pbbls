// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
#include "StoneShared.h"
#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))
#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))
#define FETCH(t,u,l) t.read(uint2(u))
namespace geometry_shared_ns { 
struct Pass {
constant StoneUniforms& U_; texture2d<float> tRelief; texture2d<float> tRight; texture2d<float> tLeft; texture2d<float> tUp; texture2d<float> tDown; float2 vP_; StoneVertex v_; float4 o0, o1;

float sat(float x){return clamp(x,0.,1.);}
float H(float2 p){return SAMPLE(tRelief,p*U_.uBake.xy+U_.uBake.zw).r;}
void main_(){float2 p=vP_;float e=U_.uTexel*0.75;int2 at=int2(v_.position.xy);
 float2 r=FETCH(tRight,at,0).rg-FETCH(tLeft,at,0).rg,u=FETCH(tUp,at,0).rg-FETCH(tDown,at,0).rg;
 float2 g=float2(r.x+r.y,u.x+u.y)/(2.*e);float gl=length(g);if(gl>12.)g*=12./gl;
 float3 n=normalize(float3(-g,1.));float h=H(p);
 float ao=0.,cav=0.;const float gold=2.399963;
 for(int i=0;i<40;i++){float f=float(i)+.5;float r=.006+.30*f*f/1600.;float2 o=float2(cos(f*gold),sin(f*gold))*r;float dh=H(p+o)-h;float k=max(0.,dh/(r+.012)-.05);ao+=k/(1.+k);cav+=clamp((dh+H(p-o)-h)/(r+.01),-1.,1.);}
 o0=float4(n.xy,1.-sat(ao/40.*1.5),cav/40.);}
}; }
fragment float4 geometry_shared(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]], texture2d<float> tRelief [[texture(2)]], texture2d<float> tRight [[texture(8)]], texture2d<float> tLeft [[texture(9)]], texture2d<float> tUp [[texture(10)]], texture2d<float> tDown [[texture(11)]]) {
  geometry_shared_ns::Pass s{U_, tRelief, tRight, tLeft, tUp, tDown, v.p, v, float4(0), float4(0)}; s.main_(); return s.o0; }
#undef SAMPLE
#undef NEAREST
#undef FETCH

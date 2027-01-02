#version 300 es
// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
precision highp float;precision highp int;precision highp sampler2D;
in vec2 vP;layout(location=0) out vec4 o0;
#define TAU 6.28318531
#define WARM (vec3(255,252,244)/255.)
float sq(float x){return x*x;}
float wave(float turns){return max(0.,.5+.5*cos(TAU*turns));}  // never a hair below 0: its roots are taken

float hash(vec2 p){uint h=uint(int(p.x))*374761393u+uint(int(p.y))*668265263u;h=(h^(h>>13))*1274126177u;return float(h^(h>>16))/4294967296.;}
float vn(vec2 p){vec2 i=floor(p),u=smoothstep(0.,1.,p-i);return mix(mix(hash(i),hash(i+vec2(1,0)),u.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),u.x),u.y);}
float fb(vec2 p){return .55*vn(p)+.3*vn(p*2.1+vec2(9,0))+.15*vn(p*4.3+vec2(0,5));}

uniform float uPerPoint;  // pixels in one point
vec2 pixel(){return floor(vP*uPerPoint);}
vec2 place(){return (pixel()+.5)/uPerPoint;}

uniform sampler2D tOutline;  // by angle: the rim and its slope, the way round in points, the rim without its scallop
uniform vec2 uCentre;
uniform float uRadius;
uniform int uStitching;      // 1 cut piece, 2 border, 3 inner line, 4 embroidered ground
uniform int uScallopN;       // colours of its thread, 0 without a scallop
// Distances inside the rim, the ground and the cloth's shadow; the angle; the way round.
struct Rim{float inside;float inner;float cloth;float angle;float way;};
float borderOf(){return uRadius*(uStitching==1?.05:.115);}
Rim rimAt(vec2 q){
 float rho=length(q),angle=rho>0.?mod(atan(q.y,q.x)+TAU,TAU):0.,turn=angle/TAU*1440.;
 int i=min(int(turn),1440);
 vec4 a=texelFetch(tOutline,ivec2(i,0),0),b=mix(a,texelFetch(tOutline,ivec2(min(i+1,1440),0),0),turn-float(i));
 float inside=(b.x*uRadius-rho)*a.y;
 if(uScallopN==0)return Rim(inside,inside-borderOf(),inside,angle,b.z);
 // Between two lobes the shadow is that of the cloth under them.
 float cloth=inside<-.5?min(-.5,(b.w*.975*uRadius-rho)*a.y):inside;
 return Rim(inside,(b.w*.875*uRadius-rho)*a.y,cloth,angle,b.z);}

uniform sampler2D tRelief;  // R: height  G: distance inside the cloth
uniform sampler2D tDye;     // the colour; alpha: 1 where thread stands up
uniform vec2 uOrigin;       // the first pixel of the column, among those of the whole cloth
uniform vec2 uDrawn;        // its size in pixels
uniform float uNight;
ivec2 texel(){return ivec2(pixel()-uOrigin);}
// Height's slope, and the least distance inside the cloth of the four places it is taken from.
vec3 slopeAt(ivec2 at){
 ivec2 last=ivec2(uDrawn)-ivec2(1,1),lo=max(at-ivec2(1,1),ivec2(0,0)),hi=min(at+ivec2(1,1),last);
 vec2 l=texelFetch(tRelief,ivec2(lo.x,at.y),0).rg,r=texelFetch(tRelief,ivec2(hi.x,at.y),0).rg;
 vec2 t=texelFetch(tRelief,ivec2(at.x,lo.y),0).rg,b=texelFetch(tRelief,ivec2(at.x,hi.y),0).rg;
 return vec3(vec2(r.x-l.x,b.x-t.x)*uPerPoint/vec2(hi-lo),min(min(l.y,r.y),min(t.y,b.y)));}
// How much of the lamp a slope takes: 1 lying flat.
float lampOn(vec2 slope){return max(0.,dot(normalize(vec3(-slope,1.)),vec3(-.42,-.6,.68)))/.68;}
// The cloth over its shadow, premultiplied.
vec4 over(vec3 cloth,float cover,vec3 shade,float dark){float under=dark*(1.-cover);return vec4(cloth*cover+shade*under,cover+under);}

float shadowAt(vec2 q){
 float close=smoothstep(-1.3,.8,rimAt(q-vec2(5,9)/6.).cloth),wide=smoothstep(-5.5,2.5,rimAt(q-vec2(9,20)/6.).cloth);
 return 1.-(1.-close*(uNight>.5?.55:.34))*(1.-wide*(uNight>.5?.45:.24));}
void main(){
 vec2 p=place();ivec2 at=texel();float inside=texelFetch(tRelief,at,0).g;vec3 c=vec3(0);
 // Thread wound round the edge leaves it a little uneven.
 if(uStitching>1)inside+=.12*cos((p.x+p.y)*6.6);
 float cover=smoothstep(-.16,.16,inside);
 if(cover>0.){
  vec3 slope=slopeAt(at);if(slope.z<=-.4)slope=vec3(0);  // beside bare air there is no height to compare with
  float lit=(.46+.54*min(1.7,lampOn(slope.xy)))*(uNight>.5?.86:1.);
  c=min(vec3(1),texelFetch(tDye,at,0).rgb*lit);}
 float dark=cover<1.?shadowAt(p-uCentre):0.;
 o0=over(c,cover,uNight>.5?vec3(0):vec3(70,46,26)/255.,dark);}

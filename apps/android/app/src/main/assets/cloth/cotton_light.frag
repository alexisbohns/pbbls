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

uniform vec4 uCloth;    // left, top, right, bottom
uniform vec2 uCentre;   // the cloth's middle, and the height of its drawings
uniform vec2 uTongue;   // half width, depth of the cut; no half width: a band
uniform float uEnds;    // 1 when the cloth folds out of sight at both ends
// Distance inside a tongue that hangs from above, and the way along its edge.
vec2 tongueAt(vec2 p){
 float side=uTongue.x,u=abs(p.x-uCentre.x),inside=side-u;
 if(uTongue.y<=0.){
  float below=p.y-(uCloth.w-side);if(below<0.)return vec2(inside,below);
  return vec2(side-length(vec2(u,below)),(side-5.)*atan(below,max(u,1e-4)));}
 float lean=side/length(uTongue),foot=(uCloth.w-uTongue.y*(1.-u/side)-p.y)*lean;
 return foot<inside?vec2(foot,u/lean+2.1):vec2(inside,p.y-uCloth.w);}
// Distance inside the cloth, the same before the cloth is seen to wander, and the way along the edge.
vec3 edgeAt(vec2 p){
 float wander=.7*(vn(vec2(p.x/40.,p.y>uCentre.y?4.:8.))-.5);
 if(uTongue.x>0.){vec2 t=tongueAt(p);return vec3(t.x+wander*.6,t.x,t.y);}
 float top=p.y-uCloth.y,bottom=uCloth.w-p.y,inside=min(top+wander,bottom-wander);
 if(uEnds>.5)inside=min(inside,min(p.x-uCloth.x,uCloth.z-p.x));
 return vec3(inside,min(top,bottom),p.x);}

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

float shadowAt(vec2 p){
 float close=smoothstep(-1.2,1.,edgeAt(p-vec2(3,5)/6.).x),wide=smoothstep(-7.,3.,edgeAt(p-vec2(6,18)/6.).x);
 return 1.-(1.-close*(uNight>.5?.5:.24))*(1.-wide*(uNight>.5?.45:.17));}
// Where the raised thread stands between a point and the lamp: five steps towards it, in sixths of a point.
const vec2 TOWARDS[5]=vec2[5](vec2(1,2),vec2(2,3),vec2(3,5),vec2(4,6),vec2(5,8));
float behindThread(ivec2 at){
 float k=0.;
 for(int i=0;i<5;i++){ivec2 q=at-ivec2(floor(TOWARDS[i]/6.*uPerPoint+.5));if(q.x>=0&&q.y>=0&&texelFetch(tDye,q,0).a>.5)k+=.2;}
 return k;}
// The cloth turns away from the lamp where it folds out of sight.
float turnAt(float x){
 float l=x-uCloth.x,r=uCloth.z-x;
 return (1.-.3*exp(-l/1.6))*(1.-.5*exp(-r/2.6))*(1.+.05*exp(-sq((l-7.)/4.)));}
void main(){
 vec2 p=place();ivec2 at=texel();float cover=smoothstep(-.16,.16,texelFetch(tRelief,at,0).g);vec3 c=vec3(0);
 if(cover>0.){
  vec4 dye=texelFetch(tDye,at,0);
  float lit=.5+.5*min(1.6,lampOn(slopeAt(at).xy));
  if(dye.a<.5)lit*=1.-.2*behindThread(at);
  if(uEnds>.5)lit*=turnAt(p.x);
  if(uNight>.5)lit*=.84;
  c=min(vec3(1),dye.rgb*lit);}
 // Under the cloth no one sees its shadow.
 float dark=cover<1.?shadowAt(p):0.;
 o0=over(c,cover,uNight>.5?vec3(0):vec3(84,58,32)/255.,dark);}

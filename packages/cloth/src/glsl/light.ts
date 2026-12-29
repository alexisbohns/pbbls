/** The light on the cloth, from the top left, and the shadow the cloth casts. */

/** What both kinds of cloth share. `edgeInside` is each one's own distance inside its edge. */
const LIGHT = `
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
`

export const COTTON_LIGHT = `${LIGHT}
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
  if(dye.a<.5)lit*=1.-.34*behindThread(at);
  if(uEnds>.5)lit*=turnAt(p.x);
  if(uNight>.5)lit*=.84;
  c=min(vec3(1),dye.rgb*lit);}
 // Under the cloth no one sees its shadow.
 float dark=cover<1.?shadowAt(p):0.;
 o0=over(c,cover,uNight>.5?vec3(0):vec3(84,58,32)/255.,dark);}
`

export const PATCH_LIGHT = `${LIGHT}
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
`

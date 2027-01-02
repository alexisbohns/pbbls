#version 300 es
// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
precision highp float;precision highp int;precision highp sampler2D;
in vec2 vP;layout(location=0) out vec4 o0;layout(location=1) out vec4 o1;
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

uniform sampler2D tThread;         // two rows a mark, one texel a segment: its ends around the mark's centre, then the way to its start and its stroke's length
uniform vec4 uMarks[8];  // centre xy, half extents zw
uniform vec4 uPens[8];   // first row, segments, half the thread's width, the stitch's code (cotton only)
uniform int uMarkN;
uniform float uReach;              // how far outside a drawing its thread still changes the cloth
struct Sewn{float d;float along;float across;float whole;float w;float stitch;};  // distance to the centre line, way along the stroke, signed distance, the stroke's length, half width, its code
Sewn sewnAt(vec2 p){
 float best=1e9,w=1.,stitch=0.;ivec2 at=ivec2(-1,0);vec2 from=vec2(0);
 for(int m=0;m<uMarkN;m++){
  vec2 q=p-uMarks[m].xy,beyond=abs(q)-uMarks[m].zw;if(max(beyond.x,beyond.y)>uReach)continue;
  int row=int(uPens[m].x),count=int(uPens[m].y);
  for(int i=0;i<count;i++){
   vec4 s=texelFetch(tThread,ivec2(i,row),0);vec2 v=s.zw-s.xy,a=q-s.xy;
   a-=v*clamp(dot(a,v)/max(dot(v,v),1e-10),0.,1.);float d=dot(a,a);  // squared: only the nearest needs its root
   if(d<best){best=d;at=ivec2(i,row);from=q;w=uPens[m].z;stitch=uPens[m].w;}}}
 if(at.x<0)return Sewn(99.,0.,0.,1.,1.,0.);
 // A segment without length has no direction: everything around it is at its start, and it draws a knot.
 vec4 s=texelFetch(tThread,at,0),way=texelFetch(tThread,at+ivec2(0,1),0);
 vec2 v=s.zw-s.xy,a=from-s.xy;float len=length(v),d=sqrt(best);vec2 dir=v/max(len,1e-5);
 return Sewn(d,way.x+clamp(dot(a,dir),0.,len),dir.x*a.y-dir.y*a.x<0.?-d:d,way.y,w,stitch);}

uniform sampler2D tNames;  // R: the letters' cover, one texel a pixel, over the slice uNames
uniform vec4 uNames;       // left, top, width, height, among the pixels of the whole cloth; no height: no names
uniform vec3 uDark,uLight,uYarn,uHem;
uniform float uNight,uInk;
// A thread takes the light unevenly: `t` goes from its shaded plies to its bright ones.
vec3 yarnAt(float t){return mix(uYarn*.84,mix(uYarn,WARM,.3),clamp(t,0.,1.));}
vec3 cottonAt(float soft,float slub,float twill){
 // The night's cloth was dyed: it is a little more uneven.
 return mix(uDark,uLight,uNight>.5?.25+.3*soft+.2*slub+.25*twill:.3+.25*soft+.2*slub+.25*twill);}
// Pulled tight around the card: one long soft crease near each fold.
float creaseAt(vec2 p,float place,float k){
 float e=min(p.x-uCloth.x,uCloth.z-p.x),y=(p.y-uCloth.y)/(uCloth.w-uCloth.y);if(e>38.)return 0.;
 return .5*k*exp(-sq((y-place-.0009*e*k)/.035))*(1.-smoothstep(8.,38.,e));}
// The hem's own small stitches, 5 points in, one every 4.2.
void hem(vec3 edge,inout vec3 a,inout float h){
 float c=mod(edge.z,4.2),e=length(vec2(max(0.,abs(c-2.1)-.95),edge.y-5.));if(e>=.45)return;
 h+=.3*sqrt(1.-sq(e/.45));a=mix(a,uHem,.55);}
// Every thread lies in the cloth and pulls it down on both sides. A stitch that leaves the cloth bare says false.
// Short pieces laid end to end, a whole number to a line, so that no line starts or ends on a gap.
bool backStitch(Sewn s,inout vec3 a,inout float h){
 float n=max(1.,floor(s.whole/5.2+.5)),span=max(s.whole/n,.01),no=min(floor(s.along/span),n-1.),e=(s.along/span-no-.5)*span;
 float gap=.1*s.w+.12,lo=no<.5?0.:gap,hi=no>n-1.5?0.:gap,mid=(lo-hi)*.5,halfSpan=(span-lo-hi)*.5;
 float dx=max(0.,abs(e-mid)-max(halfSpan-s.w*.62,0.)),k=length(vec2(dx*1.5,s.d))/s.w;
 h-=.34*exp(-sq(s.d/(s.w*1.5)));
 if(k>=1.){
  // Between two pieces the thread goes through the cloth, and leaves a small hole.
  float joint=(e<0.?no<.5:no>n-1.5)?9.:length(vec2(span*.5-abs(e),s.d));
  if(s.d<s.w&&s.whole>.4){h-=.45*exp(-sq(joint/(.55*s.w)));a*=1.-.22*exp(-sq(joint/(.5*s.w)));}
  return false;}
 float ply=wave((s.across+e*.5)/(s.w*.78)),v=hash(vec2(no+floor(s.whole*7.),3.));
 h+=s.w*.8*sqrt(max(1.-k*k,0.))*(.9+.1*ply)+.07*ply;
 a=yarnAt(.2+.42*ply+.3*v);return true;}
// A cord of slanted pieces that lap over one another, one `every` so many points.
bool stemStitch(Sewn s,float every,float ink,inout vec3 a,inout float h){
 float lean=(s.along+s.across*1.25)/every,c=fract(lean),v=hash(vec2(floor(lean),9.));
 h-=.36*exp(-sq(s.d/(s.w*1.6)));if(s.d>=s.w*(.9+.1*sin(3.1416*c)))return false;
 float k=s.d/s.w,swell=pow(max(sin(3.1416*c),0.),.6),ply=wave((s.across-s.along*.35)/(s.w*.62));
 h+=s.w*.72*sqrt(max(1.-k*k,0.))*(.5+.5*swell)+.05*ply;
 a=ink*yarnAt(.02+.55*swell+.2*ply+.23*v);return true;}
// Threads side by side across the line, none quite as wide as its neighbour.
bool satinStitch(Sewn s,inout vec3 a,inout float h){
 float lean=(s.along+s.across*.3)/1.02,c=fract(lean),v=hash(vec2(floor(lean),11.)),w=s.w*(.93+.14*v);
 h-=.3*exp(-sq(s.d/(s.w*1.4)));if(s.d>=w)return false;
 float k=s.d/w,swell=pow(max(sin(3.1416*c),0.),.7);
 h+=s.w*.5*sqrt(max(1.-k*k,0.))+.2*swell;
 a=yarnAt(.05+.5*swell+.4*v);return true;}
bool sew(Sewn s,inout vec3 a,inout float h){
 if(s.stitch>2.5)return stemStitch(s,1.9,uInk,a,h);
 if(s.stitch>1.5)return satinStitch(s,a,h);
 if(s.stitch>0.5)return stemStitch(s,3.3,1.,a,h);
 return backStitch(s,a,h);}
bool inLetter(ivec2 at){
 ivec2 q=at-ivec2(uNames.xy),size=ivec2(uNames.zw);
 if(q.x<0||q.y<0||q.x>=size.x||q.y>=size.y)return false;
 return texelFetch(tNames,q,0).r>=.5;}
// How far inside its letter a point stands. Past .8 the thread is at its full height, so nothing farther is searched.
// It goes by whole pixels, six in a point at most, so that two slices never disagree.
float depthAt(){
 ivec2 at=ivec2(pixel());if(!inLetter(at))return 0.;
 float depth=1.;
 for(int j=-6;j<=6;j++)for(int i=-6;i<=6;i++){
  float e=length(vec2(float(i),float(j)))/uPerPoint;if(e<depth&&!inLetter(at+ivec2(i,j)))depth=e;}
 return depth;}
// A name the engine has only as letters: threads side by side across the stem, a touch slanted, in low relief.
bool letter(vec2 p,inout vec3 a,inout float h){
 float depth=depthAt();if(depth<=0.)return false;
 float row=(p.y+p.x*.3)/1.02,st=pow(max(sin(3.1416*fract(row)),0.),.7),v=hash(vec2(floor(row),5.));
 h+=.14+.34*sqrt(min(1.,depth/.8))+.17*st;
 a=uInk*yarnAt(.05+.5*st+.4*v);return true;}
void main(){
 vec2 p=place();vec3 edge=edgeAt(p);o0=vec4(0,edge.x,0,1);o1=vec4(0);if(edge.x<-.3)return;
 float twill=wave((p.x+p.y)/1.15);
 float slub=vn(vec2(p.x/7.,floor(p.y/.8)*3.1))*.6+vn(vec2(floor(p.x/.8)*2.3,p.y/7.))*.4;
 float soft=uTongue.x>0.?fb(vec2(p.x/24.+3.,p.y/70.)):fb(vec2(p.x/44.+3.,p.y/22.));
 vec3 a=cottonAt(soft,slub,twill);
 // A real hem: folded under, so the cloth is thicker along its edge.
 float h=.045*twill+.05*slub+1.5*soft+.55*(1.-smoothstep(6.2,7.6,edge.y))-.55*(1.-smoothstep(0.,1.6,edge.x));
 hem(edge,a,h);
 if(uEnds>.5)h+=creaseAt(p,.3,1.)+creaseAt(p,.62,-1.)+creaseAt(p,.8,.6);
 bool up=sew(sewnAt(p),a,h);
 if(uNames.w>0.&&letter(p,a,h))up=true;
 o0.x=h;o1=vec4(a,up?1.:0.);}

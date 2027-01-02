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

uniform sampler2D tThread;  // one texel a stone: centre xy, radius, intensity
uniform int uStoneN;
uniform vec3 uPaper;
uniform float uNight;
#define FURROW 4.8
float furrow(float x){return pow(wave(x/FURROW+.5),.8);}
// Two distances that melt together where they are within 9 points of each other.
vec3 melt(vec3 a,vec3 b){vec3 h=max(vec3(0),9.-abs(a-b))/9.;return min(a,b)-h*h*2.25;}
// For the three places at once, so that each stone is read a single time: the distance to the nearest stone, and
// the same counted from the end of its furrows, which are two, three or four by its intensity.
void stonesAt(vec2 p0,vec2 p1,vec2 p2,out vec3 d,out vec3 q){
 d=vec3(1e6);q=vec3(1e6);
 if(length(p0-180.5)<60.)return;  // behind the words there is no furrow, whatever the stones: they stay 90 from the middle
 for(int i=0;i<uStoneN;i++){
  vec4 s=texelFetch(tThread,ivec2(i%64,i/64),0);
  vec3 e=vec3(length(p0-s.xy),length(p1-s.xy),length(p2-s.xy))-s.z;
  d=melt(d,e);q=melt(q,e-FURROW*(s.w-1.));}}
// One sand: at each point a single furrow and a single strength, so nothing can add up where the ring meets a stone.
float heightAt(vec2 p,float d,float q){
 float r=length(p-180.5),slow=vn(p/46.+vec2(7,3))-.5,mid=vn(p/19.+vec2(40,11))-.5;
 float phase=q+1.4*mid,reach=2.*FURROW,fromRing=r-131.+2.2*slow,away=max(0.,d);
 // The strength leaves the stones and thins out with distance, and so does the width of the ring.
 float force=.17+1.03*exp(-pow(away/15.,1.25)),side=25.+16.*exp(-away/26.),band=1.-smoothstep(side*.45,side,abs(fromRing));
 bool own=phase<reach;
 float edge=own?band+(1.-band)*(1.-smoothstep(0.,reach,phase)):band;
 // The middle stays smooth behind the words.
 float words=max(smoothstep(70.,90.,r),1.-smoothstep(3.,8.,d));
 // Both furrows are at their lowest where they meet, so the ring's lines stop against the stone's last one.
 float meet=own?1.:smoothstep(0.,2.4,phase-reach);
 return force*edge*words*(furrow(own?phase:fromRing+FURROW/2.)*meet+.22*vn(p*2.6))+.02*vn(p*2.);}
// Where the sand lies, from 0 to 1: the paper around it and behind the words has no grain.
float bedAt(vec2 p,float d){
 float r=length(p-180.5),ring=1.-smoothstep(14.,46.,abs(r-131.)),near=1.-smoothstep(4.,26.,max(0.,d));
 return (1.-(1.-ring)*(1.-near))*max(smoothstep(66.,92.,r),1.-smoothstep(3.,12.,d));}
void main(){
 // The slope is taken over a third of a point.
 vec2 p=vP,px=p+vec2(1./3.,0),py=p+vec2(0,1./3.);vec3 d,q;stonesAt(p,px,py,d,q);
 float h=heightAt(p,d.x,q.x);vec2 slope=vec2(heightAt(px,d.y,q.y)-h,heightAt(py,d.z,q.z)-h)*3.;
 // By day nothing is lighter than the white paper: the shade carries the relief alone, so it is deeper.
 float l=dot(slope,vec2(.55,.83))*bedAt(p,d.x)*(uNight>.5?.95:1.425);if(uNight>.5&&l>0.)l*=1.25;
 vec2 border=min(p,361.-p);l*=smoothstep(0.,14.,min(border.x,border.y));
 vec3 paper=uPaper,lit=clamp(paper+l*(uNight>.5?vec3(95,90,84):vec3(105,118,135))/255.,vec3(0),vec3(1));
 // By night the hollows go all the way to black: a little over half of it, so that the stones lead.
 if(uNight>.5)lit=mix(paper,lit,.55);
 // `lit` is the colour wanted on `paper`; the least alpha that can give it. White has no room above it: nothing to divide by.
 vec3 up=(lit-paper)/max(1.-paper,vec3(1./255.)),down=(paper-lit)/paper;
 float a=clamp(max(max(max(up.x,up.y),up.z),max(max(down.x,down.y),down.z)),0.,1.);
 o0=vec4(clamp(lit-paper*(1.-a),vec3(0),vec3(a)),a);}

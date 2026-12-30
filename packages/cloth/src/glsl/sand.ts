/**
 * The raked sand, as light and shade on the paper `CLOTH.paper`. Everything is in
 * the 361 points of the approved ring, whatever the size it is drawn at.
 */
import { STONES_A_ROW } from "../limits"

export const SAND = `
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
  vec4 s=texelFetch(tThread,ivec2(i%${STONES_A_ROW},i/${STONES_A_ROW}),0);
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
 // \`lit\` is the colour wanted on \`paper\`; the least alpha that can give it. White has no room above it: nothing to divide by.
 vec3 up=(lit-paper)/max(1.-paper,vec3(1./255.)),down=(paper-lit)/paper;
 float a=clamp(max(max(max(up.x,up.y),up.z),max(max(down.x,down.y),down.z)),0.,1.);
 o0=vec4(clamp(lit-paper*(1.-a),vec3(0),vec3(a)),a);}
`

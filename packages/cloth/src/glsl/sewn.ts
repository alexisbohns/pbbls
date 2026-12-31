/** Where a point stands on the thread of the drawings: read from their segments, never from a kept distance. */
import { MAX_MARKS } from "../limits"

export const SEWN = `
uniform sampler2D tThread;         // two rows a mark, one texel a segment: its ends around the mark's centre, then the way to its start and its stroke's length
uniform vec4 uMarks[${MAX_MARKS}];  // centre xy, half extents zw
uniform vec4 uPens[${MAX_MARKS}];   // first row, segments, half the thread's width, the stitch's code (cotton only)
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
`

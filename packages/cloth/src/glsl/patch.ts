/** The patch: its embroidered ground, its border, its inner line and its drawing in satin stitch. */
import { MAX_SCALLOP, OUTLINE_STEPS } from "../limits"

/** The patch's edge, which both passes read. `q` is the place around its centre, in points, y down. */
export const PATCH_EDGE = `
uniform sampler2D tOutline;  // by angle: the rim and its slope, the way round in points, the rim without its scallop
uniform vec2 uCentre;
uniform float uRadius;
uniform int uStitching;      // 1 cut piece, 2 border, 3 inner line, 4 embroidered ground
uniform int uScallopN;       // colours of its thread, 0 without a scallop
// Distances inside the rim, the ground and the cloth's shadow; the angle; the way round.
struct Rim{float inside;float inner;float cloth;float angle;float way;};
float borderOf(){return uRadius*(uStitching==1?.05:.115);}
Rim rimAt(vec2 q){
 float rho=length(q),angle=rho>0.?mod(atan(q.y,q.x)+TAU,TAU):0.,turn=angle/TAU*${OUTLINE_STEPS}.;
 int i=min(int(turn),${OUTLINE_STEPS});
 vec4 a=texelFetch(tOutline,ivec2(i,0),0),b=mix(a,texelFetch(tOutline,ivec2(min(i+1,${OUTLINE_STEPS}),0),0),turn-float(i));
 float inside=(b.x*uRadius-rho)*a.y;
 if(uScallopN==0)return Rim(inside,inside-borderOf(),inside,angle,b.z);
 // Between two lobes the shadow is that of the cloth under them.
 float cloth=inside<-.5?min(-.5,(b.w*.975*uRadius-rho)*a.y):inside;
 return Rim(inside,(b.w*.875*uRadius-rho)*a.y,cloth,angle,b.z);}
`

export const PATCH_WEAVE = `
uniform vec3 uBase,uEdge,uYarn;  // the threads: cloth, border, drawing
uniform vec3 uScallop[${MAX_SCALLOP}];
uniform vec4 uTurns;             // threads per point round the border, coarse, fine, on the inner line; a plain stitch's step
uniform vec3 uRound;             // the way round in points, the lobes of a scallop, the way to the top
uniform int uGround;             // 0 rays, 1 plain, 2 chevrons, 3 waves
vec3 shade(vec3 c,float k){return k<0.?mix(c,vec3(0),-k):mix(c,WARM,k);}
// The ground itself in thread, lighter and darker by turns. Its pattern fades out around the drawing.
void embroider(vec2 q,Rim r,Sewn s,inout vec3 a,inout float h){
 float R=uRadius,B=R*.15,P=R*.42,up=.13;int k=0;
 if(uGround==0){k=int(floor(r.angle/TAU*16.+.5))&1;up=.11*min(1.,length(q)/(R*.55));}
 if(uGround==2)k=int(floor((q.y-abs(mod(q.x+P/2.,P)-P/2.)*.72)/B+50.))&1;
 if(uGround==3)k=int(floor((q.y+sin(q.x*TAU/(R*.62))*R*.055)/B+50.5))&1;
 float side=k==1?1.:-1.,row=q.x*.94+side*q.y*.34,len=q.y*.94-side*q.x*.34;
 float st=wave(row/.72),join=abs(mod(len+floor(row/.72)*1.9,5.)-2.5);
 float clear=clamp((s.d-s.w*1.3)/(R*.16),0.,1.);
 a=shade(shade(uBase,(k==1?up:-.03)*clear),-.12+.2*st-(join>2.3?.12:0.));h=1.+.13*st;}
// Distance to a plain stitch, and the way through it.
vec2 stitchAt(float way,float off){float c=mod(way,uTurns.w);return vec2(length(vec2(max(0.,abs(c-uTurns.w/2.)-uTurns.w*.27),off)),c/1.1);}
// The edge of a cut piece, turned under and held by a plain stitch.
void cutEdge(Rim r,inout vec3 a,inout float h){
 h+=.5*(1.-exp(-r.inside/.9))-.4;
 vec2 e=stitchAt(r.way,r.inside-uRadius*.085);if(e.x>=.72)return;
 h+=.9*sqrt(1.-sq(e.x/.72));a=shade(uEdge,-.15+.3*wave(e.y+r.inside/TAU));}
vec3 borderThread(float way){
 if(uScallopN==0)return uEdge;
 int lobe=int(floor((way-uRound.z)/uRound.x*uRound.y+.5))+2*int(uRound.y);return uScallop[lobe%uScallopN];}
// The thick border: thread wound round the edge.
void border(Rim r,inout vec3 a,inout float h){
 float u=clamp(r.inside/(r.inside-r.inner)*2.-1.,-1.,1.),st=wave(r.way*uTurns.x+u*.6),fine=wave(r.way*uTurns.y+u*1.2);
 h=.5+uRadius*.05*sqrt(max(0.,1.-u*u))*(.86+.14*st);a=shade(borderThread(r.way),-.26+.3*st+.12*fine);}
// Inside the border the ground sinks; the cut piece's stitch follows a scallop there.
void sink(Rim r,inout vec3 a,inout float h){
 h-=.5*exp(-r.inner/.7);if(uStitching>1)return;
 vec2 e=stitchAt(r.way,r.inner-uRadius*.075);if(e.x>=.72)return;
 h+=.9*sqrt(1.-sq(e.x/.72));a=shade(uEdge,-.1+.25*wave(e.y));}
void innerLine(Rim r,inout vec3 a,inout float h){
 float w=uRadius*.025,u=abs(r.inner-uRadius*.055-w)/w;if(u>=1.)return;
 h+=.85*sqrt(1.-u*u);a=shade(uEdge,-.2+.22*wave(r.way*uTurns.z)+.16*(.5+.5*cos(2.*r.angle-1.7)));}
// The drawing in satin stitch: threads laid straight across the line, side by side, never quite as long as each other.
bool satin(Sewn s,float inner,float soft,inout vec3 a,inout float h){
 h-=.35*exp(-sq(s.d/(s.w*1.7)));if(s.d>=s.w*1.08||inner<=0.)return false;
 float row=s.along/.82+s.across/s.w*.34,v=hash(vec2(floor(row+.5),floor(s.whole+.5))),k=s.d/(s.w*(.94+.12*v));if(k>=1.)return false;
 float st=sqrt(wave(row));
 h=1.2+soft*.25+s.w*.42*pow(max(1.-k*k,0.),.36)+.17*st;a=shade(uYarn,-.34+.34*st+.12*v);return true;}
void main(){
 vec2 p=place(),q=p-uCentre;Rim r=rimAt(q);o0=vec4(0,r.cloth,0,1);o1=vec4(0);if(r.inside<-.5)return;
 float twill=wave((q.x+q.y)/1.05),soft=fb(vec2(q.x/18.+3.,q.y/18.));
 vec3 a=shade(uBase,-.17+.2*twill+.12*soft+.07*(hash(vec2(floor((q.x+q.y)/1.05),floor((q.x-q.y)/2.6)))-.5));
 float h=.9+.11*twill+.25*soft;
 Sewn s=sewnAt(p);
 if(r.inner>0.&&uStitching==4)embroider(q,r,s,a,h);
 if(uStitching==1&&uScallopN==0)cutEdge(r,a,h);
 else if(r.inner<0.)border(r,a,h);
 else sink(r,a,h);
 if(uStitching>=3)innerLine(r,a,h);
 bool up=satin(s,r.inner,soft,a,h);
 o0.x=h;o1=vec4(a,up?1.:0.);}
`

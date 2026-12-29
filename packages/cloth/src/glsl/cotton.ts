/** The cotton of the bands and tongues: its weave, its hem, the drawings sewn on it and the names. */

/** The cloth's edge, which both passes read. Lengths are points in the picture, y down. */
export const COTTON_EDGE = `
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
`

export const COTTON_WEAVE = `
uniform sampler2D tNames;  // R: the letters' cover, one texel a pixel, over the slice uNames
uniform vec4 uNames;       // left, top, width, height, among the pixels of the whole cloth; no height: no names
uniform vec3 uDark,uLight,uYarn,uHem;
uniform float uNight;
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
// The thread lies in the cloth and pulls it down on both sides.
bool sew(Sewn s,inout vec3 a,inout float h){
 h-=.5*exp(-sq(s.d/(s.w*1.9)));if(s.d>=s.w)return false;
 float k=s.d/s.w,lay=wave(s.along/(s.w*1.25)+s.across/s.w*.62),fine=wave(s.along/.55+s.across/s.w*1.4);
 h+=s.w*.62*pow(max(1.-k*k,0.),.42)*(.84+.16*lay)+.045*fine;
 a=mix(mix(uYarn,vec3(0),.22),mix(uYarn,WARM,.2),.3+.3*lay+.4*fine);return true;}
bool inLetter(ivec2 at){
 ivec2 q=at-ivec2(uNames.xy),size=ivec2(uNames.zw);
 if(q.x<0||q.y<0||q.x>=size.x||q.y>=size.y)return false;
 return texelFetch(tNames,q,0).r>=.5;}
// How far inside its letter a point stands. Past .95 the thread is at its full height, so nothing farther is searched.
// It goes by whole pixels, six in a point at most, so that two slices never disagree.
float depthAt(){
 ivec2 at=ivec2(pixel());if(!inLetter(at))return 0.;
 float depth=1.;
 for(int j=-6;j<=6;j++)for(int i=-6;i<=6;i++){
  float e=length(vec2(float(i),float(j)))/uPerPoint;if(e<depth&&!inLetter(at+ivec2(i,j)))depth=e;}
 return depth;}
// Small letters: threads side by side across the stem, a touch slanted.
bool letter(vec2 p,inout vec3 a,inout float h){
 float depth=depthAt();if(depth<=0.)return false;
 float row=(p.y+p.x*.22)/.62,st=wave(row),v=hash(vec2(floor(row+.5),5.));
 h+=.3+.75*sqrt(min(1.,depth/.95))+.07*st;
 a=mix(mix(uYarn,vec3(0),.2),mix(uYarn,WARM,.2),.2+.6*st+.2*v);return true;}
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
`

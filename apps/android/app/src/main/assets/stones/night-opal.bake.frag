#version 300 es
// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
#define BAKE 1
precision highp float; precision highp int; precision highp sampler2D;
in vec2 vP; layout(location=0) out vec4 o0; layout(location=1) out vec4 o1;
uniform sampler2D tShape;   // R: signed distance to the silhouette (+inside)  G: inflated membrane u (0 at the rim, 1 at the summit)
uniform sampler2D tGlyph;   // R: distance to the glyph's centre line  G: 0..1 position along the drawing order (for carving animations)
uniform sampler2D tRelief;  // bake 0: R height  GBA masks m.xyz (yours)
uniform sampler2D tMat;     // bake 1: RGB albedo (linear)  A roughness
uniform sampler2D tGeo;     // bake 2: RG normal.xy  B ambient occlusion  A cavity (+ in hollows, - on ridges)
uniform vec4 uBake;       // where the bake textures lie: uv = p * xy + zw
uniform vec3 uPal[15];      // 3 emotions × (primary, secondary, light, shaded, dark), linear RGB
uniform vec3 uFam[35];      // all 7 families × 5 slots, order: 0 joy 1 pride 2 anger 3 fear 4 shame 5 sadness 6 peace
uniform vec3 uWeight;       // emotion weights, sum 1
uniform int uEmo;           // how many emotions: 1..3
uniform float uSeed;        // 0..1000, one per pebble
uniform int uSize;          // intensity 0 small 1 medium 2 large 3 month
uniform int uPol;           // -1 lava, 0 river, 1 gem
uniform vec2 uHalf;         // half width / half height of the silhouette box
uniform vec2 uTilt;         // -1..1, the phone's (or pointer's) lean
uniform float uPx;          // on-screen width of the longest side, CSS px → level of detail
uniform float uAA;          // half a device pixel, in p units
uniform float uGw;          // glyph half stroke width, p units (already floored to stay legible at uPx)
uniform vec4 uGbox;         // glyph centre xy, half extents zw, p units
uniform float uGs;            // glyph scale (internal)
uniform float uGlyph;       // 1 if there is a glyph
uniform float uNight;       // 0 paper, 1 night
uniform float uT;           // seconds, ONLY for ceremonies (0 at rest)
uniform float uK;           // ceremony progress 0..1 (1 at rest)
uniform vec4 uPlanes[48];   // cut gem: outward unit normal xyz, offset w (n·x<=w)
uniform int uPlaneN;
uniform vec4 uData[32];     // free per-concept data (month stones…)
uniform int uDataN;
uniform int uFrom;          // always 0, never set. A loop that starts from it is built once by a phone's compiler; started
                            // from a constant it is copied out once per turn, and a material takes twice as long to prepare
#define PI 3.14159265
float sat(float x){return clamp(x,0.,1.);} vec3 sat3(vec3 x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,-s,s,c);}
// ── hash & noise ──
// Every argument is snapped to 1/64, then mixed with integers only (PCG): the same bits on every GPU, so a stone
// has the same grain in a browser, on an iPhone and on an Android phone. In the layouts, hash() in math.ts is h11.
uvec3 pcg(uvec3 v){v=v*1664525u+1013904223u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;v^=v>>16u;v.x+=v.y*v.z;v.y+=v.z*v.x;v.z+=v.x*v.y;return v>>8u;}
uint sn(float x){return uint(int(floor(x*64.+.5)));}
#define U24 (1./16777216.)
float h11(float p){return float(pcg(uvec3(sn(p),11u,101u)).x)*U24;}
float h21(vec2 p){return float(pcg(uvec3(sn(p.x),sn(p.y),211u)).x)*U24;}
vec2 h22(vec2 p){return vec2(pcg(uvec3(sn(p.x),sn(p.y),223u)).xy)*U24;}
float h31(vec3 p){return float(pcg(uvec3(sn(p.x),sn(p.y),sn(p.z))).x)*U24;}
vec3 h33(vec3 p){return vec3(pcg(uvec3(sn(p.x),sn(p.y),sn(p.z))+7u))*U24;}
vec2 g2(vec2 i){float a=h21(i)*6.2831853;return vec2(cos(a),sin(a));}
float noise(vec2 p){vec2 i=floor(p),f=fract(p),u=f*f*f*(f*(f*6.-15.)+10.);  // gradient noise, 0..1, mean .5, no grid blocks
 vec4 c;for(int k=uFrom;k<4;k++){vec2 o=vec2(k&1,k>>1);c[k]=dot(g2(i+o),f-o);}  // the four corners
 return sat(.5+mix(mix(c.x,c.y,u.x),mix(c.z,c.w,u.x),u.y)*.78);}
float vnoise3(vec3 p){vec3 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);
 vec4 a,b;for(int k=uFrom;k<4;k++){vec3 o=vec3(k&1,k>>1,0);a[k]=h31(i+o);o.z=1.;b[k]=h31(i+o);}
 a=mix(a,b,f.z);return mix(mix(a.x,a.y,f.x),mix(a.z,a.w,f.x),f.y);}
float fbm(vec2 p,int o){float a=.5,s=0.;for(int i=uFrom;i<8;i++){if(i>=o)break;s+=a*noise(p);p=mat2(1.6,1.2,-1.2,1.6)*p+7.3;a*=.5;}return s;}   // ~0..1, mean .5
float fbm3(vec3 p,int o){float a=.5,s=0.;for(int i=uFrom;i<8;i++){if(i>=o)break;s+=a*vnoise3(p);p=p*2.02+vec3(5.2,1.3,8.1);a*=.5;}return s;}
float ridge(vec2 p,int o){float a=.5,s=0.;for(int i=uFrom;i<8;i++){if(i>=o)break;s+=a*(1.-abs(2.*noise(p)-1.));p=mat2(1.6,1.2,-1.2,1.6)*p+3.1;a*=.5;}return s;}
// Voronoi: x = F1 distance, y = distance to the nearest cell BORDER (true, straight), zw = cell id hash
vec4 voro(vec2 x){vec2 n=floor(x),f=fract(x),mg,mr;float md=8.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+uFrom;j<=2;j++)for(int i=-2+uFrom;i<=2;i++){vec2 g=mg+vec2(i,j),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return vec4(sqrt(md),b,h22(n+mg+17.));}
// ── shape & glyph ──
#ifdef BAKE
// The bake reads the 256² fields through a smooth bicubic, so polished domes have continuous normals.
vec4 shapeAt(vec2 p){vec2 q=(p/3.2+.5)*256.-.5,i=floor(q),f=q-i;vec2 w0=(1.-f)*(1.-f)*(1.-f)/6.,w1=(4.-6.*f*f+3.*f*f*f)/6.,w3=f*f*f/6.,w2=1.-w0-w1-w3;vec4 s=vec4(0);
 for(int y=uFrom;y<4;y++){float wy=y==0?w0.y:y==1?w1.y:y==2?w2.y:w3.y;for(int x=uFrom;x<4;x++){float wx=x==0?w0.x:x==1?w1.x:x==2?w2.x:w3.x;s+=wx*wy*texelFetch(tShape,clamp(ivec2(i)+ivec2(x-1,y-1),ivec2(0),ivec2(255)),0);}}return s;}
#else
vec4 shapeAt(vec2 p){return texture(tShape,p/3.2+.5);}
#endif
float inside(vec2 p){return shapeAt(p).r;}
float dome(vec2 p){return sqrt(max(shapeAt(p).g,0.));}              // 0 at the rim (vertical wall) → 1 at the summit
float gBlank=0.; // 1 = read the stone as it was before the tool (ceremonies)
uniform float uBlank; // same, for the bake
// Past the edge of the drawing's texture the distance goes on: from the edge sample back to the point of the line
// it measured (down its own slope), then from there to here. No step, so no rectangle shows around a sign up close.
vec2 signAt(vec2 p){if(uGlyph<.5)return vec2(9.,0.);vec2 q=(p-uGbox.xy)/uGs*.5+.5,e=clamp(q,.002,.998);vec2 t=texture(tGlyph,e).rg;t.r*=uGs/1.18;
 if(q!=e){const float h=.004;vec2 k=clamp(q,.008,.992);vec2 g=vec2(texture(tGlyph,k+vec2(h,0)).r-texture(tGlyph,k-vec2(h,0)).r,texture(tGlyph,k+vec2(0,h)).r-texture(tGlyph,k-vec2(0,h)).r);
  t.r=length((q-e)*2.*uGs+g/max(length(g),1e-5)*t.r);}if(gBlank+uBlank>.5)t.r=max(t.r,uGw*3.6);return t;} // blank keeps the calm field around the sign, only the groove is gone
// The sign as a matter reads it. In a dark stone the matters keep away from it: rawCut alone breaks it open.
vec2 glyphAt(vec2 p){vec2 t=signAt(p);if(uPol<0)t.x=max(t.x,uGw*4.8);return t;}
// 0 at the sizes of a page, 1 in a close view: gates what only shows up close.
float closeUp(){return smoothstep(280.,560.,uPx);}
// Which wall of a cut p stands on: +1 next to the lamp, -1 across (Ld points to the lamp). d = glyphAt(p).x.
// The slope of the distance flips on the middle line between two strokes; up close it is taken wider, so it turns softly.
float wallFace(vec2 p,float d,vec2 Ld){float e=uAA*1.5;vec2 g=vec2(glyphAt(p+vec2(e,0)).x,glyphAt(p+vec2(0,e)).x)-d;float f=dot(g/max(length(g),1e-5),Ld);
 float z=closeUp();if(z>0.){float r=max(uGw*.6,e);vec2 w=vec2(glyphAt(p+vec2(r,0)).x-glyphAt(p-vec2(r,0)).x,glyphAt(p+vec2(0,r)).x-glyphAt(p-vec2(0,r)).x)/(2.*r);
  f=mix(f,dot(w/max(length(w),1.),Ld),z);}
 return f;}
// The distance to the drawing with its ridge lines rounded off up close, for wide soft shading around a cut.
float softDist(vec2 p,float d){float z=closeUp();if(z<=0.)return d;float r=uGw*.8;
 return mix(d,.25*(glyphAt(p+vec2(r,r*.4)).x+glyphAt(p-vec2(r,r*.4)).x+glyphAt(p+vec2(-r*.4,r)).x+glyphAt(p-vec2(-r*.4,r)).x),z);}
// The hand's swell along a stroke. "along" jumps where two strokes are equally near, so up close it is read from the place instead.
float swell(vec2 p,vec2 at){float n=noise(at);float z=closeUp();return z>0.?mix(n,noise(p*11.+uSeed*.37),z):n;}
// Groove profiles: 0 outside → 1 at the bottom. w = half width.
float cutV(float d,float w){return sat(1.-d/w);}                      // chisel, V section
float cutU(float d,float w){return sqrt(sat(1.-sq(d/w)));}            // rounded gouge
float cutFlat(float d,float w,float wall){return 1.-smoothstep(w-wall,w,d);} // flat-bottomed (inlay, enamel)
int gemTop(vec2 p,out float z){z=1e3;int k=-1;for(int i=uFrom;i<48;i++){if(i>=uPlaneN)break;vec4 P=uPlanes[i];if(P.z<=.001)continue;float t=(P.w-dot(P.xy,p))/P.z;if(t<z){z=t;k=i;}}return k;}
// ── colour ──
#define PRI(i) uPal[(i)*5]
#define SEC(i) uPal[(i)*5+1]
#define LIT(i) uPal[(i)*5+2]
#define SHA(i) uPal[(i)*5+3]
#define DRK(i) uPal[(i)*5+4]
// any family by index and slot (0 primary 1 secondary 2 light 3 shaded 4 dark); FAMP = primary
vec3 fam(int f,int slot){return uFam[f*5+slot];}
#define FAMP(f) fam(f,0)
float lum(vec3 c){return dot(c,vec3(.2126,.7152,.0722));}
vec3 toLab(vec3 c){float l=.4122214708*c.r+.5363325363*c.g+.0514459929*c.b,m=.2119034982*c.r+.6806995451*c.g+.1073969566*c.b,s=.0883024619*c.r+.2817188376*c.g+.6299787005*c.b;
 l=pow(max(l,0.),1./3.);m=pow(max(m,0.),1./3.);s=pow(max(s,0.),1./3.);return vec3(.2104542553*l+.7936177850*m-.0040720468*s,1.9779984951*l-2.4285922050*m+.4505937099*s,.0259040371*l+.7827717662*m-.8086757660*s);}
vec3 fromLab(vec3 c){float l=c.x+.3963377774*c.y+.2158037573*c.z,m=c.x-.1055613458*c.y-.0638541728*c.z,s=c.x-.0894841775*c.y-1.2914855480*c.z;l=l*l*l;m=m*m*m;s=s*s*s;
 return max(vec3(4.0767416621*l-3.3077115913*m+.2309699292*s,-1.2684380046*l+2.6097574011*m-.3413193965*s,-.0041960863*l-.7034186147*m+1.7076147010*s),0.);}
vec3 mixLab(vec3 a,vec3 b,float t){return fromLab(mix(toLab(a),toLab(b),t));}
// What lies in the cut of a dark stone: a dull mineral of the feeling, never a metal nor a lamp.
vec3 dulled(vec3 c){vec3 k=toLab(max(c,vec3(0)));k.x-=max(k.x-.30,0.)*.46;k.yz*=.46;return fromLab(k);}
// The emotion's hue at a chosen OKLab lightness (0..1) and chroma gain. The way to get luminous or deep versions of a dull palette tone.
vec3 tone(vec3 c,float L,float chroma){vec3 k=toLab(c);k.x=L;k.yz*=chroma;return fromLab(k);}
// ── light ──
// The studio, turning with uTilt: a large soft window up-left, a cool strip right, warm paper bounce below.
mat3 tiltM(){vec2 t=uTilt*.42;float cx=cos(t.y),sx=sin(t.y),cy=cos(t.x),sy=sin(t.x);return mat3(cy,sx*sy,-cx*sy,0.,cx,sx,sy,-sx*cy,cx*cy);}
vec3 keyDir(){return normalize(tiltM()*normalize(vec3(-.52,.66,.72)));}
vec3 paper(){return mix(vec3(.855,.825,.75),vec3(.012,.012,.014),uNight);}
vec3 env(vec3 d,float rough){d=d*tiltM();  // inverse rotation
 float r=rough*.9+.02;
 vec3 sky=mix(vec3(.42,.43,.46),vec3(.10,.105,.125),uNight),low=mix(paper()*.55,vec3(.03,.028,.03),uNight);
 vec3 c=mix(low,sky,smoothstep(-.7-r,.7+r,d.y*.75+d.z*.35));
 vec3 K=normalize(vec3(-.50,.66,.62)),X=normalize(cross(vec3(0,1,0),K)),Y=cross(K,X);
 float a=dot(d,K);vec2 q=vec2(dot(d,X),dot(d,Y))/max(a,.05);
 q=rot((h11(uSeed+3.)-.5)*.5)*q;float e=.05+r*1.1;vec2 w=vec2(.30+.10*h11(uSeed),.36+.12*h11(uSeed+1.));
 float win=smoothstep(w.x+e,w.x-e,abs(q.x))*smoothstep(w.y+e,w.y-e,abs(q.y))*step(0.,a);
 c+=vec3(1.,.965,.90)*win*mix(.28,1.,smoothstep(-.5,.42,q.y+q.x*.35))*mix(6.2,1.3,sqrt(r)); // graded: bright at its top edge, fading down
 vec3 S=normalize(vec3(.86,.05,.35));float sa=dot(d,S);vec2 sp=vec2(dot(d,normalize(cross(vec3(0,1,0),S))),d.y);
 c+=vec3(.80,.90,1.)*smoothstep(.10+e,.10-e,abs(sp.x))*smoothstep(.6+e,.6-e,abs(sp.y))*step(0.,sa)*mix(1.8,.35,sqrt(r));
 return c;}
float fresR(float c,float f0,float r){return f0+(max(1.-r,f0)-f0)*pow(1.-sat(c),5.);}
float fres(float c,float f0){return f0+(1.-f0)*pow(1.-sat(c),5.);}
float ggx(float nh,float a){a*=a;float k=nh*nh*(a*a-1.)+1.;return a*a/(PI*k*k);}
// Thin film / diffraction colour for a phase (iridescence, labradorescence, opal fire)
vec3 spectrum(float t){return sat3(vec3(1.-abs(t*4.-3.)*.9+ .55*sat(1.-abs(t*8.-.4)),1.3-abs(t*4.-2.),1.25-abs(t*4.-.95)));}
vec3 tonemap(vec3 c){c=max(c,0.);return mix(c,.62+.38*(1.-exp(-(c-.62)/.38)),step(.62,c));} // colour-faithful below .62, soft shoulder above
vec3 enc(vec3 c){return mix(1.055*pow(max(c,0.),vec3(1./2.4))-.055,12.92*c,step(c,vec3(.0031308)));}

struct Bake{float h;vec3 m;vec3 albedo;float rough;};

float edgeOf(vec2 p,float d){
 float fine=mix(.75,1.,smoothstep(40.,110.,uPx));
 vec2 q=p+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+4.))-.5)*.055*fine;
 for(int i=20+uFrom;i<28;i++){vec4 F=uData[i];if(F.z<5.)d=min(d,F.z+.045*(1.-fine)/.65-dot(F.xy,q));}
 d-=(noise(p*7.+uSeed)*.022+noise(p*23.+uSeed)*.012+sq(noise(p*3.3+uSeed*2.))*.030+noise(p*61.)*.003)*fine;
 return d;}

float smallness(){return 1.-smoothstep(48.,110.,uPx);}
float greyness(){return 1.-sat(length(toLab(PRI(0)).yz)*14.);}
float warmness(){vec3 k=toLab(PRI(0));return sat(k.z*11.)*sat(1.-abs(k.y)*9.);}   // ambers: they must never go brown

// cracks under the skin: one or two per stone, each starting at the rim and dying before the field
float crazeLine(vec2 p,float k){
 float a=h11(uSeed+31.+k*7.)*6.283;vec2 rad=vec2(cos(a),sin(a));
 vec2 q=p-rad*uHalf*.90;
 float b=a+3.1416+(h11(uSeed+32.+k*7.)-.5)*2.0;vec2 dir=vec2(cos(b),sin(b));
 float t=dot(q,dir),x=dot(q,vec2(-dir.y,dir.x));
 x+=(noise(p*7.+uSeed+k*5.)-.5)*.085+(noise(p*27.+uSeed+k*9.)-.5)*.022;
 float run=smoothstep(.34,.08,abs(t-.04));
 float w=max(.0042*run,uAA*.35);
 return (1.-smoothstep(w*.4,w+uAA*.6,abs(x)))*run;}
float crazeAt(vec2 p){if(uPx<90.)return 0.;
 float c=max(crazeLine(p,0.),crazeLine(p,1.)*.85);
 if(h11(uSeed+47.)>.45)c=max(c,crazeLine(p,2.)*.7);
 return c;}

float seamAng(){return .60+(h11(uSeed)-.5)*.24;}                 // the fire climbs to the right
vec2 seamUV(vec2 p){float a=seamAng();vec2 u=vec2(cos(a),sin(a));return vec2(dot(p,u),dot(p,vec2(u.y,-u.x)));}  // along, across (down-right +)
float tinyF(){return 1.-smoothstep(58.,72.,uPx);}
// a colour of the fire: the hue of feeling e, turned a little, at full spectral saturation
vec3 fireOf(int e,float turn,float L){vec3 base=PRI(0);if(e==1)base=PRI(1);if(e==2)base=PRI(2);
 vec3 k=toLab(base);float a=atan(k.z,k.y)+turn,C=.19;
 float grey=1.-sat(length(k.yz)*14.);
 if(grey>.5){a=1.25+turn*.6;C=.022;L+=.06;}                                  // shame: a silver fire
 else{float warm=sat(k.z*11.)*sat(1.-abs(k.y)*9.);if(warm>.3){L+=.07;C=.17;a+=.06;}}
 return fromLab(vec3(L,C*cos(a),C*sin(a)));}
// the black body and its rind, barely tinted: the colour is in the fire and the sign
vec3 potch(float L,float C){C*=.45;vec3 k=toLab(PRI(0));return fromLab(vec3(L,k.y*C,k.z*C));}
// the colour the black body shows when light gets into it: honey, rose, green
vec3 depthOf(float L){vec3 k=toLab(PRI(0));float c=length(k.yz);vec2 h=k.yz/max(c,1e-4);
 float warm=smoothstep(.3,.8,warmness()),on=sat(c*16.);h=normalize(h+vec2(-h.y,h.x)*.22*warm);
 return fromLab(vec3(L+.10*warm,h*on*L*(.31-.02*warm)*.55));}
// signed distance into the polished face (+ inside), with the scallops where it was broken back
float faceAt(vec2 p,float e){
 float tiny=tinyF();
 float w=(uSize==0?.100:(uSize==1?.112:.122))+.15*sq(noise(p*1.9+uSeed*3.))-.035;
 float ch=abs(noise(p*5.2+uSeed)-.5)*.11+abs(noise(p*16.+uSeed+2.)-.5)*.055+(ridge(p*3.4+uSeed*5.,2)-.55)*.055;
 float f=e-(w*mix(1.,.95,tiny))-ch*mix(1.,.5,tiny)+.02;
 // one side kept more of its matrix
 float a=h11(uSeed+5.)*.9+1.9;
 f=min(f,uHalf.x*(uSize==0?.66:.62)-dot(p,vec2(cos(a),sin(a)))+(noise(p*4.+uSeed)-.5)*.20+(noise(p*14.+uSeed)-.5)*.07+mix(0.,.10,tiny));
 // the drawing is always cut in polished stone
 float g=glyphAt(p).x;
 return max(f,min(uGw*mix(3.4,2.4,tiny)-g+(noise(p*11.+uSeed)-.5)*.05,e-.05));}
// the trail: x = how far inside (0..1), y = its own along-coordinate
float seamV(float u){return clamp(uData[17].x-(uSize==0?.34:(uSize==1?.37:.43)),.22,.46)+.085*sin(u*3.1+uSeed)+(noise(vec2(u*3.5,uSeed))-.5)*.16;}
// 0..1 along the stretch that shows
float along(float u){return (u-uData[18].x)/max(uData[18].y-uData[18].x,.2);}
// which feeling a point of the fire belongs to: the first, except the upper third, which is the second's
int fireEm(vec2 p,float u,float j){if(uEmo<2)return 0;
 float t=along(u)+((noise(p*8.+uSeed+21.)-.5)*.20+(j-.5)*.20);
 return t>.63?1:0;}
// five angular chips at fixed places along the trail, in the trail's own bent coordinates
float thirdAt(vec2 p){
 vec2 wp=p+(vec2(noise(p*2.6+uSeed),noise(p*2.6+uSeed+7.))-.5)*.20+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+3.))-.5)*.065;
 vec2 s=seamUV(wp);s.y-=seamV(s.x);
 s+=(vec2(noise(p*34.+uSeed+5.),noise(p*34.+uSeed+8.))-.5)*.020;
 float u3=mix(uData[18].x,uData[18].y,.34),m=0.;
 for(int i=uFrom;i<5;i++){float k=float(i),h=h11(uSeed+61.+k*3.7),h2=h11(uSeed+83.+k*5.3);
  vec2 q=rot(h*6.283)*(s-vec2(u3+(k-2.)*.078+(h2-.5)*.045,(fract(h*7.31)-.5)*.105));
  q.x*=.80;
  float d=max(max(abs(q.x),q.x*.5+q.y*.87),q.x*.5-q.y*.87);
  float r=(.019+.015*h2)*(uSize==2?1.12:1.);
  m=max(m,smoothstep(r+uAA,r-uAA,d));}
 return m;}
vec2 trailAt(vec2 p){
 float tiny=0.;                                   // one trail: same course, width and ends at 34 px as at 250
 vec2 wp=p+(vec2(noise(p*2.6+uSeed),noise(p*2.6+uSeed+7.))-.5)*.20+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+3.))-.5)*.065*(1.-tiny);
 vec2 s=seamUV(wp);float u=s.x;
 float v0=seamV(u);
 float wmax=(uSize==0?.122:(uSize==1?.142:.180))*mix(1.,1.55,tiny);
 float lo=uSize==0?-.46:(uSize==1?-.72:-1.3),hi=uSize==0?.62:(uSize==1?.84:1.3);
 float ends=smoothstep(lo,lo+.48,u)*smoothstep(hi,hi-.40,u);
 float w=wmax*(.55+.95*noise(vec2(u*3.1+4.,uSeed*.7)))*(.25+.75*ends);
 float r=abs(s.y-v0)/max(w,1e-3);
 r+=((noise(vec2(u*9.,s.y*14.)+uSeed)-.5)*.9+(noise(vec2(u*24.,s.y*40.)+uSeed)-.5)*.55)*(1.-tiny);
 float t=sat((1.30-r)/mix(.80,.45,tiny))*smoothstep(0.,.25,ends);
 if(uSize==2){ // a finer thread leaves it and dies in the dark
  float k=sat((u+.05)/.75);float v1=v0-.05-.34*k*k+(noise(vec2(u*9.,uSeed+2.))-.5)*.07;
  t=max(t,.85*sat((1.3-abs(s.y-v1)/(.040*(1.-k)+.010))/.7)*step(-.05,u)*step(u,.66)*(1.-tiny));}
 return vec2(t,u);}
void bake(vec2 p,float d,float dome,inout Bake b){
 float tiny=tinyF();float e=edgeOf(p,d);
 float f=faceAt(p,e),face=smoothstep(-.006,.006,f);
 float dm=sat(dome);
 // the polished face: nearly flat, a few shallow conchoidal waves left by the wheel
 float hf=.30*pow(dm,.55)+(noise(p*2.4+uSeed)-.5)*.009;
 // the matrix: it falls away from the face, in broken planes, grain and pits
 float br=(ridge(p*3.6+uSeed,4)-.55),gr=fbm(p*26.+uSeed,3)-.5;
 vec4 pv=voro(p*13.+(vec2(noise(p*19.),noise(p*19.+3.))-.5)*1.3+uSeed*2.);float pit=step(.80,pv.z)*smoothstep(.12+.40*sq(pv.w),.03,pv.x);
 float hm=hf-.028-.11*sat(-f*5.)+br*.105+gr*.030+(ridge(p*11.+uSeed+4.,3)-.55)*.030*(1.-tiny)-pit*.014*(1.-tiny);
 b.h=mix(hm,hf,face)*smoothstep(-.012,.06,e);
 // colour
 float cl=fbm(p*1.7+uSeed*2.,4);
 vec3 blk=potch(.072+.038*smoothstep(.38,.74,cl),.56-.34*warmness());
 float grey=greyness();
 float band=fbm(rot(seamAng()+.2)*p*vec2(2.2,6.5)+uSeed,3);
 vec3 mx=potch(.355+.24*(band-.5)+.16*(noise(p*5.+uSeed+9.)-.5),mix(.30,.30,grey)-.15*warmness());
 mx=mix(mx,fromLab(vec3(.42,.010,.022)),smoothstep(.66,.84,noise(p*3.4+uSeed+11.))*.45);       // a little ironstone
 float gold=smoothstep(.3,.8,warmness());
 mx=mix(mx,fromLab(vec3(.495+.28*(band-.5)+.20*(noise(p*5.+uSeed+9.)-.5),.006,.042)),gold*.94);
 mx*=mix(.72+.56*noise(p*31.+uSeed),1.,tiny*.5);
 mx=mix(mx,mix(potch(.50+.14*(band-.5),.34-.14*warmness()),fromLab(vec3(.60+.14*(band-.5),.007,.045)),gold),tiny*.22);
 vec4 gv=voro(p*29.+uSeed);mx=mix(mx,potch(.62,.30),step(.93,gv.z)*smoothstep(.55*gv.w+.05,.06,gv.x)*.60*(1.-tiny));
 mx*=1.-pit*.55*(1.-tiny);
 b.albedo=mix(mx,blk,face);
 b.rough=sat(.5+f*5.);
 // the fire: angular domains drawn out along the trail, dark potch between some of them
 vec2 T=trailAt(p);
 vec2 wp=p+(vec2(noise(p*7.+uSeed),noise(p*7.+uSeed+5.))-.5)*.10;
 wp+=(vec2(noise(p*21.+uSeed),noise(p*21.+uSeed+5.))-.5)*.055;
 vec4 v=voro(vec2(seamUV(wp).x*6.0,seamUV(wp).y*19.)*(uSize==0?1.12:1.)+uSeed);
 float fill=mix(smoothstep(.00,.30,v.y),1.,tiny);
 float keep=mix(.25+.75*smoothstep(.12,.55,fract(v.w*7.7)),1.,tiny);
 float inT=T.x*face*smoothstep(.0,.05,f+.02);
 b.m=vec3(inT*mix(.45,1.,fill)*keep,fract(v.z*.983+v.w*.317),inT);}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
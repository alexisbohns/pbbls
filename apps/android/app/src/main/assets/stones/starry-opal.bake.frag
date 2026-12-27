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
vec2 glyphAt(vec2 p){if(uGlyph<.5)return vec2(9.,0.);vec2 q=(p-uGbox.xy)/uGs*.5+.5,e=clamp(q,.002,.998);vec2 t=texture(tGlyph,e).rg;t.r*=uGs/1.18;
 if(q!=e){const float h=.004;vec2 k=clamp(q,.008,.992);vec2 g=vec2(texture(tGlyph,k+vec2(h,0)).r-texture(tGlyph,k-vec2(h,0)).r,texture(tGlyph,k+vec2(0,h)).r-texture(tGlyph,k-vec2(0,h)).r);
  t.r=length((q-e)*2.*uGs+g/max(length(g),1e-5)*t.r);}if(gBlank+uBlank>.5)t.r=max(t.r,uGw*3.6);return t;} // blank keeps the calm field around the sign, only the groove is gone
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
 float a=noise(p*2.7+uSeed*1.9),b=noise(p*8.5+uSeed),f=noise(p*31.+uSeed*2.);
 return d-(smoothstep(.34,.74,a)*.017+smoothstep(.70,.88,b)*.005+f*.0015)*mix(.45,1.,smoothstep(40.,110.,uPx));}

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

// a colour of the fire: the body's hue turned by 'turn' radians, at full spectral saturation
vec3 fireOf(vec3 base,float turn,float L){vec3 k=toLab(base);float a=atan(k.z,k.y)+turn;float C=.19;
 if(greyness()>.5){a=turn>2.?1.25:-1.9+turn*1.6;C=turn>2.?.12:.055;}
 return fromLab(vec3(L,C*cos(a),C*sin(a)));}
vec3 fireHue(float turn,float L){return fireOf(PRI(0),turn,L);}
void bake(vec2 p,float d,float dome,inout Bake b){
 b.h=.48*pow(sat(dome),.92);
 float grey=greyness(),warm=warmness(),sm=0.;   // one face: the small stone has the large stone's grains
 float a0=-.6+(h11(uSeed)-.5)*.6;vec2 q=p/uHalf;
 vec2 wp=p+(vec2(fbm(p*2.1+uSeed,3),fbm(p*2.1+uSeed+7.,3))-.5)*.55;
 // harlequin mosaic: angular patches, leaning the way the silica settled
 float sc=sm>.5?2.3:(uSize==0?5.2:(uSize==1?3.9:3.3));
 vec4 v=voro(rot(a0)*wp*vec2(1.,1.35)*sc+uSeed);
 vec2 dir=vec2(cos(a0),sin(a0));vec2 w=q+(vec2(fbm(p*2.6+uSeed,3),fbm(p*2.6+uSeed+9.,3))-.5)*.8;
 float area;
 if(uSize==0)area=smoothstep(.98,.55,length((w-vec2(.38,-.44))*vec2(1.,1.15)));
 else if(uSize==1)area=smoothstep(-.14,.18,dot(w,vec2(.55,-.83))+.24);
 else area=1.;
 // patches are separated by seams of common opal: the dark that makes the fire a fire
 float brk=noise(p*11.+uSeed*3.);
 float edge=smoothstep(-.06,.20+(brk-.5)*.34,v.y);
 float fl=area*edge*smoothstep(.02,.45,fbm(p*3.3+v.zw*7.,3)-.14+(sm>.5?.3:0.));
 // inside a patch: a silky grain of fine parallel leaves
 float an=v.z*6.283;vec2 u=rot(an)*wp;
 float rip=noise(vec2(u.x*62.+noise(u*4.)*1.3,u.y*7.)+v.zw*31.);
 float lobe=noise(wp*9.+v.zw*9.);
 float tex=sat(.52+(rip-.5)*.85*(1.-sm)+(lobe-.5)*1.1);
 // the body: deep, clouded, darkest under the lamp
 float cl=fbm(p*1.8+uSeed*2.,4);
 vec3 deep=tone(PRI(0),.44,1.6),mid=tone(PRI(0),.65,1.65);
 if(warm>.3){deep=mix(deep,vec3(.92,.385,.000),warm);mid=mix(mid,vec3(1.12,.665,.008),warm);}
 if(grey>.5){deep=vec3(.012,.014,.021);mid=vec3(.075,.080,.095);}
 vec3 c=mix(deep,mid,smoothstep(.34,.70,cl+(.22-.10*warm)*dot(q,vec2(.5,-.7))+.06*warm));
 c*=mix(.56+.30*warm,1.,smoothstep(0.,.55,dome));
 // the whole-face stone sets its flames in a slightly deeper honey
 if(uSize==2)c*=mix(vec3(1.),vec3(.88,.76,.70),warmness()*(1.-sm));
 // how the gel set: faint growth bands and the fine dark joint round each grain of fire
 vec2 gd=rot(a0+.9)*wp;
 float band=noise(vec2(gd.x*2.2,gd.y*15.+fbm(gd*3.,3)*5.)+uSeed);
 c*=1.+(band-.5)*.30*(1.-sm);
 c*=1.-(uSize==2?.38:.24)*(1.-smoothstep(.0,.085,v.y))*area*smoothstep(.30,.62,noise(p*9.+uSeed+4.))*(1.-sm);
 fl*=mix(.30,1.,smoothstep(.34,.56,fbm(p*2.2+uSeed*5.+3.,3)+(uSize==0?.10:.04)));
 b.albedo=c;b.rough=.05;
 // the patch's number is stored on 1/2048 steps, so every GPU reads back the one it wrote
 b.m=vec3(floor(v.z*2048.)/2048.,fl,tex);}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
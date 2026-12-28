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
float edgeOf(vec2 p,float d){return d;}
#define WHITE false

float smallness(){return 1.-smoothstep(48.,110.,uPx);}
float greyness(){return 1.-sat(length(toLab(PRI(0)).yz)*14.);}
float warmness(){vec3 k=toLab(PRI(0));return sat(k.z*11.)*sat(1.-abs(k.y)*9.);}   // ambers: they must never go brown

float side(){return h11(uSeed+5.)>.5?1.:-1.;}
// the middle of the grain a point belongs to
vec2 grainOf(vec2 p,float sc){vec2 x=p*sc,n=floor(x),f=fract(x),best=vec2(0.);float md=9.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(i,j),q=g+h22(n+g);float d=dot(q-f,q-f);if(d<md){md=d;best=n+q;}}return best/sc;}
// a broken line, straight between its corners: rock cracks, it does not wave
float crank(float t,float k){float i=floor(t),f=fract(t);return mix(h11(i*1.7+k),h11((i+1.)*1.7+k),smoothstep(.12,.88,f))-.5;}
// 1 in a list, 0 as soon as a stone is looked at: there the seams must hold in a few pixels
float tiny(){return 1.-smoothstep(62.,96.,uPx);}
// one seam of opal in the sandstone. x: distance to its wall, y: across, z: along, w: number
vec4 seamRaw(vec2 p){vec4 best=vec4(9.,0.,0.,0.);
 for(int i=1+uFrom;i<4;i++){if(i>=uDataN)break;vec4 V=uData[i];if(V.w<=0.)continue;float fi=float(i),so=uSeed*1.7+fi*13.;
  float t=dot(p,vec2(-V.y,V.x)),x=dot(p,V.xy)-V.z;
  x+=crank(t*2.7+so,so)*.085+crank(t*7.3+so,so+3.)*.034+crank(t*17.+so,so+5.)*.013;
  float a=crank(t*3.3+so*2.,so+7.)+.5,b=crank(t*9.+so*3.,so+9.)+.5;
  float w=V.w*(.22+1.35*a*a+.55*b*a)+.25/uPx;w=mix(w,max(w*1.05,V.w*.42)+.62/uPx,tiny());
  float e=abs(x)-w;if(e<best.x)best=vec4(e,clamp(x/max(w,.004),-1.,1.),t+fi*3.7,fi);}
 return best;}
vec4 veinAt(vec2 p){float so=uSeed;
 vec2 q=p+(vec2(noise(p*9.+so),noise(p*9.+so+5.))-.5)*.030;
 vec2 g=mix(q,mix(grainOf(q,24.),grainOf(q,58.),.55),.84);                 // the opal took the place of whole grains
 vec4 V=seamRaw(g);
 // pieces of the rock left standing inside the wide places
 vec4 is=voro(q*10.5+so*2.);float isle=is.y/10.5-.006;
 if(tiny()<.5&&is.z>.70&&V.x<-.004)V.x=max(V.x,isle);
 return V;}
// The veins of the white opal are its own fire: it ran through the milk while the gel was soft, all one way, as the
// colour runs in marble. x: how much fire, y: the heart of the vein, z: a slow number
vec3 marble(vec2 p){float so=uSeed*1.3,a=.55+(h11(so+2.)-.5)*1.3;
 vec2 q=rot(a)*p*vec2(.60,1.55)+so;
 vec2 w=vec2(fbm(q*1.1+3.,4),fbm(q*1.1+11.,4))-.47,w2=vec2(fbm(q*2.6+w*2.+5.,4),fbm(q*2.6+w*2.+17.,4))-.47;
 q+=w*1.05+w2*.34;
 float f=noise(q*1.05+so*2.)+.22*(noise(q*2.3+so)-.5),f2=noise(q*1.9+so*4.+7.)+.22*(noise(q*4.+so)-.5);
 float d=abs(f-.5),d2=abs(f2-.5),slow=noise(p*1.6+so*5.),wd=mix(.020,.105,slow*slow*1.4);
 float one=exp(-sq(d/wd)),two=exp(-sq(d2/(wd*.50)))*smoothstep(.38,.66,noise(p*1.9+so*7.))*.85;
 if(uSize==0)two*=.4;
 return vec3(max(one,two),max(exp(-sq(d/(wd*.30))),two*exp(-sq(d2/(wd*.18)))),slow);}
// x: distance to the wall of the opal, below 0 inside it; y: 0 at the wall, 1 well inside
vec2 seamAt(vec2 p,float d){vec2 q=p/uHalf;float so=uSeed*1.3;
 float rag=(noise(p*13.+so)-.5)*.040+(noise(p*34.+so)-.5)*.020+(noise(p*80.+so)-.5)*.008;
 if(!WHITE){vec4 V=veinAt(p);return vec2(V.x,sat(-V.x/.05));}
 vec2 r=q/max(length(q),1e-3);float slow=noise(r*1.5+so),mid=noise(r*3.6+so*2.);
 float W; vec2 n=normalize(vec2(side()*.70,-.70));
 W=.012+.150*pow(sat(.5+.5*dot(r,n)+(slow-.5)*.55),2.2)+.055*mid;   // all the way round, heavy on one flank
 if(tiny()>0.)W*=1.-.26*tiny();
 float e=W-d+rag;return vec2(e,sat(-e/.10));}
// the rock the opal grew in
vec3 hostTint(out vec2 hu,out float ch){vec3 k=toLab(PRI(0));hu=k.yz/max(length(k.yz),.001);ch=min(length(k.yz),.13)*(1.-greyness());
 if(greyness()>.12&&uEmo>1){vec3 k1=toLab(PRI(1));hu=k1.yz/max(length(k1.yz),.001);ch=min(length(k1.yz),.13)*.55;}
 return WHITE?vec3(.735,mix(vec2(.012,.038),hu*ch*.40,.45)):vec3(.775,mix(vec2(.010,.030),hu*ch*.40,.55));}

void bake(vec2 p,float d,float dome,inout Bake b){
 float so=uSeed*.173,lod=smoothstep(40.,110.,uPx);
 float n2=noise(p*31.+so),n3=noise(p*78.+so),n4=noise(p*150.+so);
 vec4 gB=voro(p*29.+so+vec2(n3,n4)*.7),gC=voro(p*58.+so*2.);
 float h=.50*dome+(noise(p*1.35+so)-.5)*.11*smoothstep(0.,.6,dome)+(noise(p*3.1+so*2.)-.5)*.024*dome,hs=h;
 vec2 hu;float ch;vec3 host=hostTint(hu,ch);
 vec2 S=seamAt(p,d);float aa=uAA+.002,in_=smoothstep(aa,-aa,S.x);
 // ── rock: fine beds; round a white opal they follow its wall
 float ba=.35+(h11(uSeed+3.)-.5)*.7;vec2 bp=rot(ba)*p;
 float bed=noise(vec2(bp.x*1.3,bp.y*11.+fbm(p*2.4+so,3)*4.)+so),fine=noise(vec2(bp.x*3.,bp.y*34.+fbm(p*2.4+so,3)*9.)+so);
 if(WHITE){bed=noise(vec2(S.x*26.+fbm(p*4.+so,3)*3.,so));fine=noise(vec2(S.x*70.+fbm(p*5.+so,3)*6.,so+3.));}
 float m=fbm(p*2.+so*3.,4);
 vec2 c2=host.yz*(1.+.9*(.5-bed));
 vec3 a=fromLab(vec3(host.x+.10*(m-.47)+(WHITE?.17:.085)*(bed-.5)+(WHITE?.10:.045)*(fine-.5)*lod,c2));
 vec3 dark=fromLab(vec3(host.x-.24,c2*1.5)),pale=fromLab(vec3(host.x+.11,c2*.5));
 float spD=step(.80,gB.z)*smoothstep(.38,.16,gB.x+(n3-.5)*.3),spL=step(.78,gB.w)*smoothstep(.36,.14,gB.x+(n4-.5)*.3)*(1.-spD);
 a=mix(a,dark,spD*.30*lod*smoothstep(.35,.65,noise(p*3.+so*4.)));a=mix(a,pale,spL*.60*lod);
 float silt=1.+((gC.z-.5)*.20*step(.4,gC.w)+(n2-.5)*.09+(n3-.5)*.18+(n4-.5)*.16)*lod;a*=silt;
 float gh=((n3-.5)*.0042+(n4-.5)*.0026+(n2-.5)*.0030-spD*.0034+spL*.0024)*lod;
 h+=gh;if(WHITE)h+=(noise(p*17.+so)-.5)*.016*lod+(fine-.5)*.004*lod;
 vec4 v3=voro(p*9.+so*5.);float pit=step(.95,v3.z)*smoothstep(.17,.03,v3.x)*lod;h-=pit*.010;a*=1.-pit*.35;
 float rim=smoothstep(WHITE?.030:.060,.0,S.x)*(1.-in_);
 a=mix(a,fromLab(vec3(WHITE?.46:.40,mix(vec2(.032,.045),hu*ch*.6,.35))),rim*(WHITE?1.:.72)*mix(.40,.85,smoothstep(.35,.65,noise(p*13.+so))));
 // the crust has a thickness: it stands over the opal and breaks down to it
 float stand=WHITE?.034*smoothstep(-.004,.040,S.x)*(.7+.6*noise(p*7.+so)):-.012*smoothstep(0.,.05,S.x);
 h=mix(h,hs,in_)+stand;
 b.rough=mix(.90,.16,in_);
 // ── the sign, really cut: through the opal, down to a dark, polished floor
 vec2 gl=signAt(p);
 float w=uGw*mix(1.42,1.40,lod),bite=(noise(p*44.+so)-.5)*(WHITE?.10:.06)*lod-smoothstep(.74,.92,noise(p*22.+so*3.))*(in_>.5?.20:.05)*lod;
 float u=gl.x/w+bite,ga=uAA/w;
 float cut=smoothstep(1.+ga,1.-ga,u),depth=smoothstep(1.,WHITE?.60:.30,u);
 float floor_=smoothstep(.76,.60,u+(n2-.5)*.18);                       // where the floor is reached
 h-=w*(WHITE?1.05:1.30)*depth;h+=cut*((n3-.5)*.006+(n2-.5)*.008)*lod*.18;
 vec3 bed_=fromLab(vec3(.215,hu*min(ch,.045)))*(.85+.3*noise(p*24.+so*2.));
 vec3 wall=mix(a*.80,fromLab(vec3(.80,hu*.026+vec2(.004,.012)))*(.86+.28*n3),in_);
 a=mix(a,mix(wall,bed_,floor_),cut);
 if(uPx<70.)a=mix(a,bed_*mix(.80,1.,lod),smoothstep(1.,.55,u)*(1.-lod));
 b.rough=mix(b.rough,mix(.6,.50,floor_),cut);
 b.h=h;b.albedo=a;b.m=vec3(in_*(1.-cut),S.y,cut);}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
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

float bite(vec2 p,vec2 a,vec2 dir,float w){vec2 q=p-a+(vec2(noise(p*17.+uSeed),noise(p*17.+uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(vec2 p,float d){float tiny=1.-smoothstep(46.,66.,uPx);
 d-=(noise(p*7.+uSeed)*.030+noise(p*24.+uSeed)*.012+sq(noise(p*3.+uSeed*2.))*.022)*(1.-tiny*.25);
 if(uData[16].x>0.)d=min(d,bite(p,uData[10].xy,uData[10].zw,uData[16].x));
 if(uData[16].y>0.)d=min(d,bite(p,uData[15].zw,-uData[10].zw,uData[16].y));
 float tn=1.-smoothstep(56.,66.,uPx);
 if(uEmo<2&&uSize==1&&uData[16].x>0.){vec2 q=p-uData[10].xy,u=uData[10].zw;float len=uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(vec2(dot(q,u)*5.,uSeed))-.5)*.16*sat(k*3.);float w=2.4/uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,vec2(-u.y,u.x))-jg)-w);}
 return d;}

float endDist(vec2 p){float m=9.;for(int i=1+uFrom;i<32;i++){if(i>=uDataN)break;m=min(m,min(length(p-uData[i].xy),length(p-uData[i].zw)));}return m;}
float dens(){return uData[0].x;}
float smallness(){return 1.-smoothstep(56.,120.,uPx);}

float greyOf(vec3 b){return 1.-smoothstep(.015,.045,length(toLab(b).yz));}
// one hue at a chosen value: amber is pushed to gold so it never turns olive; brick stays brick.
vec3 hueAt(vec3 base,float L,float C){vec3 k=toLab(base);float c=length(k.yz),h=atan(k.z,k.y);
 if(h>.75&&h<1.45&&c>.05){float k2=smoothstep(.07,.34,L);h=1.25;L=mix(L*1.10,L*1.55+.09,k2);c*=mix(1.10,1.62,k2);}
 if(h>.2&&h<.6){h=.50;c*=1.08;}
 return fromLab(vec3(L,c*C*cos(h),c*C*sin(h)));}
float satOf(vec3 b){vec3 k=toLab(b);float h=atan(k.z,k.y);
 if(h>.75&&h<1.45)return 1.07;if(h>.2&&h<.75)return 1.80;if(h<.2&&h>-.6)return 1.36;if(h<=-.6&&h>-1.3)return 1.62;if(h<=-1.3&&h>-2.6)return 1.80;return 1.52;}
// a black rock, barely tinted: the colour is in the sign and in the mended seam
vec3 stoneHue(float L,float C,float warm){L*=.86;C*=.30;float g=greyOf(PRI(0));vec3 b=toLab(PRI(0));float h=atan(b.z,b.y);
 if(h>.75&&h<1.45)L*=.62;   // joy: hueAt lifts amber to gold, and this rock stays black
 vec3 a=hueAt(PRI(0),L,C*satOf(PRI(0))),n=fromLab(vec3(L*1.02,mix(.001,.008,warm),mix(.001,.022,warm)));return mix(a,n,g);}
// the mineral that fills the wound: each hue at the value its gem has
vec3 gemHue(int i,float L,float C){vec3 base=PRI(i);vec3 k=toLab(base);float c=length(k.yz),h=atan(k.z,k.y);
 if(c<.04){return fromLab(vec3(L*1.12,-.006,-.008));}                                    // grey: silver chalcedony
 if(h>.75&&h<1.45){h=1.28;L*=1.24;c=max(c,.13)*1.10;}                                    // joy: citrine
 else if(h>.2&&h<.75){h=.57;c=max(c,.13)*1.18;L*=.85;}                                   // anger: carnelian
 else if(h<0.&&h>-1.){c=max(c,.11)*1.10;L*=1.06;}                     // pride: rhodochrosite
 if(h<-1.&&h>-2.6){c=max(c,.075)*1.35;L*=1.08;}                                          // sadness, fear: chalcedony, amethyst
 if(h>2.){c=max(c,.085)*1.25;L*=1.14;}                                                   // peace: chrysoprase
 return fromLab(vec3(L,c*C*cos(h),c*C*sin(h)));}
float tinyF(){return 1.-smoothstep(56.,66.,uPx);}

// the hidden light: second feeling's family (the first when alone), as luminous crystal at lightness L
vec3 schHue(float L,float drift){vec3 base=uEmo>1?PRI(1):PRI(0);vec3 k=toLab(base);float c=length(k.yz),h=atan(k.z,k.y);
 if(c<.04)return fromLab(vec3(L*1.05,-.006+drift*.012,-.022));
 float C=.14;
 if(h>.75&&h<1.45){h=1.12;C=.15;L*=1.04;} else if(h>.2&&h<=.75){h=.55;C=.18;L*=.94;} else if(h<=.2&&h>-.9){C=.18;}
 else if(h>2.){C=.14;L*=1.05;} else {C=.145;}
 h+=drift*.55;C*=1.-.35*smoothstep(.80,.96,L);
 return fromLab(vec3(L,C*cos(h),C*sin(h)));}
// the dark feldspar, barely tinted by the first feeling: the colour is in its flashes and its sign
vec3 rockHue(float L,float C){C*=.36;vec3 k=toLab(PRI(0));float c=length(k.yz),h=atan(k.z,k.y);
 if(c<.04)return fromLab(vec3(L*1.02,.0015,.004));
 float ch=.072;if(h>.75&&h<1.45){h=1.52-.26*smoothstep(.20,.55,L);ch=.150;L*=1.24;} else if(h>.2&&h<=.75){h=.48;ch=.105;} else if(h<=.2&&h>-.9){ch=.105;} else if(h>2.){ch=.075;}
 return fromLab(vec3(L,ch*C*cos(h),ch*C*sin(h)));}

float facetH(vec2 p){float m=9.;for(int i=17+uFrom;i<26;i++){vec4 F=uData[i];if(F.z>5.)continue;float t=(F.z-dot(F.xy,p))*F.w+.06;m=min(m,t);}return m;}
// one direction of cleavage for the whole crystal
vec2 cleave(){float a=-.45+(h11(uSeed+5.)-.5)*.7;return vec2(cos(a),sin(a));}
// short flat cleavage faces, each with its own place and its own slope: they catch the lamp one by one
void faces(vec2 p,float f,float keep,float amp,float calm,inout float h,inout float glint,inout float on,inout float tone){
 vec2 cd=cleave();vec2 q0=vec2(dot(p,cd),dot(p,vec2(-cd.y,cd.x)));vec2 c=q0*f+uSeed+f;c.x*=.62;vec2 i=floor(c),fr=fract(c)-.5;vec2 r=h22(i);if(r.x<keep)return;
 vec2 o=(h22(i+9.)-.5)*.30;vec2 q=fr-o;q.x+=q.y*(r.y-.5)*.9;q+=(vec2(noise(p*f*2.3),noise(p*f*2.3+4.))-.5)*.22;
 float s=max(abs(q.x)*(1.+.5*h11(r.y*31.)),abs(q.y)*(1.5+1.3*h11(r.x*17.)));float m=smoothstep(.36,.29,s);if(m<=0.)return;
 vec2 sl=h22(i+23.)-.5;h+=m*(dot(q,sl)*amp+(r.y-.45)*amp*.25)/f*(1.-calm);
 on=max(on,m*(1.-calm));glint=mix(glint,fract(r.x*13.7+r.y*5.3),m);tone=mix(tone,h11(r.y*9.+2.),m);}
// how far p lies inside the flaked opening: the break line, less the flakes of skin that stayed on
float skinAt(vec2 p,float sd,int sz){
 if(sz<1)return -9.;float t=1.-tinyF();if(t<.5)return sd;
 vec2 w=p+(vec2(noise(p*15.+uSeed),noise(p*15.+uSeed+3.))-.5)*.075;
 vec4 v=voro(w*(sz==2?5.6:8.)+uSeed*5.7);
 // a few angular flakes, all close to the lip, never scattered over the light
 if(v.w>.66&&sd<(sz==2?.13:.08))sd=min(sd,(.10+.12*v.z-v.y)/(sz==2?5.6:8.));
 return sd;}
void bake(vec2 p,float d,float dome,inout Bake b){
 float e=edgeOf(p,d),tiny=tinyF(),sm=max(smallness(),tiny);
 vec2 g=glyphAt(p);float D=dens();vec2 cd=cleave(),cn=vec2(-cd.y,cd.x);
 // ── the block (the basalt's volume) ──
 float warp=(fbm(p*3.1+uSeed,3)-.5);
 float dm=.40*pow(sat(dome),.62);
 float fc=facetH(p+vec2(warp*.15+(noise(p*11.+uSeed)-.5)*.065+(noise(p*28.+uSeed)-.5)*.022,(noise(p*5.+uSeed)-.5)*.17+(noise(p*19.+uSeed)-.5)*.035));
 float top=.338+dot(p,vec2(-.035,.04))+(fbm(p*1.6+uSeed*.3,3)-.5)*.11;
 float broken=smoothstep(.012,-.012,fc-min(dm,top));
 float h=min(min(dm,top),fc)*smoothstep(-.014,.05,e);
 vec2 bq=(p-uGbox.xy)/(uGbox.zw+uGw*4.);float box=1.-smoothstep(1.0,1.45,length(bq));
 vec2 gq=abs(p-uGbox.xy)/uGs;float gin=1.-smoothstep(.62,.96,max(gq.x,gq.y));
 float calm=max(max(smoothstep(uGw*9.,uGw*2.8,g.x)*gin,box*.55),sm*.6);
 h+=(ridge(p*4.2+uSeed,4)-.55)*(.050*broken+.014)*(1.-.75*calm)*smoothstep(.0,.2,dome);
 float gr=fbm(p*34.+uSeed,3),gr2=noise(p*88.+uSeed*3.);
 h+=((gr-.5)*.0100+(gr2-.5)*.0022)*(1.-.5*calm)*(1.-sm);
 // ── chips: shallow angular flake scars with a sharp edge ──
 float chipE=0.,chipIn=0.;
 if(tiny<.5){vec2 w=p+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+2.))-.5)*.09;vec4 v=voro(w*vec2(4.6,6.2)+uSeed*2.3);
  if(v.w>.80){float k=(1.-.85*calm);chipIn=smoothstep(.02,.07,v.y)*k;h-=chipIn*(.010+.014*v.z)*(.4+1.2*sat(.5+dot(fract(w*4.6)-.5,cn)));chipE=exp(-sq((v.y-.025)/.018))*k;}}
 // ── colour of the feldspar: nearly black, clouded with interlocking crystals ──
 vec4 vc=voro(vec2(dot(p,cd)*5.5,dot(p,cn)*9.5)+uSeed+(vec2(noise(p*12.),noise(p*12.+3.))-.5)*.7);
 float mt=fbm(p*2.3+uSeed*1.3,4);
 vec3 a=mixLab(rockHue(.150,.50),rockHue(.260,.74),smoothstep(.36,.66,mt*.6+vc.z*.4));
 a*=.70+.60*gr;
 a=mix(a,rockHue(.46,.75),smoothstep(.70,.86,gr2)*.45*(1.-sm));       // pale specks of the groundmass
 a=mix(a,rockHue(.12,.6),smoothstep(.70,.82,noise(p*41.+uSeed*5.))*.7*(1.-sm)); // dark mafic grains
 // skin: dull matte patches beside satin ones
 float sat_=smoothstep(.43,.57,fbm(p*2.9+uSeed*6.,3));
 float rough=mix(.80,.40,sat_);
 a=mix(a*1.10+.0022,a*.86,sat_);
 float fresh=broken*smoothstep(.45,.60,noise(p*1.4+uSeed*7.));
 rough=mix(rough,.42,fresh);
 a=mix(a,a*1.5+.010,chipE*.6*(1.-sm));a*=1.-.12*chipIn;
 float glint=0.,on=0.,tn=.5;
 if(sm<.7){faces(p,8.,.52,.90,calm,h,glint,on,tn);faces(p+3.7,17.,.58,.9,calm*.8,h,glint,on,tn);
  a=mix(a,rockHue(mix(.14,.41,tn*tn),1.05)*(.45+1.1*gr)*(.55+.9*gr2),on*.55);rough=mix(rough,.40,on*.7);}
 float lath=on*step(.30,glint)*glint;
 vec3 pits=vec3(0);
 if(sm<.5){vec4 v=voro(p*17.+uSeed*4.);if(v.w>.86){float k=smoothstep(.16*v.z+.07,.03,v.x)*(1.-calm*.8);h-=k*.012;a*=1.-.6*k;}}
 // small sizes: one dense body that keeps its hue name
 a=mix(a,rockHue(.262,1.05)*(.75+.5*mt)*(.9+.2*gr),sm*.75);
 float sch=0.,dom=smoothstep(.34,.66,fbm(vec2(dot(p,cd)*1.6,dot(p,cn)*3.2)+uSeed*2.,3)),cutm=0.,lip=0.;
 // ── the velvet: what every opening shows. Fixed smoke streaks, cleavage lines, needles, grain ──
 vec2 u_=vec2(dot(p,cd),dot(p,cn));
 float wav=(noise(p*3.3+uSeed)-.5)*.10+(noise(p*11.+uSeed+2.)-.5)*.035;
 float smoke=fbm(vec2(u_.x*2.2,(u_.y+wav*1.6)*5.5)+uSeed*3.+(noise(p*5.+uSeed)-.5)*.8,4);
 // blocks of the crystal: elongated along the cleavage, each with its own strength and lean
 vec2 bw=vec2(u_.x*4.6,(u_.y+wav*.8)*11.5)+uSeed*1.9+(vec2(noise(p*17.),noise(p*17.+5.))-.5)*.55;
 vec4 bk=voro(bw);float seam_=smoothstep(.075,.010,bk.y)*smoothstep(.32,.62,noise(p*9.+uSeed+7.));
 float lam=noise(vec2(u_.x*1.3+uSeed,(u_.y+wav*.12)*44.));
 float line_=smoothstep(.31,.19,lam)*smoothstep(.22,.48,noise(vec2(u_.x*4.,u_.y*10.)+uSeed));
 float line2=smoothstep(.72,.86,noise(vec2(u_.x*5.+9.,(u_.y+wav*.4)*78.)));
 vec2 nq=rot(.9+(bk.w-.5)*.9)*u_*vec2(8.,30.);vec2 ni=floor(nq),nf=fract(nq)-.5;vec2 nr=h22(ni+uSeed);
 float needle=step(.91,nr.x)*smoothstep(.17,.05,abs(nf.y-(nr.y-.5)*.4))*smoothstep(.50,.22,abs(nf.x));
 float spot=smoothstep(.66,.80,noise(p*27.+uSeed*3.));
 float tex=(1.-.80*line_*(1.-sm))*(1.-.75*needle*(1.-sm))*(1.+.40*line2*(1.-sm))*(1.-.30*seam_*(1.-sm))*(1.-.60*spot*(1.-sm)*(1.-.7*step(.001,dot(p-uData[10].xy,uData[9].xy))*step(.5,float(uSize))))
   *mix((.55+.90*gr)*(.68+.64*bk.z),1.,sm)*(1.+.45*smoothstep(.74,.9,gr2)*(1.-sm));
 float texF=tex*(1.-.55*line_*(1.-sm))/(1.-.80*line_*(1.-sm));
  float bkH=(dot(fract(bw)-.5,h22(floor(bw)+3.)-.5)*.012+(bk.w-.5)*.009)-seam_*.004;
 // ── the flaked skin ──
 vec2 LD=vec2(-.62,.78);
 int sz=uSize;vec2 wn=uData[9].xy,A=uData[10].xy,au=uData[10].zw;float len=max(uData[9].w,.1);
 float along=dot(p-A,au)/len;
 float side=0.;float in_=0.,edgeW=9.;
 if(sz>0){
  float k=along;
  float jag=(noise(vec2(k*7.,uSeed+1.))-.5)*.11+(noise(vec2(k*19.,uSeed+2.))-.5)*.05;
  if(sz==2)jag+=min(0.,noise(vec2(k*3.1+2.,uSeed+11.))-.52)*.42;
  float sd=dot(p-A,wn)+jag+(noise(p*23.+uSeed)-.5)*.030*(1.-tiny)+(sz==2?.040:-.030)+(sz==1?.055*tiny:.035*tiny);
  float span=sz==2?1.:smoothstep(.98,.55,abs(k-.40)*2.);
  if(sz==1)sd-=(1.-span)*.22;
  // bays bitten back into the skin, scallop by scallop
  float bay_=((noise(p*4.4+uSeed*2.7)-.5)*(sz==2?.24:.09)+(noise(p*11.+uSeed*1.3)-.5)*.065*(1.-tiny));sd+=bay_;
  float ex_=skinAt(p,sd,sz);
  in_=smoothstep(-.004,.006+.01*tiny,ex_);edgeW=sd-bay_*.70;
  float sdL=sd+dot(wn,LD)*.055;
  // the lifted skin above throws its shadow into the opening
  float lipSh=(1.-smoothstep(-.012,.030,skinAt(p+LD*.055,sdL,sz)));
  if(in_>0.){
   // stepped cleavage terraces going down into the crystal, at uneven depths
   float st=(u_.y+wav*.6)*7.5+noise(p*4.+uSeed)*1.3;float fs=fract(st),id=floor(st);
   float terr=(smoothstep(.0,.10,fs)-fs)*.024+(h11(id+uSeed)-.5)*.018+dot(u_,vec2((h11(id*3.1)-.5)*.05,0.));
   float pan=noise(p*3.6+uSeed*4.1);
   float floorH=h-(sz==2?.070:.048)*(.55+1.1*pan)*smoothstep(0.,.030,ex_)*smoothstep(-.01,.14,e)+(ridge(p*8.+uSeed,3)-.55)*.036*(1.-smoothstep(.03,.16,e))*(1.-tiny)+terr*1.3+(bkH+(gr-.5)*.015)*(1.-tiny);
   h=mix(h,floorH,in_);
   // one long smoky blaze, its heart fixed: it rises out of the shade of the lip and dies into the black far side
   float kc=.46+(h11(uSeed+8.)-.5)*.16;
   float dep=sat(sd/(sz==2?.40:.21));
   float wobble=(noise(p*4.7+uSeed)-.5)*.55+(noise(p*11.+uSeed+4.)-.5)*.22;
   float ex=(along-kc)*len/(sz==2?.80:.44);
   float rimfade=smoothstep(.01,.30,e+wobble*.12);
   float heart=exp(-sq(ex+wobble*.4)*1.25)*smoothstep(.0,.26,dep+wobble*.2)*(1.-.80*smoothstep(.56,1.12,dep+wobble*.45))*mix(.05,1.,rimfade);
   float fold=noise(vec2(along*len*7.5+(smoke-.5)*3.+sd*2.2+uSeed,sd*1.3));
   float amp=heart*(.30+.75*smoothstep(.25,.75,fold)+.65*(smoke-.5))*1.22*(.62+.76*smoothstep(.3,.7,pan));
   // in a list the same plates, held apart a little harder: the fold's two or three bands and the broken floor
   amp*=mix(1.,(.42+.66*smoothstep(.34,.66,fold))*(.74+.36*smoothstep(.36,.64,pan)),tiny);
   amp*=(sz==2?1.14:1.05)*(1.-.88*lipSh);
   amp=max(amp,0.);
   vec3 deep=mix(rockHue(.085,.6),schHue(.30,0.)*.55,exp(-sq(ex)*.6)*.35*(1.-dep));
   a=mix(a,deep*(.6+.8*gr)*min(tex,1.3)*(1.-.7*lipSh),in_);rough=mix(rough,.46+.3*step(.6,bk.w),in_);
   lath=mix(lath,step(.62,bk.z)*bk.w*.30*(1.-tiny)*(1.-lipSh),in_);
   sch=mix(sch,amp*tex,in_);
   cutm=max(cutm,in_*max(1.-smoothstep(.0,.05,ex_),lipSh)*.95);}
  // the broken lip of the skin: a thin fresh edge, lighter, with its shadow below
  float lw=smoothstep(-.026,-.006,ex_)*(1.-in_)*(sz==1?span:1.);
  h+=lw*.022*(1.-tiny);a=mix(a,rockHue(.40,.7)*(.6+.8*gr),lw*smoothstep(.42,.70,noise(p*21.+uSeed))*.65*(1.-sm*.5));
  lip=max(lip,exp(-sq((ex_+.012)/.010))*(sz==1?span:1.)*smoothstep(.35,.7,noise(p*16.+uSeed))*(.35+.45*step(.0,dot(wn,vec2(.5,-.7))))*(1.-tiny));}
 // ── third feeling: one thin crystal seam of its own hue along the edge of the break ──
 if(uEmo>2){float s0=sz==0?-.22:.16,s1=sz==0?.56:.62;
  float sd;if(sz==0){sd=dot(p-A,wn)+(noise(vec2(along*6.,uSeed))-.5)*.10+(noise(p*19.)-.5)*.025;}else sd=edgeW+.006;
  float k=(along-s0)/(s1-s0);float w=mix(.029,.060,tiny)*sqrt(sat(1.-sq(2.*k-1.)))*mix(.55+.85*noise(vec2(along*23.,uSeed+3.)),1.,tiny);
  float c=sat((w-abs(sd-.004))/.012+.3*tiny)*step(0.,k)*step(k,1.)*step(.004,w);
  // the crystal sits at the bottom of a narrow open crack
  float gap=smoothstep(w+.030,w+.004,abs(sd-.004+(noise(p*37.+uSeed)-.5)*.022))*step(0.,k)*step(k,1.)*smoothstep(.0,.012,w)*(1.-tiny);
  float clear_=smoothstep(uGw*1.6,uGw*3.2,g.x);gap*=clear_;c*=clear_;
  h-=gap*.030;a*=1.-.78*gap;sch*=1.-.8*gap;cutm=max(cutm,gap*.8);
  if(c>0.){float cell=floor(along*len*17.+noise(p*14.)*1.4);float r=h11(cell+uSeed);
   vec4 sv=voro(p*26.+uSeed);vec3 col=gemHue(2,mix(.30,.80,sv.z*sv.z+.15*r),1.05);col*=1.-.55*smoothstep(.07,.0,sv.y)*(1.-tiny);col=mix(col,vec3(.62,.60,.66),step(.74,sv.w)*.40*(1.-tiny));h+=c*(sv.w-.5)*.020*(1.-tiny);if(tiny>.5)col=gemHue(2,.70,1.2);
   col*=1.-.45*smoothstep(.62,.80,gr2)*(1.-tiny);
   h+=c*(.008+dot(p-A,au*(r-.5)*.5+wn*(h11(cell*3.7)-.5)*.5)*.06*(1.-tiny));
   a*=1.-.5*smoothstep(0.,.4,c)*(1.-c);a=mix(a,col,c);rough=mix(rough,.30,c);sch*=1.-c;lath=mix(lath,.3+.7*r,c);cutm*=1.-c;}}
 // ── the cut: two bare walls, and on the floor the living crystal ──
 float e0=9.;for(int i=1+uFrom;i<9;i++){e0=min(e0,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
 float W=uGw*mix(1.92,1.28,D)*mix(.60,1.,smoothstep(0.,.15-.07*D,e0));
 W=mix(W,uGw*mix(1.80,1.26,D),sm);
 W*=1.+.20*(noise(vec2(g.y*mix(17.,31.,D),uSeed))-.5)*(1.-sm);
 // conchoidal chips bite the lips
 vec4 cv=voro(p*19.+uSeed*5.);float nick=step(.55,cv.w)*(1.-sm);
 vec4 sc=voro(p*10.5+uSeed*3.3);
 float dd=g.x+((noise(p*48.+uSeed)-.5)*.20+(noise(p*17.+uSeed)-.5)*.17)*W*(1.-sm);
 dd-=W*.30*step(.56,sc.w)*smoothstep(.62,.25,sc.x)*(1.-sm); // flakes knocked out of the lips
 float u=dd/W;
 float BED=mix(.68,.60,sm);
 float wall=sat((1.-u)/(1.-BED));
 if(u<1.9&&uGlyph>.5){
  float depth=W*mix(1.40,.8,sm);
  float flat0=min(min(dm,top),.37)*smoothstep(-.014,.05,e);
  h=mix(h,max(h,flat0),smoothstep(1.5,1.05,u));
  float bite_=nick*smoothstep(1.75,1.2,u)*smoothstep(.95,1.1,u)*smoothstep(.02,.09,cv.y);
  h-=bite_*W*.42;a=mix(a,rockHue(.43,.7)*(.7+.6*gr),bite_*.7);
  float floorT=smoothstep(.12,-.02,u-BED);
  float st=(u_.y+wav*.6)*24.+noise(p*9.+uSeed)*1.5;float terr=(smoothstep(0.,.14,fract(st))-fract(st))*.005+(gr-.5)*.009;
  h-=depth*wall-(terr+bkH*1.1)*floorT*(1.-sm);
  float inCut=smoothstep(1.06,.96,u);
  vec3 raw=rockHue(.33,.85)*(.55+.9*gr);
  a=mix(a,raw,inCut*(1.-sm*.6));a=mix(a,rockHue(.11,.7),inCut*sm*.85);
  float tear=(noise(p*31.+uSeed*5.)-.5)*.16+(noise(p*85.)-.5)*.10;
  float fl=smoothstep(BED+.09,BED-.05,u+tear*(1.-sm));
  // the black seam where the floor meets the walls
  a=mix(a,rockHue(.06,.5),smoothstep(BED+.26,BED+.04,u)*inCut*(1.-fl));
  if(inCut>0.){
   // what the near wall hides from the lamp: the same groove, sampled toward the light
   float reach=W*mix(.58,.52,sm)*(1.+.45*closeUp());   // a wider shade up close: the floor is sunk
   float shU=(glyphAt(p+LD*reach).x+((noise(p*34.+uSeed)-.5)*.30+(noise(p*13.+uSeed+9.)-.5)*.22)*W*(1.-sm))/W;
   float shad=smoothstep(BED-.10,BED+.20,shU);
   // two stretches of the drawing hold the light; the rest is nearly out
   float o=g.y+(noise(p*5.+uSeed*2.)-.5)*.16;
   float ga=.20+.22*h11(uSeed+21.),gb=.70+.20*h11(uSeed+22.);
   float live=max(exp(-sq((o-ga)/.17)),.85*exp(-sq((o-gb)/.12)));
   live=max(live,.9*smoothstep(.56,.72,noise(p*3.1+uSeed*6.)));
   // dark needles and open cleavage cracks crossing the floor
   vec2 cq=rot(1.15)*u_;
   float crack=smoothstep(.30,.12,noise(vec2(cq.x*1.6+uSeed,(cq.y+wav*.3)*26.)))*(1.-sm);
   vec2 mq=rot(-.55)*u_*vec2(5.,21.);vec2 mi=floor(mq),mf=fract(mq)-.5;vec2 mr=h22(mi+uSeed+4.);
   float ndl=step(.80,mr.x)*smoothstep(.20,.07,abs(mf.y-(mr.y-.5)*.5+mf.x*(mr.x-.8)*.8))*smoothstep(.52,.30,abs(mf.x))*(1.-sm);
   float cell=mix(.52+.96*bk.z,1.,.6*closeUp());   // up close the cells must not read as blocks
   float amp=(.66+.16*D+(.60-.16*D)*live)*mix(texF,max(texF,.45),.5)*mix(cell,1.,sm)*(1.-.45*crack)*(1.-.70*ndl)*(1.-.80*shad*(1.-sm*.15))*1.45;
   amp*=mix(.66,1.,smoothstep(0.,.20,e0));
   amp=mix(amp,mix(.76,.92,live)*(1.-.78*shad),sm*.80);
   amp=max(amp,.56*(1.-.45*shad)*(1.-sm));      // at rest no stroke of the large sign goes out
   sch=sch*(1.-inCut)+fl*amp;
   a=mix(a,schHue(.21,0.)*.45*min(tex,1.3)*(1.-.92*shad*(1.-sm*.5))*(1.-.6*max(crack,ndl)),fl);rough=mix(rough,.58,inCut);
   a*=1.-.80*shad*inCut*(1.-fl)*(1.-sm*.5);
   lath=mix(lath,step(.45,bk.z)*bk.w*fl*.42*(1.-sm)*(1.-shad),inCut);}
  cutm=max(cutm*(1.-inCut),inCut);
  float k=.006;vec2 gr_=vec2(glyphAt(p+vec2(k,0)).x-glyphAt(p-vec2(k,0)).x,glyphAt(p+vec2(0,k)).x-glyphAt(p-vec2(0,k)).x);
  gr_/=max(length(gr_),1e-4);
  float far=smoothstep(.0,.8,dot(gr_,normalize(vec2(.52,-.66))));
  lip=max(lip,exp(-sq((u-1.10)/.12))*far*(1.-inCut)*smoothstep(.24,.66,noise(p*27.))*1.5*(1.-sm*.6));
  }
 sch*=smoothstep(.0,.02,e);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=vec3(sch,sat(cutm),lip>.04?lip:-lath);}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
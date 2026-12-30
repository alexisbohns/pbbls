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

float brokenE(){
#ifdef BAKE
 return uBlank>.5?0.:1.;
#else
 return step(.186,uK);
#endif
}

float bite(vec2 p,vec2 a,vec2 dir,float w){vec2 q=p-a+(vec2(noise(p*17.+uSeed),noise(p*17.+uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(vec2 p,float d){float tiny=1.-smoothstep(46.,66.,uPx);
 d-=(noise(p*7.+uSeed)*.030+noise(p*24.+uSeed)*.012+sq(noise(p*3.+uSeed*2.))*.022)*(1.-tiny*.7);
 if(uData[16].x>0.)d=min(d,bite(p,uData[10].xy,uData[10].zw,uData[16].x)+(1.-brokenE())*.3);
 if(uData[16].y>0.)d=min(d,bite(p,uData[15].zw,-uData[10].zw,uData[16].y)+(1.-brokenE())*.3);
 float tn=0.;
 if(uEmo<2&&uSize==1&&uData[16].x>0.){vec2 q=p-uData[10].xy,u=uData[10].zw;float len=uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(vec2(dot(q,u)*5.,uSeed))-.5)*.16*sat(k*3.);float w=2.4/uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,vec2(-u.y,u.x))-jg)-w);}
 return d;}uniform float uCut;uniform float uSoft;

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

// which family the sign speaks for: 0 joy 1 pride 2 anger 3 fear 4 shame 5 sadness 6 peace
// (read from the hue, with no loop: a loop over the palettes made the GPU compiler leave a hairline on the film's end)
int sgnFam(){vec3 k=toLab(PRI(uEmo>1?1:0));if(length(k.yz)<.035)return 4;float h=atan(k.z,k.y);
 if(h>1.9||h<-2.3)return 6;if(h>.8)return 0;if(h>.07)return 2;if(h>-.61)return 1;if(h>-1.27)return 3;return 5;}
// the metal of that family at a value L (OKLab), chroma scaled by k
vec3 sgnMetal(float L,float k){int f=sgnFam();
 vec3 m=vec3(.035,.132,1.45);                  // joy: gold          (lift, chroma, hue)
 if(f==1)m=vec3(.000,.168,6.12);               // pride: rose-magenta metal
 if(f==2)m=vec3(-.005,.145,.72);               // anger: red copper
 if(f==3)m=vec3(-.010,.150,5.24);              // fear: violet anodised
 if(f==4)m=vec3(.035,.004,4.40);               // shame: silver
 if(f==5)m=vec3(.000,.100,4.36);               // sadness: blued steel
 if(f==6)m=vec3(.025,.118,2.34);               // peace: green gold
 float l=L+m.x,C=m.y*k;
 if(f==0)m.z+=(L-.70)*1.5;                       // gold: redder in its shade, paler in its light
return fromLab(vec3(l,C*cos(m.z),C*sin(m.z)));}
// one of r4's gold tones, turned into the speaking metal: same value, another hue (gold itself stays untouched)
vec3 sgnTone(vec3 g){int f=sgnFam();if(f==0)return g;
 vec2 m=vec2(1.20,6.12);                        // pride: (chroma kept, hue)
 if(f==2)m=vec2(1.12,.72);                      // anger
 if(f==3)m=vec2(1.08,5.24);                     // fear
 if(f==4)m=vec2(.04,4.40);                      // shame
 if(f==5)m=vec2(.78,4.36);                      // sadness
 if(f==6)m=vec2(.85,2.34);                      // peace
 vec3 k=toLab(g);float C=length(k.yz)*m.x;return max(fromLab(vec3(k.x,C*cos(m.y),C*sin(m.y))),0.);}

float facetH(vec2 p){float m=9.;for(int i=17+uFrom;i<26;i++){vec4 F=uData[i];if(F.z>5.)continue;float t=(F.z-dot(F.xy,p))*F.w+.06;m=min(m,t);}return m;}
vec3 fracAt(vec2 p){ // distance, position along, side
 float m=9.,t=0.,sd=1.;if(uData[16].x<=0.)return vec3(9.,0.,1.);
 vec2 q=p+((vec2(noise(p*13.+uSeed),noise(p*13.+uSeed+5.))-.5)*.040+(vec2(noise(p*37.),noise(p*37.+3.))-.5)*.014)*(1.-tinyF());
 for(int i=uFrom;i<11;i++){vec4 A=uData[26+i/2],B=uData[26+(i+1)/2];vec2 a=(i%2==0)?A.xy:A.zw,b=((i+1)%2==0)?B.xy:B.zw;
  vec2 v=b-a,w=q-a;float k=clamp(dot(w,v)/(dot(v,v)+1e-6),0.,1.);float d=length(w-v*k);if(d<m){m=d;t=(float(i)+k)/11.;sd=sign(v.x*w.y-v.y*w.x);}}
 return vec3(m,t,sd);}
// signed distance into the filled wound (+ inside) for two or three feelings
float woundAt(vec2 p,vec3 fr){if(uEmo<2)return -9.;vec2 C=uData[0].zw,n=uData[9].xy,t=vec2(-n.y,n.x);
 float wob=(noise(p*4.3+uSeed*3.)-.5)*.17+(noise(p*13.+uSeed)-.5)*.055;
 if(uSize==0){vec2 q=p-C-n*(uData[14].x-.10);vec2 e=vec2(dot(q,t)/.74,dot(q,n)/.47);return (1.-length(e))*.45+wob*.8;}
 if(uSize==1){float k=fr.y/uData[16].z;float w=mix(.31,.03,smoothstep(.0,1.,k))*(1.+.2*tinyF());float wid=w-fr.x+wob*sat(1.-k*.8);return k>.985?-1.:wid;}
 float w=.135+.045*sq(2.*fr.y-1.)+.012*tinyF();return w-fr.x+wob;}
// one population of gas bubbles: depth, inner mask, wall shading, id
void bubbles(vec2 p,float f,float keep,float rmin,float rmax,float calm,inout float h,inout float inner,inout float rim,inout float id,inout float wallS){
 vec2 q=rot(h11(uSeed+2.)*3.)*p;q*=vec2(.82,1.12); q+=(vec2(noise(p*f*1.7),noise(p*f*1.7+7.))-.5)*.40/f;
 vec4 v=voro(q*f+uSeed*1.7+f);if(v.w<keep)return;float r=mix(rmin,rmax,v.z*v.z)*(1.-calm);if(r<.05)return;
 float u=v.x/r;if(u<1.){float side=clamp((voro(q*f+uSeed*1.7+f+rot(h11(uSeed+2.)*3.)*vec2(-.62,.78)*.06).x-v.x)/.06,-1.,1.);float k=sqrt(1.-u*u*.92);h-=(k-.10)*r/f*1.5*sat((1.-u)*7.);float in_=smoothstep(1.,.82,u);if(in_>inner){inner=in_;id=fract(v.z*7.31+v.w*3.);wallS=side*smoothstep(.15,.75,u);}}
 rim=max(rim,exp(-sq((u-1.04)/.10)));}
// a row of crystals of very uneven sizes, rooted on a lip (t=0) and pointing inward. s runs along the lip.
void teeth(float s,float t,float freq,float len,float seed,inout float best,inout vec3 info){
 float x=s*freq+(noise(vec2(s*freq*.8,seed))-.5)*.8;float i=floor(x);
 for(int j=-1+uFrom;j<=1;j++){float id=i+float(j);float r1=h11(id*7.13+seed),r2=h11(id*3.71+seed*1.7),r3=h11(id*5.33+seed*.3+2.);
  float hw=(.24+.95*r2*r2)/freq,L=len*(.30+1.20*r3*r3);
  float c=(x-id-.15-.7*r1)/freq-(r1-.5)*.9*t;
  float side=hw-abs(c),tip=(L-t)*.80-abs(c)*.45;
  float v=min(side,tip)+(r2-.5)*.012;
  if(v>best){best=v;info=vec3(r1,r3,tip<side?0.:sign(c));}}}
void bake(vec2 p,float d,float dome,inout Bake b){
 float e=edgeOf(p,d),tiny=tinyF(),sm=max(smallness(),tiny);
 vec2 g=glyphAt(p);float D=dens();
 // ── the block: a dressed face, then broken faces around it ──
 float warp=(fbm(p*3.1+uSeed,3)-.5);
 float dm=.40*pow(sat(dome),.62);
 float fc=facetH(p+vec2(warp*.15+(noise(p*11.+uSeed)-.5)*.065+(noise(p*28.+uSeed)-.5)*.022,(noise(p*5.+uSeed)-.5)*.17+(noise(p*19.+uSeed)-.5)*.035));
 float top=.338+dot(p,vec2(-.035,.04))+(fbm(p*1.6+uSeed*.3,3)-.5)*.11;
 float broken=smoothstep(.012,-.012,fc-min(dm,top));
 float h=min(min(dm,top),fc)*smoothstep(-.014,.05,e);
 vec2 bq=(p-uGbox.xy)/(uGbox.zw+uGw*4.);float box=1.-smoothstep(1.0,1.45,length(bq));
 vec2 gq=abs(p-uGbox.xy)/uGs;float gin=1.-smoothstep(.62,.96,max(gq.x,gq.y));
 float calm=max(max(smoothstep(uGw*9.,uGw*2.8,g.x)*gin,box*.55),sm*.6);
 float rimz=smoothstep(.46,.08,d);
 h+=(ridge(p*4.2+uSeed,4)-.55)*(.046*broken+.009)*(1.-.75*calm)*smoothstep(.0,.2,dome);
 float gr=fbm(p*31.+uSeed,3);
 h+=(gr-.5)*.0105*(1.-.55*calm)*(1.-sm);
 // ── vesicles: a few large, many small, in drifts ──
 float inner=0.,rim=0.,vid=0.,wallS=0.;
 float drift=smoothstep(.30,.66,fbm(p*1.5+uSeed*4.,3));
 if(tiny<.5){
  float shy=(1.-(1.-smoothstep(uGw*3.,uGw*8.,g.x))*gin)*(1.-.75*box);
  bubbles(p,3.2,.57-.14*drift-.06*rimz,.14,.40,1.-shy,h,inner,rim,vid,wallS);
  bubbles(p,8.5,.66-.30*drift,.15,.38,calm*.85,h,inner,rim,vid,wallS);
  if(sm<.5)bubbles(p,21.,.72-.25*drift,.15,.34,calm*.65,h,inner,rim,vid,wallS);}
 // ── colour of the rock ──
 float mt=fbm(p*2.3+uSeed*1.3,4),mt2=fbm(p*6.+uSeed*2.9,4);
 vec3 mass=stoneHue(.245,.48,.1),mass2=stoneHue(.325,.64,.4);
 vec3 a=mixLab(mass,mass2,smoothstep(.40,.62,mt));
 a*=.74+.52*gr;
 // weathered skin: the hue lives in the oxidised crust, thick on old faces
 float crust=smoothstep(.50,.63,mt*.55+mt2*.45+.07*rimz+.07*broken*(noise(p*2.+uSeed)-.3)*3.);
 vec3 skin=stoneHue(.43,.76,.9)*(.62+.76*fbm(p*19.+uSeed,3));
 a=mix(a,skin,crust*.85*(1.-.35*calm)*smoothstep(.25,.62,noise(p*29.+uSeed)+crust*.3));
 float fresh=broken*smoothstep(.50,.62,noise(p*1.4+uSeed*7.));
 a=mix(a,stoneHue(.23,.55,0.)*(.8+.4*gr),fresh*.85);
 float rough=mix(.68,.55,fresh);
 // crystals of the groundmass: feldspar laths that flash, coloured grains glinting
 float lath=0.;
 if(sm<.7){vec2 c=p*23.+uSeed;vec2 i=floor(c),f=fract(c)-.5;vec2 r=h22(i);if(r.x>.86){vec2 q=rot(r.y*6.28)*(f-(h22(i+9.)-.5)*.4);lath=smoothstep(.34,.20,abs(q.x))*smoothstep(.090,.03,abs(q.y));}
  a=mix(a,stoneHue(.58,.45,.3),lath*.68*(1.-calm*.7));lath*=.3+.7*h11(dot(i,vec2(7.,13.)));
  vec4 v=voro(p*13.+uSeed*3.);float ol=step(.85,v.w)*smoothstep(.24,.11,v.x+(noise(p*60.)-.5)*.16);
  float fa=step(.5,fract(v.x*23.+dot(p,vec2(19.,11.))));
  a=mix(a,stoneHue(.57,1.08,.7)*(.65+.65*fa),ol*.9*(1.-calm*.85));lath=max(lath,ol*(.4+.5*v.z)*fa*(1.-calm));}
 // inside the pores: a lining of secondary mineral, a few filled with pale crystal
 if(inner>0.){float filled=step(.92,vid),lined=step(.52,vid);
  vec3 dk=stoneHue(.13,.6,0.);
  vec3 lin=mix(dk,stoneHue(.47,.92,.8)*(.55+.9*noise(p*85.)),lined*(.35+.55*noise(p*24.+uSeed)));
  vec3 fill=stoneHue(.55,.65,.6)*(.55+.9*noise(p*30.));
  vec3 cav=lin*clamp(1.-wallS*1.5,.22,2.1);a=mix(a,mix(cav,fill,filled),inner);
  if(filled>.5){h+=inner*.012;}
  lath=max(lath,inner*step(.66,noise(p*75.+uSeed))*lined);rough=mix(rough,mix(.8,.45,filled),inner);}
 a=mix(a,a*1.5+.008,rim*(1.-inner)*.6*(1.-sm));
 // small: one dense body that keeps its hue name, still mottled
 vec3 flatc=stoneHue(.375,.94,.5)*(.70+.60*mt2)*(.9+.2*gr);
 a=mix(a,flatc,sm*.75);
 { vec3 pl=toLab(PRI(0));float hh=atan(pl.z,pl.y);if(hh>.75&&hh<1.45&&length(pl.yz)>.05)a*=1.-mix(.28,.40,sm)*smoothstep(uGw*mix(9.,6.,sm),uGw*2.,g.x)*gin; }
 float gold=0.,cutm=0.,lip=0.;
 // ── the wound ──
 vec3 fr=fracAt(p);float wd=woundAt(p,fr);
 vec2 wn=uData[9].xy;
 if(uBlank>.5){}else if(uEmo<2){
  float px=2./uPx;
  if(uSize==2){ // broken through, mended generously with gold set below the lips
   float piece=fr.x<.16?step(.0,fr.z*sign(uData[10].z*wn.y-uData[10].w*wn.x)):step(0.,dot(p-uData[10].xy,wn));
   h+=piece*.038*smoothstep(-.014,.05,e)*(1.-.5*box);
   a*=mix(1.,1.12+.45*tiny,piece);
   float pool=.7*smoothstep(.58,.84,noise(vec2(fr.y*6.,uSeed+9.)))*(1.-tiny);
   float w=max(uGw*.74,px*1.05)*(.60+.85*noise(vec2(fr.y*12.,uSeed)))*(1.+1.0*pool);
   w=mix(w,px*1.5,tiny);
   float x=fr.x+((noise(p*30.+uSeed*8.)-.5)*.55+(noise(p*11.+uSeed*2.)-.5)*.35)*w*(1.-tiny);
   float u=x/w;
   float cut=smoothstep(1.55,1.05,u);
   h-=mix(w*1.15,.03,tiny)*sat((1.55-u)/.65);
   float leaf=smoothstep(mix(1.12,.82,tiny),mix(.94,.50,tiny),u);
   leaf*=1.-.8*smoothstep(.68,.76,noise(p*13.+uSeed*5.))*(1.-tiny)*(1.-pool);
   a=mix(a,stoneHue(.11,.5,0.),smoothstep(1.9,1.2,u));
   // a side hair that leaves the seam and stops
   float hb=abs(fr.x-.62*max(0.,abs(fr.y-.52)-.03)-.008)+(noise(p*40.)-.5)*.010;
   float hair=smoothstep(max(.012,px*.6),.003,hb)*step(.30,fr.y)*step(fr.y,.72)*step(0.,fr.z*sign(uData[10].z*wn.y-uData[10].w*wn.x))*(1.-tiny);
   h-=hair*.014;a=mix(a,stoneHue(.10,.5,0.),hair);
   gold=min(gold,-max(leaf,hair*.8));cutm=max(cutm,max(cut,hair)*(1.-tiny*.6));
   lip=max(lip,exp(-sq((u-1.6)/.22))*step(0.,-fr.z)*.45*(1.-tiny));
  }else if(uSize==1){ // a crack that started at the rim and stopped
   float k=sat(fr.y/uData[16].z);
   float w=mix(max(uGw*1.05,px*1.1)*pow(sat(1.-k*k*k),.7)*(.7+.6*noise(vec2(fr.y*17.,uSeed))),px*1.5*(1.-.45*k*k),tiny);
   float c=sat(1.-fr.x/(w+1e-4))*step(fr.y,uData[16].z-.002);
   h-=mix(w*2.2,.04,tiny)*smoothstep(0.,.8,c);h+=fr.z*.010*smoothstep(.12,0.,fr.x)*(1.-k)*(1.-tiny);cutm=max(cutm,smoothstep(.0,.3,c)*(1.-tiny));
   a=mix(a,stoneHue(.09,.6,0.),smoothstep(0.,.3,c));
   float l=smoothstep(w*.7,w*1.1,fr.x)*smoothstep(mix(w*2.2,w+px*1.1,tiny),w*1.3,fr.x)*step(fr.z,0.)*(1.-k)*step(fr.y,uData[16].z-.002);
   a=mix(a,stoneHue(.68,.45,.8),l*.62*(1.-.7*tiny));lip=max(lip,l*.5);}
 }else if(wd>-.12){ // the second feeling: a geode seam grown in the wound, under its broken lip
  float in_=smoothstep(-.005,.007+.012*tiny,wd);
  float lipw=smoothstep(mix(-.050,-.035,tiny),-.010,wd)*(1.-in_);
  a=mix(a,stoneHue(.40,.45,.6)*(.65+.8*gr),lipw*.85);h-=lipw*.012;
  cutm=max(cutm,lipw*.7);
  vec2 ld=vec2(-.52,.66);
  float shad=1.-smoothstep(-.025,.035,woundAt(p+ld*mix(.065,.05,tiny),fracAt(p+ld*mix(.065,.05,tiny))));
  if(in_>0.){
   float s,side=1.;
   if(uSize==0){vec2 q=p-uData[0].zw-wn*(uData[14].x-.10);s=atan(dot(q,vec2(-wn.y,wn.x))/.74,-dot(q,wn)/.47)*.56;}
   else{side=fr.z;s=dot(p-uData[10].xy,uData[10].zw)+side*3.7;}
   float t=max(wd,0.);
   float best=0.;vec3 info=vec3(0);
   float freq=mix(7.6,4.2,tiny);
   float len=uSize==0?.30:uSize==1?.24:.20;
   teeth(s,t,freq,len*mix(1.,1.3,tiny),uSeed*.13+side*11.,best,info);
   if(tiny<.5)teeth(s+.37,t,freq*2.3,len*.62,uSeed*.31+side*5.+40.,best,info);
   // the floor: a dark drusy crust of tiny points
   float dz=noise(p*46.+uSeed),dz2=noise(p*17.+uSeed*2.);
   float floorH=h-mix(.085,.05,tiny)*smoothstep(0.,.05,wd);
   float druse=(dz-.5)*.020*(1.-tiny);
   float xt=sat(best/.010);
   float hc=floorH+druse*(1.-xt)+min(best,.07)*mix(.95,.45,tiny);
   hc=min(hc,h-.008);
   h=mix(h,hc,in_);
   vec3 bed=gemHue(1,.25+.36*tiny+(dz2-.5)*.18,1.0);bed=mix(bed,gemHue(1,.72,.7),smoothstep(.72,.86,dz)*(1.-tiny)*.8);
   float val=mix(.54,.66,tiny)+(info.x-.5)*mix(.34,.14,tiny);
   val*=info.z==0.?1.08:info.z<0.?1.0:.76;
   vec3 gem=gemHue(1,min(val,.86),1.0);
   gem=mix(gem,gemHue(1,min(val*1.3,.90),.55),smoothstep(.55,.95,t/(len*(.28+1.15*info.y*info.y)+1e-3))*.42*(1.-tiny));   // paler toward the point
   gem=mix(gemHue(1,val*.6,1.1),gem,smoothstep(.004,.055,t));                                                        // deeper at the root
   vec3 col=mix(bed,gem,xt);
   col*=1.-.42*exp(-sq((best-.002)/.005))*(1.-tiny)*step(.0005,best);
   col*=1.-shad*mix(.62,.25,tiny);
   col*=1.+(noise(p*70.+uSeed)-.5)*.30*(1.-tiny);
   a=mix(a,col,in_);rough=mix(rough,.78,in_);
   lath=mix(lath,xt*(1.-shad)*fract(info.x*3.7+info.z*.31)*step(.3,info.y)*(1.-tiny*.6),in_);
   cutm=max(cutm,in_*shad*.8);}
  lip=max(lip,exp(-sq((wd+.012)/.010))*(1.-shad)*.20*(1.-tiny));}
 // ── third feeling: one or two crystals rooted in the lining ──
 if(uEmo>2&&uBlank<.5){for(int i=11+uFrom;i<13;i++){vec4 C=uData[i];if(C.z>5.)continue;vec2 dir=vec2(cos(C.w),sin(C.w));vec2 q=p-C.xy;float L=C.z;
   float al=dot(q,dir),c=dot(q,vec2(-dir.y,dir.x))+((noise(p*14.+uSeed)-.5)*.012+(noise(p*44.+uSeed)-.5)*.006)*(1.-tiny);
   float w=L*mix(.25,.34,tiny)*(1.-.10*sat(al/L));
   float side=w-abs(c),tip=(L-al)*.78-abs(c)*.50+(c>0.?.012:-.008),root=al+.03+(noise(p*26.+uSeed)-.5)*.09*(1.-tiny);
   float v=min(min(side,tip),root);
   if(v>-.035){
    float shadow=exp(-sq(min(v,0.)/.020))*step(v,0.)*(.45+.55*step(0.,dot(q-dir*L*.4,vec2(.52,-.66))));
    a*=1.-.82*shadow*smoothstep(-.11,-.08,wd);a=mix(a,gemHue(2,.18,.8),(1.-smoothstep(.004,.012,abs(v)))*.75*smoothstep(-.11,-.08,wd)*step(.0,al)*(1.-tiny));
    float cr=smoothstep(-.004,.006+.008*tiny,v);
    cr*=smoothstep(-.11,-.08,wd);
    if(cr>0.){float face=tip<side?0.:(c>w*.34?1.:c<-w*.30?-1.:.35);
     h=mix(h,h+.030+min(v,w*.55)*1.10,cr);
     float val=face==0.?.76:face<0.?.68:face>.9?.36:.54;
     vec3 col=gemHue(2,val,1.0)*mix(.46,1.,smoothstep(-.02,L*.50,al));col*=1.-.30*smoothstep(.55,.75,noise(p*vec2(23.,31.)+uSeed))*(1.-tiny);
     col*=1.+.65*exp(-sq((c-w*.34)/.005))*step(.0,tip-.012)*(1.-tiny)+.45*exp(-sq((tip-side)/.006))*(1.-tiny);col*=1.-.45*exp(-sq((c+w*.30)/.005))*step(.0,tip-.012)*(1.-tiny);
     col=mix(col,a,smoothstep(L*.22,-.02,al)*.45*(1.-tiny));col*=1.+(noise(p*70.+uSeed+9.)-.5)*.22*(1.-tiny);a=mix(a,col,cr);rough=mix(rough,.66,cr);lath=mix(lath,.2+.3*step(face,.1),cr);gold*=1.-cr;cutm*=1.-cr*.7;lip*=1.-cr;}}}}
 // ── the cut: two bare walls, a flat floor, the leaf on the floor only ──
 float e0=9.;for(int i=1+uFrom;i<9;i++){e0=min(e0,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
 float W=uGw*mix(1.62,1.08,D)*mix(.52,1.,smoothstep(0.,.15-.07*D,e0));
 W=mix(W,uGw*mix(1.75,1.22,D),sm);
 W*=1.+.16*(noise(vec2(g.y*mix(17.,31.,D),uSeed))-.5)*(1.-sm);
 float dd=g.x+((noise(p*48.+uSeed)-.5)*.09+(noise(p*17.+uSeed)-.5)*.08)*W*(1.-sm);
 float u=dd/W;
 float BED=mix(.57,.63,sm);
 float wall=sat((1.-u)/(1.-BED));
 if(u<1.6&&uGlyph>.5){
  float depth=W*mix(1.35,.8,sm);
  float chisel=(noise(vec2(g.y*mix(70.,120.,D),g.x*40.))-.5)*W*.16*wall*(1.-wall)*(1.-sm);
  float flat0=min(min(dm,top),.37)*smoothstep(-.014,.05,e);
  h=mix(h,max(h,flat0),smoothstep(1.5,1.05,u));
  h-=depth*wall+chisel*2.;
  float inCut=smoothstep(1.06,.96,u);
  vec3 raw=mixLab(stoneHue(.29,.72,.4),stoneHue(.38,.70,.5),noise(vec2(g.y*90.,g.x*55.)))*(.8+.4*gr);
  a=mix(a,raw,inCut*(1.-sm*.6));a=mix(a,stoneHue(.20,.7,0.),inCut*sm*.8);
  float tear=(noise(p*31.+uSeed*5.)-.5)*.12+(noise(p*85.)-.5)*.08;
  float leaf=smoothstep(BED+.05,BED-.05,u+tear*(1.-sm));
  float loss=smoothstep(.68,.73,fbm(p*9.+uSeed*9.,3))*smoothstep(.45,.6,noise(p*30.))*(1.-sm);
  a=mix(a,stoneHue(.15,.6,0.),smoothstep(BED+.18,BED,u)*inCut);
  if(inCut>0.){gold=max(gold*(1.-inCut),leaf*(1.-loss));}
  cutm=max(cutm,inCut);
  float k=.006;vec2 gr2=vec2(glyphAt(p+vec2(k,0)).x-glyphAt(p-vec2(k,0)).x,glyphAt(p+vec2(0,k)).x-glyphAt(p-vec2(0,k)).x);
  gr2/=max(length(gr2),1e-4);
  float far=smoothstep(.0,.8,dot(gr2,normalize(vec2(.52,-.66))));
  lip=max(lip,exp(-sq((u-1.08)/.085))*far*(1.-sat(gold))*.4*(1.-sm));
  rough=mix(rough,.82,inCut);lath*=1.-inCut;}
 gold*=smoothstep(.0,.02,e);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=vec3(gold,cutm,lip>.04?lip:-lath*(1.-sat(gold)));}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
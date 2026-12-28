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

// unsigned distance to the crack (x), arc position 0..1 (y), side +1 above / -1 below (z), local width factor (w)
vec4 fisD(vec2 p){int n=int(uData[16].x);float best=9.,at=0.,side=1.,wk=1.;
 for(int i=uFrom;i<15;i++){if(i>=n-1)break;vec4 A=uData[17+i/2],B=uData[17+(i+1)/2];vec2 a=(i&1)==0?A.xy:A.zw,b=((i+1)&1)==0?B.xy:B.zw;
  vec2 v=b-a,w=p-a;float k=clamp(dot(w,v)/dot(v,v),0.,1.);vec2 q=w-v*k;float d=length(q);
  if(d<best){best=d;at=(float(i)+k)/float(n-1);side=v.x*q.y-v.y*q.x<0.?-1.:1.;if(v.x<0.)side=-side;}}
 int nb=int(uData[16].z);
 for(int i=uFrom;i<3;i++){if(i>=nb-1)break;vec4 A=uData[23+i/2],B=uData[23+(i+1)/2];vec2 a=(i&1)==0?A.xy:A.zw,b=((i+1)&1)==0?B.xy:B.zw;
  vec2 v=b-a,w=p-a;float k=clamp(dot(w,v)/dot(v,v),0.,1.);vec2 q=w-v*k;
  float u=(float(i)+k)/float(nb-1);float k2=(uSize==1?1.05:.68)-(uSize==1?.55:.44)*u;float d=length(q)/k2;
  if(d*k2<best&&d<max(best/wk,.001)){best=d*k2;wk=k2;at=.60+.25*u;side=v.x*q.y-v.y*q.x<0.?-1.:1.;}}
 return vec4(best,at,side,wk);}
// a broken line, not a river: large kinks and sharp small ones. Both lips share it, so they match
vec2 fisWarp(vec2 p){return p+(vec2(noise(p*4.2+uSeed),noise(p*4.2+uSeed+31.))-.5)*vec2(.07,.085)+(abs(vec2(noise(p*11.+uSeed),noise(p*11.+uSeed+7.))-.5)-.08)*.105+(vec2(noise(p*31.+uSeed),noise(p*31.+uSeed+3.))-.5)*.022;}
float fisW(float at){float w=uData[16].y,pk=uData[28].x;
 float r=uData[28].y<0.?1.-at:at;
 float prof=uSize==2?.62+1.05*exp(-sq((at-pk)/.17)):uSize==1?.12+1.0*smoothstep(0.,.55,r):1.30*pow(max(sin(3.14159*at),0.),.65);
 return w*prof*(.80+.40*noise(vec2(at*9.+uSeed,3.)));}
// signed, warped: s>0 above the crack. w is the half width there
void crack(vec2 p,out float s,out float w,out float at){vec4 f=fisD(fisWarp(p));s=f.x*f.z;at=f.y;w=fisW(f.y)*f.w;}
float edgeOf(vec2 p,float d){d-=noise(p*9.+uSeed)*.028+noise(p*26.+uSeed)*.011+sq(noise(p*3.2+uSeed*2.))*.020;
 if(d>.17)return d;
 float s,w,at;crack(p,s,w,at);
 // where the crack leaves the stone the rim is cut open
 d-=.028*sat(1.-abs(s)/(w*.85+.001))*smoothstep(.035,.115,w);
 return d;}


vec3 lch(float L,float C,float h){return fromLab(vec3(L,C*cos(h),C*sin(h)));}
// the family law: (value at rest, chroma, hue in radians) from the palette's primary
vec3 famOf(){vec3 k=toLab(PRI(0));if(length(k.yz)<.025)return vec3(.33,.010,1.134);
 float h=atan(k.z,k.y)*57.29578;if(h<0.)h+=360.;
 vec3 f=h<45.?vec3(.33,.108,25.):h<112.?vec3(.54,.135,84.):h<210.?vec3(.33,.066,154.):h<286.?vec3(.34,.060,266.):h<322.?vec3(.33,.082,307.):vec3(.34,.104,345.);
 f.z*=.0174533;f.x*=.86;f.y*=.38;return f;}   // burnt rock, barely tinted: the colour is in the lava
// a cleaved population: offset from the cell centre (xy), distance to the border (z), id (w)
vec4 cells(vec2 x){vec2 n=floor(x),f=fract(x),mr=vec2(0),mg=vec2(0);float m1=8.,m2=8.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<m1){m2=m1;m1=d;mr=r;mg=g;}else if(d<m2)m2=d;}
 return vec4(-mr,sqrt(m2)-sqrt(m1),h21(n+mg+17.));}
// height of a plane broken out of one cell, faded at its borders so the joints stay as creases
float facet(vec4 c,float bev){vec2 g=vec2(fract(c.w*13.7),fract(c.w*71.3))-.5;return dot(g,c.xy)*smoothstep(0.,bev,c.z);}
vec2 warpR(vec2 p){return p+(vec2(noise(p*6.+uSeed*3.),noise(p*6.+uSeed*3.+9.))-.5)*.14;}
// the block: large broken faces, each with its own lean, then grain
float crustH(vec2 p,float dome){
 float sm=1.-smoothstep(56.,120.,uPx);vec2 q=warpR(p);
 float h=(ridge(p*1.6+uSeed,3)-.55)*.050*smoothstep(.02,.30,dome);
 h+=facet(cells(q*2.7+uSeed),.22)*.170*smoothstep(.0,.2,dome);
 h+=facet(cells(q*7.+uSeed*2.3),.42)*.044*(1.-.7*sm);
 h+=(ridge(p*9.+uSeed*3.,3)-.55)*.016*(1.-sm);
 h+=(fbm(p*30.+uSeed,3)-.5)*.0105*(1.-sm);
 return h;}
// the chasm, as depth: a steep wall above (in the lamp's shadow), a broad broken wall below, a flat floor
// u = s/w. floor from -.30 to .66, upper lip at .95, lower lip at -1.30
float chasm(float u,float uE){return smoothstep(uE+.05,uE-.05,u)*smoothstep(-1.34,-.64,u);}
float deep(){return uSize==0?.13:uSize==1?.155:.19;}

// the inlay of a feeling: a metal or mineral in its hue, as (lightness, chroma, hue in radians)
vec3 metalOf(int e){vec3 k=toLab(e==1?PRI(1):PRI(0));float h=atan(k.z,k.y)*57.29578;if(h<0.)h+=360.;
 if(length(k.yz)<.04)return vec3(.750,.004,1.57);      // shame: plain silver
 if(h<45.)return vec3(.625,.140,.700);                 // anger: red copper
 if(h<112.)return vec3(.790,.140,1.501);               // joy: real gold
 if(h<210.)return vec3(.745,.120,2.147);               // peace: green gold
 if(h<286.)return vec3(.690,.092,4.350);               // sadness: blue steel
 if(h<322.)return vec3(.625,.160,5.271);               // fear: violet anodised metal
 return vec3(.670,.175,6.090);}                        // pride: rose magenta metal
vec3 metalAt(vec3 m,float dL){return fromLab(vec3(m.x+dL,m.y*cos(m.z),m.y*sin(m.z)));}
bool isJoy(vec3 m){return abs(m.z-1.501)<.01;}
void bake(vec2 p,float d,float dome,inout Bake b){
 float e=edgeOf(p,d);float sm=1.-smoothstep(56.,120.,uPx);float tiny=1.-smoothstep(46.,66.,uPx);
 float h=.40*pow(sat(dome),.66)*smoothstep(-.012,.085,e);
 vec2 g=glyphAt(p);float calm=smoothstep(uGw*6.5,uGw*2.2,g.x);vec2 gb=abs(p-uGbox.xy)/max(uGs,.001);calm*=smoothstep(.99,.72,max(gb.x,gb.y));
 float s,w,at;crack(p,s,w,at);w*=mix(1.,.9,sm);
 float onW=smoothstep(.006,.035,w);
 // chips bitten out of each lip on its own, so the edge is broken and not ruled
 vec4 wc=cells(warpR(p)*13.+uSeed*9.);
 float chip=((wc.w-.5)*.34+(noise(p*29.+uSeed)-.5)*.14)*(1.-sm);
 float u=s/max(w,1e-4)+chip*(1.-smoothstep(.0,.5,abs(s/max(w,1e-4)-.2)));
 // the upper lip overhangs: tongues of the weathered skin reach out over the melt and hide it
 float tongue=noise(vec2(p.x*5.5+uSeed*3.,5.))+(noise(vec2(p.x*19.,uSeed))-.5)*.26;
 float uE=.96-(uSize==0?.34:.62)*smoothstep(.54,.76,tongue)*(1.-.6*sm)*(1.-.75*(uSize==2?exp(-sq((at-uData[28].x)/.16)):0.));
 float open_=step(-1.32,u)*step(u,uE)*step(.006,w);
 float lower=open_*step(u,-.62),upper=open_*step(uE-.24,u)*(1.-lower),bed=open_*(1.-lower)*(1.-upper);
 float ch=crustH(p,dome);h+=ch*(1.-.70*calm)*(1.-.8*bed);
 // the two lips heaved, the lower plate riding a little higher
 float lipD=u>0.?max(u-uE,0.):max(-1.32-u,0.);
 // which way the split is, and how high the rock stands between. Only the place decides, so it is read
 // here: at the end, next to everything else, it doubles the memory a Mali phone keeps for this shader
 bool lit_=w>.006&&lipD<1.3;float ang=0.;vec3 between=vec3(0);
 if(lit_){
  float s2,w2,a2;float ss=s>0.?1.:-1.;crack(p+vec2(.014,0.),s2,w2,a2);float gx=abs(s2)-abs(s);crack(p+vec2(0.,.014),s2,w2,a2);float gy=abs(s2)-abs(s);
  vec2 dir=-vec2(gx,gy)/(length(vec2(gx,gy))+1e-5);
  // inside the mouth the source is the floor's middle
  if(open_>0.){float toC=u>.18?-1.:1.;dir*=-toC*ss;}
  ang=atan(dir.y,dir.x);
  if(open_<.5){float dist=max(abs(s)-w,0.)+.02;for(int i=1+uFrom;i<=3;i++)between[i-1]=.40*pow(sat(dome),.66)+crustH(p+dir*dist*(float(i)/3.)*.9,dome);}}
 h+=(s>0.?.040:.030)*exp(-sq(lipD/.55))*onW*(1.-open_);
 // gas pores, few and of uneven outline
 float pits=0.;for(int i=uFrom;i<2;i++){float fr=8.+float(i)*10.;vec4 v=voro(warpR(p*1.7)*fr*.62+uSeed+float(i)*7.);float r=(.14+.27*v.z)*step(i==0?.72:.62,v.w);if(r>0.){float k=sat(1.-(v.x+(noise(p*34.+uSeed)-.5)*.16)/r);k=sqrt(sat(1.-sq(1.-k)));float a_=k*(1.-calm)*(1.-sm)*(1.-open_);h-=a_*r/fr*.70;pits=max(pits,a_);}}
 float D=deep()*onW;
 h-=D*chasm(u,uE)*step(.006,w);
 // fresh fracture planes on the walls, each with its own lean
 vec4 fw=cells(vec2(p.x*9.,s*11.)+warpR(p)*2.+uSeed*4.);
 h+=(facet(fw,.04)*.150+(fw.w-.5)*.024)*lower*(1.-.6*sm)*smoothstep(-1.32,-1.12,u)*onW;
 h+=facet(wc,.08)*.035*upper*(1.-.6*sm)*onW;
 h+=((ridge(p*34.+uSeed,2)-.5)*.014+(noise(p*85.+uSeed)-.5)*.006)*(lower+upper)*(1.-sm)*onW;
 // ── the melt: low down, a skin of plates, hot only where it is deep and uncovered ──
 float pk=uData[28].x,sdR=uData[28].y;
 float along=uSize==2?exp(-sq((at-pk)/.28)):uSize==1?max(.62,exp(-sq(((sdR<0.?at:1.-at)-.56)/.30))):max(.80,exp(-sq((at-.5)/.34)));
 along=max(along,.55*exp(-sq((at-(pk<.5?.82:.18))/.09)));
 along=sat(along+(noise(vec2(at*13.+uSeed,7.))-.5)*.40);
 float c0=(u-.04)/.68+(noise(p*8.+uSeed*4.)-.5)*1.05+(noise(p*21.+uSeed)-.5)*.30;
 vec4 pl=cells((p+(vec2(noise(p*22.+uSeed),noise(p*22.+uSeed+4.))-.5)*.030)*vec2(8.5,12.5)+uSeed*5.);
 float pool=uSize==2?exp(-sq((at-pk)/.15)):0.;
 float cover=sat((uSize==0?.62:.74)+.30*smoothstep(.15,.85,abs(c0))+.24*(1.-along)-.04*pool);
 float isP=step(pl.w,cover)*(1.-sm);
 float joint=.026+.078*along*(1.-smoothstep(.1,.8,abs(c0)))+.026*noise(p*19.+uSeed)+.012*pool;
 float plate=isP*smoothstep(joint,joint+.012,pl.z);
 float grain=fbm(p*30.+uSeed,3);
 float T=mix(.52,.86,along)-.22*smoothstep(.1,1.,abs(c0))+(grain-.5)*.40*(1.-sm)+(noise(p*55.+uSeed)-.5)*.18*(1.-sm);
 // white-gold only in the joints of the middle seam, where it is hottest
 float seam=(1.-smoothstep(.18,.70,abs(c0)))*(1.-smoothstep(joint*.40,joint*.85,pl.z));
 float hot=max(seam*(1.-sm),(1.-smoothstep(.05,.11,abs(c0)))*sm);
 T=mix(T,1.02+.17*along+(grain-.5)*.16,hot*smoothstep(.42,.84,along));
 float rope=sin(p.x*95.+noise(p*11.+uSeed)*16.+s*60.);
 float rim=1.-smoothstep(joint+.012,joint+.064,pl.z);
 float skinT=.02+.16*sq(noise(p*24.+uSeed))+.09*smoothstep(.3,1.,rope)*along+rim*(.20+.34*along);
 T=mix(T,min(skinT,T+.04),plate*(1.-step(1.,T)*(1.-smoothstep(joint,joint+.03,pl.z))));
 // shadow of the overhang, and the melt freezing against the walls
 // large dark rafts, so the pool is not one even mesh
 vec4 rf=cells((warpR(p)+(vec2(noise(p*17.+uSeed),noise(p*17.+uSeed+2.))-.5)*.06)*3.5+uSeed*13.);
 float raft=step(fract(rf.w*5.1),.34)*(1.-sm);float raftIn=raft*smoothstep(.10,.15,rf.z);
 T=mix(T,min(T,.56),raft*smoothstep(.0,.08,rf.z)*(1.-raftIn));T=mix(T,.06+.18*sq(noise(p*26.+uSeed)),raftIn);
 // dull red against both walls
 float ac=abs(u+.06)/.66+(noise(p*9.+uSeed*2.)-.5)*.34;
 T=min(T,mix(1.30,.46,smoothstep(.40,1.10,ac)));
 // the upper lip throws a fixed shadow on the floor
 float sU,wU,aU;crack(p+vec2(0.,.040),sU,wU,aU);
 float under=max(smoothstep(uE-.16,uE+.10,sU/max(wU,1e-4)),smoothstep(uE-.22,uE,u));
 T*=1.-(uSize==0?.66:.80)*under*(1.-.55*sm);
 // in a list: a dark gash with one thin thread
 T=mix(T,.18+.94*(1.-smoothstep(.09,.30,abs((u-.02)/.68+(noise(p*7.+uSeed)-.5)*.22)))*(.66+.34*along),sm);
 T*=bed*onW;
 plate=max(plate,raftIn);
 h+=bed*onW*raftIn*(.030+facet(rf,.06)*.10);
 h+=bed*onW*(plate*(.040+facet(pl,.06)*.085+rope*.0030+(fbm(p*50.,2)-.5)*.008)+(1.-plate)*(grain-.5)*.012);
 // broken slabs of the roof, fallen across: they stand above the melt and half cover it
 vec4 sl=cells((warpR(p*1.4)+vec2(noise(p*15.+uSeed),noise(p*15.+uSeed+9.))*.07)*5.2+uSeed*11.);
 float slabOn=step(fract(sl.w*7.3),(uSize==0?.14:uSize==1?.16:.28)-.14*pool)*(1.-sm)*bed*step(.035,w);
 float slab=slabOn*smoothstep(.085,.105,sl.z);
 float slabRim=slab*(1.-smoothstep(.105,.19,sl.z));
 T*=1.-slabOn*(1.-slab)*.0;
 T=mix(T,(.34+.24*noise(p*40.+uSeed))*along*(1.-.6*under),slabRim*.9);
 T*=1.-slab*(1.-slabRim);
 h+=slab*(D*(.46+.20*fract(sl.w*3.1))+facet(sl,.05)*.16+(ridge(p*30.+uSeed,2)-.5)*.016);
 plate=max(plate,slab);
 // heat that climbs the inner walls and dies
 float wn=.35+1.25*sq(noise(p*26.+uSeed*5.));
 T+=lower*onW*(1.-.7*sm)*.50*along*exp(-max(-.62-u,0.)/.22)*wn*(1.-.45*smoothstep(.0,.035,fw.z));
 T+=upper*onW*.40*along*smoothstep(uE-.03,uE-.15,u)*wn*(.35+1.1*sq(fract(fw.w*7.7)))*(1.-.7*sm);
 // ── second feeling: a fumarole crust caked on the lower lip ; third: crystals grown out of it ──
 float face_=0.,crust=0.,crys=0.,sock=0.,under3=0.,shad3=0.;vec3 crysC=vec3(0);float grain2=0.;
 if(uEmo>1){vec4 A=uData[25];
  // a fumarole deposit that follows the lips, thickest near its vent, breaking into crumbs
  float reach=length((p-A.xy)*vec2(1.,1.5));
  float bandL=u>0.?max(u-uE,0.):max(-1.0-u,0.);
  float n2=noise(p*14.+uSeed)*.65+noise(p*36.)*.35;
  float amt=smoothstep(.48,.10,reach)*exp(-bandL/(u>0.?.45:.85))*step(.012,w);
  crust=smoothstep(.0,.07,amt-.62*n2+.02)*(1.-bed)*(1.-slab)*(1.-calm);
  if(crust>0.){vec4 v=voro(warpR(p)*24.+uSeed);float knob=sqrt(sat(1.-sq(v.x*1.30)));vec4 v2=voro(p*60.+uSeed);
   h+=crust*(.024*knob+.011*sqrt(sat(1.-sq(v2.x*1.3))))*(1.-.4*sm);grain2=mix(sat(knob*.30+v.z*.30+v2.z*.65-.12),.62,sm);}}
 if(uEmo>2){vec4 K=uData[26];float best=-1.;float R=K.z*(1.+.14*sm);
  float surfH=.40*pow(sat(dome),.66);vec2 tg=vec2(cos(K.w),sin(K.w)),nm=vec2(-tg.y,tg.x);
  for(int i=uFrom;i<3;i++){float fi=float(i);float ang=K.w+1.5707963+(1.-fi)*.56+(h11(uSeed+fi)-.5)*.46;vec2 ax=vec2(cos(ang),sin(ang)),ay=vec2(-ax.y,ax.x);
   float len=R*(i==1?.76+.30*h11(uSeed+17.):.46+.34*h11(uSeed+fi*3.)),wd=R*(i==1?.185:.135+.025*h11(uSeed+fi*9.))*(1.+.35*sm);
   vec2 r=p-(K.xy+tg*(fi-1.)*R*.33-nm*R*.10);float x=dot(r,ax),y=dot(r,ay);
   float tipd=(len-x)*.62-abs(y-wd*.10)*.80;float inside_=min(min(wd-abs(y),x+.03),tipd);
   // its fixed shadow on the melt below
   vec2 r2=vec2(x,y)-vec2(-.030,0.);shad3=max(shad3,smoothstep(-.05,.02,min(min(wd-abs(r2.y),r2.x),(len-r2.x)*.62-abs(r2.y)*.80)));
   if(inside_>0.){
    // three faces of the prism: a flat one and two that fall away, then the two of the point
    float e1=-wd*.34,e2=wd*.38;float face=y>e2?1.:y<e1?-1.:0.;
    float zS=wd*.62-max(y-e2,0.)*1.15-max(e1-y,0.)*1.15;
    float zT=wd*.62+(tipd-wd*.42)*1.15;
    float z=min(zS,zT)+x*.22+(i==1?.022:fi*.003);
    if(z>best){best=z;face_=face*(ay.y>0.?1.:-1.);crys=smoothstep(0.,.006,inside_);
     float tipF=step(zT,zS);
     float arris=(1.-smoothstep(.003,.009,min(abs(y-e1),abs(y-e2))))*(1.-tipF)*(1.-sm);
     arris=max(arris,(1.-smoothstep(.002,.007,abs(zS-zT)))*(1.-sm));
     float grow=smoothstep(.50,.66,noise(vec2(x*75.+fi*9.,y*9.)))+.8*smoothstep(.60,.76,noise(p*38.+fi*5.))-.7*smoothstep(.62,.80,noise(vec2(y*90.,x*9.+fi)));
     float side_=ay.y>0.?1.:-1.;
     crysC=vec3(.50+.13*face*side_+tipF*(.10+.08*sign(y)*side_)-grow*.055+arris*.20,x/len,fi);}}}
  // the root goes into the wall: rock closes over the base only
  float out_=dot(p-K.xy,nm)+R*.10+(noise(p*24.+uSeed)-.5)*.06;
  crys*=smoothstep(.0,.040,out_);
  if(crys>0.){h=mix(h,surfH-D*.62+best,crys);under3=crys*smoothstep(.46,.22,crysC.y+(noise(p*30.+uSeed)-.5)*.34+.07*face_);}
  sock=smoothstep(R*.55,R*.10,length((p-K.xy+nm*R*.10)*vec2(1.,1.6)))*(1.-crys);
  h+=sock*.040*smoothstep(.3,.8,noise(p*16.+uSeed))*(1.-.5*sm);
  T*=1.-.60*shad3*(1.-crys);}
 // ── colour: basalt carrying the hue, deep but never black ──
 float mt=fbm(p*2.6+uSeed*1.3,4),gr=fbm(p*40.+uSeed,3);
 vec3 F=famOf();
 float L0=F.x-.012*smoothstep(.2,.9,dome)+.022*sm;
 vec3 a=mixLab(lch(L0+.035,F.y*1.15,F.z),lch(L0-.105,F.y*.82,F.z),smoothstep(.36,.66,mt));
 a*=.66+.68*gr;
 vec4 fc=cells(warpR(p)*2.7+uSeed);
 a*=mix(.78+.46*fc.w,1.,sm);
 vec4 sp=voro(p*62.+uSeed);a=mix(a,a*.42,step(.68,sp.z)*smoothstep(.45,.22,sp.x)*(1.-sm));
 a=mix(a,a*2.1+.012,step(.90,sp.w)*smoothstep(.34,.13,sp.x)*(1.-sm));
 a=mix(a,tone(DRK(0),.14,1.),pits*.7);
 // feldspar laths
 {vec2 c2=p*21.+uSeed;vec2 i=floor(c2),ff=fract(c2)-.5;vec2 r=h22(i);if(r.x>.86){vec2 q=rot(r.y*6.28)*(ff-(h22(i+9.)-.5)*.4);float lath=smoothstep(.34,.20,abs(q.x))*smoothstep(.085,.03,abs(q.y))*(1.-calm*.8)*(1.-sm)*(1.-open_);a=mix(a,lch(.56,F.y*.55,F.z),lath*.6);}}
 // scorched beside the split
 float near_=exp(-lipD/.9)*onW*step(.006,w);
 vec3 slabC=lch(F.x*.58+.025,F.y*.45,F.z)*(.50+1.0*noise(p*65.+uSeed))*(.55+.9*fract(sl.w*5.7));
 a*=1.-.34*near_*(.5+.5*smoothstep(.35,.65,fbm(p*9.+uSeed*2.,3)));
 // the walls: fresh black fracture, each plane its own shade
 vec3 brk=lch(F.x*.60+.02,F.y*.28,F.z)*(.45+1.1*noise(p*75.+uSeed))*(.35+1.4*sq(fract(fw.w*5.3)));
 brk=mix(brk,brk*2.6+.01,smoothstep(.035,.0,fw.z)*step(.5,fw.w)*(1.-sm));
 a=mix(a,brk,lower);
 a=mix(a,brk*.55,upper);
 // the floor is black skin; its colour is its heat
 a=mix(a,vec3(.022,.016,.015)*(.4+1.5*gr)*(.5+1.0*pl.w),bed);
 a=mix(a,slabC,slab);
 a*=1.-.45*under*bed*(1.-.6*slab);
 float rough=mix(.56,.82,pits);rough=mix(rough,.60,0.);rough=mix(rough,.70+.25*fw.w,lower);rough=mix(rough,.60,bed);
 if(crust>0.){vec3 k=toLab(PRI(1));float grey=1.-smoothstep(.015,.04,length(k.yz));
  vec3 cc=fromLab(vec3(mix(.385,.52,grey)+.12*sm,k.yz*.72))*(.45+.80*grain2);cc*=1.-.5*smoothstep(.34,.12,grain2)*(1.-sm);a=mix(a,cc,crust);rough=mix(rough,.97,crust);T*=1.-.92*crust;}
 if(crys>0.){vec3 k=toLab(PRI(2));float grey=1.-smoothstep(.015,.04,length(k.yz));
  vec3 cr=fromLab(vec3((.50+(crysC.x-.50)*1.5)*mix(.55,1.08,smoothstep(.05,.80,crysC.y))+.04+.10*grey+.08*sm,k.yz*1.05))*(.60+.35*noise(p*24.+crysC.z*9.)+.50*fbm(p*46.+uSeed,3));
  cr*=1.-.45*smoothstep(.62,.80,noise(p*27.+crysC.z*13.));
  a=mix(a,cr,crys);rough=mix(rough,.24+.34*smoothstep(.42,.68,noise(p*33.+uSeed)),crys);T*=1.-crys;
  // lit from below: the melt colours the roots. kept in T below zero, so it never counts as melt
  T-=under3*(.80+.30*along)*(face_>0.?.30:face_<0.?1.:.68)*(.55+.9*noise(p*55.+uSeed));}
 a=mix(a,slabC*.8,sock*.75);
 // ── its light on the rock: how far the split is, and whether something stands between ──
 float power=(.45+.75*along)*(uSize==0?.75:uSize==1?.90:1.);
 float spill=0.;
 if(lit_){
  float fall=exp(-lipD/.55)*(1.-smoothstep(.9,1.3,lipD));
  float occ=1.;
  if(open_<.5)for(int i=1+uFrom;i<=3;i++){float ray=h-.012*(float(i)/3.);occ*=1.-.6*smoothstep(.002,.016,between[i-1]-ray);}
  float wallK=lower>0.?.55+.9*fw.w*fw.w:upper>0.?.75:1.;
  spill=fall*occ*power*wallK*onW*(1.-.75*pits)*(1.-crys*.6);
  // the lowest of the walls stands right over the melt
  if(open_>.5){float far_=max(lower>0.?-.62-u:u-.70,0.);float chips=smoothstep(.35,.75,fract(fw.w*9.7)+.25*noise(p*40.+uSeed));
   spill*=(lower>0.?1.0*exp(-far_/.20):upper>0.?.55*exp(-far_/.16):1.)*(upper+lower>0.?.12+.88*chips:1.);}}
 if(open_<.5&&s>0.)spill*=.12+.55*smoothstep(.10,.45,lipD);
 // ── the glyph: a V cut through the weathered skin into fresh rock ──
 float ed=9.;for(int i=1+uFrom;i<16;i++){ed=min(ed,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
 float gw=uGw*1.48*mix(.50,1.,smoothstep(0.,.13,ed))*(.86+.28*noise(vec2(g.y*17.,uSeed)));
 gw=mix(gw,uGw*1.40,sm);
 float dd=g.x+(noise(p*48.+uSeed)-.5)*gw*.10*(1.-sm);
 float c=sat(1.-dd/gw);
 h-=gw*.85*min(c*1.5,1.)*(1.-open_);
 spill*=(1.-.90*crust)*(1.-crys)*(1.-.5*slab)*open_;
 // the calm around the sign: the skin a little darker and quieter, so the cut stands out of it
 a*=1.-.14*calm*(1.-open_);
 if(uGlyph>.5&&open_<.5&&g.x<uGw*3.4)spill=-exp(-max(abs(s)-w,0.)/.50);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=vec3(T,spill,ang);}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
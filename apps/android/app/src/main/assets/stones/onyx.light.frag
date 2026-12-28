#version 300 es
// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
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

struct Surf{vec2 p;float d;float dome;float h;vec3 n;vec3 v;vec3 albedo;float rough;vec3 m;float ao;float cav;vec2 g;};
#ifdef CER
uniform sampler2D tRelief0,tMat0,tGeo0;
vec4 texR(vec2 u){if(gBlank>.5)return texture(tRelief0,u);return texture(tRelief,u);}
vec4 texM(vec2 u){if(gBlank>.5)return texture(tMat0,u);return texture(tMat,u);}
vec4 texG(vec2 u){if(gBlank>.5)return texture(tGeo0,u);return texture(tGeo,u);}
#else
#define texR(u) texture(tRelief,u)
#define texM(u) texture(tMat,u)
#define texG(u) texture(tGeo,u)
#endif
float H(vec2 p){return texR(p*uBake.xy+uBake.zw).r;}
Surf surf(vec2 p){Surf s;s.p=p;vec4 sh=shapeAt(p);s.d=sh.r;s.dome=sqrt(max(sh.g,0.));vec4 a=texR(p*uBake.xy+uBake.zw),b=texM(p*uBake.xy+uBake.zw),c=texG(p*uBake.xy+uBake.zw);
 s.h=a.r;s.m=a.gba;s.albedo=b.rgb;s.rough=b.a;s.n=vec3(c.rg,sqrt(max(0.,1.-dot(c.rg,c.rg))));s.ao=c.b;s.cav=c.a;s.v=vec3(0,0,1);s.g=glyphAt(p);return s;}
// Relief shadow: marches the height map toward the light, so a groove's wall shades its bed and moves with the tilt. 1 = lit.
float reliefShadow(vec2 p,float h,vec3 L,float len,float soft){float r=1.;vec2 dir=L.xy/max(L.z,.15);float st=len/10.;for(int i=1+uFrom;i<=10;i++){float t=st*(float(i)-.5*h21(p*917.));float k=(H(p+dir*t)-(h+t))/(t+.004);r=min(r,1.-sat(k*soft));}return r;}
struct Pbr{float f0;float coat;float sss;vec3 sssCol;float shadow;float envGain;};
Pbr pbrDefaults(){return Pbr(.04,0.,0.,vec3(1),1.,1.);}
// The default lit surface: soft-window key, sky/paper ambient, GGX, blurred studio reflection, optional clear coat (wet / polished) and wrap SSS.
vec3 pbr(Surf s,Pbr q){vec3 L=keyDir(),V=s.v,N=s.n,Hh=normalize(L+V);float nl=dot(N,L),nv=max(N.z,.03);
 float sh=mix(1.,reliefShadow(s.p,s.h,L,.10,2.2),q.shadow);
 vec3 wrap=q.sssCol*q.sss;vec3 dif=max((nl+wrap)/(1.+wrap),0.)*mix(vec3(sh),vec3(1),wrap*.6);
 vec3 key=vec3(1.,.95,.875)*1.18;vec3 amb=mix(mix(paper()*.26,vec3(.05,.047,.05),uNight),mix(vec3(.40,.42,.47),vec3(.15,.16,.20),uNight),N.y*.35+.5+.15*N.z);
 vec3 c=s.albedo*(key*dif*mix(1.,.72,uNight)+amb*s.ao);
 float a=max(s.rough,.04);float sp=ggx(max(dot(N,Hh),0.),a)*fres(dot(V,Hh),q.f0)*max(nl,0.)*sh*.55;
 vec3 R=reflect(-V,N);c+=key*sp*smoothstep(.10,.38,a);
 c+=env(R,a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);
 if(q.coat>0.){float f=fres(nv,.045)*q.coat;c=c*(1.-f)+env(R,.05)*f*mix(.35,1.,sh)*s.ao;}
 return c;}
// ── refraction helpers (translucent stones) ──
// March inside a dome from the surface point; returns entry-refracted direction. Use it to look up interior layers with parallax: q = p + r.xy/-r.z*depth
vec3 refr(vec3 n,float eta){return refract(vec3(0,0,-1),n,1./eta);}
// The far-side glow of a lit translucent cabochon: light entering at the key's side pools on the opposite wall.
float cabGlow(Surf s){vec3 L=keyDir();vec2 q=s.p/uHalf;return sat(.5-dot(q,normalize(L.xy))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
// ── cut gem: a convex solid bounded by uPlanes (JS builds them: kit/cuts.js) ──
// First hit seen from above. Returns plane index, z height at p.
float gemExit(vec3 o,vec3 d,out int k){float t=1e3;k=-1;for(int i=uFrom;i<48;i++){if(i>=uPlaneN)break;float dn=dot(uPlanes[i].xyz,d);if(dn<=1e-4)continue;float tt=(uPlanes[i].w-dot(uPlanes[i].xyz,o))/dn;if(tt<t){t=tt;k=i;}}return max(t,0.);}
// What a ray sees when it leaves the gem: the studio above, the paper (in the stone's own shade) below.
vec3 gemEnv(vec3 d){return env(d,.06)+ (d.z<0.?paper()*mix(.55,.2,uNight)*smoothstep(0.,-.8,d.z)*.6:vec3(0));}
// One wavelength-ish trace: absorption per unit length 'sigma' (linear RGB), index 'ior'. 5 bounces.
vec3 gemTrace(vec3 o,vec3 n,vec3 sigma,float ior,float edge){vec3 d=refract(vec3(0,0,-1),n,1./ior);vec3 T=vec3(1),c=vec3(0);
 for(int b=0;b<5;b++){int k;float t=gemExit(o,d,k);if(k<0)break;o+=d*t;T*=exp(-sigma*t);vec3 m=uPlanes[k].xyz;vec3 r=refract(d,-m,ior);float ci=dot(d,m);
  if(dot(r,r)>0.){float f=fres(sqrt(max(0.,1.-ior*ior*(1.-ci*ci))),.05);c+=T*(1.-f)*gemEnv(r);T*=f;}
  d=reflect(d,m);o+=d*1e-4;if(max(T.r,max(T.g,T.b))<.01)break;}
 return c+T*vec3(.10);}
// Dispersion: three traces at slightly different indices.
vec3 gemFire(vec3 o,vec3 n,vec3 sigma,float ior,float disp){return vec3(gemTrace(o,n,sigma,ior-disp,0.).r,gemTrace(o,n,sigma,ior,0.).g,gemTrace(o,n,sigma,ior+disp,0.).b);}
// ── default ground: contact + cast shadow on the paper. rgb premultiplied (linear), a = opacity ──
// Light and close on purpose: a dark shadow thrown far makes the stone look like a flat plate. Every matter follows it.
// through, glow: light that crossed a translucent stone and pools on the paper, tinted (0 = opaque stone).
vec4 groundShadow(vec2 p,float thick,vec3 through,float glow){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.45)*thick;
 float far=smoothstep(-.24,.20,inside(p-off)),near=smoothstep(-.07,.07,inside(p-off*.40)),con=smoothstep(-.016,.018,inside(p-off*.07));
 float a=sat(far*.15+near*.20+con*.44)*mix(1.,1.7,uNight);
 vec3 tint=mix(vec3(.060,.040,.022),vec3(0),uNight);
 float pool=smoothstep(-.02,.40,inside(p-off*1.15))*glow;
 return vec4(mix(tint,through*.8,sat(pool*.8))*a+through*pool*.16*(1.-a),sat(a+pool*.10))*.6;}
float edgeOf(vec2 p,float d){if(d>.09)return d;float so=uSeed*.37;
 float nick=smoothstep(.66,.84,noise(p*4.6+so))*.034+smoothstep(.70,.82,noise(p*15.+so*2.))*.008;
 return d-nick-noise(p*41.+so)*.0025;}

vec3 tc(vec3 c,float L,float k){vec3 a=toLab(c);float C=length(a.yz);return fromLab(vec3(L,a.yz*min(k,.14/max(C,.001))));}
float greyness(vec3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
float hueOf(vec3 c){vec3 k=toLab(c);return atan(k.z,k.y);}
// the value at which each hue is still itself as a translucent calcite
float bodyL(vec3 c){float h=hueOf(c);if(greyness(c)>.5)return .57;
 if(h>.9&&h<1.7)return .66; if(h>=.3&&h<=.9)return .48; if(h>1.7)return .53;
 if(h>-.4&&h<.3)return .50; if(h<-1.35)return .51; return .49;}
vec3 calc(vec3 c,float L,float k){return mix(tc(c,L,k),fromLab(vec3(L,.002,.007)),greyness(c));}
// half width of the groove: a hand does not hold one width (same in the bake and the light)
float grooveW(vec2 p){return uGw*mix(mix(1.00,1.08,smoothstep(24.,34.,uPx)),1.30,smoothstep(60.,130.,uPx))*(1.+(noise(p*11.+uSeed)-.5)*.28*smoothstep(40.,110.,uPx));}
// distance to the sign, carried on past the glyph texture's box so that no soft fade draws the box
float signD(vec2 p){vec2 r=vec2(uGs*.99),pc=clamp(p,uGbox.xy-r,uGbox.xy+r);return uGlyph<.5?9.:glyphAt(pc).x+length(p-pc);}
// interlocking grains: xy = vector to the grain's centre, z = distance to its boundary, w = its own number
vec4 grain(vec2 x){vec2 n=floor(x),f=fract(x),mg=vec2(0),mr=vec2(0);float md=8.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(float(i),float(j)),r=g+h22(n+g)-f;float d=dot(r,r);if(d<md){md=d;mr=r;mg=g;}}
 float b=8.;for(int j=-2+uFrom;j<=2;j++)for(int i=-2+uFrom;i<=2;i++){vec2 g=mg+vec2(float(i),float(j)),r=g+h22(n+g)-f;if(dot(mr-r,mr-r)>1e-5)b=min(b,dot(.5*(mr+r),normalize(r-mr)));}
 return vec4(mr,b,h21(n+mg+17.3));}
vec4 ground(vec2 p,float d){if(d>uAA*2.)return vec4(0);vec3 t=tone(PRI(0),.70,1.6);return groundShadow(p,.125,t,.22);}vec4 above(vec2 p,float d){return vec4(0);}
float softShadow(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=4;i++){float t=.09*float(i)/4.;o=max(o,(H(p+dir*t)-(h+t)-.0015)/(t+.008));}return 1.-sat(o*1.8);}
vec3 light(Surf s){vec3 L=keyDir(),N=s.n,Hh=normalize(L+s.v);float nl=dot(N,L),nv=max(N.z,.03);
 float thin=sat(s.m.x),calm=sat(s.m.z),vug=sat(-s.m.z),f=s.m.y;
 float W=grooveW(s.p),aw=uAA*.8,cut=uGlyph>.5?smoothstep(W+aw,W-aw,s.g.x)*(1.-step(.5,vug)):0.;
 float lit=softShadow(s.p,s.h,L);
 vec3 key=vec3(1.,.955,.88)*1.16;vec3 amb=mix(mix(paper()*.27,vec3(.05,.047,.05),uNight),mix(vec3(.40,.42,.47),vec3(.17,.18,.22),uNight),N.y*.35+.5+.15*N.z);
 float dif=max((nl+.10)/1.10,0.)*1.04;                                  // soft terminator: the light goes in before it comes back
 vec3 c=s.albedo*(key*dif*mix(.45,1.,lit)*mix(1.,.76,uNight)+amb*s.ao*.92);
 float a=max(s.rough,.06);
 c+=key*ggx(max(dot(N,Hh),0.),a)*fres(dot(s.v,Hh),.04)*max(nl,0.)*lit*.30*smoothstep(.10,.40,a);
 c+=env(reflect(-s.v,N),a)*fresR(nv,.045,sqrt(a))*s.ao*(1.-a*.75)*.45;
 c*=mix(1.,.66,sq(1.-s.dome)*(1.-thin*.6));
 c*=1.-.20*sat(-dot(s.p/uHalf,vec2(-.55,.83)))*(1.-cut);                       // the side away from the window
 // transmitted light: what crossed the matter comes out warmer and stronger in colour, grain by grain
 vec3 lab=toLab(s.albedo);vec3 warm=fromLab(vec3(min(lab.x*1.14+.03,.88),lab.yz*1.45+vec2(.006,.016)*smoothstep(.01,.05,length(lab.yz))));
 float through=.90+.36*dot(L.xy,vec2(.62,-.78));
 c=mix(c,warm*through*mix(1.,.8,uNight),thin*.62*(1.-vug*.7));
 // cleavage: every grain has one plane of its own, fixed; turning the stone some flash and others go dark
 vec2 dir=vec2(cos(f*39.7),sin(f*39.7))*(.12+.55*fract(f*13.7));
 vec3 nf=normalize(N+vec3(dir,0));float nh=max(dot(nf,Hh),0.);
 float big=smoothstep(36.,120.,uPx);
 float deepFace=(1.-cut)*(1.-vug),stir=1.-.24*calm;          // round the strokes the grains wake softly
 c*=1.+(pow(nh,7.)-.50)*1.15*deepFace*stir;
 c+=mix(vec3(1.,.97,.92),warm,.4)*pow(nh,45.)*.36*deepFace*stir*step(.45,fract(f*5.3))*lit;
 c+=(warm*.7+.06)*pow(nh,14.)*.22*deepFace*stir*step(.35,fract(f*3.7))*mix(.5,1.,lit);        // whole grains light up
 c+=vec3(1.,.97,.93)*pow(nh,300.)*1.2*step(.75,fract(f*9.1))*deepFace*stir*stir*big*lit;
 // the crystals: flat faces, each one dark or ablaze
 if(vug>.6){float g=pow(nh,10.);
  c*=.62+1.0*g;
  c+=s.albedo*(.14+.12*step(.5,fract(f*3.1)));
  c+=mix(vec3(1.,.97,.93),warm,.35)*(pow(nh,55.)*.50+pow(nh,400.)*1.4*big)*lit;}
 // ── the dark cut. The lamp's place at rest fixes which wall is which; turning the stone only changes how bright.
 if(uGlyph>.5&&s.g.x<W*2.6&&vug<.5){
  vec2 L0=vec2(-.62,.785);float e=W*.45;
  float side=clamp((s.g.x-glyphAt(s.p+L0*e).x)/e,-1.,1.);            // +1 on the side away from the lamp
  float many=smoothstep(40.,110.,uPx);
  float turn=sat(.5+1.6*dot(L.xy-vec2(-.46,.58),vec2(.62,-.78)));
  vec3 c1=PRI(0);
  float t=s.g.x/W,up=smoothstep(.12,.95,t);
  float gn=noise(s.p*34.+uSeed*2.),gf=noise(s.p*80.+uSeed);
  vec4 cell=grain(s.p*30.+uSeed);                                       // the broken crystals the tool went through
  // floor and near wall: freshly broken stone held in shadow, grain by grain, a few faces catching as it turns
  float farK=sat(.5+.5*side*t);
  float flash=step(.72,fract(cell.w*7.))*smoothstep(.30,.75,turn+(fract(cell.w*3.)-.5)*.5);
  float fL=.17+((cell.w-.5)*.16+.10*(farK-.5))*many;
  fL=mix(fL,.33,flash*many);
  fL*=1.-.40*sat(-side)*up;                                             // darkest under the near lip
  fL+=(smoothstep(.07,.0,cell.z)*.045+(gf-.5)*.08)*many*(1.-sat(-side)*up);
  vec3 floorC=calc(c1,fL,1.25);
  // the far wall: a sloping face of fresh sugary break, warming as it climbs to the thin edge
  float gk=noise(s.p*19.+uSeed*5.);
  float crease=mix(.34,.20,many)+(gk-.5)*.30*many;                                    // where the slope meets the floor, grain by grain
  float fw=sat(side*1.9)*smoothstep(crease-.04,crease+.04,t);
  // a wall only where the face is really there: where two strokes cross, walking away from the lamp stays in the cut
  float open_=smoothstep(W*.72,W*.96,glyphAt(s.p-L0*max(W*1.15-s.g.x,0.)*1.45).x);
    vec3 wallC=mix(calc(c1,.34,1.35),calc(c1,.62,1.3),smoothstep(.35,1.,t))*(.79+.44*turn)*(1.+((cell.w-.5)*(.55+.5*turn*step(.5,fract(cell.w*7.)))+(gf-.5)*.35)*many);
  wallC=mix(wallC,calc(c1,.30,1.35),(1.-open_)*.55);
  floorC=mix(floorC,wallC,fw*mix(.35,1.,many));
  // grain boundaries bite a little into the near arris
  float bite=(smoothstep(.09,.0,cell.z)*.10+step(.6,fract(cell.w*11.))*.05)*sat(-side*1.5)*many;
  float cutN=mix(cut,smoothstep(W*(1.+bite)+aw,W*(1.+bite)-aw,s.g.x),step(.001,bite));
  c=mix(c,floorC,cutN);
  // the near lip: a crisp arris, the face turning sharply away
  float nl_=smoothstep(W-aw,W+aw,s.g.x)*(1.-smoothstep(W*1.12,W*1.45,s.g.x))*sat(-side*1.3)*many*(1.-cutN);
  c*=1.-.30*nl_;
  // the far lip: light passing through the thin edge, broken where grains part
  float lw=max(uAA*1.4,W*mix(mix(.34,.58,smoothstep(26.,44.,uPx)),.34,many))*mix(1.,.5+.9*smoothstep(.30,.70,noise(s.p*24.+uSeed*3.)),many);
  float band=smoothstep(W-aw,W+aw,s.g.x)*(1.-smoothstep(W+lw-aw,W+lw+aw,s.g.x));
  float brk=mix(.85,.55+.45*step(.30,fract(cell.w*5.3))+.35*(gf-.5),many);
  float on=smoothstep(.05,.8,side);
  vec3 lipC=calc(c1,mix(.93,.87,many),mix(.85,1.05,many))+vec3(.09,.06,.015)*(1.-.4*many);
  lipC*=1.+(cell.w-.5)*.35*many;
  // the light it lets into the stone just past the edge
  float halo=smoothstep(W+lw*.5,W+lw,s.g.x)*(1.-smoothstep(W+lw,W*2.5,s.g.x))*on;
  c*=1.+halo*.13*many*step(.45,fract(cell.w*9.));
  c=mix(c,lipC*(.82+.44*turn),sat(band*on*open_*brk*(.85+.15*turn)*mix(1.,.86,many)));
 }
 return c;}
void main(){vec2 p=vP;float d=edgeOf(p,inside(p));float cov=smoothstep(-uAA,uAA,d);vec4 g=ground(p,d);vec3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):vec3(0)))*g.a;vec4 under=vec4(c,g.a);
 vec4 col=under;if(cov>0.){Surf s=surf(p);vec3 L=light(s);vec3 e=enc(tonemap(L));col=vec4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 vec4 a=above(p,d);col=vec4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=vec4(0);}
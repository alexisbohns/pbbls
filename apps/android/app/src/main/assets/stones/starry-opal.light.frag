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

vec4 ground(vec2 p,float d){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.5)*.085;
 float soft=smoothstep(150.,320.,uPx);
 float cast_=smoothstep(-.08-.06*soft,.07+.05*soft,inside(p-off*.85)),con=smoothstep(-.03-.06*soft,.010+.035*soft,inside(p-off*.16));
 float a=sat(cast_*.22+con*.46)*mix(1.,1.6,uNight);
 vec2 q=p-off*.95;float cau=smoothstep(-.02,.09,inside(q))*smoothstep(.26,.06,inside(q))*smoothstep(.35,1.0,dot(q/uHalf,-normalize(L.xy)));
 cau*=1.-.6*uNight;   // on a dark page the colour under the stone reads as a lamp
 vec3 tint=mix(vec3(.050,.032,.018),vec3(0),uNight),glow=tone(PRI(0),.74,1.7);
 return vec4(mix(tint,glow*.7,cau*.70)*a+glow*cau*.07,sat(a+cau*.07))*.6;}
vec4 above(vec2 p,float d){return vec4(0);}
// the leaf lies under the surface: shaded where it meets its walls, deepest under the lamp-side one, rubbed through in places
vec3 seatLeaf(vec3 au,vec2 p,float u,float bed,float face,vec3 floor_,float sm,float tip){
 float big=1.-sm;
 au*=1.-big*(.00+.18*smoothstep(.50*bed,bed,u)+.27*smoothstep(.0,.8,face)*smoothstep(bed*.1,bed*.8,u));
 float chip=smoothstep(.67-.04*tip,.73-.04*tip,noise(p*17.+uSeed*7.)*.74+noise(p*71.+uSeed)*.26);
 float rub=smoothstep(.66,.86,noise(p*105.+uSeed*2.))*.22;
 return mix(au,floor_,sat(chip*.80+rub*.8)*big);}
// the arris of the cut: a dark break where the surface drops on the lamp side
void seatEdge(inout vec3 c,float u,float aa,float face,float sm){
 c*=1.-.55*exp(-sq((u-.94)/max(.11,aa)))*smoothstep(-.05,.70,face)*(1.-sm);}
// a fixed cool lamp direction for what must not travel
float farWall(Surf s){vec2 q=s.p/uHalf;return sat(.5-dot(q,normalize(vec2(-.52,.66)))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
void skin(inout vec3 c,Surf s){
 vec2 p=s.p;vec3 N=s.n;float big=smoothstep(60.,150.,uPx);
 float free_=smoothstep(uGw*1.2,uGw*2.4,s.g.x);
 // a crack is under the polish: a dark side, and a faint light of the body's own colour when it catches
 float rimOnly=free_*big*smoothstep(.80,.30,s.dome);
 float c0=crazeAt(p),c1=crazeAt(p+vec2(-.62,.78)*.007);
 float cz=c0*rimOnly;
 float own=pow(sat(.5+.5*cos(uSeed*2.3+dot(uTilt,vec2(2.8,-2.1)))),3.);
 c*=1.-cz*.46;
 c+=tone(PRI(0),.70,1.3)*max(c1-c0,0.)*rimOnly*(.16+.34*own);
 // pits left by the polish
 vec2 g=p*19.+uSeed;vec2 i=floor(g),f=fract(g)-.5-(h22(i+3.)-.5)*.6;float hh=h21(i*1.3+uSeed);
 float pit=step(.925,hh)*smoothstep(.08+.11*fract(hh*37.),.03,length(f))*big*free_;
 c*=1.-pit*.52;
 c+=vec3(.95,.97,1.)*pit*smoothstep(.02,.10,length(f-vec2(.05,-.05)))*(.02+.18*pow(sat(.5+.5*cos(hh*190.+dot(uTilt,vec2(3.,2.)))),3.));
 // the lamp on the polish: one small crisp image, broken up by the wear
 vec2 wear=(vec2(noise(p*31.+uSeed),noise(p*31.+uSeed+5.))-.5)*.012*big+(vec2(noise(p*11.+uSeed),noise(p*11.+uSeed+8.))-.5)*.016*big;
 vec3 Nw=normalize(N+vec3(wear,0.));vec3 R=reflect(-s.v,Nw);
 // the lamp jitters from stone to stone, so a list never repeats the same spot
 vec3 K=normalize(vec3(-.58+(h11(uSeed+11.)-.5)*.40,.70+(h11(uSeed+12.)-.5)*.30,.42));float k=max(dot(R,K),0.);
 // one slim reflection lying along the dome, broken by two old scratches into three unequal pieces
 vec2 rad=normalize(K.xy),dK=R.xy-K.xy;
 float du=dot(dK,vec2(-rad.y,rad.x)),dv=dot(dK,rad);
 du+=(noise(p*23.+uSeed)-.5)*.010*big;dv+=(noise(p*47.+uSeed+3.)-.5)*.012*big+du*du*1.6;
 float lu=.105+1.4/uPx,lv=.030+1.5/uPx;
 float sh=sq(du/lu)+sq(dv/lv);
 float b1=-.030+(h11(uSeed+13.)-.5)*.024,b2=.047+(h11(uSeed+14.)-.5)*.020,gw=.0045+1.0/uPx*.5;
 float slant=du+dv*(h11(uSeed+15.)-.5)*1.8;
 float gaps=mix(1.,smoothstep(gw*.6,gw*1.5,abs(slant-b1))*smoothstep(gw*.4,gw*1.1,abs(slant-b2)),big);
 float part=slant<b1?.78:(slant<b2?1.:.64);
 float peel=mix(1.,.80+.34*smoothstep(.25,.75,noise(p*70.+uSeed)),big);
 float scr=smoothstep(.55,.75,noise(vec2(dot(p,vec2(.8,.6))*9.,dot(p,vec2(-.6,.8))*95.)+uSeed));
 float core=(.82+.18*cos(dot(uTilt,vec2(2.2,1.6))))*smoothstep(1.25,.60,sh)*gaps*mix(1.,part,big)*peel*(1.-.30*scr*big)*(1.-.7*pit)*step(0.,dot(R,K)-.9);
 float cutFree=smoothstep(uGw*1.2,uGw*2.2,s.g.x);
 vec3 hi=mix(vec3(1.,.975,.93),tone(PRI(0),.82,1.5),.25);
 c=mix(c,hi,sat(core*.90)*mix(.5,1.,cutFree));
 c+=hi*(pow(k,900.)*.10*(.4+1.2*noise(p*55.+uSeed))+pow(k,240.)*.03*(.5+noise(p*60.)))*mix(.5,1.,cutFree);
}
// two places where handling has taken the polish off: matt, a little pale, finely scratched
float dullZone(vec2 p,float a,vec2 r){vec2 rad=vec2(cos(a),sin(a));vec2 q=p-rad*uHalf*.80;
 vec2 e=vec2(dot(q,vec2(-rad.y,rad.x)),dot(q,rad))/r;
 e+=(vec2(noise(p*7.+uSeed+a),noise(p*7.+uSeed+9.))-.5)*1.1+(noise(p*24.+uSeed)-.5)*.45;
 return smoothstep(1.15,.35,length(e));}
void dull(inout vec3 c,Surf s){
 float big=smoothstep(90.,190.,uPx);if(big<=0.)return;
 vec2 p=s.p;float a=4.0+(h11(uSeed+61.)-.5)*1.1;
 float z=max(dullZone(p,a,vec2(.36,.17)),.75*dullZone(p,.35+(h11(uSeed+62.)-.5)*.9,vec2(.24,.13)));
 z*=big*smoothstep(uGw*1.4,uGw*2.8,s.g.x);
 float grain=noise(p*120.+uSeed);
 vec3 matt=mix(c,vec3(lum(c)),.20)*.90+vec3(.018,.020,.023);
 c=mix(c,matt*(.82+.36*grain),z*mix(.62,.26,warmness()));
 vec2 bend=p+vec2(noise(p*5.+uSeed),noise(p*5.+uSeed+2.))*.16;
 float sc=smoothstep(.74,.86,noise(vec2(dot(bend,vec2(.87,.49))*9.,dot(bend,vec2(-.49,.87))*105.)+uSeed+3.));
 c+=vec3(.055,.060,.068)*(1.-.6*warmness())*sc*z*(.4+.6*grain);
}
// the girdle is not flawless: small nicks catch or lose the light
void girdle(inout vec3 c,Surf s){
 dull(c,s);
 float band=smoothstep(.040,.006,s.d)*smoothstep(60.,140.,uPx);
 float n=noise(s.p*27.+uSeed*3.);
 c*=1.-band*smoothstep(.66,.84,n)*.26;
 c+=vec3(.85,.88,.95)*band*smoothstep(.28,.16,n)*(.02+.05*sat(.5+.5*cos(h21(floor(s.p*14.))*60.+dot(uTilt,vec2(3.,2.)))));
}

float endDist(vec2 p){float m=9.;for(int i=1+uFrom;i<32;i++){if(i>=uDataN)break;m=min(m,min(length(p-uData[i].xy),length(p-uData[i].zw)));}return m;}
void gildCut(inout vec3 c,Surf s){
 if(uGlyph<.5||s.g.x>uGw*3.4)return;
 float sm=smallness();vec2 p=s.p;vec3 L=keyDir();vec2 Ld=normalize(L.xy);
 // the hand: width swells and thins along the stroke, ends run out to a point
 float w=uGw*(1.50-.22*uData[0].x)*(1.+.30*(swell(p,vec2(s.g.y*26.,uSeed*.37))-.5))*mix(mix(.66,.42,sm),1.,smoothstep(0.,.13,endDist(p)));
 w=mix(w,uGw*1.16,sm);
 float tip=1.-smoothstep(.02,.15,endDist(p));   // short shapes: the groove stays open, the leaf draws in
 float u=s.g.x/w,aa=uAA/w*1.1;
 float face=wallFace(p,s.g.x,Ld);                     // +1: the wall next to the lamp, -1: the far wall
 float cut=smoothstep(1.+aa,1.-aa,u);
 // the stone around: a soft dark bevel so the drawing holds on the busiest fire or star
 c*=1.-mix(.68,.50,sm)*smoothstep(mix(2.9,2.1,sm),1.,max(softDist(p,s.g.x)/w,min(u,1.)))*mix(1.,smoothstep(uGw*3.4,uGw*2.,s.g.x),closeUp())*(1.-cut)*mix(.6+.4*face,1.,sm);
 // walls of the cut, in the stone's own body
 vec3 body=tone(PRI(0),.26,1.2);
 vec3 dark=body*.05+c*.08;
 vec3 lit=mix(c*1.12,tone(PRI(0),.64,1.1),.14)*(.62+.62*noise(p*26.+uSeed*4.));
 vec3 wall=mix(dark,lit,smoothstep(-.10,-.85,face));
 wall*=.84+.32*noise(p*70.+uSeed);
 // the leaf
 // up close the leaf's edge is cut clean: the waver that looks alive on a page reads as torn
 float bedW=mix(.43-.09*tip+(noise(p*46.+uSeed)-.5)*.16*(1.-.85*closeUp()),.52,sm);
 float leaf=noise(p*11.+uSeed*2.),crumple=noise(p*48.+uSeed);
 float sweep=exp(-sq((dot(p,vec2(.80,.60))+.05)/.30));
 // the leaf is crumpled: each crease has its own angle, and lights or dims where it lies
 float hk=h21(floor(rot(.7)*p*11.)+uSeed)*6.283;
 float flk=cos(hk+dot(uTilt,vec2(3.0,2.2)))-cos(hk);
 float m=sat(.52+.42*(leaf-.5)+.30*(crumple-.5)+.55*sweep+.34*flk-.12-.22*face*smoothstep(.2,.6,u));
 vec3 au=mix(vec3(.17,.082,.010),vec3(.78,.47,.085),smoothstep(.06,.55,m));
 au=mix(au,vec3(1.,.83,.40),smoothstep(.55,.96,m));
 au=mix(au,vec3(1.,.96,.78),smoothstep(.90,1.0,sweep)*smoothstep(.55,.75,crumple));
 // shadow of the near wall, thrown across the bed
 float sh=smoothstep(.26,.74,glyphAt(p+Ld*w*.42).x/w);
 au*=1.-mix(.84,.80,sm)*sh*sat(face*1.5+.6);
 au*=1.-.45*(1.-sm)*smoothstep(.25,bedW,u)*smoothstep(-.3,.6,face);
 // wear: the leaf has lifted in a few places and shows the dark of the cut
 float worn=smoothstep(.79,.87,noise(p*17.+uSeed*5.))*(1.-sm);
 au=mix(au,mix(body,vec3(.20,.10,.012),.6),worn*.65);
 au=mix(au,uPx<70.?vec3(.74,.43,.060)*(.90+.25*sweep):vec3(1.,.88,.50)*(.95+.15*sweep),sm*.35);
 au*=mix(1.,.94,uNight);
 au=seatLeaf(au,p,u,bedW,face,body*.30+vec3(.020,.010,.001),sm,tip);
 wall+=tone(PRI(0),.50,1.1)*.16*smoothstep(-.15,-.80,face)*(1.-sm);
 // up close the far wall is a face of its own, pale in the light, and the hairline is its top edge
 vec3 faceLit=tone(PRI(0),.76,.85)*(.84+.30*noise(p*40.+uSeed*4.));
 wall=mix(wall,faceLit,smoothstep(-.05,-.70,face)*smoothstep(bedW,bedW+.14,u)*closeUp()*.82);
 wall=mix(wall,body*.10,sm*smoothstep(-.35,.35,face));au*=1.-.30*sm*smoothstep(-.2,.8,face);   // in a list the wall by the lamp is one dark line: that is what says "cut"
 vec3 inner=mix(wall,au,smoothstep(bedW+aa,bedW-aa,u));
 c=mix(c,inner,cut);
 seatEdge(c,u,aa,face,sm);
 // one hairline of light on the far lip only
 float lip=exp(-sq((u-.99+.03*closeUp())/max(.052+.06*closeUp(),aa*.8)))*smoothstep(.10,.80,-face)*(1.-sm*.15);
 c+=mix(tone(PRI(0),.90,.6),vec3(1),.35)*lip*(.30+.22*sweep)*(1.-.5*closeUp())*mix(.20,1.,smoothstep(.32,.68,noise(p*34.+uSeed)));
}
// the number of the grain of fire at p, as the bake finds it (same warp, same mosaic)
float grainAt(vec2 p){float a0=-.6+(h11(uSeed)-.5)*.6;vec2 wp=p+(vec2(fbm(p*2.1+uSeed,3),fbm(p*2.1+uSeed+7.,3))-.5)*.55;
 return voro(rot(a0)*wp*vec2(1.,1.35)*(uSize==0?5.2:(uSize==1?3.9:3.3))+uSeed).z;}
// the star. One centre, six arms, the same at every size. The lamp's own small image (upper left) always falls midway
// between two arms, so no arm ever ends on it.
vec2 starC(){return uHalf*vec2(.07+(h11(uSeed+71.)-.5)*.10,.47);}
float starA(){vec2 g=uHalf*vec2(-.49+(h11(uSeed+11.)-.5)*.26,.69+(h11(uSeed+12.)-.5)*.18)-starC();return atan(g.y,g.x)-.5236;}
// x: light here, y: share of the second emotion's arms, z: how far out (0 heart, 1 end). jit: each flame shows it a little aside.
vec3 starLight(vec2 p,vec2 jit,float wide){
 vec2 c0=starC(),q=p-c0;float r=length(q);
 float a0=starA()-.09*r*sin(uSeed+3.);
 q+=jit*mix(.30,1.,smoothstep(.03,.30,r));
 float top=uGbox.y+uGbox.w;
 float best=0.,W=0.,two=0.,far=0.;
 for(int i=uFrom;i<6;i++){float fi=float(i),a=a0+fi*1.0472;vec2 d=vec2(cos(a),sin(a));
  float R=mix(.82,1.02,h11(fi*3.7+uSeed))*(uSize==0?.84:(uSize==1?.92:1.));
  if(uGlyph>.5&&d.y<-.05)R=min(R,max((c0.y-top+.01)/(-d.y),.24));          // the lower arms end above the sign
  float al=dot(q,d),pe=q.y*d.x-q.x*d.y,t=sat(al/R);
  float w=max(mix(.034,.011,pow(t,.7))*wide,mix(1.05,1.35,smallness())/uPx);
  float I=(exp(-sq(pe/w))+.20*exp(-sq(pe/(w*3.4))))*pow(1.-t,mix(.45,.48,smallness()))*smoothstep(1.,.70,t)*smoothstep(-.07,.03,al);
  float k=sq(sq(I));W+=k;two+=k*mod(fi,2.);far+=k*t;best=max(best,I);}
 return vec3(best,two/max(W,1e-6),far/max(W,1e-6));}
// the light of one arm: the emotion's colour made luminous, never white
vec3 armTone(vec3 b,float hot){vec3 k=toLab(b);float h=atan(k.z,k.y);
 float joy=step(.85,h)*step(h,1.55)*step(.05,length(k.yz));
 return mix(mix(tone(b,.85,1.40),tone(b,.925,1.05),hot),mix(vec3(1.02,.74,.075),vec3(1.10,.93,.30),hot),joy);}
// glitter: thin flakes held in the gel. Place, shape and angle never change; only the flash does.
// x,y: light of the flakes and of the few that blaze; z: their own number, for the colour
vec3 flakes(vec2 p,vec2 nxy,float sc,float keep,float k){
 vec2 g=rot(.4+k*1.3)*p*sc+uSeed*1.7+k*19.,i=floor(g),f=fract(g)-.5-(h22(i+k*5.+3.)-.5)*.56;
 float hh=h21(i*1.7+uSeed*.9+k*11.),own=h21(i*2.9+k*7.+4.)*6.283;
 if(hh>keep)return vec3(0.);
 float px=2./uPx*sc;                                                     // one CSS pixel, in cells
 vec2 q=rot(own)*f;q.y*=1.5;
 float rad=max(.085+.105*sq(fract(hh*91.)),.42*px);
 float chip=smoothstep(rad+max(uAA*sc,.02),rad-max(uAA*sc,.02),max(abs(q.x)+.42*abs(q.y),abs(q.y)));
 vec2 ax=vec2(cos(own*3.),sin(own*3.));
 float ang=fract(hh*47.3)*6.283+dot(nxy,ax)*1.1;
 float fl=.5+.5*cos(ang+dot(uTilt,ax)*5.2);
 float blaze=pow(fl,14.),glow=pow(fl,3.);
 chip*=mix(1.,.50+.62*smoothstep(-.8,.8,q.x/rad),smoothstep(1.5,3.,rad/px));   // a flake is tilted: one side brighter
 return vec3(chip*(.42+.55*glow+1.15*blaze),chip*blaze,fract(hh*13.7));}
// a flash so strong that it leaves the flake: a tiny four-pointed glint, on a few of them only
float glint(vec2 p,float sc,float keep){
 vec2 g=rot(.9)*p*sc+uSeed*2.3,i=floor(g),f=fract(g)-.5-(h22(i+21.)-.5)*.44;
 float hh=h21(i*2.1+uSeed*1.3+5.);if(hh>keep)return 0.;
 float own=h21(i+33.)*6.283;vec2 ax=vec2(cos(own),sin(own));
 float on=pow(.5+.5*cos(fract(hh*61.7)*6.283+dot(uTilt,ax)*4.6),7.);
 vec2 q=abs(rot(-.9+.5236)*f)/sc;float w=max(.0052,.62/uPx),l=max(.060,3.1/uPx);
 float arm=exp(-q.x/w)*smoothstep(l,0.,q.y)+exp(-q.y/w)*smoothstep(l,0.,q.x);
 return on*(arm+1.3*exp(-dot(f,f)/sc/sc/sq(w*1.7)));}
vec3 light(Surf s){
 vec3 L=keyDir(),N=s.n;vec2 p=s.p,Ld=normalize(L.xy);float sm=smallness(),grey=greyness();
 vec3 c=s.albedo*mix(1.,.9,uNight);
 // the fire lies under the polish: it slides against the outline when the stone leans
 vec2 par=-N.xy*.10;   // fixed: the fire is where it grew
 vec3 m=texture(tRelief,(p+par)*uBake.xy+uBake.zw).gba;
 float id=m.x,fl=m.y,tex=m.z;
 if(uPx>360.)id=grainAt(p+par);   // a number read between two grains is neither: a stair along their seam
 float gq=uPx<70.?min(uGw,.027*(.72+.28*uGs/(1.18*.45))):uGw;
 float quiet=mix(.20,1.,smoothstep(gq*1.6,gq*3.2,s.g.x))*mix(.50,1.,smoothstep(.75,1.45,length((p-uGbox.xy)/(uGbox.zw+.14))));   // a calm field under the drawing
 float calm=1.-smoothstep(.70,1.55,length((p-uGbox.xy)/(uGbox.zw+.14)));
 c*=mix(vec3(1.),mix(vec3(.73-.06*(uPx<70.?0.:smallness())),vec3(.86,.66,.52),warmness()),calm*uGlyph);
 float h1=fract(id*7.31),h2=fract(id*13.7),h3=fract(id*3.17);
 // each patch is a grating turned its own way
 vec2 ax=vec2(cos(h1*6.283),sin(h1*6.283));
 float lean=dot(uTilt,ax)*1.2+dot(N.xy,ax)*2.0;
 float al=.16+.84*pow(sat(.5+.5*cos(h2*6.283+dot(N.xy,ax)*2.8)),uSize==0?1.6:2.6);   // the rest look: tilt never enters it
 // each patch has its own angle: the whole patch lights or dims at once, no contour can cross it
 float turnOn=cos(id*6.283+dot(uTilt,vec2(cos(id*6.283+2.),sin(id*6.283+2.)))*2.0)-cos(id*6.283);
 // each grain on its own angle, plus one breath the whole fire shares (it holds the pattern together)
 float gain=clamp(exp((uSize==1?.16:.32)*turnOn+(uSize==1?.42:.46)*dot(uTilt,vec2(.82,.57))),mix(.48,.42,warmness()),mix(2.8,2.4,warmness()));
 // hue: a neighbour of the emotion's, drifting across the stone
 float turn=(h3-.5)*1.35+.45*sin(dot(p,vec2(1.7,1.2))+uSeed)+lean*.10;
 float pick=fract(id*17.31);
 vec3 base=PRI(0);float own=turn;
 if(uEmo>1&&pick<(uSize==2?.48:.60)){base=PRI(1);own=(h3-.5)*.34+lean*.05;}
 if(uEmo>2&&pick<.18){base=PRI(2);own=(h3-.5)*.30+lean*.05;}
 own=mix(own,clamp(own*.8+.04,-.46,.48),warmness());
 vec3 col=fireOf(base,own,.68+.17*al+.05*warmness());
 float rare=step(.84,fract(id*29.3));
 float wake=0.;
 if(rare>0.){wake=.7*pow(sat(.5+.5*cos(dot(uTilt,vec2(1.9,1.4))-h2*2.6-.9)),4.);float lit_=step(.5,cos(h2*2.6+.9));col=mix(col*mix(1.,.5,lit_),fireHue(3.14+(h3-.5),.70),smoothstep(.30,.55,wake)*lit_);al=mix(al*.6,1.,lit_);}
 float I=min(fl*quiet*(uSize==0?1.6:(uSize==1?1.2:1.)),1.);
 float tx=.20+1.6*tex*tex;
 // asleep: a deep ember of its colour; awake: it blazes past the body
 c=mix(c,col*mix(vec3(.46),vec3(.66,.43,.30),warmness()),sat(I*(.70+.12*warmness())));
 c=mix(c,col*(.62+.55*al*tx),sat(I*(al*1.35+.06)));
 if(uSize==2)c*=1.-.20*I*warmness()*(1.-al)*(1.-sm);
 c+=col*I*al*al*tx*(uSize==2?.95:.62)*(1.-.10*warmness());
 c+=mix(col,vec3(1),.6)*I*smoothstep(.50,.95,al)*smoothstep(.66,.98,tex)*mix(.85,.55,warmness());
 c*=mix(1.,gain,sat(I*1.6));
 c+=col*sat(I*1.6)*max(turnOn*.35+.28*dot(uTilt,vec2(.82,.57)),0.)*mix(.62,.40,warmness())*(.45+tex);
 // grains still asleep: the whole body is made of them, so no part of the dome is a smooth skin
 {float nap=fract(id*23.7)-.5;c*=1.+nap*(.30+.10*cos(id*40.+dot(uTilt,vec2(2.4,1.8))))*(1.-sat(I*1.5))*(1.-sm)*mix(.35,1.,quiet);}
 // pinfire: a dust of points between the patches, in the large stone only
 if(uPx>90.){vec2 g=(p+par*2.)*34.;vec2 i=floor(g),f=fract(g)-.5-(h22(i+uSeed)-.5)*.6;float hh=h21(i+uSeed*3.);
  float on=step(uSize==2?.91:.945,hh)*mix(pow(sat(.5+.5*cos(hh*90.)),4.),pow(sat(.5+.5*cos(hh*90.+dot(uTilt,vec2(3.1,2.4)))),4.),.35);
  c+=fireHue((h21(i)-.5)*1.8,.86)*on*smoothstep(.24,.05,length(f))*.6*quiet;}
 vec3 m2=texture(tRelief,(p*.86-par*2.2+vec2(.13,-.09))*uBake.xy+uBake.zw).gba;
 if(uPx>360.&&uSize==2)m2.x=grainAt(p*.86-par*2.2+vec2(.13,-.09));
 if(uSize==2){float a2=pow(sat(.5+.5*cos(m2.x*47.-dot(N.xy,ax)*2.-h2*2.)),2.);c+=fireHue((fract(m2.x*5.1)-.5)*1.3,.55)*m2.y*(1.-I)*a2*.16*quiet;}
 // the light that entered pools on the far wall, in the body's hue
 c+=tone(PRI(0),.55,1.9)*farWall(s)*.22*(1.-.5*I);
 // the star: light held in the silk of each flame, broken at the seams between them
 {vec3 S=starLight(p,(vec2(h2,h3)-.5)*.055,mix(.82,1.22,fract(id*53.7)));
  float sm_=smallness();
  float seam=mix(mix(.62,.70,sm_),1.,smoothstep(.0,.55,fl));
  float silk=mix(.72+.56*smoothstep(.20,.86,tex),1.,sm_*.55);
  float ray=S.x*mix(.86,1.18,fract(id*41.3))*seam*silk;
  ray*=smoothstep(.02,.20,s.d);                                          // every arm dies inside the stone
  ray*=1.-uGlyph*(1.-smoothstep(-.05,.07,p.y-uGbox.y-uGbox.w))*smoothstep(uGbox.z+.22,uGbox.z,abs(p.x-uGbox.x));
  float L=sat(ray*1.25),hot=sat(L*1.7-.45)*(1.-.45*S.z);
  float fib=noise(vec2(dot(p,vec2(cos(id*6.283),sin(id*6.283)))*120.,dot(p,vec2(-sin(id*6.283),cos(id*6.283)))*10.)+uSeed);
  float two=uEmo>1?S.y:0.;
  vec3 rc=mix(armTone(PRI(0),hot),armTone(PRI(1),hot),two);
  // the arm breathes in brightness only: its shape never changes with the tilt
  float ph=two*3.1416+id*2.;
  float br=1.+.11*(cos(ph+dot(uTilt,vec2(2.0,1.5)))-cos(ph));
  rc=mix(rc,vec3(1.10,1.06,.96),max(sq(hot)*.30,.55*sm_));
  c*=1.-.22*sm_*(1.-L)*smoothstep(.62,.05,length(p-starC()));   // a dimmer sky round a small star
  c=mix(c,rc*(.80+.34*tex)*br,L*mix(.62,.94,sm_));
  c+=rc*L*(.12+.62*fib*(1.-.6*sm_))*(.5+.6*tex)*br;
  float ht=exp(-dot(p-starC(),p-starC())/sq(max(.052,2.0/uPx)));c+=mix(rc,vec3(1.,.97,.90),.4)*ht*(.16+.34*fib);}
 // the glitter, thickest where the fire is and along the arms, never on the sign
 {float free_=smoothstep(uGw*1.5,uGw*2.8,s.g.x)*smoothstep(.015,.07,s.d);
  float sm_=smallness();
  float drift=smoothstep(.36,.62,noise(p*2.6+uSeed*3.));                 // it settled in drifts
  float keep=mix(.10,.34,drift)*mix(.55,1.,sat(fl*1.3))*mix(1.,.50,calm*uGlyph);
  vec3 a=flakes(p,N.xy,13.,keep*.9,0.);
  vec3 b=uPx>70.?flakes(p,N.xy,25.,keep*1.1,1.):vec3(0.);
  vec3 d=uPx>150.?flakes(p,N.xy,47.,keep*.85,2.)*.70:vec3(0.);
  vec3 ca=mix(fireOf(PRI(0),(a.z-.5)*1.5,.88),vec3(1.10,1.07,1.),sat(.06+a.y));
  vec3 cb=mix(fireOf(uEmo>1?PRI(1):PRI(0),(b.z-.5)*1.3,.88),vec3(1.10,1.07,1.),sat(.10+b.y));
  vec3 cd=mix(fireOf(PRI(0),(d.z-.5)*1.7,.86),vec3(1.),sat(.12+d.y));
  c+=(ca*a.x+cb*b.x+cd*d.x)*free_*mix(1.25,.80,sm_);
  c+=vec3(1.10,1.06,.98)*glint(p,mix(4.6,3.4,sm_),mix(.34,.40,sm_))*free_*mix(1.,.12,smoothstep(.25,.8,calm)*uGlyph);}
 gildCut(c,s);
 skin(c,s);
 vec3 R=reflect(-s.v,N),Rl=R*tiltM();
 float F=fres(N.z,.05);
 c+=vec3(.60,.68,.80)*F*smoothstep(-.4,.9,Rl.y)*.50*mix(1.,.5,uNight);
 c+=paper()*F*smoothstep(-.2,-.9,Rl.y)*.30;
 c+=tone(SEC(0),.78,1.4)*smoothstep(.040,.004,s.d)*smoothstep(.2,.95,dot(normalize(N.xy+1e-4),vec2(.62,-.785)))*.35*smoothstep(.55,.78,noise(p*13.+uSeed));
 girdle(c,s);
 return c;}
void main(){vec2 p=vP;float d=edgeOf(p,inside(p));float cov=smoothstep(-uAA,uAA,d);vec4 g=ground(p,d);vec3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):vec3(0)))*g.a;vec4 under=vec4(c,g.a);
 vec4 col=under;if(cov>0.){Surf s=surf(p);vec3 L=light(s);vec3 e=enc(tonemap(L));col=vec4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 vec4 a=above(p,d);col=vec4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=vec4(0);}
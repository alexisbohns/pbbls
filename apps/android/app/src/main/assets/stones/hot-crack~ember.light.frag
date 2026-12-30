#version 300 es
// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
#define CER 1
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
// The cut of a dark stone. Nothing is laid in it: the rock itself, freshly broken, dull, in its own grey.
vec3 rawCut(vec3 c,Surf s){
 vec2 p=s.p;if(uGlyph<.5)return c;float d=signAt(p).x;if(d>uGw*3.)return c;
 float big=smoothstep(64.,130.,uPx);
 float w=uGw*mix(1.62,1.40,big)*mix(.86,.80,big)*(1.+(noise(p*8.+uSeed)-.5)*.30*big);
 vec4 v=voro(p*27.+uSeed*3.);                                            // the planes the rock broke along
 float bite=((noise(p*50.+uSeed)-.5)*.16-step(.58,v.w)*smoothstep(.55,.15,v.x)*.14)*big;
 float u=d/w+bite,aa=uAA/w;if(u>1.7)return c;
 vec2 Ld=normalize(keyDir().xy);float e=max(uAA*1.5,w*.22);
 vec2 g=vec2(signAt(p+vec2(e,0.)).x-signAt(p-vec2(e,0.)).x,signAt(p+vec2(0.,e)).x-signAt(p-vec2(0.,e)).x);
 float face=dot(g/max(length(g),1e-5),Ld);                               // +1 the wall by the lamp, -1 the far one
 float gr=(noise(p*mix(40.,88.,big)+uSeed)-.5)*mix(1.3,1.,big),pl=(v.z-.5)*big;
 vec3 k=toLab(PRI(0));vec2 own=k.yz*min(1.,.030/max(length(k.yz),1e-4));   // the rock's own tint, a step paler: its dust
 float in_=smoothstep(1.+aa,1.-aa,u);
 // what the wall by the lamp hides: a hard shadow, on that side only
 float hid=smoothstep(.80-aa,.80+aa,signAt(p+Ld*w*mix(.68,.62,big)).x/w+bite);
 float L_=mix(mix(.27,.33,big)+.20*(1.-big)*smoothstep(.42,.06,abs(face)),mix(.82,.70,big),smoothstep(mix(-.14,.10,big),mix(-.42,-.62,big),face*mix(u,smoothstep(0.,.55,u),big)));
 L_+=gr*.13+pl*.12;L_-=.16*smoothstep(.62,.80,noise(p*15.+uSeed*2.))*big;  // unevenly struck
 L_=mix(L_,mix(.08,.125,big)+gr*.04,hid);
 vec3 cut=fromLab(vec3(L_,own))*mix(1.,.86,uNight);
 // the far edge has crumbled a little and takes the lamp
 float lip=smoothstep(1.-aa,1.+aa,u)*(1.-smoothstep(1.10,1.42,u))*smoothstep(.25,.85,-face)*mix(.8,smoothstep(.35,.62,noise(p*31.+uSeed)),big);
 c+=fromLab(vec3(.46,own))*lip*mix(.30,.70,big);
 return mix(c,cut,in_);}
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
uniform float uCut;uniform float uSoft;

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
vec4 base_ground(vec2 p,float d){return groundShadow(p,.11,vec3(0),0.);}
// short relief shadow, three reads: the upper lip shades the floor and its own wall
float shade4(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=3;i++){float t=.135*float(i)/3.-.022;o=max(o,(H(p+dir*t)-(h+t)-.0012)/(t+.006));}return 1.-sat(o*2.4);}
// incandescent rock. Hot = the same for every feeling (white-gold, orange); only the dying crust leans to it.
vec3 heat(float t){vec3 lab=toLab(PRI(0));float grey=1.-smoothstep(.015,.04,length(lab.yz));
 vec3 dull=mix(vec3(.085,.006,.002),mix(tone(PRI(0),.34,1.3),vec3(.070,.030,.025),grey),.30);
 vec3 c=vec3(0);
 c=mix(c,dull,smoothstep(.08,.30,t));
 c=mix(c,vec3(.34,.012,.002),smoothstep(.30,.52,t));
 c=mix(c,vec3(.86,.085,.002),smoothstep(.52,.73,t));
 c=mix(c,vec3(1.18,.29,.005),smoothstep(.72,.91,t));
 c=mix(c,vec3(1.36,.74,.09),smoothstep(.92,1.04,t));
 c=mix(c,vec3(1.60,1.36,.70),smoothstep(1.05,1.15,t));
 return c;}
vec3 matter_light(Surf s){float sm=1.-smoothstep(56.,120.,uPx);vec3 L=keyDir(),N=s.n,V=s.v;
 float T=s.m.x,sp=max(s.m.y,0.);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.42;q.f0=.04;vec3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.50,1.22,smoothstep(.10,.95,lam));
 // the faces of the block turn with the hand
 float turn=dot(N.xy,uTilt);c*=1.+clamp(turn*1.7,-.45,.80);
 c*=1.-(1.-shade4(s.p,s.h,L))*.62;
 vec3 F=famOf();
 // the letter: a black near wall, a far wall that takes the heat of the split, pale fresh stone where the heat dies.
 // The heat is baked and the walls are chosen by the lamp at rest, so the sign never moves.
 vec2 ld=normalize(vec2(-.52,.66));
 // the sign says the second feeling, or the only one. Anger's own light is the ember itself
 vec3 M=metalOf(uEmo>1?1:0);bool ember=abs(M.z-.700)<.01;
 if(uGlyph>.5&&s.g.x<uGw*3.){
  float ed=9.;for(int i=1+uFrom;i<16;i++){ed=min(ed,min(length(s.p-uData[i].xy),length(s.p-uData[i].zw)));}
  float gw=uGw*1.48*mix(.50,1.,smoothstep(0.,.15,ed))*(.84+.32*swell(s.p,vec2(s.g.y*17.,uSeed)));
  gw=mix(gw,uGw*1.36,sm);
  float chip=((noise(s.p*26.+uSeed)-.5)*.30+(noise(s.p*70.+uSeed)-.5)*.18)*smoothstep(90.,200.,uPx);
  float u=s.g.x/gw+chip,aa=uAA/gw*1.4,cold=1.-smoothstep(.05,.2,T),in_c=smoothstep(1.+aa,1.-aa,u)*cold;
  float face=wallFace(s.p,s.g.x,ld),prox=sat(-s.m.y),z=closeUp();
  if(in_c>0.){
   // across the V: +1 is the lip by the lamp, -1 the far lip
   float x=u*clamp(face*mix(2.2,1.3,z),-1.,1.);   // up close the walls trade places slowly, never as a patch
   float gr=noise(s.p*85.+uSeed)*.65+noise(s.p*33.)*.35;
   // the far wall is broken stone: small fracture planes, each its own value
   vec4 v=voro(s.p*31.+uSeed*3.);
   float plane=mix(.62+.62*v.z+.34*(gr-.5),.93,max(sm,.65*z));
   float hot=smoothstep(.16,.80,prox)*(1.-.45*sm);
   // ember near the split, the paler raw cut further up: lightness holds, the warmth drains
   vec3 far_=lch(mix(.83,.69,hot),mix(.058,.160,hot),mix(1.15,.72,hot))*plane;
   vec3 floor_=lch(mix(.31,.35,hot),mix(.025,.095,hot),mix(1.0,.55,hot))*mix(.45+1.1*gr,1.,sm);
   if(ember){far_=lch(mix(.75,.65,hot),mix(.110,.170,hot),mix(.86,.60,hot))*plane;
    floor_=lch(mix(.33,.37,hot),mix(.045,.105,hot),mix(.75,.50,hot))*mix(.45+1.1*gr,1.,sm);}
   else{// an inlay of that feeling, still warmed where the split is near
    vec3 heat_=lch(M.x-.04,.150,.75);
    far_=mixLab(metalAt(M,.01),heat_,hot*.26)*mix(plane,1.,.30);
    floor_=mixLab(metalAt(vec3(M.x,M.y*.80,M.z),-.30),heat_*.25,hot*.25)*mix(.55+.90*gr,1.,sm);}
   floor_=mix(floor_,far_,.45*sm);
   // a stroke running along the lamp has no wall in shadow: its floor takes the heat, so it never goes dim
   floor_=mix(floor_,far_*.80,1.-smoothstep(mix(.18,0.,z),mix(.55,.95,z),abs(face)));
   vec3 near_=lch(.062,.014,.6)*(.6+.8*gr);
   // the foot of the far wall is ragged, not ruled
   float rag=(noise(s.p*44.+uSeed)-.5)*.30*(1.-sm);
   float farW=smoothstep(mix(-.20,.14,sm)+.05,mix(-.20,.14,sm)-.09,x+rag);
   float nearW=smoothstep(mix(-.04,.05,sm),mix(.16,.30,sm),x+rag*.5);
   vec3 cc=mix(floor_,near_,nearW);
   cc=mix(cc,far_,farW);
   // the crisp edge where the far wall meets the skin
   cc=mix(cc,far_*1.22,farW*smoothstep(.70,.92,u)*step(.34,v.w)*(1.-sm));
   // the wall goes down into shadow: deeper toward the floor, sharp at the lip
   cc*=mix(1.,mix(.66,1.10,smoothstep(.12,.82,u)),farW*(1.-sm));
   // the heat stays; the lamp's share of the cut comes and goes with the hand
   cc*=1.+clamp(dot(N.xy,uTilt)*1.6+dot(uTilt,vec2(.10,-.08)),-.24,.20)*(1.-.5*hot);
   c=mix(c,dulled(cc),in_c);}
  // the lips: black on the near side, a thin broken arris on the far one
  if(u>.9){float out_=smoothstep(.9,1.05,u)*cold;
   float nl=(1.-smoothstep(1.14+.76*sm,1.38+1.07*sm,u))*smoothstep(-.1,.6,face)*out_;c=mix(c,lch(.06,.015,.6),nl*(.72+.23*sm));
   float fl=exp(-sq((u-1.14)/.11))*smoothstep(.3,.9,-face)*(1.-sm)*cold;c=mixLab(c,ember?lch(.64,.085,mix(.95,.66,prox)):dulled(metalAt(M,-.06)),fl*.42*smoothstep(.3,.7,noise(s.p*41.+uSeed)));}
 }
 // the light of the split on the rock: only what turns toward it, coloured by the rock
 if(sp>.002){vec3 Lg=normalize(vec3(cos(s.m.z),sin(s.m.z),.06));
  float nd=max(dot(N,Lg),0.);nd*=nd*(.4+.6*nd);nd*=1.15;
  c+=vec3(1.0,.27,.035)*sp*nd*(s.albedo*11.+.020)*(1.+.3*sm)*1.8*(1.-smoothstep(.1,.3,T));}
 // crystal and crust glints follow the lamp
 // the matter that glows: its own light, the same from every side
 float on=smoothstep(.06,.18,T);
 c=c*(1.-smoothstep(.22,.55,T))+heat(T+sm*.05)*on;
 // the roots of the crystals, warmed from the melt below them
 float un=max(-T,0.);c=mix(c,c*vec3(1.7,.66,.30)+vec3(.34,.070,.004)*(.25+.75*max(-N.y*1.6+.45,0.)),sat(un*.80));
 return rawCut(c,s);}
vec3 base_light(Surf s){s.g=glyphAt(s.p);return matter_light(s);}

float ss_(float a,float b,float x){float t=sat((x-a)/(b-a));return t*t*(3.-2.*t);}
float easeO(float t){t=sat(t);return 1.-pow(1.-t,3.);}
// distance to the glyph, continued outside its texture so a halo has no box
float glyphFar(vec2 p){if(uGlyph<.5)return 9.;vec2 h=vec2(uGs*.98),c=clamp(p,uGbox.xy-h,uGbox.xy+h);return signAt(c).x+length(p-c);}
// carved(k): 1 where the tool has already passed. tip: brightness of the point being cut.
vec2 carve(Surf s,float a){float W=uGw*3.2;if(s.g.x>W*1.3||uGlyph<.5)return vec2(1.,0.);float q=a*(1.+2.*uSoft)-uSoft;return vec2(smoothstep(q+uSoft,q-uSoft,s.g.y),exp(-sq((s.g.y-q)/(uSoft*1.1)))*step(.001,a)*step(a,.999));}
// The light of the bare stone and of the finished one, only those asked. w: the bare stone here, or s when it is not asked.
// One call in a loop from a uniform: a phone's compiler copies the whole light out at each call, and takes seconds for each.
void lights(Surf s,bool bare,bool whole,out Surf w,out vec3 u,out vec3 c){w=s;u=vec3(0);c=vec3(0);
 for(int i=uFrom;i<2;i++){bool first=i==0;if(first?!bare:!whole)continue;Surf q=s;if(first){gBlank=1.;q=surf(s.p);w=q;}
  vec3 l=base_light(q);gBlank=0.;if(first)u=l;else c=l;}}
// The bare stone, and the finished one where m says so.
vec3 between(Surf s,float m,out Surf w){vec3 u,c;lights(s,m<1.,m>.001,w,u,c);return m>=1.?c:m>.001?mix(u,c,m):u;}
vec3 staged(Surf s,float a,out float cv,out float tip){vec2 c=carve(s,a);cv=c.x;tip=c.y;Surf w;return between(s,uK>=1.||cv>.999?1.:cv,w);}
vec3 hueL(float L,float C){return tone(PRI(0),L,C);}
// The dust the tool makes, on any stone. It falls just under the strokes already cut, creeps outward as they age,
// lies in clumps and leaves bare patches; it veils the sign like the stone. br: 0 it lies there, 1 the breath took it all.
float breathFront(vec2 p,float br){return dot(p/uHalf,normalize(vec2(.90,.32)))+(fbm(p*2.6+uSeed,4)-.5)*.75-mix(-1.7,1.9,br*br*(3.-2.*br));}
// w: the bare stone at this point, which the caller already has.
vec3 dusted(Surf s,Surf w,vec3 b,float cv,float tip,float br){if(uCut<=0.||br>=1.||uGlyph<.5)return b;
 float left=br<=0.?1.:1.-smoothstep(.16,-.16,breathFront(s.p,br));if(left<=0.)return b;
 vec3 pn=mix(w.n,s.n,cv);float pa=mix(w.ao,s.ao,cv);
 vec2 up=s.p+vec2(-.012,.038),h=vec2(uGs*.98),at=clamp(up,uGbox.xy-h,uGbox.xy+h),g=signAt(at);g.x+=length(up-at);
 float age=uCut*1.12-g.y,pile=exp(-max(g.x-uGw*.5,0.)/(uGw*mix(1.8,5.,sat(age*1.6))))*smoothstep(0.,.12,age);
 float clump=smoothstep(.36,.68,fbm(s.p*5.2+uSeed*1.7,3)),fine=noise(s.p*70.+uSeed),grit=noise(s.p*31.+uSeed*3.);
 float cover=pile*(.22+.50*clump)+uCut*uCut*(.02+.24*clump)+.16*(1.-pa)*uCut;
 cover=min(cover*(.55+.55*fine+.35*grit),.60)*(.45+.55*pn.z)*(uPol<0?.62:uPol>0?.72:1.);
 cover*=left;
 float nl=sat(dot(normalize(pn+vec3(noise(s.p*30.)-.5,noise(s.p*30.+7.)-.5,0.)*.35),keyDir()));
 vec3 powder=mixLab(vec3(.70,.67,.61),hueL(.78,.8),.45)*(.42+.62*nl)*mix(.6,1.,pa)*(1.-.25*uNight);
 b=mix(b,powder,cover);
 return mix(b,powder*1.05,tip*smoothstep(uGw*2.2,uGw*.4,s.g.x)*.40);}
vec4 ground(vec2 p,float d){return base_ground(p,d);}vec4 base_above(vec2 p,float d){return vec4(0);}vec4 above(vec2 p,float d){vec4 a=base_above(p,d);float t=(uK-0.6)/0.2800;if(t<=0.||t>=1.||uGlyph<.5)return a;
 vec2 dir=normalize(vec2(.90,.32)),per=vec2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(vec2(al*1.7-pos*1.5,ac*3.2)+uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 vec3 c=enc(vec3(.72,.69,.63));return vec4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
vec3 ember(float t){ // 0 cold → 1 white-hot, bent to the emotion's hue on its way down
 vec3 hue=hueL(.55,2.0);vec3 a=mix(vec3(0),mix(vec3(.30,.015,.004),hue*.55,.45),ss_(.02,.30,t));a=mix(a,mix(vec3(1.0,.20,.03),hue,.35),ss_(.25,.55,t));a=mix(a,vec3(1.,.62,.20),ss_(.52,.78,t));return mix(a,vec3(1.,.95,.80),ss_(.78,1.,t));}
vec3 light(Surf s){s.g=signAt(s.p);float k=uK;float cv,tip;float a=uCut;vec3 b=staged(s,a,cv,tip);if(k>=1.)return b;gBlank=1.;Surf w=surf(s.p);gBlank=0.;b=dusted(s,w,b,cv,0.,sat((k-0.6)/0.2800));
 // each point of the cut has its own age
 float born=0.0600+0.4200*sat(s.g.y);float age=max(k-born,0.);
 float grain=.75+.5*noise(s.p*26.+uSeed);
 float T=cv*step(s.g.x,9.)*step(born,k)*exp(-age*5.2*grain)*(1.-ss_(.80,.97,k));
 float in_=smoothstep(uGw*1.25,uGw*.3,s.g.x);
 vec3 c=b;
 float gf=glyphFar(s.p);float reach=exp(-max(gf-uGw,0.)/(uGw*(1.6+5.*age)));
 float face=.45+.55*s.ao;
 c+=b*ember(T*.72)*reach*(1.-in_)*2.6*face+ember(T*.55)*reach*(1.-in_)*.16;
 c=mix(c,ember(T)*(.75+.5*grain*.7),in_*sat(T*3.2));
 c+=vec3(1.,.9,.7)*tip*exp(-sq(s.g.x/(uGw*1.1)))*1.3;
 return c;}
void main(){vec2 p=vP;float d=edgeOf(p,inside(p));float cov=smoothstep(-uAA,uAA,d);vec4 g=ground(p,d);vec3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):vec3(0)))*g.a;vec4 under=vec4(c,g.a);
 vec4 col=under;if(cov>0.){Surf s=surf(p);vec3 L=light(s);vec3 e=enc(tonemap(L));col=vec4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 vec4 a=above(p,d);col=vec4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=vec4(0);}
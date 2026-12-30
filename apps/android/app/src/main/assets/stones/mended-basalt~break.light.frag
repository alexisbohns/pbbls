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
vec4 base_ground(vec2 p,float d){vec2 o=-normalize(keyDir().xy)*.0225+vec2(0.,-.006);
 float con=smoothstep(-.045,.030,inside(p-o*.55)),soft=smoothstep(-.19,.13,inside(p-o*2.3));
 float low=mix(.40,1.,smoothstep(.55,-.65,p.y/uHalf.y));
 float a=sat((con*.24+soft*.17)*low)*mix(1.,1.8,uNight);vec3 t=mix(vec3(.022,.018,.016),vec3(0),uNight);return vec4(t*a,a)*.6;}
float cutShadow(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
vec3 matter_light(Surf s){vec3 L=keyDir(),N=s.n,V=s.v;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.32;q.f0=.035;vec3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.62,1.15,smoothstep(.16,.95,lam));
 // the faces of the block turn with the hand
 float turn=dot(N.xy,uTilt);c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*sat(s.m.y));
 float gold=sat(s.m.x),mend=sat(-s.m.x),cut=sat(s.m.y);
 float sh=1.;if(cut>.02||abs(s.m.x)>.02)sh=cutShadow(s.p,s.h,L);
 vec2 lx=normalize(L.xy);
 float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.15,-.72,.45);
 c*=mix(1.,.30,(1.-sh)*cut);
 c+=sat(s.m.z)*stoneHue(.62,.35,1.)*.035*(.75+.25*noise(s.p*30.));
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3+s.p.x*.7);float f=pow(max(0.,cos(ph*6.2832+uTilt.x*4.2+uTilt.y*3.1)),24.);c+=f*mix(vec3(.75),s.albedo*2.8,.5)*.9*smoothstep(.05,.3,lt);
  // a band of light crosses the grains and crystals as the stone leans
  float band=exp(-sq((dot(s.p,vec2(.80,.60))-uTilt.x*.9-uTilt.y*.6-.35)/.13));c+=band*(s.albedo*2.2+.035)*smoothstep(.05,.45,lt);}
 float head=.46+uTilt.x*.42+uTilt.y*.26;
 float amber=0.;{vec3 b0=toLab(PRI(0));float hb=atan(b0.z,b0.y);amber=step(.75,hb)*step(hb,1.45)*step(.05,length(b0.yz));}
 if(uGlyph>.5&&sm>0.&&s.g.x<uGw*4.6){vec2 k=vec2(.008,0);vec2 gg=vec2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float side_=smoothstep(-.35,.6,dot(gg/max(length(gg),1e-4),lx));
  float wall=smoothstep(uGw*mix(2.6,4.2,amber),uGw*mix(1.7,2.2,amber),s.g.x)*(1.-gold);
  c*=1.-sm*wall*mix(.55*side_*cut,.63+.20*side_,amber);
  gold*=1.-sm*.55*side_*smoothstep(uGw*.75,uGw*1.05,s.g.x);}
 if(gold>.0){
  // a thin flat leaf: one value, pressed creases, no profile of its own
  float wr=noise(s.p*24.+uSeed)-.5,wr2=noise(s.p*70.+uSeed+4.)-.5;
  float tone_=sat(.55+(wr*1.0+wr2*.45)*(1.-sm)+dot(uTilt,lx)*.35);
  vec3 lo=sgnTone(vec3(.36,.17,.018)),md=sgnTone(vec3(.66,.36,.040)),hi=sgnTone(vec3(1.0,.66,.13)),wh=sgnTone(vec3(1.0,.88,.52));
  vec3 m=mix(lo,md,smoothstep(.15,.55,tone_));m=mix(m,hi,smoothstep(.55,.92,tone_)*.75);
  // the glint runs along the writing, on the side of the floor that faces the lamp
  float dg=s.g.y-head;float run=sat(exp(-sq(dg/.10))+exp(-sq((dg+.48)/.045))*.6);
  vec2 k=vec2(.008,0);vec2 gg=vec2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float farF=smoothstep(-.3,.7,dot(gg/max(length(gg),1e-4),-lx));
  m=mix(m,mix(hi*1.15,wh,.6),run*mix(farF,1.,sm*.6)*.9);
  m*=mix(.30,1.,sh);
  // up close the floor lies in the shade of the wall by the lamp, or it reads as laid on top
  m*=1.-.66*smoothstep(.40,.95,glyphAt(s.p+normalize(vec2(-.52,.66))*uGw*.85).x/(uGw*1.45))*closeUp();
  m=mix(m,sgnTone(vec3(.66,.36,.040))*mix(.55,.775,sh)*(1.+.12*run)/sq(1.+.20*uNight*tiny),sm*.82);
  m*=mix(1.,.95,uNight)/(1.+.20*uNight*tiny*(1.-sm*.82));
  c=mix(c,dulled(m),gold);}
 if(mend>0.){
  float t=dot(s.p-uData[10].xy,uData[10].zw)/max(uData[9].w,.1);
  float run=exp(-sq((t-head)/.09));
  float wr=noise(s.p*22.+uSeed)-.5,wr2=noise(s.p*64.+uSeed+7.)-.5;
  float tone_=sat(.50+(wr*1.25+wr2*.6)*(1.-tiny)+dot(uTilt,lx)*.35+dot(N.xy,lx)*.7);
  vec3 m=mix(sgnTone(vec3(.10,.046,.006)),sgnTone(vec3(.30,.155,.020)),smoothstep(.12,.55,tone_));m=mix(m,sgnTone(vec3(.50,.27,.030)),smoothstep(.62,.95,tone_));
  m=mix(m,sgnTone(vec3(.84,.50,.085)),run*.6);
  m*=mix(.42,1.,sh);m=mix(m,sgnTone(vec3(.30,.155,.020))*(1.+.5*run)*mix(.75,1.15,sh)/sq(1.+.25*uNight),tiny);
  c=mix(c,m,mend);}
 // night: a hairline of light on the lamp side only, so dark hues keep their outline and the rock runs to its edge
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=uNight*smoothstep(max(.020,uAA*1.6),.0,e)*hueAt(PRI(0),.72,.55)*(.02+.22*up*up)*mix(1.35,.55,smoothstep(.08,.30,lum(PRI(0))));
 c*=1.+uNight*tiny*.25;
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
vec4 ground(vec2 p,float d){return base_ground(p,d);}vec4 base_above(vec2 p,float d){return vec4(0);}vec4 chips(vec2 p,float d){vec4 o=base_above(p,d);float k=uK;if(k<.174||k>.335||uData[16].x<=0.)return o;
 vec2 A=uData[10].xy,B=uData[15].zw,u=uData[10].zw,n=uData[9].xy;
 vec3 col=vec3(0);float al=0.;
 // chips of the same basalt: irregular five-sided splinters, a fresh top face, broken bevels round it, each face
 // lit by its own slant, a dark thickness under them and a short shadow on the paper
 vec3 body=stoneHue(.43,.72,.3),L=keyDir();
 for(int i=0;i<10;i++){if(uSize==1&&(i>7||(i>2&&i<6)))continue;float fi=float(i);
  // each leaves as its own piece of crust gives way, and is gone in half a second
  float t=(k-(i<6?.178+.004*mod(fi,3.):.212+.016*(fi-6.)))/.048;if(t<=0.||t>=1.)continue;float ft=1.-(1.-t)*(1.-t);
  vec3 r=h33(vec3(fi*3.1+1.,uSeed*.37,7.));
  bool atB=uSize==2&&i>2;vec2 E=atB?B:A;vec2 out_=atB?u:-u;
  // the shards of the crust itself, thrown from along the crack to either side
  if(i>5){E=uData[21+i].xy;out_=n*(i%2==0?1.:-1.);}
  vec2 c=E+out_*(.020+(.040+(i>5?.26:.090)*(.4+r.x))*ft)+vec2(-out_.y,out_.x)*((mod(fi,3.)-1.)*(.026+.056*ft)+(r.y-.5)*.02)+vec2(0.,-.06*t*t*(.4+r.z));
  float sz=(.030+.030*r.z*r.z)*(mod(fi,3.)==0.?1.15:.82)*(i>5?1.25:1.)*(1.-smoothstep(.72,1.,t));
  if(sz<.002||length(p-c)>sz*1.9)continue;
  float an=r.y*6.28+ft*(r.x-.5)*4.;
  vec2 v=(rot(an)*(p-c))*vec2(.82,1.18)+(vec2(noise(p*48.+fi*7.),noise(p*48.+fi*7.+3.))-.5)*sz*.30;
  float e=-9.,eT=-9.;vec2 ed=vec2(1,0);vec2 vt=v+vec2(-.008,.011)*(sz/.04);
  for(int j=0;j<5;j++){float fj=float(j);float g=fj*1.2566+(h11(fi*13.+fj*3.7+uSeed)-.5)*.9;vec2 m=vec2(cos(g),sin(g));
   float rad=sz*(.40+.38*h11(fi*5.+fj*11.+uSeed));float q=dot(v,m)-rad;if(q>e){e=q;ed=m;}eT=max(eT,dot(vt,m)-rad);}
  float es=smoothstep(.010,-.006,length(p-c-vec2(.014,-.022))-sz*.62)*.30;col=col*(1.-es)+vec3(.02,.016,.014)*es;al=al*(1.-es)+es;
  float side=smoothstep(uAA,-uAA,eT);col=col*(1.-side)+body*.10*side;al=al*(1.-side)+side;
  float a=smoothstep(uAA,-uAA,e);
  float bev=smoothstep(-sz*.24-uAA,-sz*.24+uAA,e);
  vec2 wd=rot(-an)*ed;
  vec3 nn=normalize(mix(vec3((r.xy-.5)*.7,.75),vec3(wd*1.1,.45),bev));
  float nl=sat(dot(nn,L));
  vec3 cc=body*(i>5?1.7:1.)*(.10+1.5*nl*nl)*(.55+.9*noise(p*95.+fi*3.))*(1.-.35*smoothstep(.62,.80,noise(p*52.+fi*9.)));
  cc+=body*2.2*smoothstep(.76,.90,noise(p*130.+fi))*nl;
  col=col*(1.-a)+cc*a;al=al*(1.-a)+a;}
 float td=sat((k-.182)/.085);
 if(td>0.&&td<1.){float dd=length(p-A-(-u)*.05*td);if(uSize==2)dd=min(dd,length(p-B-u*.05*td));
  float cl=fbm(p*17.+uSeed,3);float du=exp(-dd/(.035+.07*sqrt(td)))*smoothstep(.38,.68,cl)*(1.-td)*(1.-td)*.75;
  vec3 dc=mix(vec3(.30,.27,.23),vec3(.45,.43,.40),uNight*.3);col=col*(1.-du)+dc*du;al=al*(1.-du)+du;}
 if(al<=0.)return o;
 vec3 e=enc(col/al);return vec4(o.rgb*(1.-al)+e*al,o.a*(1.-al)+al);}
vec4 above(vec2 p,float d){vec4 a=chips(p,d);float t=(uK-0.82)/0.1400;if(t<=0.||t>=1.||uGlyph<.5)return a;
 vec2 dir=normalize(vec2(.90,.32)),per=vec2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(vec2(al*1.7-pos*1.5,ac*3.2)+uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 vec3 c=enc(vec3(.72,.69,.63));return vec4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
vec2 gDir=vec2(1,0);
vec3 crkAt(vec2 p){float m=9.,t=0.,sd=1.;gDir=vec2(1,0);if(uData[16].x<=0.)return vec3(9.,0.,1.);
 vec2 q=p+((vec2(noise(p*13.+uSeed),noise(p*13.+uSeed+5.))-.5)*.040+(vec2(noise(p*37.),noise(p*37.+3.))-.5)*.014)*smoothstep(56.,66.,uPx);
 for(int i=0;i<11;i++){vec4 A=uData[26+i/2],B=uData[26+(i+1)/2];vec2 a=(i%2==0)?A.xy:A.zw,b=((i+1)%2==0)?B.xy:B.zw;
  vec2 v=b-a,w=q-a;float k=clamp(dot(w,v)/(dot(v,v)+1e-6),0.,1.);float d=length(w-v*k);if(d<m){m=d;t=(float(i)+k)/11.;sd=sign(v.x*w.y-v.y*w.x);gDir=(w-v*k)/max(d,1e-4);}}
 return vec3(m,t,sd);}

vec3 light(Surf s){s.g=signAt(s.p);float k=uK;
 float tiny=1.-smoothstep(56.,66.,uPx),aa=uAA;
 bool line=uData[16].x>0.;
 vec2 n=uData[9].xy;vec3 fr=crkAt(s.p);vec2 dir=gDir;float stop=max(uData[16].z,.5),t=fr.y/stop;
 // ── the crack runs: a point of the fracture opens when the head has passed its own length along it
 float hd=sat((k-.160)/.032)*1.30;bool ran=line&&t+fr.x*.55+(noise(s.p*24.+uSeed)-.5)*.04<hd;
 // ── the break shows what was inside: the crust comes away in shards, from the crack outward, and the matter is already there
 float at=k-mix(.195,.235,sat(t));vec4 v=voro(s.p*9.+uSeed*5.);
 float reach=mix(-.10,.50,sat(at/.095)),far=(line?fr.x:abs(dot(s.p-uData[0].zw,n)))+(v.w-.5)*.17;
 bool opened=k>.335||(at>0.&&far<reach);
 // what is left of the crust stands above the matter and shades it
 float crust=k>.335?1.:mix(.42,1.,ss_(0.,.05,reach-far));
 float gz=uGlyph>.5?step(s.g.x,uGw*3.6):0.;
 float x=fr.x;
 // ── the stone at this point: whole, or broken (never both)
 bool bare=k<1.&&(!opened||gz>.5);Surf f;vec3 c,whole;lights(s,bare,!bare||gz>.5,f,c,whole);if(k>=1.)return whole;if(!bare)c=whole;
 // ── the sign: cut by the tool, straight into its final texture
 vec2 cw=gz>.5?carve(s,uCut):vec2(0);
 if(gz>.5)c=mix(c,whole,max(cw.x*(1.-smoothstep(uGw*2.,uGw*3.6,s.g.x)),ss_(.80,.84,k)));
 if(opened&&gz<.5)c*=crust;
 vec3 L=keyDir();
 // ── the fresh break: a near-black core, a pale broken lip on the wall that faces the lamp
 if(ran&&!opened){
  float past=uSize==1?step(fr.y,uData[16].z-.004):1.;
  float tip=sat((hd-t)/.14);
  float gw=.012*(uSize==1?1.-.6*sq(t):1.)*tip*past;
  if(gw>.0008){
   float core=smoothstep(gw+aa,gw-aa,x);
   float lit=step(dot(dir,L.xy),0.);
   float lipW=mix(.010,2.4/uPx,tiny)*mix(sat(noise(s.p*13.+uSeed+7.)*3.2-1.1),1.,tiny)*(.5+1.1*noise(s.p*31.+uSeed));
   float lip=smoothstep(gw-aa,gw+aa,x)*smoothstep(gw+lipW+aa,gw+lipW-aa,x);
   vec3 pale=mix(vec3(.09,.083,.078),vec3(.34,.32,.30),noise(s.p*55.+uSeed+2.));
   pale=mix(pale,vec3(.46,.44,.41)*(1.-.3*uNight),tiny);
   c=mix(c,pale,lip*lit*.92);c*=1.-.55*lip*(1.-lit);
   c=mix(c,vec3(.0025,.0018,.0015),core);}}
 c=dusted(s,f,c,cw.x,cw.y,sat((k-0.82)/0.1400));
 return c;}
void main(){vec2 p=vP;float d=edgeOf(p,inside(p));float cov=smoothstep(-uAA,uAA,d);vec4 g=ground(p,d);vec3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):vec3(0)))*g.a;vec4 under=vec4(c,g.a);
 vec4 col=under;if(cov>0.){Surf s=surf(p);vec3 L=light(s);vec3 e=enc(tonemap(L));col=vec4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 vec4 a=above(p,d);col=vec4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=vec4(0);}
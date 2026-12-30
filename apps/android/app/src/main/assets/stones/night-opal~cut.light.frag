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

float edgeOf(vec2 p,float d){
 float fine=mix(.75,1.,smoothstep(40.,110.,uPx));
 vec2 q=p+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+4.))-.5)*.055*fine;
 for(int i=20+uFrom;i<28;i++){vec4 F=uData[i];if(F.z<5.)d=min(d,F.z+.045*(1.-fine)/.65-dot(F.xy,q));}
 d-=(noise(p*7.+uSeed)*.022+noise(p*23.+uSeed)*.012+sq(noise(p*3.3+uSeed*2.))*.030+noise(p*61.)*.003)*fine;
 return d;}uniform float uCut;uniform float uSoft;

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
vec4 base_ground(vec2 p,float d){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.5)*.085;
 vec2 a=p-off*.85,b=p-off*.16;
 float cast_=smoothstep(-.08,.07,edgeOf(a,inside(a))),con=smoothstep(-.03,.010,edgeOf(b,inside(b)));
 float al=sat(cast_*.22+con*.46)*mix(1.,1.6,uNight);
 return vec4(mix(vec3(.050,.032,.018),vec3(0),uNight)*al,al)*.6;}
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
float endDist(vec2 p){float m=9.;for(int i=1+uFrom;i<17;i++){if(i>=uDataN)break;m=min(m,min(length(p-uData[i].xy),length(p-uData[i].zw)));}return m;}
// (value taken off, chroma kept) for each inlay below 70 px, measured against the 250 px view
vec2 leafSmall(vec3 m){if(isJoy(m))return vec2(.143,.60);float h=m.z;
 if(abs(h-1.57)<.01)return vec2(.133,1.);if(abs(h-.700)<.01)return vec2(.093,.70);if(abs(h-2.147)<.01)return vec2(.133,.64);
 if(abs(h-4.350)<.01)return vec2(.108,.66);if(abs(h-5.271)<.01)return vec2(.086,.70);return vec2(.108,.68);}
void leafCut4(inout vec3 c,Surf s,vec3 body){
 if(uGlyph<.5||s.g.x>uGw*2.7)return;
 float sm=smallness(),dens=uData[0].x;vec2 p=s.p;vec2 Ld=normalize(keyDir().xy);
 float w=uGw*(1.70-.46*dens)*(1.+.28*(swell(p,vec2(s.g.y*24.,uSeed*.37))-.5))*mix(mix(.68,.45,sm),1.,smoothstep(0.,.12,endDist(p)));
 w=mix(w,uGw*(1.55-.42*dens),sm);if(uPx<70.)w*=1.14;                 // bolder in a list, never bigger
 float tip=1.-smoothstep(.02,.14,endDist(p));
 float u=s.g.x/w,aa=uAA/w;
 float cut=smoothstep(1.+aa,1.-aa,u);
 float face=wallFace(p,s.g.x,Ld);                     // +1: the wall next to the lamp, -1: the far wall
 float grain=.84+.32*noise(p*70.+uSeed);
 vec3 shade=body*.05+c*.08;
 float frac=noise(p*26.+uSeed*4.);
 vec3 lit=(c*1.34+body*.26)*grain*(.55+.80*frac);   // fresh stone, grained, never a coloured outline
 vec3 wall=mix(lit,shade,smoothstep(-.85,-.10,face));
 wall=mix(wall,body*.30,sm*.75);
 float t=noise(vec2(s.g.y*22.,uSeed+1.));
 float hk=h21(vec2(floor(s.g.y*30.),uSeed))*6.283;
 float flk=cos(hk+dot(uTilt,vec2(3.0,2.2)))-cos(hk);
 float sweep=exp(-sq((dot(p,vec2(.80,.60))+.10)/.34));
 float m=sat(.34+.75*(t-.5)+.55*sweep+.24*flk);
 vec3 au=mix(vec3(.36,.19,.025),vec3(.80,.52,.11),smoothstep(.05,.55,m));
 au=mix(au,vec3(1.,.82,.40),smoothstep(.55,1.,m));
 au*=.92+.16*noise(p*55.+uSeed*2.);
 vec3 M=metalOf(uEmo>1?1:0);
 if(!isJoy(M))au=metalAt(M,mix(-.27,0.,smoothstep(.05,.55,m))+.11*smoothstep(.55,1.,m))*(.92+.16*noise(p*55.+uSeed*2.));
 // in a list: the same metal at the same strength, never lifted toward a flat light
 au=mix(au,isJoy(M)?vec3(.74,.46,.075):metalAt(M,-.015),sm*.85);
 // in a list the flat floor loses the wear and shading that lower the large one: give it the large one's mean value and chroma
 if(uPx<70.){vec3 k=toLab(au);vec2 q=leafSmall(M);k.x-=q.x;k.yz*=q.y;au=fromLab(k);}
 float sh=smoothstep(.28,.72,glyphAt(p+Ld*w*.42).x/w);
 au*=1.-mix(.80,.50,sm)*sh*sat(face*1.5+.55);
 au=dulled(au)*1.38;
 float bed=mix(.43-.09*tip+(noise(p*46.+uSeed)-.5)*.16,.54,sm);
 float worn=smoothstep(.80,.88,noise(p*19.+uSeed*5.))*(1.-sm);
 au=mix(au,shade*3.,worn*.7);
 au=seatLeaf(au,p,u,bed,face,body*.16+vec3(.016,.009,.001),sm,tip);
 wall+=potch(.50,.30)*.14*smoothstep(-.15,-.80,face)*(1.-sm);
 vec3 inner=mix(wall,au*mix(1.,.93,uNight),smoothstep(bed+aa,bed-aa,u));
 c=mix(c,inner,cut);
 seatEdge(c,u,aa,face,sm);
 // the crisp edge of the break, on the far side only, chipped along its length
 float lip=exp(-sq((u-.98)/max(.052,aa*.8)))*smoothstep(.10,.80,-face)*(1.-sm);
 c+=mix(tone(PRI(0),.86,.6),vec3(1),.4)*lip*.42*mix(.20,1.,smoothstep(.32,.68,noise(p*34.+uSeed)));
}
vec3 matter_light(Surf s){
 vec2 p=s.p;
 // the third feeling: a few small flakes of the same fire, another colour and nothing else.
 // Read first: deeper in, it doubles the memory a Mali phone keeps for this shader
 float third=uEmo>2&&s.m.z>.001?thirdAt(p):0.;
 vec3 L=keyDir(),N=s.n;float tiny=tinyF(),grey=greyness(),warm=warmness();
 float f=(s.rough-.5)/5.,aa=max(uAA*1.2,.004);
 float face=smoothstep(-aa,aa,f);
 // ── the dull matrix: matte, lit by its own broken relief ──
 float sh=mix(1.,reliefShadow(p,s.h,L,.09,2.4),.85);
 float dif=max(dot(N,L),0.)*sh;
 vec3 mx=s.albedo*(dif*vec3(1.30,1.22,1.10)+mix(vec3(.30,.32,.38),vec3(.44,.37,.25),smoothstep(.3,.8,warm))*s.ao);
 {vec4 k=voro(p*6.+(vec2(noise(p*14.+uSeed),noise(p*14.+uSeed+3.))-.5)*.30+uSeed);
  vec3 kn=normalize(vec3((k.zw-.5)*1.7,1.));
  mx*=mix(1.,clamp(1.+1.8*(dot(kn,L)-dot(kn,normalize(vec3(-.52,.66,.72)))),.55,1.5),(1.-face)*(1.-.7*tiny)*smoothstep(.0,.05,k.y)*(.45+1.1*noise(p*24.+uSeed)));
  mx+=potch(.62,.35)*smoothstep(.93,1.,dot(kn,normalize(L+vec3(0,0,1))))*.11*step(.6,fract(k.z*7.3))*smoothstep(.0,.06,k.y)*sq(noise(p*38.+uSeed)*1.6)*(1.-tiny);}
 mx*=mix(1.,1.12,uNight);
 // ── the polished face: black, deep ──
 vec3 c=s.albedo*(.80+.45*max(dot(N,L),0.));
 // a fainter sheet of colour far down, seen through the black
 vec2 sv=seamUV(p);
 // ── the depth of the black is the first feeling's: light that entered wakes it in cloudy, faceted masses ──
 {float dv=sv.y-seamV(sv.x),ta=along(sv.x);
  float near=exp(-sq(dv/.34))*smoothstep(-.55,.15,ta)*smoothstep(1.45,.85,ta);
  vec2 cw=rot(seamAng()+.25)*p;float cl=fbm(cw*vec2(2.4,4.4)+uSeed+31.,4)+(noise(cw*vec2(9.,23.)+uSeed)-.5)*.16*(1.-tiny);
  vec4 k=voro(p*4.2+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+6.))-.5)*.9+uSeed*1.3);
  float facet=mix(1.,(.40+1.15*k.z)*(1.+.75*cos(k.w*6.283+dot(uTilt,vec2(2.4,-1.8)))),smoothstep(.0,.14,k.y)*(1.-tiny));
  float g=sat(near*(.16+1.30*smoothstep(.42,.64,cl))+farWall(s)*.45*smoothstep(.40,.62,cl));
  float calm=mix(.62,1.,smoothstep(uGw*1.3,uGw*3.0,s.g.x));
  c=mix(c,depthOf(.40)*facet*(.86+.28*noise(p*17.+uSeed)),sat(g*(.68+.32*cos(dot(uTilt,vec2(1.9,1.5))+cl*9.)))*.80*calm);
  c+=depthOf(.30)*.10*(.4+cl);}
 float deepOn=exp(-sq((sv.y-.40)/.26))*smoothstep(.52,.74,noise(p*6.+uSeed+4.))*(1.-tiny);
 c+=fireOf(0,(noise(p*4.)-.5)*.7,.45)*deepOn*(.10+.07*cos(noise(p*9.)*20.+dot(uTilt,vec2(3.,-2.))))*face;
 // ── the trail of fire ──
 float I=s.m.x,id=s.m.y,soft=s.m.z;
 float quiet=uGlyph<.5?1.:mix(mix(.45,.80,tiny),1.,smoothstep(uGw*1.3,uGw*3.0,s.g.x));
 if(soft>.001){
  float h2=fract(id*13.7),h3=fract(id*3.17),h5=fract(id*5.77);
  float a=seamAng()+(h3-.5)*1.5;vec2 dir=vec2(cos(a),sin(a));
  float turn=(h3-.5)*.62+(noise(p*5.+uSeed)-.5)*.35+dot(uTilt,vec2(.14,-.12));
  float gain=exp((1.98+.22*sat(-toLab(PRI(0)).y*14.))*(cos(id*6.283+dot(uTilt,vec2(cos(id*6.283+2.),sin(id*6.283+2.)))*2.3)-cos(id*6.283)));
  float own=.5+.5*cos(h2*6.283+dot(N.xy,dir)*2.+dot(uTilt,dir)*1.5);
  float blaze=exp(-sq((sv.x-.10)/.40));
  float al=sat(.10+.70*own*own+.45*blaze);
  float x=dot(p,dir),y=dot(p,vec2(-dir.y,dir.x));
  float tex=mix(sat(.48+.34*sin(x*86.+noise(vec2(x*11.,y*2.4)+id*31.)*4.2)+(noise(vec2(x*9.,y*9.)+id*11.)-.5)*1.25+(noise(p*75.+uSeed)-.5)*.75),.55,tiny*.6);
  int e=fireEm(p,sv.x,fract(id*29.3));
  if(e==1)al=sat(al+.16);
  vec3 col=fireOf(e,turn,.62+.18*al);
  col=mix(col,fireOf(2,turn,.58+.18*al),third);I=max(I,third*s.m.z*.55);
  vec3 fire=col*(.06+al*(.30+1.75*tex*tex))*(1.+.12*tiny);
  fire+=mix(col,vec3(1),.45)*smoothstep(.66,.98,al)*smoothstep(.70,1.,tex)*.45;
  // the body of the trail glows before its domains do: a depth, not a stripe
  c+=fireOf(e,turn,.38)*soft*soft*.15*quiet*(.5+noise(p*13.+uSeed));
  c=mix(c,fire*gain,sat(I*1.15)*quiet);
  // veils of common potch lie over it
  float veil=smoothstep(.52,.82,noise(seamUV(p)*vec2(3.,9.)+uSeed+4.));
  c=mix(c,s.albedo,veil*.55);
 }
 // grains that strayed from the trail into the black
 if(uPx>90.){vec2 g=p*27.+uSeed;vec2 i=floor(g),q=fract(g)-.5-(h22(i+uSeed)-.5)*.6;float hh=h21(i+uSeed*5.);
  float near=exp(-sq((sv.y-.45)/.25));
  float on=step(.90,hh)*near*mix(pow(sat(.5+.5*cos(hh*90.)),4.),pow(sat(.5+.5*cos(hh*90.+dot(uTilt,vec2(3.6,2.8)))),4.),.45);
  c+=fireOf(fireEm(p,sv.x,h21(i+7.)),(h21(i)-.5)*1.1,.80)*on*smoothstep(.20,.05,length(q))*quiet;}
 if(uPx>90.){vec2 q=p+(vec2(noise(p*4.+uSeed),noise(p*4.+uSeed+2.))-.5)*.10;
  float ln=smoothstep(.80,.90,noise(vec2(dot(q,vec2(.90,.43))*6.,dot(q,vec2(-.43,.90))*115.)+uSeed+3.));
  float ln2=smoothstep(.82,.91,noise(vec2(dot(q,vec2(.34,-.94))*7.,dot(q,vec2(.94,.34))*125.)+uSeed+9.));
  c+=vec3(.20,.23,.30)*(ln*pow(sat(.5+.5*cos(noise(p*5.)*18.+dot(uTilt,vec2(3.2,2.4)))),3.)+ln2*pow(sat(.5+.5*cos(noise(p*4.+7.)*18.+dot(uTilt,vec2(-2.6,3.0)))),3.))*.45*smoothstep(.45,.70,noise(p*3.+uSeed+8.))*smoothstep(uGw*1.3,uGw*2.6,s.g.x);}
 c=mix(mx,c,face);
 // grains of the matrix that catch
 {vec2 g=p*23.+uSeed;vec2 i=floor(g),q=fract(g)-.5-(h22(i+2.)-.5)*.6;float hh=h21(i+uSeed*2.);
  float on=step(.91,hh)*smoothstep(.20*fract(hh*31.)+.05,.03,length(q))*(1.-tiny)*(1.-face);
  c+=vec3(.90,.88,.84)*on*pow(sat(.5+.5*cos(hh*130.+dot(uTilt,vec2(3.4,2.6)))),6.)*.50*sh;}
 // the arris where the polish meets the break: chipped, bright on the lamp side, dark on the other
 vec2 out_=normalize(p+vec2(1e-4));float lit=dot(out_,normalize(L.xy));
 float ar=exp(-sq(f/max(.006,uAA*1.1)));
 float chip=smoothstep(.50,.78,noise(p*13.+uSeed*5.));
 c+=mix(potch(.72,.35),vec3(.75),.3)*ar*sat(lit*1.4)*(.02+.40*chip)*mix(1.,.6,tiny);
 c*=1.-.55*ar*sat(-lit*1.4);
 // light that entered pools on the far wall
 c+=potch(.40,.8)*farWall(s)*.06*face;
 leafCut4(c,s,potch(.34,.28));
 {float u=s.g.x/uGw;float band=smoothstep(2.3,1.5,u)*smoothstep(.85,1.15,u)*(1.-tiny)*face;c*=1.-band*(smoothstep(.35,.70,noise(p*46.+uSeed))*.50+.10);}
 vec3 pol=c;skin(pol,s);c=mix(c,pol,face);
 // the polish: the cool room, in a broken band along the lamp side of the face
 // (f stops at .1, so without the last step a quarter of the band would lie over the whole face, in grey smears)
 float room=exp(-sq((f-.075)/.022))*smoothstep(.0995,.090,f)*sat(lit*1.5-.3)*smoothstep(.38,.72,noise(p*4.5+uSeed+6.))*(.75+.5*noise(p*40.));
 c+=vec3(.52,.62,.82)*room*face*(.06+.05*cos(dot(uTilt,vec2(2.6,2.0))))*mix(1.,.8,uNight)*(1.-tiny)*smoothstep(uGw,uGw*2.5,s.g.x);
 // the outline against paper and night
 vec3 R_=reflect(-s.v,N),Rl=R_*tiltM();float Fr=fres(N.z,.05);
 c+=mix(vec3(.55,.66,.86),potch(.70,1.),.45)*Fr*smoothstep(-.4,.9,Rl.y)*.20;
 float edge_=smoothstep(max(.022,uAA*1.6),.004,edgeOf(p,s.d));
 c+=potch(.72,.9)*edge_*(.30*smoothstep(-.1,.9,dot(normalize(p+1e-4),normalize(vec2(-.6,.75)))))*uNight;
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
vec4 ground(vec2 p,float d){return base_ground(p,d);}vec4 base_above(vec2 p,float d){return vec4(0);}vec4 above(vec2 p,float d){vec4 a=base_above(p,d);float t=(uK-0.54)/0.3000;if(t<=0.||t>=1.||uGlyph<.5)return a;
 vec2 dir=normalize(vec2(.90,.32)),per=vec2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(vec2(al*1.7-pos*1.5,ac*3.2)+uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 vec3 c=enc(vec3(.72,.69,.63));return vec4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
vec3 light(Surf s){s.g=signAt(s.p);float k=uK;
 // the finished stone only shows where the tool has passed; everywhere else is the bare bake, down to its
 // ambient shade (the finished one already darkens around grooves that do not exist yet)
 vec2 cut=carve(s,uCut);float cv=cut.x;
 float m=max(cv*(1.-smoothstep(uGw*2.0,uGw*3.6,s.g.x))*step(s.g.x,9.),ss_(.50,.60,k));
 Surf w;vec3 b=between(s,k>=1.?1.:m,w);if(k>=1.)return b;
 return dusted(s,w,b,cv,cut.y,sat((k-0.54)/0.3000));}
void main(){vec2 p=vP;float d=edgeOf(p,inside(p));float cov=smoothstep(-uAA,uAA,d);vec4 g=ground(p,d);vec3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):vec3(0)))*g.a;vec4 under=vec4(c,g.a);
 vec4 col=under;if(cov>0.){Surf s=surf(p);vec3 L=light(s);vec3 e=enc(tonemap(L));col=vec4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 vec4 a=above(p,d);col=vec4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=vec4(0);}
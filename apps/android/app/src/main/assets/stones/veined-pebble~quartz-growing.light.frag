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
float edgeOf(vec2 p,float d){return d;}uniform float uCut;uniform float uSoft;
#define ZS 0.55
vec3 tc(vec3 c,float L,float k){vec3 a=toLab(c);float C=length(a.yz);return fromLab(vec3(L,a.yz*min(k,.135/max(C,.001))));}
float greyness(vec3 c){return 1.-smoothstep(.02,.055,length(toLab(c).yz));}
// the value at which a hue is still itself as a stained quartz (amber is light, garnet-quartz is not)
float stoneL(vec3 c){vec3 k=toLab(c);float h=atan(k.z,k.y);
 if(greyness(c)>.5)return .50;
 if(h>.9&&h<1.7)return .76;            // citrine
 if(h>=0.&&h<=.9)return .54;           // carnelian
 if(h>1.7)return .68;                  // prase
 if(h<-1.35)return .66;                // blue quartz
 if(h<-.75)return .57;                 // amethyst
 return .70;}                          // rose quartz
vec4 base_ground(vec2 p,float d){if(d>uAA*2.)return vec4(0);return groundShadow(p,.12,vec3(0),0.);}
float softShadow(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=7;i++){float t=.085*float(i)/7.;o=max(o,(H(p+dir*t)-(h+t)-.0012)/(t+.006));}return 1.-sat(o*2.0);}
vec3 pbrFlat(Surf s,Pbr q){vec3 L=keyDir(),N=s.n,Hh=normalize(L+s.v);float nl=dot(N,L),nv=max(N.z,.03);
 vec3 key=vec3(1.,.95,.875)*1.18;vec3 amb=mix(mix(paper()*.26,vec3(.05,.047,.05),uNight),mix(vec3(.40,.42,.47),vec3(.15,.16,.20),uNight),N.y*.35+.5+.15*N.z);
 vec3 c=s.albedo*(key*max(nl,0.)*mix(1.,.72,uNight)+amb*s.ao);
 float a=max(s.rough,.04);c+=key*ggx(max(dot(N,Hh),0.),a)*fres(dot(s.v,Hh),q.f0)*max(nl,0.)*.55*smoothstep(.10,.38,a);
 return c+env(reflect(-s.v,N),a)*fresR(nv,q.f0,sqrt(a))*s.ao*q.envGain*(1.-a*.55);}
vec3 matter_light(Surf s){Pbr q=pbrDefaults();
 float qz=sat(s.m.x),cut=sat(s.m.z),third=sat(-s.m.z);
 q.envGain=mix(.5,.95,sat(qz*1.4));q.f0=mix(.03,.048,qz);
 vec3 c=pbrFlat(s,q);
 vec3 L=keyDir(),Hh=normalize(L+vec3(0,0,1));
 float wall=dot(s.n.xy,normalize(L.xy));
 c*=1.+cut*clamp(wall*1.15,-.66,.55);
 float lit=softShadow(s.p,s.h,L);
 c*=1.-(1.-lit)*.50;
 c*=mix(1.,.80,sq(1.-s.dome));
 // nothing travels: every crystal of the lode keeps its place and its own angle, and wakes when it meets the lamp
 float lean=smoothstep(0.,.8,length(uTilt)),fq=s.m.y;
 float bed=noise(s.p*5.5+uSeed*3.)+.35*(noise(s.p*17.+uSeed)-.5);   // neighbours share roughly the same angle
 float ang=fract(fq*9.13)*6.2832+bed*1.6;
 float wake=.5+.5*cos(ang+dot(uTilt,vec2(1.6,1.2)));
 float band=pow(wake,5.),wide=smoothstep(.15,.95,wake);
 vec3 tint=s.albedo/max(max(s.albedo.r,max(s.albedo.g,s.albedo.b)),.04);
 vec3 gc=mix(vec3(1.,.97,.93),tint,.20);
 float big=smoothstep(40.,120.,uPx);
 if(qz>.01){
  float far=sat(.45-dot(s.p/uHalf,normalize(L.xy))*.7);
  c+=s.albedo*qz*(.09+.28*far+.26*wide)*mix(1.,.65,uNight);
  float f=s.m.y;vec2 dir=vec2(cos(f*39.7),sin(f*39.7))*(.12+.55*fract(f*13.7));
  vec3 nf=normalize(s.n+vec3(dir,0));float gl=pow(max(dot(nf,Hh),0.),55.);
  c+=gc*gl*qz*smoothstep(.45,.8,fract(f*5.31))*1.8*big;
  c*=1.-qz*(1.-wide)*(.18+.20*lean);
  c=mix(c,mix(gc,tint,.10)*(1.05+.6*smoothstep(.35,.9,fract(f*7.7))),sat(qz*band*(.42+.24*lean))*mix(1.,.6,1.-big));
  c+=tint*qz*wide*lean*.14;
 }else if(third>.3){
  float f=s.m.y;vec2 dir=vec2(cos(f*39.7),sin(f*39.7))*(.15+.6*fract(f*13.7));
  vec3 nf=normalize(s.n+vec3(dir,0));
  c+=s.albedo*(.18+1.6*pow(max(dot(nf,Hh),0.),14.)+.6*band)*third;
  c+=gc*pow(max(dot(nf,Hh),0.),70.)*.8*third*big;
 }else if(cut<.01){
  c*=1.+clamp(dot(s.n.xy,uTilt)*1.7,-.42,.65);   // the worn face turns with the hand
  if(s.m.y>.02){float f=s.m.y;vec2 dir=vec2(cos(f*47.),sin(f*47.))*(.15+.6*fract(f*17.));
   c+=gc*(pow(max(dot(normalize(s.n+vec3(dir,0)),Hh),0.),120.)*1.3+pow(max(0.,cos(fract(f*5.3)*6.2832+dot(uTilt,vec2(4.2,3.1)))),20.)*.20);}
 }
 // list sizes: a darker floor and the far lip catching the lamp, so a bare cut holds next to gilded ones
 float few=1.-smoothstep(48.,110.,uPx);
 if(few>.01&&uGlyph>.5){vec2 Ld=normalize(L.xy);float w=uGw*1.55;float lip=(1.-smoothstep(w*.55,w*1.15,glyphAt(s.p+Ld*w*1.05).x))*(1.-sat(cut*1.6));
  c*=1.-.55*few*cut;c=mixLab(c,sqrt(max(s.albedo,vec3(.02)))*mix(1.02,.86,uNight),lip*few*.72);}
 return c;}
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
vec4 ground(vec2 p,float d){return base_ground(p,d);}vec4 base_above(vec2 p,float d){return vec4(0);}vec4 above(vec2 p,float d){vec4 a=base_above(p,d);float t=(uK-0.9)/0.0800;if(t<=0.||t>=1.||uGlyph<.5)return a;
 vec2 dir=normalize(vec2(.90,.32)),per=vec2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(vec2(al*1.7-pos*1.5,ac*3.2)+uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 vec3 c=enc(vec3(.72,.69,.63));return vec4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}
vec3 Tv3(int i){return normalize(cross(uData[2*i].xyz,vec3(0,0,1)));}
// the planes of r4-veine's veins, read the same way the bake reads them
void cvVein(int k,vec3 Q,out float s,out float t,out float w){vec4 A=uData[2*k],B=uData[2*k+1];
 s=dot(A.xyz,Q)-A.w;vec3 T=normalize(cross(A.xyz,vec3(0,0,1)));t=dot(Q,T);
 float sw=noise(vec2(t*2.3+B.y,B.y*.7)),sw2=noise(vec2(t*7.+B.y*2.,3.1));
 float var=uEmo>1&&k==0?.55:1.;
 w=B.x*(1.+var*(-.50+.95*sw+.34*(sw2-.5)));
 s+=(noise(vec2(t*3.7+B.y,9.))-.5)*min(B.x,.05)*.9;}
vec3 light(Surf s){s.g=signAt(s.p);float k=uK;Surf b0;vec3 before,after;lights(s,k<.985,k>.30,b0,before,after);if(k>=.985)return after;if(k<=.30)after=before;
 float so=uSeed*.173,aa=uAA*1.1+.0012,px=2./uPx;bool tiny=uPx<60.;
 // ── where the crack is: the nearest vein, in the bake's own warped space
 vec3 P=vec3(s.p,ZS*s.dome);
 vec3 Qf=vec3(vnoise3(P*8.+so)-.5,vnoise3(P*8.+so+5.)-.5,vnoise3(P*8.+so+9.)-.5)*.030*smoothstep(40.,110.,uPx);
 vec3 Q=P+vec3(vnoise3(P*2.4+so)-.5,vnoise3(P*2.4+so+7.)-.5,vnoise3(P*2.4+so+13.)-.5)*.080+Qf;
 int nv=int(uData[8].x);
 float s1=-1.,t1,w1;if(nv>1)cvVein(1,Q,s1,t1,w1);
 float E=9.,S=0.,T=0.,W=.03,K=0.;vec2 N=vec2(1,0),Tv=vec2(0,-1);
 for(int i=0;i<3;i++){if(i>=nv)break;float vs,vt,vw;vec3 Qi=Q;if(i==0&&nv>1)Qi+=uData[0].xyz*(.055*smoothstep(-.004,.004,s1));
  cvVein(i,Qi,vs,vt,vw);float e=abs(vs)-vw;if(e<E){E=e;S=vs;T=vt;W=vw;K=float(i);N=normalize(uData[2*i].xy+vec2(1e-5,0));
   Tv=normalize(cross(uData[2*i].xyz,vec3(0,0,1))).xy;}}
 float dir=fract(uSeed*.37)<.5?-1.:1.,along=T*dir;
 float lag=K*.028;
 // ── the two stones
 float third=k>.30?sat(-s.m.z*1.4-.3):0.,qz=k>.30?smoothstep(.04,.26,s.m.x)*(1.-third):0.;
 float open_=uGlyph<.5?1.:smoothstep(uGw*2.4,uGw*3.2,s.g.x);   // 0 where the sign will be cut
 vec3 c=before;
 vec3 keyL=keyDir(),Hh=normalize(keyL+vec3(0,0,1));vec2 Ld=normalize(keyL.xy);
 float nightK=mix(1.,.6,uNight);
 // ── the fissure: a hairline that runs, then a narrow ragged opening, pinched here and bitten there
 float t0=tiny?.06:.09;
 float front=mix(-1.45,1.45,ss_(0.,.19,k-t0-lag));
 float ran=smoothstep(0.,.35,front-along);
 float open=ss_(t0+.07,t0+.23,k-lag);
 float zig=(noise(vec2(T*13.,so+K*5.))-.5)*.020+(noise(vec2(T*41.,so))-.5)*.010;
 float hair=max(.0028,px*(tiny?.9:.42))*(.45+.55*noise(vec2(T*7.,so+2.)));
 float sideW=sign(S+zig*(1.-open));
 float pinch=smoothstep(.22,.72,noise(vec2(T*7.5+K*3.,so+11.)));
 float wide=W*(tiny?.55:.08+.32*pinch);
 float bite=((noise(vec2(T*26.,sideW*3.+so))-.5)*.85+(noise(vec2(T*67.,sideW*5.+so))-.5)*.45)*min(W,.07)*(tiny?0.:.22);
 float half_=mix(hair,max(max(wide+bite,tiny?px*1.6:.0035),hair),open);
 float sc=S+zig*(1.-open*.7);
 float live=step(.001,ran)*step(along,front)*step(t0+lag,k);
 float gap=smoothstep(aa,-aa,abs(sc)-half_)*live*min(1.,.35+ran);
 float side=sign(sc+1e-6);
 float facing=-side*dot(N,Ld);                                   // >0: this wall looks at the lamp
 float x=sat(abs(sc)/max(half_,.001));
 // the broken rock: two different walls, grain on the lit one, depth only at the heart
 vec3 slot=before*.42;
 if(gap>0.&&k<.74){
 vec4 br=voro(vec2(T*38.,sc*70.)+so*3.);
 float grain=.72+.56*br.z+.45*(noise(s.p*62.+so)-.5);
 vec3 litW=before*(1.02*grain)+vec3(.030,.028,.026)*grain;
 vec3 shW=before*(.20+.16*br.w)+vec3(.003);
 slot=mix(shW,litW,smoothstep(-.35,.35,facing+(br.z-.5)*.35));
 float lens=smoothstep(.45,.85,pinch);                            // only the pinched-open lenses have a dark heart
 slot=mix(mix(before*.46,before*.15+vec3(.003),lens),slot,smoothstep(.04,.62,x+(br.w-.5)*.34));
 if(tiny)slot=mix(before*.12,before*.75,smoothstep(-.3,.5,facing)*x);
 slot=mix(before*.6,slot,open);
 }
 if(k<.74){
  c=mix(c,slot,gap);
  // the lips: one faint bright edge and one faint dark
  float out_=abs(sc)-half_;
  float lip=exp(-sq((out_-px*.6)/(px*.7)))*ran*live*(1.-ss_(.40,.56,k));
  c*=1.+lip*(facing>0.?-.20:.24)*(tiny?1.4:1.);
 }
 // ── the quartz: a ragged crust of tiny crystals, thickening from both walls until they meet
 // every crystal is a fixed cell of (length along the vein, distance across): it only appears, then keeps its place
 int iv=int(K+.5);float T0=dot(P,Tv3(iv));
 float cs=sc>0.?1.:-1.;                                          // which wall
 float sp=max(.021,px*3.1);
 vec4 cr=vec4(.3,.2,.5,.5),cf=cr;
 vec3 stain=uEmo>1?tone(PRI(1),.80,1.5):vec3(.80,.80,.77);
 float settle=ss_(.50,.60,k);                                    // by here the growth is the resting vein
 if(k>.29&&k<.61&&E<.09){
  vec2 cq=vec2(T0/sp,sc/(sp*.80));
  cq+=(vec2(noise(cq*.9+so),noise(cq*.9+so+5.))-.5)*.75;
  if(!tiny){cr=voro(cq+so*3.+cs*11.);cf=voro(cq*2.15+so*5.);}
  // how far this point is from its own wall, and when the front reaches it: tongues, then crystal points
  float half0=max(half_,px);
  float inward=sat((half0-abs(sc))/half0),outward=sat((abs(sc)-half0)/max(W*1.05-half0,.012));
  float tau=(abs(sc)<half0?.06+.86*inward:.10+.55*outward)
    +(noise(vec2(T0*3.5,so+K))-.5)*.55                          // shared by both walls
    +(noise(vec2(T0*7.+cs*4.7,so+K))-.5)*.50+(noise(vec2(T0*23.+cs*1.9,so+cs))-.5)*.30
    +(tiny?0.:(cr.z-.5)*.30+(cr.x-.45)*.34+(cf.z-.5)*.10);
  float tg=sat((k-.315-lag)/.285);
  float g=mix(tg,tg*tg*(3.-2.*tg),.5)*1.34+ss_(.52,.59,k-lag*.4)*1.3;
  float alive=smoothstep(-.012,.012,g-tau)*step(.315+lag,k);
  float where=max(gap,qz*ss_(.34,.50,k-lag)*smoothstep(.034,.008,E));   // the splinters seed later
  float cov=alive*where;
  // the crust stands in the slot and throws a narrow shadow just ahead of itself
  c*=1.-.45*smoothstep(-.16,0.,g-tau)*(1.-alive)*gap*step(.315+lag,k);
  if(cov>0.){
   float age=sat((g-tau)/.55);                                   // the young front is glassy, the foot turns milky
   vec3 nm=normalize(vec3((fract(cr.z*7.7)-.5)*1.7+(fract(cf.z*5.1)-.5)*.6,(fract(cr.w*5.3)-.5)*1.7+(fract(cf.w*3.3)-.5)*.6,.72));
   // the foot of the comb is older, milkier and calmer than the points; broad clouds run through the whole crust
   nm=normalize(mix(nm,vec3(0,0,1),.55*ss_(.25,1.,age)));
   float lm=.30+.86*sat(dot(nm,keyL));
   vec3 base_=mix(vec3(.60,.62,.62),stain*.80,.25);
   vec3 own=base_*lm*nightK;
   own=mix(own,slot*1.3+own*.55,.34);                             // clear at the points
   // the matter is the resting vein itself; each crystal only holds the lamp its own way
   float facet=mix((.34+.90*sat(dot(nm,keyL)))/(.34+.90*sat(keyL.z*.9+.1)),1.,settle);
   float fade=1.-settle;
   vec3 q=after*facet;
   q=mix(q,own,(1.-ss_(.0,.55,age))*.85*fade);
   if(!tiny){q*=1.-fade*(.34-.16*age)*smoothstep(.11,.0,cr.y);                   // the joints between neighbours
    q*=1.-.16*fade*smoothstep(.09,.0,cf.y);
    q+=fade*vec3(.14)*exp(-sq((cr.y-.11)/.05))*step(.55,fract(cr.z*3.9))*lm;
    q+=fade*vec3(.40)*pow(sat(dot(nm,Hh)),34.)*step(.66,fract(cf.w*7.3));}
   q+=fade*vec3(.12)*(1.-ss_(.0,.14,g-tau))*(.4+.6*fract(cf.z*13.));   // the newest points catch the light
   c=mix(c,q,cov);
  }
 }
 // ── the vein takes its shoulder in the rock as the crust closes; after that, nothing changes until the sign
 float nearV=smoothstep(.10,.045,E);
 float off=smoothstep(.012,.030,E);
 c=mix(c,after,ss_(.48,.595,k-lag*.4)*nearV*max(open_,qz));
 // splinters and short lenses off the lode seed grain by grain
 if(qz*off>0.){float seed_=k>.60?1.:k<.45?0.:ss_(.0,.018,k-(.45+.12*voro(s.p*(tiny?9.:24.)+so*3.).z));
  c=mix(c,after,qz*off*seed_);}
 c=mix(c,after,ss_(.56,.61,k)*max(nearV,qz)*max(open_,qz));
 // ── third emotion: the pocket's crystals nucleate one after another
 if(third>0.){vec4 v=voro(s.p*(tiny?7.:19.)+so*4.);c=mix(c,after,third*ss_(-.006,.012,k-(.51+.07*v.z)));}
 // ── the one peak: a few fixed points wink once, then all is still
 {float onV=max(qz*smoothstep(.035,.0,E),third);
  if(onV>.0&&k>.625&&k<.71){
   vec4 vr=voro(vec2(T0,S)/(sp*1.6)+so*1.7);
   float tc=.645+.040*fract(vr.w*5.3+vr.z*2.1);
   float fl=exp(-sq((k-tc)/.009));
   float pt=smoothstep(.52,.16,vr.x);
   c+=vec3(.55,.53,.47)*pt*fl*onV*step(uSize==0?.94:.982,fract(vr.w*11.7))*mix(1.,.7,uNight);}}
 // ── the sign, cut with the graver, after a beat
 float a=uCut;
 float Wg=uGw*3.2;
 if(k>.79&&s.g.x<Wg&&uGlyph>.5){vec2 cv=carve(s,a);
  c=mix(c,mix(before,after,cv.x),smoothstep(Wg,Wg*.8,s.g.x)*smoothstep(.0,.02,E));
  // the point of the tool throws up one hard flake
  vec4 tc_=voro(s.p/max(.012,px*.9)+so);
  c=mix(c,before*1.5+vec3(.05),cv.y*step(.55,tc_.z)*smoothstep(uGw*1.6,uGw*1.0,s.g.x)*smoothstep(.0,.08,tc_.y));}
 c=mix(c,after,ss_(.90,.93,k));
 c=dusted(s,b0,c,k>.79?carve(s,a).x:0.,0.,sat((k-0.9)/0.0800));
 // ── stone chips: broken off under the groove, they lie there a moment, then drop
 if(k>.80&&uGlyph>.5){
  for(int L=0;L<2;L++){float fl=float(L);
   float cell=max(L==0?.068:.042,px*(L==0?3.4:2.4));
   float col=floor(s.p.x/cell+fl*.5);
   float h=h21(vec2(col,fl*9.+so));
   float ft=max(k-(.885+.045*h),0.);
   vec2 q=s.p+vec2(0.,ft*ft*(20.+14.*h));
   vec2 id=vec2(col,floor(q.y/cell)+fl*31.);vec2 r=h22(id+so);
   vec2 ctr=vec2(col-fl*.5+.30+.40*r.x,floor(q.y/cell)+.30+.40*r.y)*cell;
   vec2 gl=signAt(ctr+vec2(0.,uGw*2.1));
   if(gl.x>uGw*1.7)continue;
   if(h21(id*1.7+so)<.30)continue;
   if(a*1.04-.02<gl.y)continue;
   float rad=max(cell*(L==0?.20+.14*r.y:.17+.12*r.x),px*.75);
   vec2 dq=rot(r.x*6.283)*(q-ctr)*vec2(1.,1.25+.5*r.y);
   float pl=max(max(dq.y,-.5*dq.y+.866*dq.x),-.5*dq.y-.866*dq.x)*1.35;
   pl=max(pl,dot(dq,vec2(.6,.8))*1.05);
   float m=smoothstep(aa,-aa,pl-rad*.8);
   float vis=(1.-ss_(.085,.120,ft))*(1.-ss_(.962,.984,k));
   float sh=smoothstep(rad*1.25,rad*.55,length(q-ctr-vec2(.55,-.85)*rad*.75))*(1.-m);
   c*=1.-sh*.55*vis;
   float face=dot(dq,vec2(.5,.87))>rad*(r.y-.6)*.5?1.45:.72;
   vec3 dust=(before*1.35+vec3(.045,.042,.038))*face*nightK;
   c=mix(c,dust,m*vis);}
 }
 return c;}
void main(){vec2 p=vP;float d=edgeOf(p,inside(p));float cov=smoothstep(-uAA,uAA,d);vec4 g=ground(p,d);vec3 c=enc(tonemap(g.a>0.?g.rgb/max(g.a,1e-4):vec3(0)))*g.a;vec4 under=vec4(c,g.a);
 vec4 col=under;if(cov>0.){Surf s=surf(p);vec3 L=light(s);vec3 e=enc(tonemap(L));col=vec4(e*cov+under.rgb*(1.-cov),cov+under.a*(1.-cov));}
 vec4 a=above(p,d);col=vec4(col.rgb*(1.-a.a)+a.rgb,col.a*(1.-a.a)+a.a);
 o0=col;o1=vec4(0);}
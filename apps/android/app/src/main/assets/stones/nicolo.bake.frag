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

 float relief(vec2 p,float dome){float u=sat(dome*1.06);return 1.-pow(1.-u,1.75);}       // 0 rim → 1 worn table
 vec2 dipDir(){float a=1.62+(h11(uSeed+2.3)-.5)*1.3;return vec2(cos(a),sin(a));}
 float edgeOf(vec2 p,float d){return d-(noise(p*3.3+uSeed*.7))*.010-noise(p*11.+uSeed)*.004;}

 float isAmber(vec3 c){vec3 k=toLab(c);return exp(-sq((atan(k.z,k.y)-1.18)/.34))*smoothstep(.04,.08,length(k.yz));}
 float isGrey(vec3 c){return 1.-smoothstep(.02,.06,length(toLab(c).yz));}
 float isPink(vec3 c){vec3 k=toLab(c);float h=atan(k.z,k.y);return smoothstep(-.75,-.45,h)*(1.-smoothstep(-.05,.30,h))*step(.06,length(k.yz));}
 float isRed(vec3 c){vec3 k=toLab(c);float h=atan(k.z,k.y);return smoothstep(.22,.36,h)*(1.-smoothstep(.68,.82,h))*step(.06,length(k.yz));}
 // emotion i at value L; amber keeps its gold, grey gets a temperature of its own
 vec3 hue(int i,float L,float ch){vec3 c=PRI(i);float a=isAmber(c),g=isGrey(c);
  vec3 k=toLab(tone(c,L,ch));
  k.y-=.010*a*(1.-smoothstep(.55,.8,L));k.z+=.016*a;
  k.yz+=g*mix(vec2(-.001,-.006),vec2(.006,.012),smoothstep(.40,.70,L));
  return fromLab(k);}
 int i2(){return uEmo>1?1:0;}
 bool duo(){return uEmo>1;}
 // the skin is a grey chalcedony that leans toward the first feeling; the beds keep the colour
 const float SKIN=.40;
 vec3 skinTone(){vec3 c=PRI(0);float a=isAmber(c),g=isGrey(c),pk=isPink(c),r=isRed(c);
  float L=.565+.150*a+.035*pk-.020*r+.050*g+(uEmo>1?.015:0.);
  vec3 k=toLab(hue(0,L,(1.22+.05*a-.24*pk+.12*r)*SKIN));
  k.yz=rot(-.42*pk)*k.yz;return fromLab(k);}   // pride: from mauve to pink sandstone
 // the hidden bed, at the bottom of the cut: dark, whatever was felt
 vec3 floorTone(){return mixLab(hue(0,.25,.75),vec3(.022,.019,.018),.20);}void bake(vec2 p,float d,float dome,inout Bake b){
 float k=relief(p,dome);
 vec2 dir=dipDir(), tg=vec2(-dir.y,dir.x);
 bool tiny=uPx<60.; float fade=smoothstep(70.,170.,uPx);
 int j=i2();
 vec2 pw=p+vec2(fbm(p*1.6+uSeed,3),fbm(p*1.6+uSeed+9.,3))*.26-.13;
 float warp=(fbm(pw*1.3+uSeed*1.7,3)-.5)*.34+(noise(pw*6.+uSeed)-.5)*.040+(noise(pw*17.+uSeed)-.5)*.014*fade;
 float side=dot(dir,p/uHalf), along=dot(p,tg);
 // nearly planar beds through a domed pebble: they cross it, they do not ring it
 float dip=uSize==0?.66:uSize==1?.70:.74;
 float z=.55*k+side*dip+.30+warp*.75;
 // a healed fault: everything below the skin steps across it
 float fx=along-(h11(uSeed+4.)<.5?-1.:1.)*uHalf.x*.34+(noise(p*4.+uSeed)-.5)*.11+(noise(p*13.+uSeed)-.5)*.035+dot(p,dir)*.62;
 if(uSize>0) z+=(uSize==2?.13:.085)*(smoothstep(-.004,.004,fx)-.5);
 float s0=uSize==0?.25:uSize==1?.45:.61;
 s0+=uEmo>1?(uSize==0?.08:.04):0.;
 float room=1.-smoothstep(.75,1.55,length((p-uGbox.xy)/(uGbox.zw+.11))+(noise(pw*3.1+uSeed)-.5)*.4);
 z=mix(z,max(z,s0+.17),room*uGlyph);
 float th=z-s0, t=-th;                                     // th: skin thickness, t: depth into the beds
 // ── the V cut ──
 vec2 g=glyphAt(p);
 float w=uGw*(uPx<30.?1.08:uPx<40.?1.18:tiny?1.30:1.55)*(.76+.48*noise(p*3.6+uSeed*.7))*(1.+(noise(p*14.+uSeed)-.5)*.16*fade);
 {float ed=9.;for(int i=1+uFrom;i<32;i++){if(i>=uDataN)break;ed=min(ed,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
  w*=mix(mix(.46,.70,float(tiny)),1.,smoothstep(0.,.13,ed))*.96;}           // the graver enters and leaves by a point
 float gx=g.x+((noise(p*52.+uSeed)-.5)*.13-smoothstep(.72,.90,noise(p*21.+uSeed*3.))*.20)*w*fade;
 float v=sat(1.-gx/w);
 float inCut=smoothstep(0.,.10,v);
 float e=max(uAA*1.4,.004);
 // ── palette ──
 vec3 skin=skinTone();
 vec3 white=mixLab(hue(0,.915,.16),hue(j,.915,.16),.4);
 float am=isAmber(PRI(j));
 vec3 bDark=duo()?hue(j,.385+.24*am,1.40+.15*am):hue(0,.235+.05*am,.95);
 vec3 bMid =duo()?hue(j,.505+.23*am,1.35+.2*am):hue(0,.415+.10*am,1.15);
 vec3 bDeep=duo()?hue(j,.285+.22*am,1.25+.2*am):hue(0,.165+.04*am,.80);
 vec3 bPale=mixLab(white,bMid,.42);
 float grain=(noise(vec2(z*52.+noise(pw*3.)*1.8,uSeed*.13+.5))-.5)+(noise(vec2(z*140.,3.7))-.5)*.6*fade;

 // ── skin: translucent chalcedony, the bed darkens it where it runs thin ──
 float cloud=fbm(pw*2.0+uSeed*3.,5), cl2=fbm(pw*5.0+uSeed,4), mist=fbm(pw*9.+uSeed*5.,4);
 vec3 lk=toLab(skin);
 vec3 lo=fromLab(vec3(lk.x*.74,lk.yz*.98)), hi=fromLab(vec3(min(.86,lk.x+.13),lk.yz*.72));
 vec3 col=mixLab(skin,hi,smoothstep(.50,.78,cloud)*.80);
 col=mixLab(col,lo,smoothstep(.52,.26,cloud)*.75);
 col=mixLab(col,hi,smoothstep(.56,.80,cl2)*.30*fade);
 col=mixLab(col,lo,smoothstep(.54,.76,mist)*.45*fade);
 // drowned inclusions, soft because they sit under the surface
 vec4 vo=voro(pw*13.+uSeed);
 col=mix(col,lo*.62,smoothstep(.30,.02,vo.x)*step(.80,vo.z)*.55*fade*(1.-room*.6));
 col*=1.+((noise(p*40.+uSeed)-.5)*.10+(noise(p*95.+uSeed)-.5)*.07)*fade;
 vec3 under=duo()?mixLab(skin,bDark,.72):mixLab(bDark,skin,.20);
 float thin=1.-smoothstep(-.01,(uSize==0?.26:.34),th+(cloud-.5)*.16);
 col=mixLab(col,under,thin*(duo()?.45-.2*am:.55));
 float trans=thin*.6+.25*(1.-thin);

 // ── beds ──
 vec3 bed=bDark; float hard=0., btr=0.;
 #define VAR(i,f) max(0.,2.5*noise(vec2(along*(f)+float(i)*7.31+uSeed*.37,float(i)*3.7+uSeed*.11+t*.8))-.25)
 #define LAY(at,c,H_,T_) { float m_=smoothstep((at)-e,(at)+e,t); bed=mix(bed,c,m_); hard=mix(hard,H_,m_); btr=mix(btr,T_,m_); }
 float a0=(uSize==0?.085:uSize==1?.100:.095)*(.60+.50*VAR(1,2.0));      // hidden bed
 float mid=1.+.8*(1.-fade);
 float a1=a0+(uSize==0?.055:.042)*VAR(2,2.6)*mid;                            // white
 float a2=a1+.055*VAR(3,1.7);                                            // mid
 float a3=a2+.014*VAR(4,3.5);                                            // milky thread
 float a4=a3+.085*(.4+.6*VAR(5,1.5));                                    // deep
 float a5=a4+(uSize==2?.045:.032)*VAR(6,3.0)*mid;                                            // white
 float a6=a5+.060*VAR(7,2.2);
 LAY(a0,white*(.80+grain*.22),1.,.9)
 LAY(a1,bMid*(1.+grain*.8),0.,.35)
 if(uSize>0) LAY(a2,bPale*(1.+grain*.3),1.,.7)
 LAY(a3,bDeep*(1.+grain*.9),0.,0.)
 if(uSize>0){ if(uSize>1) LAY(a4,white*(.70+grain*.3),1.,.8) LAY(a5,bDark*(1.+grain*.8),0.,.1) LAY(a6,bMid*(.85+grain*.9),0.,.2) }
 // the erosion surface: an older set lying at another angle, truncating under a pale pebbly skin
 float unc=(uSize==2?.27:.33)+(noise(vec2(along*2.3,uSeed*.7))-.5)*.20+(noise(vec2(along*9.,uSeed))-.5)*.035;
 if(uSize>0){ float t2=t-unc+along*.34*(h11(uSeed+6.)<.5?-1.:1.)+(noise(pw*3.+uSeed+4.)-.5)*.05;
   float band=noise(vec2(t2*19.,uSeed*.53+2.));
   vec3 old=mixLab(bDeep,bMid,smoothstep(.40,.68,band));
   old=mixLab(old,white*.75,smoothstep(.72,.79,band));
   old*=1.+grain*.7;
   float m_=smoothstep(unc-e,unc+e,t); bed=mix(bed,old,m_); hard*=1.-m_; btr*=1.-m_;
   bed=mix(bed,bPale,(1.-smoothstep(.004,.010,abs(t-unc)))*.75); }
 // a lens of quartz that begins and ends inside the hidden bed
 vec2 lq=vec2(along-uHalf.x*(h11(uSeed+12.)-.5)*.9+(noise(p*5.)-.5)*.1, t-a0*.55);
 float lens=1.-smoothstep(.8,1.1,length(lq/vec2(.22,.016))+(noise(p*21.+uSeed)-.5)*.5);
 bed=mix(bed,white*.82,lens*float(uSize>0));
 // third emotion: one thin bed between skin and hidden bed
 vec3 third=hue(uEmo>2?2:0,.60+.10*isAmber(PRI(uEmo>2?2:0)),1.65);
 if(uEmo>2) bed=mix(bed,third,1.-smoothstep(.038-e,.038+e,t-(noise(vec2(along*4.,uSeed))-.5)*.014));
 float below=1.-smoothstep(-e,e,th);

 if(tiny){
   // the same beds on the same growth coordinate as the large stone: same contour along the same rim,
   // same order of colours, only fewer and each at least a pixel and a half wide
   float aa=max(e,.55/uPx);
   float tt=t+(.95/uPx)*smoothstep(-.30,-.02,t);                  // about half a pixel bolder
   below=smoothstep(-aa,aa,tt);
   float w0=max(a0,2.0/uPx), w1=w0+max(a1-a0,2.6/uPx), w2=w1+max(a3-a1,3.0/uPx), w3=w2+max(a5-a4,2.6/uPx);
   bed=bDark; hard=0.; btr=0.;
   #define BAND(at,c,H_) { float m_=smoothstep((at)-aa,(at)+aa,tt); bed=mix(bed,c,m_); hard=mix(hard,H_,m_); }
   BAND(w0,white*(.82+grain*.12),1.)
   BAND(w1,bMid*(1.+grain*.4),0.)
   if(uSize>0){ BAND(w2,white*(.74+grain*.15),1.) BAND(w3,bDark*(1.+grain*.4),0.) }
   if(uEmo>2) bed=mix(bed,third,1.-smoothstep(-aa,aa,tt-max(.038,1.6/uPx)));
   btr=hard*.7;
 }
 col=mix(col,bed,below);
 trans=mix(trans,btr,below); hard*=below;
 // the skin's feathered edge: one broken milky seam
 float seam=(1.-smoothstep(.003,.020,abs(th-.008)))*(tiny?0.:1.);
 col=mix(col,white*.8,seam*.55*smoothstep(.38,.70,noise(pw*5.+uSeed)));
 if(uSize>0&&!tiny){float fl=(1.-smoothstep(uAA*.5,uAA*.5+.006,abs(fx)))*(1.-smoothstep(-.02,.10,th));col=mix(col,white*.75,fl*.55*smoothstep(.35,.6,noise(p*6.))*(1.-smoothstep(-.01,.03,th)));}
 // river bruises, never on the drawing
 float marks=0.;
 if(uPx>90.){vec2 q=p*8.5+uSeed*.37;vec2 id=floor(q),f2=fract(q)-.5-(h22(id)-.5)*.5;
   float r=.13+.12*h21(id+3.);f2=rot(h21(id+5.)*6.28)*f2;
   float arc=1.-smoothstep(.012,.05,abs(length(f2)-r)); arc*=smoothstep(.0,.16,f2.y);
   marks=arc*step(.87,h21(id+1.))*smoothstep(.45,.7,noise(p*2.4+uSeed+5.))*(1.-room)*smoothstep(.02,.2,th);}
 col=mix(col,hi,marks*.5);

 // ── the cut: the skin thins down the wall, the hidden bed comes through ──
 vec3 flo=floorTone();
 // around the lip the skin is already thinner
 float halo=(1.-smoothstep(w,w*2.3,g.x))*(1.-inCut)*(1.-below)*(tiny?0.:1.);
 col=mix(col,mixLab(col,under,.55),halo*.38);
 // the freshly cut wall: skin paling as it thins at the lip, then smoky where the bed shows through, then the bed
 vec3 ks=toLab(skin);
 vec3 lipC=fromLab(vec3(min(.84,ks.x+.17),ks.yz*.95));
 vec3 midC=mixLab(skin,flo,.45);
 vec3 wallC=mixLab(col,lipC,smoothstep(.0,.14,v)*(1.-below)*(tiny?0.:.62));
 wallC=mixLab(wallC,midC,smoothstep(.14,tiny?.22:.38,v));
 vec3 cutC=mixLab(wallC,flo,tiny?smoothstep(.34,.56,v):smoothstep(.34,.72,v));
 cutC*=1.+(noise(p*70.+uSeed)-.5)*.45*fade*smoothstep(.35,.6,v)+(noise(vec2(v*9.+noise(p*5.),uSeed))-.5)*.20*fade;
 if(!tiny){vec2 eg=vec2(glyphAt(p+vec2(.006,0)).x-glyphAt(p-vec2(.006,0)).x,glyphAt(p+vec2(0,.006)).x-glyphAt(p-vec2(0,.006)).x);
    float farW=smoothstep(-.05,.55,dot(eg/max(length(eg),1e-5),vec2(.55,-.83)));
    vec3 w5=mix(mix(col*.50,flo,.45),col*(.62+.36*noise(p*44.+uSeed)),farW);
    cutC=mix(w5,flo*(.80+.50*noise(p*60.+uSeed)),smoothstep(.34,.60,v));}
 col=mix(col,cutC,inCut);
 // ── height ──
 float lumps=(fbm(p*2.1+uSeed,3)-.5)*.052+(noise(p*6.5+uSeed)-.5)*.010;
 float ledge=(hard*.010-(1.-hard)*below*.006)*(tiny?0.:1.);
 b.h=.34*k+(lumps+ledge)*(1.-inCut)-v*w*(tiny?1.15:1.35)-marks*.003
   -(1.-smoothstep(0.,.016,abs(fx)))*.004*float(uSize>0&&!tiny)*(1.-smoothstep(-.02,.10,th));
 b.albedo=col;
 b.rough=mix(mix(.39+(cl2-.5)*.30+(mist-.5)*.16,.46,below),.62,smoothstep(.45,.7,v))+marks*.2;
 // growth coordinate of the skin (agate fortification), read back with parallax under tilt
 float gz=.55*k+side*.34+warp*1.05+(noise(pw*2.6+uSeed*2.)-.5)*.16;
 b.m=vec3(inCut,sat(trans*(1.-inCut)),gz);}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
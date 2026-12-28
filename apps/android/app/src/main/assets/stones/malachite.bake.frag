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
float chipD(vec2 p){float m=9.;for(int i=29+uFrom;i<32;i++){vec4 C=uData[i];m=min(m,length(p-C.xy)-C.z+(noise(p*11.+C.w)-.5)*.040+(noise(p*34.+C.w)-.5)*.013);}return m;}
float edgeOf(vec2 p,float d){d-=.011*noise(p*7.+uSeed)+.006*noise(p*23.+uSeed)+.030*smoothstep(.70,.90,noise(p*3.3+uSeed*3.));return min(d,chipD(p));}

// hue in degrees, chroma, shift in lightness, one row for each family. A table: this is called some forty times
const vec3 MAL[7]=vec3[7](vec3(0,0,.02),vec3(345,.150,0),vec3(27,.155,-.035),vec3(305,.135,0),vec3(65,.012,.015),vec3(264,.105,-.01),vec3(158,.115,0));
// in an ordinary moment the stone is grey and only leans toward its feeling
float muted(){return uPol==0?.42:1.;}
// the rings of another feeling keep their colour on the grey
float ringGain(int f,int f0){return uPol==0&&f!=f0?1.9:1.;}
vec3 mal(int f,float L,float ch){
 vec3 m=MAL[f];if(f==0)m.xy=vec2(L<.45?50.:L>.82?86.:L>.64?74.:64.,L>.82?.085:L<.40?.11:.152); // joy turns with its lightness
 float a=m.x*.0174533;return fromLab(vec3(clamp(L+m.z,0.,.97),vec2(cos(a),sin(a))*m.y*ch*muted()));}
// crystals with their own centre: xy = offset from it, z = gap to the neighbour, w = id
vec4 druse(vec2 x){vec2 n=floor(x),f=fract(x),mr=vec2(0),mg=vec2(0);float a=8.,b2=8.;
 for(int j=-1+uFrom;j<=1;j++)for(int i=-1+uFrom;i<=1;i++){vec2 g=vec2(i,j),r=g+h22(n+g)-f;float d=dot(r,r);if(d<a){b2=a;a=d;mr=r;mg=g;}else b2=min(b2,d);}
 return vec4(-mr,sqrt(b2)-sqrt(a),h21(n+mg+31.));}
vec2 warpP(vec2 p){return p+(vec2(noise(p*3.1+uSeed),noise(p*3.1+uSeed+17.))-.5)*.075+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+5.))-.5)*.018;}
vec3 bedTone(float k,int f,int f0,float ev,float third,float ws,float R,float w,vec2 dir,float nearSign,float small,float mid){
 float hk=h11(k*3.71+ws+9.),hk2=h11(k*5.3+ws+4.);
 float L=ev>.5?mix(.26,.40,hk):mix(.62,.80,hk);
 if(f==0)L=ev>.5?mix(.34,.60,hk):mix(.74,.92,hk*hk);
 if(f!=f0)L=ev>.5?.40:.66+.10*hk;
 if(third>.5)L=mix(.46,.70,hk);
 L+=(ev>.5?-.03:.04)*small;
 vec3 c=mal(f,L,(third>.5?.90:ev>.5?1.0:.90)*ringGain(f,f0));
 // the share of the bed under its chalk lip, which the small drawing no longer draws
 float wl=(.012+.075*sq(noise(dir*4.+k*5.+ws)))*step(.42,hk2)/max(w*R,.03)*.8;
 return mix(c,mal(f,mix(.90,.76,nearSign),.34),sat(wl*.8)*.4*(1.-mid));}
// how far the drawing is, anywhere on the stone
float signDist(vec2 p){float m=glyphAt(p).x;for(int i=uFrom;i<21;i++){vec4 G=uData[8+i];m=min(m,min(length(p-G.xy),length(p-G.zw)));}return m;}
// signed distance to the healed fracture (jagged), and the bands' small throw across it
float crackD(vec2 p){vec2 n=uData[6].yz;float a=dot(p,vec2(-n.y,n.x));return dot(p,n)-uData[6].w+(noise(vec2(a*3.7,uSeed+2.))-.5)*.17+(noise(vec2(a*16.,uSeed+8.))-.5)*.040;}
// 1 along most of the chord, 0 where the fracture has pinched out before reaching one rim
float crackFade(vec2 p){vec2 n=uData[6].yz;float a=dot(p,vec2(-n.y,n.x))*(h11(uSeed+4.)<.5?-1.:1.);return smoothstep(-.52,.12,a);}
vec2 faultP(vec2 p){vec2 n=uData[6].yz;return p+vec2(-n.y,n.x)*.025*crackFade(p)*step(0.,crackD(p));}
// s = own = nearest eye in units of its own reach: the contours of the minimum meet in cusps
float eyeField(vec2 p,out int id,out float own,out float s2){
 vec2 w=warpP(p);float s=1e3;s2=1e3;id=0;int n=int(uData[0].x+.5);
 for(int i=uFrom;i<5;i++){if(i>=n)break;vec4 E=uData[1+i];vec2 q=w-E.xy;float l=length(q);vec2 dir=q/max(l,1e-4);
  // a few broad botryoidal swellings, each of its own size
  float lob=noise(dir*1.7+E.w)-.5;float lob2=pow(abs(sin(atan(dir.y,dir.x)*(2.+floor(mod(E.w,3.)))+E.w+noise(dir*2.3+E.w)*3.)),.6)-.65;
  float v=l/E.z*(1.-.22*lob-.075*lob2);
  if(v<s){s2=s;s=v;id=i;}else s2=min(s2,v);}
 own=s;return s;}
void bake(vec2 p,float d,float dome,inout Bake b){
 float px=2./max(uPx,1.);float big=smoothstep(60.,170.,uPx),mid=smoothstep(40.,90.,uPx);float tiny=1.-smoothstep(56.,100.,uPx);
 int f0=int(uData[0].y+.5),f1=int(uData[0].z+.5),f2=int(uData[0].w+.5);
 float s2,own;int id;float fd=crackD(p);vec2 pf=faultP(p);float sm=eyeField(pf,id,own,s2);float s=own;
 vec4 E=uData[1+id];float R=E.z,ws=E.w;vec2 rel=warpP(pf)-E.xy;float rr=length(rel);vec2 dir=rel/max(rr,1e-4);float ang=atan(dir.y,dir.x);
 float gd=signDist(p);float nearSign=1.-smoothstep(.09,.19,gd);
 float x=s+(noise(dir*5.+s*2.+ws)-.5)*.07+(noise(p*19.+ws)-.5)*.018*big;
 // most arcs stay round; only here and there a bed breaks into sharp little steps
 float sharp=smoothstep(.56,.72,noise(dir*2.6+ws+s*1.3));
 x+=sharp*(1.-smoothstep(1.02,1.3,s))*(pow(abs(sin(ang*(R*26.)+noise(dir*4.+ws)*5.)),.45)-.65)*.055*mid;
 x+=smoothstep(.17,.06,gd)*.6; // the growth bends away from the drawing
 // the silk: needles radiating from the eye, straight across every bed. Seamless round the circle.
 float K=uPx<110.?17.:40.;
 float fib=vnoise3(vec3(dir*K+ws,rr*4.5));float fib2=vnoise3(vec3(dir*K*2.3+ws*2.,rr*9.));
 float needle=smoothstep(.34,.70,fib*.65+fib2*.35);
 float NW=floor(9.+R*14.);float wc=(ang/6.2831853+.5)*NW+(vnoise3(vec3(dir*4.+ws,rr*2.))-.5)*1.3+(fib-.5)*.9;
 float phase=h11(mod(floor(wc),NW)*3.17+ws);
 float wshade=h11(mod(floor(wc),NW)*7.9+ws+2.);
 // ── the bed ladder: widths from one to six, dark and pale by turns ──
 float nb=6.5;float small=1.-smoothstep(40.,100.,uPx);
 // the narrowest bed this size can show, in the ladder's own units: 0 on the large stone
 float wmin=(1.-smoothstep(80.,170.,uPx))*.7*px/max(R,.2);
 float lo=0.,w=1.;float k=0.;
 // gk: the bed that leads the group. A group ends only where the large stone turns from dark to pale or back,
 // and only once it is wide enough: fewer beds, at the same places, in the same order.
 float gk=0.,g0=0.;
 float pk=0.,plo=0.,pw=1.;bool found=false;vec4 acc=vec4(0);
 // where the centre (cavity, button, crescent) lies over the beds, they no longer count
 bool third_eye=uEmo>2&&id==int(uData[6].x+.5);float reach=.80+(noise(dir*2.2+ws+7.)-.5)*.30;
 for(int i=uFrom;i<12;i++){k=float(i);float hh=h11(k*7.13+ws+1.);w=(.34+1.75*hh*hh)/nb;
  if(mod(k-gk,2.)>.5&&lo-g0>=wmin){if(found)break;gk=k;g0=lo;acc=vec4(0);}
  if(wmin>0.){ // every bed the group replaces, weighted by the ring of stone it covers
   float a0=clamp(lo,.30,1.),a1=clamp(i==11?1.:lo+w,.30,1.);
   float ev=1.-mod(k+float(id),2.);int fb=(ev<.5&&uEmo>1)?f1:f0;
   float cut_=third_eye&&mod(k,2.)<.5?clamp(reach,a0,a1):a0;
   float A3=cut_*cut_-a0*a0,A=a1*a1-cut_*cut_;
   if(A3>0.)acc+=vec4(toLab(bedTone(k,f2,f0,ev,1.,ws,R,w,dir,nearSign,small,mid)),1.)*A3;
   if(A>0.)acc+=vec4(toLab(bedTone(k,fb,f0,ev,0.,ws,R,w,dir,nearSign,small,mid)),1.)*A;}
  if(!found&&(x<lo+w||i==11)){found=true;pk=k;plo=lo;pw=w;if(wmin<=0.)break;}
  lo+=w;}
 float fineK=pk;k=gk;lo=plo;w=pw;
 float t=sat((x-lo)/w);float hk=h11(k*3.71+ws+9.),hk2=h11(k*5.3+ws+4.);
 float even_=1.-mod(k+float(id),2.);
 float calm=smoothstep(.995,1.008,x);
 int f=(even_<.5&&uEmo>1)?f1:f0;float honey=f0==0?1.:0.;
 // the third emotion grows inside one eye, one bed out of two: the same lips and laminae run over it
 float third=0.;
 if(uEmo>2&&id==int(uData[6].x+.5)&&mod(k,2.)<.5){float reach=.80+(noise(dir*2.2+ws+7.)-.5)*.30;if(own<reach){f=f2;third=1.;}}
 float L=even_>.5?mix(.26,.40,hk):mix(.62,.80,hk);
 if(f==0)L=even_>.5?mix(.34,.60,hk):mix(.74,.92,hk*hk);
 if(f!=f0)L=even_>.5?.40:.66+.10*hk;
 if(third>.5)L=mix(.46,.70,hk);
 L+=(even_>.5?-.03:.04)*small;
 vec3 col=mal(f,L,(third>.5?.90:even_>.5?1.0:.90)*ringGain(f,f0));
 // merged beds take the area-weighted tone of all they replace
 if(wmin>0.&&acc.a>1e-4)col=mix(col,fromLab(acc.rgb/acc.a-vec3(f0==4?.008:.028,0.,0.)),smoothstep(0.,.02,wmin));
 col*=mix(1.,mix(.80,1.20,even_>.5?t:1.-t),mid);
 // hair-fine laminae inside the wider beds
 float lam=noise(vec2(x*R*75.+noise(dir*6.+ws)*1.6,ws+3.));
 col=mix(col,mal(f,L+.17,.72),smoothstep(.60,.82,lam)*.65*big);
 col=mix(col,mal(f,L-.17,1.05),smoothstep(.40,.20,lam)*.6*big);
 // chalky lips, pinching, swelling, sometimes gone; a black hair that comes and goes
 float here=smoothstep(.36,.62,noise(dir*3.4+k*2.7+ws));
 float wl=(.012+.075*sq(noise(dir*4.+k*5.+ws)))*step(.42,hk2)/max(w*R,.03)*.8;
 float lip=(1.-smoothstep(wl*.55,wl+.02,t+(noise(p*40.)-.5)*.12*big))*mid*step(.001,wl)*(.25+.75*here);
 col=mix(col,mal(f,mix(.90,.76,nearSign),.34)*(.85+.3*noise(p*55.)),lip*.9);
 float hair=(1.-smoothstep(0.,max(.06,px/max(w*R,.03)*.6),abs(t-wl-.07)))*smoothstep(.42,.68,noise(dir*5.+k*9.+ws));
 col=mix(col,mal(f,.18,.8),hair*.7*big);
 // needles modulate the matter itself, strong in the pale beds
 float nk=1.;
 col*=1.+((.72+.52*needle)-1.)*nk*mid*(1.-.6*lip)*(1.-.35*tiny)*(1.-.45*honey*calm);
 // ── the field: the same growth, broad and quiet — scalloped fronts, never parallel planks ──
 // lobes bulge outward and meet in inward cusps; two sizes of them, and they die out along the way
 float nl1=floor(3.+R*7.);
 float sc1=pow(abs(sin(ang*nl1*.5+noise(dir*2.+ws+2.)*3.4)),.55)-.68;
 float sc2=pow(abs(sin(ang*nl1*1.7+noise(dir*3.3+ws+5.)*5.)),.6)-.65;
 float y=max(rr-R*(1.+.22*(noise(dir*1.7+ws)-.5))+(noise(pf*2.3+ws)-.5)*.11,0.);
 float quiet=smoothstep(.07,.17,gd);
 float yf=max(y-(.075*sc1+.022*sc2*smoothstep(.4,.65,noise(dir*1.9+ws+y*3.)))*quiet*smoothstep(.0,.08,y),0.);
 float yy=yf*8.2+(noise(vec2(yf*6.5,ws+6.))-.5)*4.2+(noise(dir*2.5+ws+4.)-.5)*.7; // very unequal
 float fk=floor(yy),ft=fract(yy);
 float edge_=smoothstep(.93,1.,ft);
 float lv=mix(h11(fk*4.7+ws)-.5,h11((fk+1.)*4.7+ws)-.5,edge_);
 float bandL=lv*(f0==4?1.25:1.);
 float cloud=fbm(pf*3.1+uSeed*2.,4)-.5;
 float fL=.475+bandL*.21*quiet*(.3+.7*mid)+(wshade-.5)*.055+cloud*.16+(noise(p*9.+uSeed*3.)-.5)*.05;
 if(f0==0)fL=.665+bandL*.25*quiet*(.35+.65*mid)+(wshade-.5)*.05+cloud*.17+(noise(p*9.+uSeed*3.)-.5)*.06;
 // far from its eye a needle splits: the silk stays fine
 float ff=vnoise3(vec3(dir*K*2.4+ws*3.,rr*3.)),ff2=vnoise3(vec3(dir*K*3.9+ws,rr*5.));
 float fine=smoothstep(.34,.70,ff*.6+ff2*.4);
 vec3 field=mal(f0,fL,1.04);
 field=mix(field,mal(f0,fL+.11,.86),smoothstep(.55,.95,fine)*mix(.34,.20,honey)*mid);
 field=mix(field,mal(f0,fL-.11,1.0),smoothstep(.45,.10,fine)*mix(.38,.16,honey)*mid);

 // packets of thin beds inside some of the broad ones
 float tl_=noise(vec2(yy*7.+noise(dir*5.+ws)*1.2,ws+11.));
 float pack=step(.5,h11(fk*2.9+ws+5.))*quiet;
 field=mix(field,mal(f0,fL-.15,1.08),smoothstep(.40,.28,tl_)*.62*pack*big);
 field=mix(field,mal(f0,fL+.14,.8),smoothstep(.62,.74,tl_)*.5*pack*big);
 // the crisp lines between beds: chalk and deep, broken along the way, of unequal weight
 float lw=max(.035+.11*sq(noise(dir*3.+fk*3.1+ws)),px*5.);
 float run=smoothstep(.30,.52,noise(dir*3.7+fk*1.9+ws+y*4.));
 float chalk=(1.-smoothstep(lw*.6,lw,ft+(noise(p*44.)-.5)*.07))*step(mix(.52,.30,honey),h11(fk*9.1+ws))*run*quiet*mid;
 float dk=(1.-smoothstep(lw*.5,lw*.95,abs(ft-.90+(noise(p*51.)-.5)*.06)))*step(mix(.55,.35,honey),h11(fk*6.3+ws+1.))*run*quiet*mid;
 field=mix(field,mal(f0,mix(.80,.96,honey),.45),chalk*.85);
 field=mix(field,mal(f0,mix(.22,.34,honey),1.05),dk*mix(.7,.92,honey));
 col=mix(col,field,calm);
 // two growths meet: a thin dark suture
 float sut=(1.-smoothstep(0.,.045,s2-sm+(fib2-.5)*.05))*step(1.5,uData[0].x)*calm*big*(1.-nearSign);
 col=mix(col,mal(f0,.24,.9),sut*mix(.8,.45,calm));
 // the outermost lip around the whole eye
 float ow=(1.-mid)*.5*px/max(R,.2);float olip=(1.-smoothstep(.012+ow,.034+ow,abs(x-1.012)+(noise(p*31.+uSeed)-.5)*.018))*mix(.7,1.,mid)*(.35+.65*smoothstep(.3,.6,noise(dir*3.+ws+8.)))*(.023/(.023+ow))*mix(.75,1.,mid);
 col=mix(col,mal(f0,mix(.88,.70,nearSign),.42)*(.88+.24*needle),olip*.9);
 col=mix(col,mal(f0,.22,.9),(1.-smoothstep(.0,.04,abs(x-1.065)))*mix(.5,.8,big)*(1.-nearSign));
 col*=1.+(noise(p*48.+uSeed*9.)-.5)*.22*big+(noise(p*21.+uSeed*4.)-.5)*.10*mid;
 float silk=mix((.35+.70*needle)*(1.-.6*lip),.36+.20*fine,calm);
 float glint=0.,openr=0.,open_=0.;
 // h: hand polish over a botryoidal mass; each eye its own swelling, soft beds worn lower
 float h=.235*dome;
 h+=.062*(1.-sq(min(sm,1.)))*smoothstep(0.,.22,d);
 h+=.010*(1.-smoothstep(.93,1.02,own))*smoothstep(0.,.12,d)*(1.-nearSign);
 h-=.016*(1.-smoothstep(0.,.24,s2-sm))*step(1.5,uData[0].x)*smoothstep(.95,1.1,own);
 h+=(1.-calm)*mid*(-.0042*even_-.0028*hair-.0022*(1.-needle)+.0020*lip);
 // soft beds worn lower: a step at each front, and the chalk lines a little hollow
 h+=calm*mid*(1.-nearSign)*(.0075*bandL*quiet-.0006*(1.-fine)-.0028*chalk-.0018*dk);
 h-=.0035*(1.-smoothstep(0.,.035,abs(x-1.065)))*big*(1.-nearSign)+.004*sut;
 h+=(noise(p*5.+uSeed*2.)-.5)*.007*(1.-nearSign*.7)+(noise(p*31.+uSeed)-.5)*.0006*big;
 {float free_=(1.-nearSign)*mid;
  vec2 ta=h22(vec2(fk*1.7+3.,ws))-.5,tb=h22(vec2((fk+1.)*1.7+3.,ws))-.5;
  vec2 te=h22(vec2(k*2.3+float(id)*11.,ws+1.))-.5;
  h+=free_*.014*mix(dot(te,pf-E.xy),dot(mix(ta,tb,edge_),pf)*.8,calm);
  float saw=mix(t-smoothstep(.88,1.,t),ft-edge_,calm);
  h+=free_*mix(.0045,.0030,calm)*saw;
  vec2 cell=calm>.5?vec2(fk,floor(ang*(R*8.+3.))):vec2(k+20.+float(id)*13.,floor(ang*7.));
  if(h21(cell+ws)<.085)glint=.02+.98*h21(cell*3.1+ws+5.);
  glint*=free_;}
 // ── three kinds of centre, of very unequal footprint: a drusy cavity, a solid button, a crescent of fibres ──
 {int kind=(id+int(uSeed))%3;bool third_=uEmo>2&&id==int(uData[6].x+.5);
  if(third_)kind=0;
  int fc=third_?f2:f0;float free_=mix(.9,1.,mid)*(1.-nearSign);float ch_=third_?.90:1.;
  if(kind==0){
   float u=s+(noise(dir*3.+ws)-.5)*.15+(noise(dir*9.+ws)-.5)*.05;
   float cav=(1.-smoothstep(.25,.28,u))*free_,wall=(1.-smoothstep(.015,.055,abs(u-.29)))*free_,crust=(1.-smoothstep(.015,.04,abs(u-.355)))*free_;
   vec4 v=druse(p*(uPx<110.?13.:21.)+uSeed);vec2 tl=vec2(h11(v.w*57.),h11(v.w*131.))-.5;float ed=smoothstep(0.,.11,v.z);
   vec3 cc=mal(fc,min(.30+.44*v.w*v.w+dot(v.xy,tl)*.45,.70),.95*ch_);cc=mix(mal(fc,.14,1.),cc,ed);cc=mix(mal(fc,.36,.95*ch_),cc,mid);
   col=mix(col,mal(fc,.82,.5),crust*.8);col=mix(col,mal(fc,.17,.9),wall*.92);col=mix(col,cc,cav);
   h+=crust*.004-wall*.004+cav*(-.020+dot(v.xy,tl)/20.+ed*.009);
   openr=max(openr,cav);silk*=1.-cav;glint*=1.-cav;
   glint=mix(glint,.02+.98*v.w,cav*step(.45,h11(v.w*7.))*ed);}
  else if(kind==1){
   vec2 q=rel-vec2(cos(ws),sin(ws))*R*.05;float u=length(q*vec2(1.,1.18))/R+(noise(q*14.+ws)-.5)*.07;
   float bt=(1.-smoothstep(.33,.35,u))*free_;
   float rn=u*13.+noise(q*9.+ws)*1.3;float ri=floor(rn),rt=fract(rn);
   vec3 bc=mal(f0,mix(.34,.86,h11(ri*3.7+ws))+(noise(p*46.)-.5)*.08,.82);
   bc=mix(mal(f0,.20,.9),bc,smoothstep(.04,.17,rt));bc=mix(mal(f0,u<.17?.30:.74,.85),bc,mid);
   col=mix(col,bc,bt);col=mix(col,mal(f0,.19,.9),(1.-smoothstep(.008,.03,abs(u-.36)))*free_);
   h+=bt*(.014*sqrt(sat(1.-sq(u/.35)))-.0025*(1.-smoothstep(.0,.2,rt)));silk*=1.-.7*bt;glint*=1.-bt;}
  else{
   vec2 o_=vec2(cos(ws*1.7),sin(ws*1.7));vec2 q=rel/R-o_*.10;float u=length(q);vec2 q2=q-o_*.17;
   float cres=(1.-smoothstep(.36,.39,u+(noise(q*9.+ws)-.5)*.07))*smoothstep(.24,.28,length(q2))*free_;
   float a2=atan(q2.y,q2.x);float fb=noise(vec2(a2*11.,u*3.+ws));
   col=mix(col,mal(f0,mix(.80,mix(.45,.94,smoothstep(.30,.72,fb)),mid),.6),cres);
   float hole=(1.-smoothstep(.22,.25,length(q2)+(noise(q*7.)-.5)*.05))*(1.-smoothstep(.34,.40,u))*free_;
   col=mix(col,mal(f0,.24+.10*noise(p*40.),1.05),hole*.9);
   h+=cres*(.005+(fb-.5)*.006)-hole*.005;}}
 // pits opened by the polish: two tight clusters of unequal hollows, shaded as hollows
 {vec2 c1=(h22(vec2(uSeed,3.))-.5)*uHalf*1.25,c2=(h22(vec2(uSeed,9.))-.5)*uHalf*1.5;
  float clus=max(1.-smoothstep(.10,.30,length(p-c1)),1.-smoothstep(.06,.20,length(p-c2)))*mid*(1.-smoothstep(.0,.5,nearSign));
  vec2 vq=warpP(p)*11.+uSeed*7.;vec4 vh=voro(vq);float hr=.14+.30*vh.w*vh.w;
  float rr_=(vh.x+(noise(p*47.)-.5)*.20)/hr;
  float on=step(.42,vh.z)*step(.25,clus);
  float hole=on*(1.-smoothstep(.86,1.04,rr_));
  float upper=clamp((voro(vq+vec2(-.62,.78)*.09).x-vh.x)/.09,-1.,1.); // >0: going up-left leaves the centre
  h-=hole*.020*(1.-sq(min(rr_,1.)));
  col=mix(col,mal(f0,mix(.24,.48,sat(.5-upper)*smoothstep(.35,.9,rr_)),.95),hole*.92);
  col=mix(col,mal(f0,.86,.45),on*smoothstep(.95,1.05,rr_)*(1.-smoothstep(1.12,1.30,rr_))*sat(-upper)*.7);
  open_=max(open_,hole);glint*=1.-hole;}
 // ── one healed fracture: a jagged seam of later chalk, a dark lip on one side, a hair of a step ──
 {float fade=crackFade(p);float away=smoothstep(.05,.11,gd)*mid*smoothstep(.0,.35,fade);float cw=(.008+.022*sq(noise(p*4.2+uSeed*6.)))*mix(1.5,1.,big)*.42*fade;
  float af=fd+(noise(p*47.+uSeed)-.5)*.008;
  float fill=(1.-smoothstep(cw*.5,cw+.001,abs(af)))*away;
  float lipd=max(1.-smoothstep(.003,.010,abs(af+cw+.003)),.8*(1.-smoothstep(.002,.006,abs(af-cw-.002)))*smoothstep(.35,.6,noise(p*13.)))*away*smoothstep(.1,.7,fade);
  col=mix(col,mal(f0,mix(.80,.92,honey)-.20*noise(p*19.)-.20*smoothstep(.55,.75,noise(p*41.+uSeed)),.34),fill*.9);
  col=mix(col,mal(f0,.17,.85),lipd*.9);
  h+=away*fade*(.006*smoothstep(-.004,.004,af)-.003)-.006*lipd-.002*fill*noise(p*60.);}
 // ── worn chips on the outline: rough, pale, faceted, falling to the edge ──
 float ch=chipD(p)+(noise(p*19.+uSeed)-.5)*.02;
 float chip=(1.-smoothstep(.033,.040,ch))*smoothstep(30.,70.,uPx);
 if(chip>0.){vec4 cv=voro(p*15.+uSeed*3.);vec2 tl=h22(cv.zw*91.)-.5;
  vec3 raw=mal(f0,.34+.48*cv.z*cv.z+(noise(p*70.)-.5)*.30+smoothstep(.0,.12,cv.y)*.06,.72);
  col=mix(col,raw,chip*.92);float brk=(1.-smoothstep(.004,.011,abs(ch-.037)))*smoothstep(30.,70.,uPx);col=mix(col,mal(f0,.20,.8),brk*.7);h-=.004*brk;
  h+=chip*(-.45*max(.035-ch,0.)+dot(tl,fract(p*15.)-.5)*.010+(noise(p*40.+uSeed)-.5)*.005);
  open_=max(open_,chip*.8);glint*=1.-chip;}
 silk*=(1.-open_)*(1.-openr);
 // ── the sign, cut by hand: matter taken away, the floor deeper and rougher ──
 vec2 g=glyphAt(p);float gw=uGw*mix(mix(1.06,1.42,tiny),1.10,1.-smoothstep(34.,80.,uPx))*(1.+(noise(p*11.+uSeed)-.5)*.22);
 float list_=1.-step(72.,uPx);
 // a lip worked by a point: it wavers, and here and there a flake has left with the tool
 float gx=g.x+(noise(p*30.+uSeed)-.5)*.10*gw*(1.-list_)+(noise(p*60.)-.5)*.006*big;
 gx-=smoothstep(.76,.86,noise(p*14.+uSeed*5.))*gw*.26*big;
 float cut=1.-smoothstep(gw*1.02,gw*1.16,gx);
 if(cut>0.){vec4 cv=voro(p*55.+uSeed);vec2 tl=h22(cv.zw*73.)-.5;
  h-=.060*(1.-smoothstep(gw*.50,gw*1.18,gx));
  h+=cut*(1.-list_)*(dot(tl,fract(p*55.)-.5)*.005+(cv.z-.5)*.0025);
  // >0: the wall on the lamp's side, in its own shade. <0: the wall that faces the lamp
  float toward=clamp((glyphAt(p+vec2(-.62,.78)*gw*.45).x-g.x)/(gw*.45),-1.,1.);
  float side=smoothstep(.24,.58,gx/gw);
  // the floor is this very bed, freshly broken: the same hue and needles, only deeper
  vec3 lb=toLab(col);float L0=lb.x;
  lb.x=max(L0-mix(.17,.37,tiny)+(cv.z-.5)*.07-.02*smoothstep(.0,.08,.08-cv.y),.13);
  lb.yz*=mix(1.,lb.x/max(L0,.2),.35);
  lb.x=max(lb.x-.11*side*smoothstep(-.1,.7,toward),.10);
  vec3 cutc=fromLab(lb);
  float lit=side*smoothstep(-.10,.45,-toward)*smoothstep(.22,.44,noise(p*19.+uSeed));
  cutc=mix(cutc,mal(f0,max(mix(.74,.68,tiny),L0+.12),f0==4?.6:.55),lit*(.85+.3*cv.z)*mix(1.,.6,tiny));
  float edgeLit=(f0>=3?1.:0.)*(1.-smoothstep(.10,.24,abs(gx/gw-.93)))*smoothstep(-.05,.40,-toward)*smoothstep(.30,.48,noise(p*23.+uSeed*2.))*smoothstep(90.,170.,uPx);
  cutc=mix(cutc,mal(f0,.87,f0==4?.5:.45),edgeLit*.9);
  col=mix(col,cutc,sat(cut*1.3));open_=max(open_,cut*.85);silk*=1.-.8*cut;glint*=1.-cut;}
 // small: the lit lip of the far wall, the one light line that says the dark shape was cut
 {float sm_=1.-smoothstep(56.,110.,uPx);if(sm_>0.){
  float far_=sat((g.x-glyphAt(p+vec2(-.62,.78)*px*.9).x)/(px*.6));
  float wide=min(gw*.09+px*.43,gw); // the dark cut is 2.2 gw across
  float ring=smoothstep(gw*1.0,gw*1.12,gx)*(1.-smoothstep(gw*1.06+wide-px*.2,gw*1.06+wide+px*.2,gx));
  float pale=f0==0?.665+.125*(.35+.65*mid):.475+.105*(.3+.7*mid);
  col=mix(col,mal(f0,pale,f0==4?.6:.7),ring*far_*.36*sm_);}}
 // a dark rind where the hand never reached: the rim
 col*=mix(.62,1.,smoothstep(0.,.055+.03*noise(p*9.),d));
 float rough=mix(.50-.17*clamp(silk,0.,1.1),.88,max(open_,openr*.8));
 b.h=h;b.albedo=col;b.rough=rough;b.m=vec3(phase,sat(sm*.25),glint);}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
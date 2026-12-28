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

struct Bake{float h;vec3 m;vec3 albedo;float rough;};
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

void bake(vec2 p,float d,float dome,inout Bake b){
 float so=uSeed*.173,aa=uAA*.9+.0016;
 bool tiny=uPx<60.;float lod=smoothstep(40.,120.,uPx);
 float de=edgeOf(p,d);
 float n2=noise(p*34.+so),n3=noise(p*83.+so),n4=noise(p*157.+so);
 vec2 n=uData[0].xy,T=vec2(-n.y,n.x),C=uData[2].xy;float off=uData[0].z,wd=uData[0].w;
 vec3 c1=PRI(0),c2=uEmo>1?PRI(1):PRI(0);
 float L0=bodyL(c1);
 // ── the crystals of the stone: coarse (0.09) and fine (0.03), sutured into one another
 vec2 jg=vec2(noise(p*24.+so),noise(p*24.+so+9.))-.5,jf=vec2(n3,noise(p*83.+so+5.))-.5;
 float SA=11.,SB=32.;
 vec4 gA=grain(p*SA+so*3.+jg*.55+jf*.12),gB=grain(p*SB+so+jg*.9+jf*.35);
 vec2 cA=gA.xy/SA,cB=gB.xy/SB;
 float hA=gA.w,hB=gB.w;
 // round the strokes only: the grains come closer to their local mean, none is lost
 float calm=uGlyph>.5?1.-smoothstep(uGw*1.8,uGw*6.5,signD(p)):0.;
 float ev_=1.-.62*calm;
 // ── growth: a few broad skins on one gentle axis, each grain taking its bed a little differently
 float sp0=dot(p-C,n),tp=dot(p-C,T);
 float bend=(noise(vec2(tp*1.5+so,.5))-.5)*.36+(noise(vec2(tp*4.+so,3.5))-.5)*.05;
 float s=sp0+bend;
 float sG=s+(dot(cA,n)*.55+dot(cB,n)*.25)*ev_;
 float quiet=(uSize==0?.48:uSize==1?.80:1.05)*mix(.55,1.,smoothstep(.04,.24,signD(p)));
 float band=noise(vec2(sG*2.7+so*1.7,.3))-.5,fine=noise(vec2(sG*11.+so,7.7))-.5;
 float cloud=fbm(p*3.2+so*2.,4)-.5;
 float light_=smoothstep(.00,.14,band+cloud*.22),dark_=smoothstep(.02,-.14,band+cloud*.2);
 float L=L0+(light_*.19-dark_*.15+fine*.09)*quiet+cloud*.05;
 float K=1.55-light_*.75*quiet+dark_*.40*quiet;
 // every grain its own value: some are clear (deep), some milky
 // a calm, slightly paler field under the sign
 L=mix(L,max(L,L0+.06),1.-smoothstep(.04,.24,signD(p)));
 float gv=(hA-.5)*.052+(hB-.5)*.032;
 L+=gv*(.45+.55*lod)*ev_;K*=1.+(.5-hB)*.16*ev_;
 L+=(smoothstep(.07,.0,gA.z)*.035-smoothstep(.10,.0,gB.z)*.012)*lod*step(.45,noise(p*8.+so))*ev_;
 L+=((n3-.5)*.04+(n4-.5)*.04)*lod*ev_;
 // cleavage: in some grains two or three parallel steps, at that grain's own angle
 float ang=hA*23.;vec2 cd=vec2(cos(ang),sin(ang));
 float has=step(.55,fract(hA*5.7))*smoothstep(.02,.10,gA.z)*lod;
 float x=dot(-gA.xy,cd)*4.2+.5,st=clamp(floor(x),-1.,1.),edgeK=smoothstep(.13,.0,abs(fract(x)-.08))*step(abs(x-.5),1.5);
 L+=(edgeK*has*.10-smoothstep(.10,.0,abs(fract(x)-.93))*has*.05)*ev_;
 float h=.46*dome+(noise(p*1.5+so)-.5)*.075*smoothstep(0.,.5,dome)+(noise(p*4.2+so)-.5)*.016*dome;
 h+=((hA-.5)*.0036+(hB-.5)*.0022+st*.0022*has-smoothstep(.05,.0,gA.z)*.0010+(n3-.5)*.0016+(n4-.5)*.0009)*lod*(1.-.5*calm);
 float facet=fract(hA*7.31+step(.6,hB)*hB*3.17),rough=.62+(hB-.5)*.22,thinT=1.+dark_*.3-light_*.3,trans=0.;
 // ── second emotion: a sheet of clear calcite inside the stone; its edges are made of the host's own grains
 float wl=wd*(1.05+.55*noise(vec2(tp*2.6+so,2.)));
 float sB=s+dot(cB,n);
 float e=abs(sB-off)-wl+(hB-.5)*.075+(hA-.5)*.060;
 float sheet=smoothstep(.006,-.006,e);
 float u=sat(abs(s-off)/max(wl,.01));
 float L2=uEmo>1?bodyL(c2)+(abs(hueOf(c2)-hueOf(c1))<.3?-.13:.03):L0-.10;
 float k2=uEmo>1?1.8:1.8;
 // long clear crystals standing across the sheet
 vec4 pr=grain(vec2((tp+bend*.4)*17.,(s-off)*6.)+so*2.+jf*.4);
 float cl=noise(vec2((s-off)*9.+so,tp*4.));
 float qL=L2+(pr.w-.5)*.24+gv*.6+(L-L0)*.20+smoothstep(.55,.82,cl)*.13-smoothstep(.45,.2,cl)*.07+smoothstep(.55,1.,u)*.09+((n3-.5)*.06+(n4-.5)*.05)*lod+edgeK*has*.06;
 float qK=k2*(1.-smoothstep(.20,1.1,u)*.55)*(1.-smoothstep(.55,.82,cl)*.3);
 float al=sheet*(uSize==0&&uEmo<2?.55:uSize==0?.90:.95)*(1.-.25*smoothstep(.6,1.,u)*step(.5,fract(hB*3.3)));
 qL+=smoothstep(.055,.008,pr.z)*.17*lod-smoothstep(.10,.055,pr.z)*smoothstep(.0,.055,pr.z)*.07*lod-smoothstep(.55,.9,noise(vec2(tp*23.,(s-off)*5.+so)))*.07;
 qL=mix(qL,mix(L2,L,.45),calm*.30);al*=1.-.15*calm;
 vec3 a=mix(calc(c1,L,K),calc(c2,qL,qK),al);
 // the walls of the sheet: a broken skin of fine white crystals
 float skin=smoothstep(.022,.004,abs(e+(hB-.5)*.02))*smoothstep(.35,.62,noise(vec2(tp*7.+so,sign(s-off)*2.)))*(uSize==0?.3:1.);
 a=mix(a,mix(calc(c1,.86,.45),calc(c2,.86,.45),.5),skin*(.40+.30*hB)*(1.-.8*calm));
 rough=mix(rough,.34+.14*pr.w,al);thinT=mix(thinT,1.3,al);trans=al;
 facet=mix(facet,fract(.18+.37*step(.5,pr.w)+pr.w*.05),step(.5,al));   // two cleavage sets: the sheet answers the lamp as one crystal
 h+=((pr.w-.5)*.0030-smoothstep(.06,.0,pr.z)*.0012)*al*lod;
 vec3 pale=calc(c1,min(L0+.20,.86),.9),cream=mix(calc(c1,.88,.45),vec3(.78,.72,.60),.2);
 // ── a few healed fractures and pits: large and small, gathered in places
 float fr=dot(p-C,vec2(cos(so*3.),sin(so*3.)))-.22+(noise(p*4.+so)-.5)*.22+(noise(p*19.+so)-.5)*.045;
 float crack=smoothstep(.0050,.0,abs(fr))*smoothstep(.45,.66,noise(p*2.3+so*7.))*(uSize==0?.4:.85)*lod;
 crack*=1.-calm;a=mix(a,cream,crack*.6);h-=crack*.0022;
 float pz=smoothstep(.56,.74,noise(p*2.4+so*4.));
 vec4 pv=voro(p*21.+so*5.+jg*.5);
 float prad=.05+.22*sq(pv.w);
 float pit=step(.975-.20*pz,pv.z)*smoothstep(prad,prad*.4,pv.x+(n3-.5)*.12)*lod*(1.-calm);
 h-=pit*(.006+.010*pv.w);a=mix(a,a*.42,pit*.85);rough=mix(rough,.9,pit);
 // ── broken open on a vug of dogtooth calcite
 float vug=0.,cry=0.;
 if(uData[1].w>.5){
  float R=max(uData[1].z,5./uPx);vec2 r=p-uData[1].xy;vec2 rr=vec2(dot(r,T)/1.30,dot(r,n)/.86);
  vec4 jag=grain(p*27.+so*9.+jf*.4);
  float ev=length(rr)-R+(noise(p*6.+so)-.5)*R*.55+(noise(p*15.+so)-.5)*R*.22+(tiny?0.:(jag.w-.5)*.028);
  ev=max(ev,.035-de+(noise(p*11.+so)-.5)*.03);
  vug=smoothstep(aa,-aa,ev);
  // a thick broken lip, grain by grain
  float lip=smoothstep(.004,-.004,ev-.035-fract(jag.w*5.3)*.065)*(1.-vug);
  vec3 lc=calc(c1,L0+.04+(fract(jag.w*7.7)-.4)*.32+(n3-.5)*.12,1.15);
  a=mix(a,lc,lip);
  h+=lip*((fract(jag.w*3.9)-.5)*.026+smoothstep(.0,.3,jag.z)*.012-.020*smoothstep(.045,0.,ev));
  facet=mix(facet,fract(jag.w*11.),step(.5,lip));rough=mix(rough,.36,lip);
  if(vug>0.){
   vec3 c3=uEmo>2?PRI(2):c2;
   float floorH=h-.030-.080*smoothstep(0.,.05,-ev);
   // drusy lining: the body's own stone, in small teeth
   vec4 dr=grain(p*30.+so+jf*.3);
   float hh=floorH+min(dr.z,.35)*.050+(dr.w-.5)*.018;
   vec3 col=calc(c1,L0-.20+(dr.w-.5)*.22+min(dr.z,.3)*.25+(n3-.5)*.10,1.6);
   float fc=fract(dr.w*13.),shade=0.,rg=.45;
   for(int i=3+uFrom;i<19;i++){if(i>=uDataN)break;vec4 X=uData[i];vec2 q=p-X.xy;vec2 ax=vec2(cos(X.z),sin(X.z));
    float Ln=max(X.w,4./uPx),cu=dot(q,ax),v=dot(q,vec2(-ax.y,ax.x));
    float fi=float(i),W=Ln*(.25+.05*h11(fi+so))*min(1.,(1.-sat(cu/Ln))*1.25)*(.8+.2*sat(cu/Ln*4.));
    if(cu<-.06||cu>Ln+.04||abs(v)>W+.05)continue;
    float rv=(h11(fi*3.+so)-.5)*.7*W,H0=W*.95+.004;
    float tipS=(Ln-cu)*.55,vk=v*(.55+.25*h11(fi*5.));
    float f[6];f[0]=(W-v)*1.9;f[1]=(W+v)*1.9;f[2]=H0-(v-rv)*.55;f[3]=H0+(v-rv)*.20;f[4]=tipS-vk;f[5]=tipS+vk*.8;
    float m=9.,m2=9.;int id=0;
    for(int j=uFrom;j<6;j++){if(f[j]<m){m2=m;m=f[j];id=j;}else m2=min(m2,f[j]);}
    m=min(m,(cu+.035)*1.5);
    float sm=min(min(W-abs(v-.012),cu+.03),Ln-cu);
    shade=max(shade,smoothstep(-.040,.002,sm));
    if(m<=0.)continue;
    float z=floorH+.022+m+cu*(.08+.42*h11(fi+9.));
    if(z>hh){hh=z;cry=1.;
     float tu=sat(cu/Ln+(n2-.5)*.14);
     float g3=greyness(c3);
     vec3 rootC=calc(c1,L0-.06,1.5),midC=calc(c1,min(L0+.14,.80),1.0);
     vec3 tipC=uEmo<2?calc(c1,.86,.55):calc(c3,clamp(bodyL(c3)+.09,.58,.76),2.2);
     if(g3>.5&&uEmo>1)tipC=vec3(.70,.70,.68);
     col=mix(rootC,midC,smoothstep(.05,.45,tu));
     col=mix(col,tipC,smoothstep(uEmo>2?.24:.45,uEmo>2?.55:.85,tu));
     col*=.80+.40*h11(fi*7.+float(id)*1.7);
     col*=1.+(n3-.5)*.14+(noise(vec2(cu*55.+fi,v*9.))-.5)*.16*lod;
     col=mix(col,rootC*.6,smoothstep(.62,.82,noise(p*24.+so+fi))*.40);      // inclusions
     col=mix(col,cream,smoothstep(.0055,.0,m2-m)*.45*lod*step(.008,m));     // the arris
     col*=mix(.55,1.,smoothstep(0.,.016,m));
     fc=fract(h11(fi*5.+float(id)*.61+so)*7.);rg=.20;shade=0.;}
   }
   col*=1.-.50*shade;
   col*=mix(1.,.55,smoothstep(R*.45,0.,-ev)*(1.-cry*.6)*sat(.5+dot(r/R,vec2(-.55,.83))));    // the overhang's own shade
   a=mix(a,col,vug);h=mix(h,hh,vug);rough=mix(rough,rg,vug);facet=mix(facet,fc,step(.5,vug));
   thinT=mix(thinT,cry>.5?.8:.2,vug);
  }
 }
 // in a list the dark cut needs a field that stays light, more so on black paper
 if(uPx<60.){vec3 la=toLab(a);float fl=uNight>.5?.60:.53;if(la.x<fl)a=mix(a,fromLab(vec3(fl,la.yz)),calm*(1.-vug));}
 // ── worn rim
 float wear=smoothstep(.050,.004,de+(noise(p*23.+so)-.5)*.05)*(1.-vug);
 a=mix(a,pale*(.82+.36*hB),wear*smoothstep(.50,.72,noise(p*9.+so*3.))*.6);
 h+=wear*(hB-.5)*.014*lod;rough=mix(rough,.8,wear*.6);
 // at list sizes the beds quieten under the sign
 vec3 base=calc(c1,L0,1.55);
 a=mix(a,base,(1.-smoothstep(48.,120.,uPx))*.55*(1.-smoothstep(.06,.20,signD(p)))*(1.-vug));
 // ── the sign: a deep narrow groove, steep walls, a flat floor, clean lips
 float W=grooveW(p),cd_=sat((W-glyphAt(p).x)/(W*.62));
 h-=W*1.5*cd_*(1.-vug);
 b.h=h;b.albedo=a;b.rough=rough;
 // m.x: light through the matter (thin rim, grain by grain) · m.y: the face's own orientation · m.z: + groove, - vug
 float rim=smoothstep(.105,.0,de+(hB-.5)*.05+(hA-.5)*.04);
 float thin=sat((rim*(.55+.9*hA)+sq(1.-sat(dome*1.3))*.35+.03)*thinT*(.75+.5*hB)+trans*.06);
 b.m=vec3(thin,facet,vug>0.?-vug*(cry>.5?1.:.45):calm);
}
uniform float uProbe;
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);
 if(uProbe>.5){float top=floor(b.h*256.+.5)/256.;o0=vec4(top,b.h-top,0.,0.);}}
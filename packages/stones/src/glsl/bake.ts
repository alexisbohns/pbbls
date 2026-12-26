/** The bake pass (matter) and the geometry pass (normals, occlusion) around a concept's `bake`. */

export const BAKE_HEAD = `
struct Bake{float h;vec3 m;vec3 albedo;float rough;};
`

export const BAKE_TAIL = `
void main(){vec2 p=vP;vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=PRI(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);o0=vec4(b.h,b.m);o1=vec4(max(b.albedo,0.),b.rough);}`

export const GEO_TAIL = `
uniform float uTexel;
float Hh(vec2 p){vec4 s=shapeAt(p);Bake b;b.h=0.;b.m=vec3(0);b.albedo=vec3(0);b.rough=.5;bake(p,s.r,sqrt(max(s.g,0.)),b);return b.h;}
float H(vec2 p){return texture(tRelief,p/2.3+.5).r;}
void main(){vec2 p=vP;float e=uTexel*.75;
 // The four probes stay in a loop: written out, the hot crack's program is too big to link on Mali phones.
 vec2 g=vec2(0);for(int k=0;k<4;k++){vec2 w=k<2?vec2(1,0):vec2(0,1);float q=(k&1)==0?1.:-1.;g+=w*q*Hh(p+w*q*e);}g/=2.*e;float gl=length(g);if(gl>12.)g*=12./gl;
 vec3 n=normalize(vec3(-g,1.));float h=H(p);
 float ao=0.,cav=0.;const float gold=2.399963;
 for(int i=0;i<40;i++){float f=float(i)+.5;float r=.006+.30*f*f/1600.;vec2 o=vec2(cos(f*gold),sin(f*gold))*r;float dh=H(p+o)-h;float k=max(0.,dh/(r+.012)-.05);ao+=k/(1.+k);cav+=clamp((dh+H(p-o)-h)/(r+.01),-1.,1.);}
 o0=vec4(n.xy,1.-sat(ao/40.*1.5),cav/40.);o1=vec4(0);}`

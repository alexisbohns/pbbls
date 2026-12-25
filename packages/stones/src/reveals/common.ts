/** GLSL every reveal may call: easing, the carving front, the stone before the tool. */

export const COMMON = `
float ss_(float a,float b,float x){float t=sat((x-a)/(b-a));return t*t*(3.-2.*t);}
float easeO(float t){t=sat(t);return 1.-pow(1.-t,3.);}
// distance to the glyph, continued outside its texture so a halo has no box
float glyphFar(vec2 p){if(uGlyph<.5)return 9.;vec2 h=vec2(uGs*.98),c=clamp(p,uGbox.xy-h,uGbox.xy+h);return glyphAt(c).x+length(p-c);}
// carved(k): 1 where the tool has already passed. tip: brightness of the point being cut.
vec2 carve(Surf s,float a){float W=uGw*3.2;if(s.g.x>W*1.3||uGlyph<.5)return vec2(1.,0.);float q=a*1.04-.02;return vec2(smoothstep(q+.012,q-.012,s.g.y),exp(-sq((s.g.y-q)/.022))*step(.001,a)*step(a,.999));}
vec3 staged(Surf s,float a,out float cv,out float tip){vec2 c=carve(s,a);cv=c.x;tip=c.y;if(c.x>.999)return base_light(s);
 gBlank=1.;Surf w=surf(s.p);vec3 u=base_light(w);gBlank=0.;if(c.x<.001)return u;return mix(u,base_light(s),c.x);}
vec3 hueL(float L,float C){return tone(PRI(0),L,C);}
`

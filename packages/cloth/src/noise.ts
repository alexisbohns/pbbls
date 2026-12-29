/**
 * The grain of the cloth and the sand: the boards' `hash`, `vn` and `fb`, in
 * GLSL. Whole numbers are mixed with `uint` arithmetic, so a browser and a phone
 * draw the same grain. `hash` takes whole numbers only.
 */
export const NOISE = `
float hash(vec2 p){uint h=uint(int(p.x))*374761393u+uint(int(p.y))*668265263u;h=(h^(h>>13))*1274126177u;return float(h^(h>>16))/4294967296.;}
float vn(vec2 p){vec2 i=floor(p),u=smoothstep(0.,1.,p-i);return mix(mix(hash(i),hash(i+vec2(1,0)),u.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),u.x),u.y);}
float fb(vec2 p){return .55*vn(p)+.3*vn(p*2.1+vec2(9,0))+.15*vn(p*4.3+vec2(0,5));}
`

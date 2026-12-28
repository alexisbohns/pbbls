#version 300 es
// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
precision highp float;precision highp int;precision highp sampler2D;
in vec2 vP;layout(location=0) out vec4 o0;
uniform sampler2D tRelief,tRight,tLeft,tUp,tDown;uniform vec4 uBake;uniform float uTexel;
float sat(float x){return clamp(x,0.,1.);}
float H(vec2 p){return texture(tRelief,p*uBake.xy+uBake.zw).r;}
void main(){vec2 p=vP;float e=uTexel*0.75;ivec2 at=ivec2(gl_FragCoord.xy);
 // The tops cancel first, so nothing of the small parts is lost.
 vec2 r=texelFetch(tRight,at,0).rg-texelFetch(tLeft,at,0).rg,u=texelFetch(tUp,at,0).rg-texelFetch(tDown,at,0).rg;
 vec2 g=vec2(r.x+r.y,u.x+u.y)/(2.*e);float gl=length(g);if(gl>12.)g*=12./gl;
 vec3 n=normalize(vec3(-g,1.));float h=H(p);
 float ao=0.,cav=0.;const float gold=2.399963;
 for(int i=0;i<40;i++){float f=float(i)+.5;float r=.006+.30*f*f/1600.;vec2 o=vec2(cos(f*gold),sin(f*gold))*r;float dh=H(p+o)-h;float k=max(0.,dh/(r+.012)-.05);ao+=k/(1.+k);cav+=clamp((dh+H(p-o)-h)/(r+.01),-1.,1.);}
 o0=vec4(n.xy,1.-sat(ao/40.*1.5),cav/40.);}
/**
 * The shared vertex shader, and the one that measures the distance to a drawing.
 * That distance is counted in widths of the tool, which change along a stroke; a
 * first width below 0 is a stroke's square entry. See `signSegments`.
 */

export const VERTEX = `#version 300 es
in vec2 a;out vec2 vP;uniform vec2 uExt,uCen;void main(){vP=a*uExt+uCen;gl_Position=vec4(a,0,1);}`

export const GLYPH_FRAGMENT = `#version 300 es
precision highp float;precision highp sampler2D;in vec2 vP;out vec4 o;uniform sampler2D tSeg,tPar;uniform int uN;
void main(){float m=1e9,t=0.;for(int i=0;i<700;i++){if(i>=uN)break;vec4 s=texelFetch(tSeg,ivec2(i,0),0);vec4 q=texelFetch(tPar,ivec2(i,0),0);vec2 v=s.zw-s.xy,w=vP-s.xy;float k=clamp(dot(w,v)/(dot(v,v)+1e-9),0.,1.);float d=length(w-k*v);if(q.z<0.){float b=-dot(w,v)/max(length(v),1e-6);if(b>0.)d=max(length(w+b*v/max(length(v),1e-6)),b*2.2);}d/=mix(abs(q.z),q.w,k);if(d<m){m=d;t=mix(q.x,q.y,k);}}o=vec4(m,t,0,1);}`

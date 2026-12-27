#version 300 es
// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
in vec2 a;out vec2 vP;uniform vec2 uExt,uCen;void main(){vP=a*uExt+uCen;gl_Position=vec4(a,0,1);}
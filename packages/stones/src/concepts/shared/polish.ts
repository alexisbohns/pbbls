/** GLSL shared by the two opals: the crazes under the skin and the gold leaf's seat. */

export const CRAZE = `
// cracks under the skin: one or two per stone, each starting at the rim and dying before the field
float crazeLine(vec2 p,float k){
 float a=h11(uSeed+31.+k*7.)*6.283;vec2 rad=vec2(cos(a),sin(a));
 vec2 q=p-rad*uHalf*.90;
 float b=a+3.1416+(h11(uSeed+32.+k*7.)-.5)*2.0;vec2 dir=vec2(cos(b),sin(b));
 float t=dot(q,dir),x=dot(q,vec2(-dir.y,dir.x));
 x+=(noise(p*7.+uSeed+k*5.)-.5)*.085+(noise(p*27.+uSeed+k*9.)-.5)*.022;
 float run=smoothstep(.34,.08,abs(t-.04));
 float w=max(.0042*run,uAA*.35);
 return (1.-smoothstep(w*.4,w+uAA*.6,abs(x)))*run;}
float crazeAt(vec2 p){if(uPx<90.)return 0.;
 float c=max(crazeLine(p,0.),crazeLine(p,1.)*.85);
 if(h11(uSeed+47.)>.45)c=max(c,crazeLine(p,2.)*.7);
 return c;}
`

export const SEAT = `
// the leaf lies under the surface: shaded where it meets its walls, deepest under the lamp-side one, rubbed through in places
vec3 seatLeaf(vec3 au,vec2 p,float u,float bed,float face,vec3 floor_,float sm,float tip){
 float big=1.-sm;
 au*=1.-big*(.00+.18*smoothstep(.50*bed,bed,u)+.27*smoothstep(.0,.8,face)*smoothstep(bed*.1,bed*.8,u));
 float chip=smoothstep(.67-.04*tip,.73-.04*tip,noise(p*17.+uSeed*7.)*.74+noise(p*71.+uSeed)*.26);
 float rub=smoothstep(.66,.86,noise(p*105.+uSeed*2.))*.22;
 return mix(au,floor_,sat(chip*.80+rub*.8)*big);}
// the arris of the cut: a dark break where the surface drops on the lamp side
void seatEdge(inout vec3 c,float u,float aa,float face,float sm){
 c*=1.-.55*exp(-sq((u-.94)/max(.11,aa)))*smoothstep(-.05,.70,face)*(1.-sm);}
`

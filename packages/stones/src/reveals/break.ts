/**
 * The break: a crack runs through the basalt, then its crust comes away in shards
 * and uncovers the coloured matter that was inside. Nothing is poured or mended.
 * Then the sign is cut like any other. The last frame is the stone at rest.
 */
import { mendedBasalt } from "../concepts/mended-basalt"
import type { StoneConcept } from "../types"
import { breathAt, puff } from "./common"
import type { RevealKind, StoneReveal } from "./types"
import { wrapReveal } from "./wrap"

/** The fracture restated outside the bake, with the basalt's own jitter, so the crack runs exactly where the matter is. */
const CRACK = `
vec2 gDir=vec2(1,0);
vec3 crkAt(vec2 p){float m=9.,t=0.,sd=1.;gDir=vec2(1,0);if(uData[16].x<=0.)return vec3(9.,0.,1.);
 vec2 q=p+((vec2(noise(p*13.+uSeed),noise(p*13.+uSeed+5.))-.5)*.040+(vec2(noise(p*37.),noise(p*37.+3.))-.5)*.014)*smoothstep(56.,66.,uPx);
 for(int i=0;i<11;i++){vec4 A=uData[26+i/2],B=uData[26+(i+1)/2];vec2 a=(i%2==0)?A.xy:A.zw,b=((i+1)%2==0)?B.xy:B.zw;
  vec2 v=b-a,w=q-a;float k=clamp(dot(w,v)/(dot(v,v)+1e-6),0.,1.);float d=length(w-v*k);if(d<m){m=d;t=(float(i)+k)/11.;sd=sign(v.x*w.y-v.y*w.x);gDir=(w-v*k)/max(d,1e-4);}}
 return vec3(m,t,sd);}
`

/** The bites on the rim belong to the broken stone: the bake before the tool has none, and the light loses them at the shock. */
const BROKEN = `
float brokenE(){
#ifdef BAKE
 return uBlank>.5?0.:1.;
#else
 return step(.186,uK);
#endif
}
`

const LIGHT = `
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);
 float tiny=1.-smoothstep(56.,66.,uPx),aa=uAA;
 bool line=uData[16].x>0.;
 vec2 n=uData[9].xy;vec3 fr=crkAt(s.p);vec2 dir=gDir;float stop=max(uData[16].z,.5),t=fr.y/stop;
 // ── the crack runs: a point of the fracture opens when the head has passed its own length along it
 float hd=sat((k-.160)/.032)*1.30;bool ran=line&&t+fr.x*.55+(noise(s.p*24.+uSeed)-.5)*.04<hd;
 // ── the break shows what was inside: the crust comes away in shards, from the crack outward, and the matter is already there
 float at=k-mix(.195,.235,sat(t));vec4 v=voro(s.p*9.+uSeed*5.);
 float reach=mix(-.10,.50,sat(at/.095)),far=(line?fr.x:abs(dot(s.p-uData[0].zw,n)))+(v.w-.5)*.17;
 bool opened=k>.335||(at>0.&&far<reach);
 // what is left of the crust stands above the matter and shades it
 float crust=k>.335?1.:mix(.42,1.,ss_(0.,.05,reach-far));
 float gz=uGlyph>.5?step(s.g.x,uGw*3.6):0.;
 float x=fr.x;
 // ── the stone at this point: whole, or broken (never both)
 Surf f=s;if(!opened){gBlank=1.;f=surf(s.p);gBlank=0.;}
 // ── the sign: cut by the tool, straight into its final texture
 vec2 cw=gz>.5?carve(s,uCut):vec2(0);
 gBlank=!opened||gz>.5?1.:0.;if(gz>.5){f=surf(s.p);}vec3 c=base_light(f);gBlank=0.;
 if(gz>.5)c=mix(c,base_light(s),max(cw.x*(1.-smoothstep(uGw*2.,uGw*3.6,s.g.x)),ss_(.80,.84,k)));
 if(opened&&gz<.5)c*=crust;
 vec3 L=keyDir();
 // ── the fresh break: a near-black core, a pale broken lip on the wall that faces the lamp
 if(ran&&!opened){
  float past=uSize==1?step(fr.y,uData[16].z-.004):1.;
  float tip=sat((hd-t)/.14);
  float gw=.012*(uSize==1?1.-.6*sq(t):1.)*tip*past;
  if(gw>.0008){
   float core=smoothstep(gw+aa,gw-aa,x);
   float lit=step(dot(dir,L.xy),0.);
   float lipW=mix(.010,2.4/uPx,tiny)*mix(sat(noise(s.p*13.+uSeed+7.)*3.2-1.1),1.,tiny)*(.5+1.1*noise(s.p*31.+uSeed));
   float lip=smoothstep(gw-aa,gw+aa,x)*smoothstep(gw+lipW+aa,gw+lipW-aa,x);
   vec3 pale=mix(vec3(.09,.083,.078),vec3(.34,.32,.30),noise(s.p*55.+uSeed+2.));
   pale=mix(pale,vec3(.46,.44,.41)*(1.-.3*uNight),tiny);
   c=mix(c,pale,lip*lit*.92);c*=1.-.55*lip*(1.-lit);
   c=mix(c,vec3(.0025,.0018,.0015),core);}}
 c=dusted(s,f,c,cw.x,cw.y,${breathAt(.82,.96)});
 return c;}`

/** A few angular crumbs of the same rock and one short puff; all gone before the still beat. */
const ABOVE = `vec4 chips(vec2 p,float d){vec4 o=base_above(p,d);float k=uK;if(k<.174||k>.335||uData[16].x<=0.)return o;
 vec2 A=uData[10].xy,B=uData[15].zw,u=uData[10].zw,n=uData[9].xy;
 vec3 col=vec3(0);float al=0.;
 // chips of the same basalt: irregular five-sided splinters, a fresh top face, broken bevels round it, each face
 // lit by its own slant, a dark thickness under them and a short shadow on the paper
 vec3 body=stoneHue(.43,.72,.3),L=keyDir();
 for(int i=0;i<10;i++){if(uSize==1&&(i>7||(i>2&&i<6)))continue;float fi=float(i);
  // each leaves as its own piece of crust gives way, and is gone in half a second
  float t=(k-(i<6?.178+.004*mod(fi,3.):.212+.016*(fi-6.)))/.048;if(t<=0.||t>=1.)continue;float ft=1.-(1.-t)*(1.-t);
  vec3 r=h33(vec3(fi*3.1+1.,uSeed*.37,7.));
  bool atB=uSize==2&&i>2;vec2 E=atB?B:A;vec2 out_=atB?u:-u;
  // the shards of the crust itself, thrown from along the crack to either side
  if(i>5){E=uData[21+i].xy;out_=n*(i%2==0?1.:-1.);}
  vec2 c=E+out_*(.020+(.040+(i>5?.26:.090)*(.4+r.x))*ft)+vec2(-out_.y,out_.x)*((mod(fi,3.)-1.)*(.026+.056*ft)+(r.y-.5)*.02)+vec2(0.,-.06*t*t*(.4+r.z));
  float sz=(.030+.030*r.z*r.z)*(mod(fi,3.)==0.?1.15:.82)*(i>5?1.25:1.)*(1.-smoothstep(.72,1.,t));
  if(sz<.002||length(p-c)>sz*1.9)continue;
  float an=r.y*6.28+ft*(r.x-.5)*4.;
  vec2 v=(rot(an)*(p-c))*vec2(.82,1.18)+(vec2(noise(p*48.+fi*7.),noise(p*48.+fi*7.+3.))-.5)*sz*.30;
  float e=-9.,eT=-9.;vec2 ed=vec2(1,0);vec2 vt=v+vec2(-.008,.011)*(sz/.04);
  for(int j=0;j<5;j++){float fj=float(j);float g=fj*1.2566+(h11(fi*13.+fj*3.7+uSeed)-.5)*.9;vec2 m=vec2(cos(g),sin(g));
   float rad=sz*(.40+.38*h11(fi*5.+fj*11.+uSeed));float q=dot(v,m)-rad;if(q>e){e=q;ed=m;}eT=max(eT,dot(vt,m)-rad);}
  float es=smoothstep(.010,-.006,length(p-c-vec2(.014,-.022))-sz*.62)*.30;col=col*(1.-es)+vec3(.02,.016,.014)*es;al=al*(1.-es)+es;
  float side=smoothstep(uAA,-uAA,eT);col=col*(1.-side)+body*.10*side;al=al*(1.-side)+side;
  float a=smoothstep(uAA,-uAA,e);
  float bev=smoothstep(-sz*.24-uAA,-sz*.24+uAA,e);
  vec2 wd=rot(-an)*ed;
  vec3 nn=normalize(mix(vec3((r.xy-.5)*.7,.75),vec3(wd*1.1,.45),bev));
  float nl=sat(dot(nn,L));
  vec3 cc=body*(i>5?1.7:1.)*(.10+1.5*nl*nl)*(.55+.9*noise(p*95.+fi*3.))*(1.-.35*smoothstep(.62,.80,noise(p*52.+fi*9.)));
  cc+=body*2.2*smoothstep(.76,.90,noise(p*130.+fi))*nl;
  col=col*(1.-a)+cc*a;al=al*(1.-a)+a;}
 float td=sat((k-.182)/.085);
 if(td>0.&&td<1.){float dd=length(p-A-(-u)*.05*td);if(uSize==2)dd=min(dd,length(p-B-u*.05*td));
  float cl=fbm(p*17.+uSeed,3);float du=exp(-dd/(.035+.07*sqrt(td)))*smoothstep(.38,.68,cl)*(1.-td)*(1.-td)*.75;
  vec3 dc=mix(vec3(.30,.27,.23),vec3(.45,.43,.40),uNight*.3);col=col*(1.-du)+dc*du;al=al*(1.-du)+du;}
 if(al<=0.)return o;
 vec3 e=enc(col/al);return vec4(o.rgb*(1.-al)+e*al,o.a*(1.-al)+al);}`

/** A patch of the basalt's GLSL; fails loudly if the stone's source has moved. */
function swap(source: string, from: string, to: string): string {
  if (!source.includes(from)) throw new Error(`stones: the break, basalt changed, missing ${from}`)
  return source.split(from).join(to)
}

/** The basalt, able to show itself whole before the tool. Only stones of two emotions break, so theirs is the only matter hidden. */
function breakable(concept: StoneConcept): StoneConcept {
  let edge = concept.shaders.edge ?? ""
  edge = swap(edge, "bite(p,uData[10].xy,uData[10].zw,uData[16].x)", "bite(p,uData[10].xy,uData[10].zw,uData[16].x)+(1.-brokenE())*.3")
  edge = swap(edge, "bite(p,uData[15].zw,-uData[10].zw,uData[16].y)", "bite(p,uData[15].zw,-uData[10].zw,uData[16].y)+(1.-brokenE())*.3")
  let bake = swap(concept.shaders.bake, "if(uEmo<2){", "if(uBlank>.5){}else if(uEmo<2){")
  bake = swap(bake, "if(uEmo>2){", "if(uEmo>2&&uBlank<.5){")
  return { ...concept, shaders: { ...concept.shaders, edge: BROKEN + edge, bake } }
}

const kind: RevealKind = {
  id: "break",
  shader: "break",
  ownBake: true,
  course: {
    before: [
      [0.16, 0.9],
      [0.195, 0.5],
      [0.335, 1.8],
      [0.66, 0.9],
    ],
    cut: [0.66, 0.8],
    after: [
      [0.96, 1.7],
      [1, 0.6],
    ],
    shocks: [0.18],
  },
  shaders: { light: CRACK + LIGHT, above: ABOVE + "\n" + puff(0.82, 0.96).replace("base_above(p,d)", "chips(p,d)") },
}

export function breaking(): StoneReveal {
  return wrapReveal(breakable(mendedBasalt), kind)
}

/**
 * The starry opal building itself, one layer at a time: `uStage` runs from 0 to
 * 7, continuous. Nothing moves between two stages, the next layer only arrives
 * by strength, and at 7 it is the starry opal. Only the light and the shadow
 * read the stage, so changing it never bakes again.
 *
 * Built from the starry opal's own source (atelier `r10-opale-etapes.js`): a
 * line it patches that disappears there makes this module throw.
 */
import type { StoneConcept } from "../types"
import { starryOpal } from "./starry-opal"

/** The eight stages, in order: `uStage` is the index. */
export const STARRY_OPAL_STAGES: ReadonlyArray<{ id: string; label: string; sentence: string }> = [
  { id: "outline", label: "Outline", sentence: "The shape of the stone. It tells how the moment was." },
  { id: "dome", label: "Dome", sentence: "It rises into a round pebble you could hold." },
  { id: "body", label: "Body", sentence: "The stone takes the colour of what you felt, with soft clouds inside." },
  { id: "fire", label: "Fire", sentence: "Little flames of colour wake up inside." },
  { id: "star", label: "Star", sentence: "A star with six arms shines near the top." },
  { id: "glitter", label: "Glitter", sentence: "Tiny flakes are caught inside, and they sparkle." },
  { id: "engraving", label: "Engraving", sentence: "Your sign is carved into the stone and lined with gold." },
  { id: "polish", label: "Polish", sentence: "Last, a soft shine and a few small marks of its own." },
]

/** One patch of the opal's GLSL; fails loudly if the stone's source has moved. */
function patch(source: string, from: string, to: string): string {
  if (source.split(from).length !== 2) throw new Error(`stones: staged opal, starry opal changed, anchor ${from}`)
  return source.replace(from, () => to)
}

const CLAY = `
// unfired clay: a fine grain that casts its own small shadows, a few specks, no shine at all
float clayH(vec2 p){return noise(p*46.+uSeed)*.62+noise(p*97.+uSeed*2.)*.38;}
vec2 clayBump(vec2 p){float e=max(.006,uAA*1.6);float h=clayH(p);return vec2(clayH(p+vec2(e,0.))-h,clayH(p+vec2(0.,e))-h)/e;}
vec3 clayNormal(Surf s,float amt){
 float fine=smoothstep(40.,150.,uPx);
 vec2 g=clayBump(s.p)*.0038*amt*fine;
 // a few broad, very shallow marks of the hand
 vec2 w=vec2(noise(s.p*3.1+uSeed+4.),noise(s.p*3.1+uSeed+11.))-.5;
 return normalize(vec3(s.n.xy*1.22-g+w*.10*amt,s.n.z));}
float claySpeck(vec2 p){vec2 g=p*31.+uSeed*1.3,i=floor(g),f=fract(g)-.5-(h22(i+9.)-.5)*.6;float hh=h21(i*1.9+uSeed);
 return step(.86,hh)*smoothstep(.07+.10*fract(hh*41.),.02,length(f))*smoothstep(60.,150.,uPx);}
// daylight on a matte form: 1 on a face turned to us
float dayForm(vec3 N,float ao){vec3 L=keyDir();float nl=dot(N,L);
 float dif=sq(sat((nl+.30)/1.30));                                   // soft terminator
 float sky=.5+.5*N.y;float bounce=sat(-N.y)*sat(1.-N.z)*.9;          // the paper throws a little light back under
 return (dif*1.30+(.20+.14*sky)*ao+bounce*.16);}
vec3 clayColour(Surf s,float lit){
 vec2 p=s.p;float big=smoothstep(40.,150.,uPx);
 vec3 base=vec3(.530,.372,.262);
 base*=1.+(fbm(p*2.4+uSeed*5.,3)-.5)*.20;                            // the body of the clay is never one tone
 base*=1.+(noise(p*74.+uSeed)-.5)*.17*big+(noise(p*150.+uSeed+7.)-.5)*.10*big;
 float sp=claySpeck(p);base=mix(base,base*.45,sp*.85);
 base+=vec3(.10,.085,.06)*smoothstep(.76,.90,noise(p*41.+uSeed*9.))*.7*big;
 vec3 Nf=normalize(vec3(-clayBump(p)*.0030*smoothstep(40.,150.,uPx),1.));
 float flatF=dayForm(Nf,1.)/dayForm(vec3(0.,0.,1.),1.);
 vec3 flat_=base*.93*mix(1.,flatF,.8);
 vec3 N=clayNormal(s,1.);
 float f=dayForm(N,mix(1.,s.ao,.8));
 vec3 form=base*f*vec3(1.02,1.,.965)*.95;
 form=mix(form,form*vec3(.90,.93,1.04),sat(1.-f));                   // shade cools a little
 return mix(flat_,form,lit)*mix(1.,.80,uNight);}
// before the polish the stone is matte: daylight models its form and a fine grain covers it
vec3 unpolished(vec3 c,Surf s,float kF){
 vec3 N=clayNormal(s,.65);
 float f=dayForm(N,mix(1.,s.ao,.7))/dayForm(vec3(0.,0.,1.),1.);
 // the body is all form; once it has its own fire the daylight counts for less
 float amt=mix(.92,.56,kF);
 float lift=max(f-1.,0.);f=pow(min(f,1.),mix(1.55,1.,kF))+lift*mix(.85,.45,kF);
 float big=smoothstep(40.,150.,uPx);
 vec3 m=c*mix(1.,f,amt)*mix(1.06,1.,kF);
 m=mix(m,vec3(lum(m)),.26*kF);
 m*=1.+(noise(s.p*88.+uSeed*3.)-.5)*.15*big;
 return m+vec3(.012,.012,.011)*(1.+2.2*kF)*(1.-.7*uNight);}
`

let light = starryOpal.shaders.light ?? ""
light=patch(light,'vec3 light(Surf s){',`vec3 light(Surf s){
 float kD=sat(uStage),kB=sat(uStage-1.),kF=sat(uStage-2.),kS=sat(uStage-3.),kG=sat(uStage-4.),kE=sat(uStage-5.),kP=sat(uStage-6.);`)
// the calm field under the sign arrives with the sign
light=patch(light,'calm*uGlyph);\n float h1','calm*uGlyph*kE);\n quiet=mix(1.,quiet,kE);\n float h1')
// the fire
light=patch(light,' // asleep: a deep ember of its colour;',' vec3 cBody=c;\n // asleep: a deep ember of its colour;')
light=patch(light,' // grains still asleep:',' c=mix(cBody,c,kF);\n // grains still asleep:')
light=patch(light,'(1.-sat(I*1.5))*(1.-sm)','(1.-sat(I*1.5*kF))*(1.-sm)*mix(.55,1.,kF)')
light=patch(light,'smoothstep(.24,.05,length(f))*.6*quiet;}','smoothstep(.24,.05,length(f))*.6*quiet*kG;}')
light=patch(light,'*a2*.16*quiet;}','*a2*.16*quiet*kF;}')
light=patch(light,'*.22*(1.-.5*I);','*.22*(1.-.5*I*kF);')
// the star
light=patch(light,' {vec3 S=starLight(',' vec3 cNoStar=c;\n {vec3 S=starLight(')
light=patch(light,'*ht*(.16+.34*fib);}','*ht*(.16+.34*fib);}\n c=mix(cNoStar,c,kS);\n vec3 cNoGlitter=c;')
// the glitter: it lies everywhere until the sign is cut
light=patch(light,'float free_=smoothstep(uGw*1.5,uGw*2.8,s.g.x)*smoothstep(.015,.07,s.d);','float free_=mix(1.,smoothstep(uGw*1.5,uGw*2.8,s.g.x),kE)*smoothstep(.015,.07,s.d);')
light=patch(light,' gildCut(c,s);\n skin(c,s);',` // matte, the flakes are all there is to flash, so they are given more; the polish hands that back to the finished stone
 c=mix(cNoGlitter,c,kG*(1.+.9*(1.-kP)));
 {vec3 cut=c;gildCut(cut,s);c=mix(c,cut,kE);}
 c=mix(c,unpolished(c,s,kF),1.-kP);
 {vec3 pol=c;skin(pol,s);c=mix(c,pol,kP);}`)
light=patch(light,'*.50*mix(1.,.5,uNight);','*.50*mix(1.,.5,uNight)*kP;')
light=patch(light,'smoothstep(-.2,-.9,Rl.y)*.30;','smoothstep(-.2,-.9,Rl.y)*.30*kP;')
light=patch(light,'*.35*smoothstep(.55,.78,noise(p*13.+uSeed));','*.35*smoothstep(.55,.78,noise(p*13.+uSeed))*kP;')
light=patch(light,' girdle(c,s);\n return c;}',` {vec3 worn=c;girdle(worn,s);c=mix(c,worn,kP);}
 if(kB<1.)c=mix(clayColour(s,kD),c,kB);
 return c;}`)

// the shadow: a thin flat piece, then a dome in daylight, then the opal's coloured light on the paper
const ground =
  patch(starryOpal.shaders.ground ?? "",'vec4 ground(vec2 p,float d){','vec4 groundOpal(vec2 p,float d){')+`
vec4 clayShadow(vec2 p,float height,float soft){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.5)*height;
 float con=smoothstep(-.030,.012,inside(p-off*.16));
 float cast_=smoothstep(-.02-soft,.02+soft,inside(p-off*.85));
 float far=smoothstep(-.05-soft*2.2,.05+soft*2.2,inside(p-off*1.55));
 float a=sat(cast_*.20+con*.42+far*.10*step(.05,height))*mix(1.,1.6,uNight);
 vec3 tint=mix(vec3(.050,.032,.018),vec3(0),uNight);
 return vec4(tint*a,a)*.6;}
vec4 ground(vec2 p,float d){
 float kD=sat(uStage),kB=sat(uStage-1.);
 if(kB>=1.)return groundOpal(p,d);
 vec4 g=mix(clayShadow(p,.0325,.012),clayShadow(p,.10,.050),kD);
 return mix(g,groundOpal(p,d),kB);}`

export const starryOpalStages: StoneConcept = {
  ...starryOpal,
  id: "starry-opal-stages",
  // The same matter: it shares the starry opal's bake.
  bakeAs: starryOpal.id,
  uniforms: { ...starryOpal.uniforms, uStage: 7 },
  lightUniforms: ["uStage"],
  shaders: { ...starryOpal.shaders, light: CLAY + light, ground },
}

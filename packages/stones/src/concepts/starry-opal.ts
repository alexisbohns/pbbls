/**
 * Starry opal, for a good moment with only bright feelings. A harlequin mosaic
 * of fire that never slides, a six-rayed star made only of light at the three
 * sizes, glitter whose flakes each flash at their own angle, and a gilded cut.
 */
import { shapeField } from "../fields"
import type { GlyphPlacementOptions, Intensity, LayoutInput, StoneConcept } from "../types"
import { CUT_COMMON, GROUND, leafCutData } from "./shared/leaf-cut"
import { CRAZE, SEAT } from "./shared/polish"

/** The sign sits low on this stone, to leave the star its sky. */
const LOW: Record<Intensity, { margin: number; max: number; y: number }> = {
  small: { margin: 0.13, max: 0.4, y: -0.19 },
  medium: { margin: 0.15, max: 0.42, y: -0.24 },
  large: { margin: 0.17, max: 0.44, y: -0.27 },
}

function glyphFor(input: LayoutInput): GlyphPlacementOptions {
  const { centre } = shapeField(input.size, input.polarity)
  const low = LOW[input.size]
  return { margin: low.margin, max: low.max, zone: { c: [centre[0], centre[1] + low.y] } }
}

const COLOURS = `
// a colour of the fire: the body's hue turned by 'turn' radians, at full spectral saturation
vec3 fireOf(vec3 base,float turn,float L){vec3 k=toLab(base);float a=atan(k.z,k.y)+turn;float C=.19;
 if(greyness()>.5){a=turn>2.?1.25:-1.9+turn*1.6;C=turn>2.?.12:.055;}
 return fromLab(vec3(L,C*cos(a),C*sin(a)));}
vec3 fireHue(float turn,float L){return fireOf(PRI(0),turn,L);}
`

const EDGE = `float edgeOf(vec2 p,float d){
 float a=noise(p*2.7+uSeed*1.9),b=noise(p*8.5+uSeed),f=noise(p*31.+uSeed*2.);
 return d-(smoothstep(.34,.74,a)*.017+smoothstep(.70,.88,b)*.005+f*.0015)*mix(.45,1.,smoothstep(40.,110.,uPx));}`

const BAKE = `void bake(vec2 p,float d,float dome,inout Bake b){
 b.h=.48*pow(sat(dome),.92);
 float grey=greyness(),warm=warmness(),sm=0.;   // one face: the small stone has the large stone's grains
 float a0=-.6+(h11(uSeed)-.5)*.6;vec2 q=p/uHalf;
 vec2 wp=p+(vec2(fbm(p*2.1+uSeed,3),fbm(p*2.1+uSeed+7.,3))-.5)*.55;
 // harlequin mosaic: angular patches, leaning the way the silica settled
 float sc=sm>.5?2.3:(uSize==0?5.2:(uSize==1?3.9:3.3));
 vec4 v=voro(rot(a0)*wp*vec2(1.,1.35)*sc+uSeed);
 vec2 dir=vec2(cos(a0),sin(a0));vec2 w=q+(vec2(fbm(p*2.6+uSeed,3),fbm(p*2.6+uSeed+9.,3))-.5)*.8;
 float area;
 if(uSize==0)area=smoothstep(.98,.55,length((w-vec2(.38,-.44))*vec2(1.,1.15)));
 else if(uSize==1)area=smoothstep(-.14,.18,dot(w,vec2(.55,-.83))+.24);
 else area=1.;
 // patches are separated by seams of common opal: the dark that makes the fire a fire
 float brk=noise(p*11.+uSeed*3.);
 float edge=smoothstep(-.06,.20+(brk-.5)*.34,v.y);
 float fl=area*edge*smoothstep(.02,.45,fbm(p*3.3+v.zw*7.,3)-.14+(sm>.5?.3:0.));
 // inside a patch: a silky grain of fine parallel leaves
 float an=v.z*6.283;vec2 u=rot(an)*wp;
 float rip=noise(vec2(u.x*62.+noise(u*4.)*1.3,u.y*7.)+v.zw*31.);
 float lobe=noise(wp*9.+v.zw*9.);
 float tex=sat(.52+(rip-.5)*.85*(1.-sm)+(lobe-.5)*1.1);
 // the body: deep, clouded, darkest under the lamp
 float cl=fbm(p*1.8+uSeed*2.,4);
 vec3 deep=tone(PRI(0),.44,1.6),mid=tone(PRI(0),.65,1.65);
 if(warm>.3){deep=mix(deep,vec3(.92,.385,.000),warm);mid=mix(mid,vec3(1.12,.665,.008),warm);}
 if(grey>.5){deep=vec3(.012,.014,.021);mid=vec3(.075,.080,.095);}
 vec3 c=mix(deep,mid,smoothstep(.34,.70,cl+(.22-.10*warm)*dot(q,vec2(.5,-.7))+.06*warm));
 c*=mix(.56+.30*warm,1.,smoothstep(0.,.55,dome));
 // the whole-face stone sets its flames in a slightly deeper honey
 if(uSize==2)c*=mix(vec3(1.),vec3(.88,.76,.70),warmness()*(1.-sm));
 // how the gel set: faint growth bands and the fine dark joint round each grain of fire
 vec2 gd=rot(a0+.9)*wp;
 float band=noise(vec2(gd.x*2.2,gd.y*15.+fbm(gd*3.,3)*5.)+uSeed);
 c*=1.+(band-.5)*.30*(1.-sm);
 c*=1.-(uSize==2?.38:.24)*(1.-smoothstep(.0,.085,v.y))*area*smoothstep(.30,.62,noise(p*9.+uSeed+4.))*(1.-sm);
 fl*=mix(.30,1.,smoothstep(.34,.56,fbm(p*2.2+uSeed*5.+3.,3)+(uSize==0?.10:.04)));
 b.albedo=c;b.rough=.05;
 // the patch's number is stored on 1/2048 steps, so every GPU reads back the one it wrote
 b.m=vec3(floor(v.z*2048.)/2048.,fl,tex);}`

const SKIN = SEAT + `// a fixed cool lamp direction for what must not travel
float farWall(Surf s){vec2 q=s.p/uHalf;return sat(.5-dot(q,normalize(vec2(-.52,.66)))*.75)*smoothstep(0.,.45,s.dome)*(1.-.35*smoothstep(.55,1.,s.dome));}
void skin(inout vec3 c,Surf s){
 vec2 p=s.p;vec3 N=s.n;float big=smoothstep(60.,150.,uPx);
 float free_=smoothstep(uGw*1.2,uGw*2.4,s.g.x);
 // a crack is under the polish: a dark side, and a faint light of the body's own colour when it catches
 float rimOnly=free_*big*smoothstep(.80,.30,s.dome);
 float c0=crazeAt(p),c1=crazeAt(p+vec2(-.62,.78)*.007);
 float cz=c0*rimOnly;
 float own=pow(sat(.5+.5*cos(uSeed*2.3+dot(uTilt,vec2(2.8,-2.1)))),3.);
 c*=1.-cz*.46;
 c+=tone(PRI(0),.70,1.3)*max(c1-c0,0.)*rimOnly*(.16+.34*own);
 // pits left by the polish
 vec2 g=p*19.+uSeed;vec2 i=floor(g),f=fract(g)-.5-(h22(i+3.)-.5)*.6;float hh=h21(i*1.3+uSeed);
 float pit=step(.925,hh)*smoothstep(.08+.11*fract(hh*37.),.03,length(f))*big*free_;
 c*=1.-pit*.52;
 c+=vec3(.95,.97,1.)*pit*smoothstep(.02,.10,length(f-vec2(.05,-.05)))*(.02+.18*pow(sat(.5+.5*cos(hh*190.+dot(uTilt,vec2(3.,2.)))),3.));
 // the lamp on the polish: one small crisp image, broken up by the wear
 vec2 wear=(vec2(noise(p*31.+uSeed),noise(p*31.+uSeed+5.))-.5)*.012*big+(vec2(noise(p*11.+uSeed),noise(p*11.+uSeed+8.))-.5)*.016*big;
 vec3 Nw=normalize(N+vec3(wear,0.));vec3 R=reflect(-s.v,Nw);
 // the lamp jitters from stone to stone, so a list never repeats the same spot
 vec3 K=normalize(vec3(-.58+(h11(uSeed+11.)-.5)*.40,.70+(h11(uSeed+12.)-.5)*.30,.42));float k=max(dot(R,K),0.);
 // one slim reflection lying along the dome, broken by two old scratches into three unequal pieces
 vec2 rad=normalize(K.xy),dK=R.xy-K.xy;
 float du=dot(dK,vec2(-rad.y,rad.x)),dv=dot(dK,rad);
 du+=(noise(p*23.+uSeed)-.5)*.010*big;dv+=(noise(p*47.+uSeed+3.)-.5)*.012*big+du*du*1.6;
 float lu=.105+1.4/uPx,lv=.030+1.5/uPx;
 float sh=sq(du/lu)+sq(dv/lv);
 float b1=-.030+(h11(uSeed+13.)-.5)*.024,b2=.047+(h11(uSeed+14.)-.5)*.020,gw=.0045+1.0/uPx*.5;
 float slant=du+dv*(h11(uSeed+15.)-.5)*1.8;
 float gaps=mix(1.,smoothstep(gw*.6,gw*1.5,abs(slant-b1))*smoothstep(gw*.4,gw*1.1,abs(slant-b2)),big);
 float part=slant<b1?.78:(slant<b2?1.:.64);
 float peel=mix(1.,.80+.34*smoothstep(.25,.75,noise(p*70.+uSeed)),big);
 float scr=smoothstep(.55,.75,noise(vec2(dot(p,vec2(.8,.6))*9.,dot(p,vec2(-.6,.8))*95.)+uSeed));
 float core=(.82+.18*cos(dot(uTilt,vec2(2.2,1.6))))*smoothstep(1.25,.60,sh)*gaps*mix(1.,part,big)*peel*(1.-.30*scr*big)*(1.-.7*pit)*step(0.,dot(R,K)-.9);
 float cutFree=smoothstep(uGw*1.2,uGw*2.2,s.g.x);
 vec3 hi=mix(vec3(1.,.975,.93),tone(PRI(0),.82,1.5),.25);
 c=mix(c,hi,sat(core*.90)*mix(.5,1.,cutFree));
 c+=hi*(pow(k,900.)*.10*(.4+1.2*noise(p*55.+uSeed))+pow(k,240.)*.03*(.5+noise(p*60.)))*mix(.5,1.,cutFree);
}
// two places where handling has taken the polish off: matt, a little pale, finely scratched
float dullZone(vec2 p,float a,vec2 r){vec2 rad=vec2(cos(a),sin(a));vec2 q=p-rad*uHalf*.80;
 vec2 e=vec2(dot(q,vec2(-rad.y,rad.x)),dot(q,rad))/r;
 e+=(vec2(noise(p*7.+uSeed+a),noise(p*7.+uSeed+9.))-.5)*1.1+(noise(p*24.+uSeed)-.5)*.45;
 return smoothstep(1.15,.35,length(e));}
void dull(inout vec3 c,Surf s){
 float big=smoothstep(90.,190.,uPx);if(big<=0.)return;
 vec2 p=s.p;float a=4.0+(h11(uSeed+61.)-.5)*1.1;
 float z=max(dullZone(p,a,vec2(.36,.17)),.75*dullZone(p,.35+(h11(uSeed+62.)-.5)*.9,vec2(.24,.13)));
 z*=big*smoothstep(uGw*1.4,uGw*2.8,s.g.x);
 float grain=noise(p*120.+uSeed);
 vec3 matt=mix(c,vec3(lum(c)),.20)*.90+vec3(.018,.020,.023);
 c=mix(c,matt*(.82+.36*grain),z*mix(.62,.26,warmness()));
 vec2 bend=p+vec2(noise(p*5.+uSeed),noise(p*5.+uSeed+2.))*.16;
 float sc=smoothstep(.74,.86,noise(vec2(dot(bend,vec2(.87,.49))*9.,dot(bend,vec2(-.49,.87))*105.)+uSeed+3.));
 c+=vec3(.055,.060,.068)*(1.-.6*warmness())*sc*z*(.4+.6*grain);
}
// the girdle is not flawless: small nicks catch or lose the light
void girdle(inout vec3 c,Surf s){
 dull(c,s);
 float band=smoothstep(.040,.006,s.d)*smoothstep(60.,140.,uPx);
 float n=noise(s.p*27.+uSeed*3.);
 c*=1.-band*smoothstep(.66,.84,n)*.26;
 c+=vec3(.85,.88,.95)*band*smoothstep(.28,.16,n)*(.02+.05*sat(.5+.5*cos(h21(floor(s.p*14.))*60.+dot(uTilt,vec2(3.,2.)))));
}
`

const GILD = `
float endDist(vec2 p){float m=9.;for(int i=1+uFrom;i<32;i++){if(i>=uDataN)break;m=min(m,min(length(p-uData[i].xy),length(p-uData[i].zw)));}return m;}
void gildCut(inout vec3 c,Surf s){
 if(uGlyph<.5||s.g.x>uGw*3.4)return;
 float sm=smallness();vec2 p=s.p;vec3 L=keyDir();vec2 Ld=normalize(L.xy);
 // the hand: width swells and thins along the stroke, ends run out to a point
 float w=uGw*(1.50-.22*uData[0].x)*(1.+.30*(swell(p,vec2(s.g.y*26.,uSeed*.37))-.5))*mix(mix(.66,.42,sm),1.,smoothstep(0.,.13,endDist(p)));
 w=mix(w,uGw*1.16,sm);
 float tip=1.-smoothstep(.02,.15,endDist(p));   // short shapes: the groove stays open, the leaf draws in
 float u=s.g.x/w,aa=uAA/w*1.1;
 float face=wallFace(p,s.g.x,Ld);                     // +1: the wall next to the lamp, -1: the far wall
 float cut=smoothstep(1.+aa,1.-aa,u);
 // the stone around: a soft dark bevel so the drawing holds on the busiest fire or star
 c*=1.-mix(.68,.50,sm)*smoothstep(mix(2.9,2.1,sm),1.,max(softDist(p,s.g.x)/w,min(u,1.)))*mix(1.,smoothstep(uGw*3.4,uGw*2.,s.g.x),closeUp())*(1.-cut)*mix(.6+.4*face,1.,sm);
 // walls of the cut, in the stone's own body
 vec3 body=tone(PRI(0),.26,1.2);
 vec3 dark=body*.05+c*.08;
 vec3 lit=mix(c*1.12,tone(PRI(0),.64,1.1),.14)*(.62+.62*noise(p*26.+uSeed*4.));
 vec3 wall=mix(dark,lit,smoothstep(-.10,-.85,face));
 wall*=.84+.32*noise(p*70.+uSeed);
 // the leaf
 // up close the leaf's edge is cut clean: the waver that looks alive on a page reads as torn
 float bedW=mix(.43-.09*tip+(noise(p*46.+uSeed)-.5)*.16*(1.-.85*closeUp()),.52,sm);
 float leaf=noise(p*11.+uSeed*2.),crumple=noise(p*48.+uSeed);
 float sweep=exp(-sq((dot(p,vec2(.80,.60))+.05)/.30));
 // the leaf is crumpled: each crease has its own angle, and lights or dims where it lies
 float hk=h21(floor(rot(.7)*p*11.)+uSeed)*6.283;
 float flk=cos(hk+dot(uTilt,vec2(3.0,2.2)))-cos(hk);
 float m=sat(.52+.42*(leaf-.5)+.30*(crumple-.5)+.55*sweep+.34*flk-.12-.22*face*smoothstep(.2,.6,u));
 vec3 au=mix(vec3(.17,.082,.010),vec3(.78,.47,.085),smoothstep(.06,.55,m));
 au=mix(au,vec3(1.,.83,.40),smoothstep(.55,.96,m));
 au=mix(au,vec3(1.,.96,.78),smoothstep(.90,1.0,sweep)*smoothstep(.55,.75,crumple));
 // shadow of the near wall, thrown across the bed
 float sh=smoothstep(.26,.74,glyphAt(p+Ld*w*.42).x/w);
 au*=1.-mix(.84,.80,sm)*sh*sat(face*1.5+.6);
 au*=1.-.45*(1.-sm)*smoothstep(.25,bedW,u)*smoothstep(-.3,.6,face);
 // wear: the leaf has lifted in a few places and shows the dark of the cut
 float worn=smoothstep(.79,.87,noise(p*17.+uSeed*5.))*(1.-sm);
 au=mix(au,mix(body,vec3(.20,.10,.012),.6),worn*.65);
 au=mix(au,uPx<70.?vec3(.74,.43,.060)*(.90+.25*sweep):vec3(1.,.88,.50)*(.95+.15*sweep),sm*.35);
 au*=mix(1.,.94,uNight);
 au=seatLeaf(au,p,u,bedW,face,body*.30+vec3(.020,.010,.001),sm,tip);
 wall+=tone(PRI(0),.50,1.1)*.16*smoothstep(-.15,-.80,face)*(1.-sm);
 // up close the far wall is a face of its own, pale in the light, and the hairline is its top edge
 vec3 faceLit=tone(PRI(0),.76,.85)*(.84+.30*noise(p*40.+uSeed*4.));
 wall=mix(wall,faceLit,smoothstep(-.05,-.70,face)*smoothstep(bedW,bedW+.14,u)*closeUp()*.82);
 wall=mix(wall,body*.10,sm*smoothstep(-.35,.35,face));au*=1.-.30*sm*smoothstep(-.2,.8,face);   // in a list the wall by the lamp is one dark line: that is what says "cut"
 vec3 inner=mix(wall,au,smoothstep(bedW+aa,bedW-aa,u));
 c=mix(c,inner,cut);
 seatEdge(c,u,aa,face,sm);
 // one hairline of light on the far lip only
 float lip=exp(-sq((u-.99+.03*closeUp())/max(.052+.06*closeUp(),aa*.8)))*smoothstep(.10,.80,-face)*(1.-sm*.15);
 c+=mix(tone(PRI(0),.90,.6),vec3(1),.35)*lip*(.30+.22*sweep)*(1.-.5*closeUp())*mix(.20,1.,smoothstep(.32,.68,noise(p*34.+uSeed)));
}
`

const LIGHT = `// the number of the grain of fire at p, as the bake finds it (same warp, same mosaic)
float grainAt(vec2 p){float a0=-.6+(h11(uSeed)-.5)*.6;vec2 wp=p+(vec2(fbm(p*2.1+uSeed,3),fbm(p*2.1+uSeed+7.,3))-.5)*.55;
 return voro(rot(a0)*wp*vec2(1.,1.35)*(uSize==0?5.2:(uSize==1?3.9:3.3))+uSeed).z;}
// the star. One centre, six arms, the same at every size. The lamp's own small image (upper left) always falls midway
// between two arms, so no arm ever ends on it.
vec2 starC(){return uHalf*vec2(.07+(h11(uSeed+71.)-.5)*.10,.47);}
float starA(){vec2 g=uHalf*vec2(-.49+(h11(uSeed+11.)-.5)*.26,.69+(h11(uSeed+12.)-.5)*.18)-starC();return atan(g.y,g.x)-.5236;}
// x: light here, y: share of the second emotion's arms, z: how far out (0 heart, 1 end). jit: each flame shows it a little aside.
vec3 starLight(vec2 p,vec2 jit,float wide){
 vec2 c0=starC(),q=p-c0;float r=length(q);
 float a0=starA()-.09*r*sin(uSeed+3.);
 q+=jit*mix(.30,1.,smoothstep(.03,.30,r));
 float top=uGbox.y+uGbox.w;
 float best=0.,W=0.,two=0.,far=0.;
 for(int i=uFrom;i<6;i++){float fi=float(i),a=a0+fi*1.0472;vec2 d=vec2(cos(a),sin(a));
  float R=mix(.82,1.02,h11(fi*3.7+uSeed))*(uSize==0?.84:(uSize==1?.92:1.));
  if(uGlyph>.5&&d.y<-.05)R=min(R,max((c0.y-top+.01)/(-d.y),.24));          // the lower arms end above the sign
  float al=dot(q,d),pe=q.y*d.x-q.x*d.y,t=sat(al/R);
  float w=max(mix(.034,.011,pow(t,.7))*wide,mix(1.05,1.35,smallness())/uPx);
  float I=(exp(-sq(pe/w))+.20*exp(-sq(pe/(w*3.4))))*pow(1.-t,mix(.45,.48,smallness()))*smoothstep(1.,.70,t)*smoothstep(-.07,.03,al);
  float k=sq(sq(I));W+=k;two+=k*mod(fi,2.);far+=k*t;best=max(best,I);}
 return vec3(best,two/max(W,1e-6),far/max(W,1e-6));}
// the light of one arm: the emotion's colour made luminous, never white
vec3 armTone(vec3 b,float hot){vec3 k=toLab(b);float h=atan(k.z,k.y);
 float joy=step(.85,h)*step(h,1.55)*step(.05,length(k.yz));
 return mix(mix(tone(b,.85,1.40),tone(b,.925,1.05),hot),mix(vec3(1.02,.74,.075),vec3(1.10,.93,.30),hot),joy);}
// glitter: thin flakes held in the gel. Place, shape and angle never change; only the flash does.
// x,y: light of the flakes and of the few that blaze; z: their own number, for the colour
vec3 flakes(vec2 p,vec2 nxy,float sc,float keep,float k){
 vec2 g=rot(.4+k*1.3)*p*sc+uSeed*1.7+k*19.,i=floor(g),f=fract(g)-.5-(h22(i+k*5.+3.)-.5)*.56;
 float hh=h21(i*1.7+uSeed*.9+k*11.),own=h21(i*2.9+k*7.+4.)*6.283;
 if(hh>keep)return vec3(0.);
 float px=2./uPx*sc;                                                     // one CSS pixel, in cells
 vec2 q=rot(own)*f;q.y*=1.5;
 float rad=max(.085+.105*sq(fract(hh*91.)),.42*px);
 float chip=smoothstep(rad+max(uAA*sc,.02),rad-max(uAA*sc,.02),max(abs(q.x)+.42*abs(q.y),abs(q.y)));
 vec2 ax=vec2(cos(own*3.),sin(own*3.));
 float ang=fract(hh*47.3)*6.283+dot(nxy,ax)*1.1;
 float fl=.5+.5*cos(ang+dot(uTilt,ax)*5.2);
 float blaze=pow(fl,14.),glow=pow(fl,3.);
 chip*=mix(1.,.50+.62*smoothstep(-.8,.8,q.x/rad),smoothstep(1.5,3.,rad/px));   // a flake is tilted: one side brighter
 return vec3(chip*(.42+.55*glow+1.15*blaze),chip*blaze,fract(hh*13.7));}
// a flash so strong that it leaves the flake: a tiny four-pointed glint, on a few of them only
float glint(vec2 p,float sc,float keep){
 vec2 g=rot(.9)*p*sc+uSeed*2.3,i=floor(g),f=fract(g)-.5-(h22(i+21.)-.5)*.44;
 float hh=h21(i*2.1+uSeed*1.3+5.);if(hh>keep)return 0.;
 float own=h21(i+33.)*6.283;vec2 ax=vec2(cos(own),sin(own));
 float on=pow(.5+.5*cos(fract(hh*61.7)*6.283+dot(uTilt,ax)*4.6),7.);
 vec2 q=abs(rot(-.9+.5236)*f)/sc;float w=max(.0052,.62/uPx),l=max(.060,3.1/uPx);
 float arm=exp(-q.x/w)*smoothstep(l,0.,q.y)+exp(-q.y/w)*smoothstep(l,0.,q.x);
 return on*(arm+1.3*exp(-dot(f,f)/sc/sc/sq(w*1.7)));}
vec3 light(Surf s){
 vec3 L=keyDir(),N=s.n;vec2 p=s.p,Ld=normalize(L.xy);float sm=smallness(),grey=greyness();
 vec3 c=s.albedo*mix(1.,.9,uNight);
 // the fire lies under the polish: it slides against the outline when the stone leans
 vec2 par=-N.xy*.10;   // fixed: the fire is where it grew
 vec3 m=texture(tRelief,(p+par)/2.3+.5).gba;
 float id=m.x,fl=m.y,tex=m.z;
 if(uPx>360.)id=grainAt(p+par);   // a number read between two grains is neither: a stair along their seam
 float gq=uPx<70.?min(uGw,.027*(.72+.28*uGs/(1.18*.45))):uGw;
 float quiet=mix(.20,1.,smoothstep(gq*1.6,gq*3.2,s.g.x))*mix(.50,1.,smoothstep(.75,1.45,length((p-uGbox.xy)/(uGbox.zw+.14))));   // a calm field under the drawing
 float calm=1.-smoothstep(.70,1.55,length((p-uGbox.xy)/(uGbox.zw+.14)));
 c*=mix(vec3(1.),mix(vec3(.73-.06*(uPx<70.?0.:smallness())),vec3(.86,.66,.52),warmness()),calm*uGlyph);
 float h1=fract(id*7.31),h2=fract(id*13.7),h3=fract(id*3.17);
 // each patch is a grating turned its own way
 vec2 ax=vec2(cos(h1*6.283),sin(h1*6.283));
 float lean=dot(uTilt,ax)*1.2+dot(N.xy,ax)*2.0;
 float al=.16+.84*pow(sat(.5+.5*cos(h2*6.283+dot(N.xy,ax)*2.8)),uSize==0?1.6:2.6);   // the rest look: tilt never enters it
 // each patch has its own angle: the whole patch lights or dims at once, no contour can cross it
 float turnOn=cos(id*6.283+dot(uTilt,vec2(cos(id*6.283+2.),sin(id*6.283+2.)))*2.0)-cos(id*6.283);
 // each grain on its own angle, plus one breath the whole fire shares (it holds the pattern together)
 float gain=clamp(exp((uSize==1?.16:.32)*turnOn+(uSize==1?.42:.46)*dot(uTilt,vec2(.82,.57))),mix(.48,.42,warmness()),mix(2.8,2.4,warmness()));
 // hue: a neighbour of the emotion's, drifting across the stone
 float turn=(h3-.5)*1.35+.45*sin(dot(p,vec2(1.7,1.2))+uSeed)+lean*.10;
 float pick=fract(id*17.31);
 vec3 base=PRI(0);float own=turn;
 if(uEmo>1&&pick<(uSize==2?.48:.60)){base=PRI(1);own=(h3-.5)*.34+lean*.05;}
 if(uEmo>2&&pick<.18){base=PRI(2);own=(h3-.5)*.30+lean*.05;}
 own=mix(own,clamp(own*.8+.04,-.46,.48),warmness());
 vec3 col=fireOf(base,own,.68+.17*al+.05*warmness());
 float rare=step(.84,fract(id*29.3));
 float wake=0.;
 if(rare>0.){wake=.7*pow(sat(.5+.5*cos(dot(uTilt,vec2(1.9,1.4))-h2*2.6-.9)),4.);float lit_=step(.5,cos(h2*2.6+.9));col=mix(col*mix(1.,.5,lit_),fireHue(3.14+(h3-.5),.70),smoothstep(.30,.55,wake)*lit_);al=mix(al*.6,1.,lit_);}
 float I=min(fl*quiet*(uSize==0?1.6:(uSize==1?1.2:1.)),1.);
 float tx=.20+1.6*tex*tex;
 // asleep: a deep ember of its colour; awake: it blazes past the body
 c=mix(c,col*mix(vec3(.46),vec3(.66,.43,.30),warmness()),sat(I*(.70+.12*warmness())));
 c=mix(c,col*(.62+.55*al*tx),sat(I*(al*1.35+.06)));
 if(uSize==2)c*=1.-.20*I*warmness()*(1.-al)*(1.-sm);
 c+=col*I*al*al*tx*(uSize==2?.95:.62)*(1.-.10*warmness());
 c+=mix(col,vec3(1),.6)*I*smoothstep(.50,.95,al)*smoothstep(.66,.98,tex)*mix(.85,.55,warmness());
 c*=mix(1.,gain,sat(I*1.6));
 c+=col*sat(I*1.6)*max(turnOn*.35+.28*dot(uTilt,vec2(.82,.57)),0.)*mix(.62,.40,warmness())*(.45+tex);
 // grains still asleep: the whole body is made of them, so no part of the dome is a smooth skin
 {float nap=fract(id*23.7)-.5;c*=1.+nap*(.30+.10*cos(id*40.+dot(uTilt,vec2(2.4,1.8))))*(1.-sat(I*1.5))*(1.-sm)*mix(.35,1.,quiet);}
 // pinfire: a dust of points between the patches, in the large stone only
 if(uPx>90.){vec2 g=(p+par*2.)*34.;vec2 i=floor(g),f=fract(g)-.5-(h22(i+uSeed)-.5)*.6;float hh=h21(i+uSeed*3.);
  float on=step(uSize==2?.91:.945,hh)*mix(pow(sat(.5+.5*cos(hh*90.)),4.),pow(sat(.5+.5*cos(hh*90.+dot(uTilt,vec2(3.1,2.4)))),4.),.35);
  c+=fireHue((h21(i)-.5)*1.8,.86)*on*smoothstep(.24,.05,length(f))*.6*quiet;}
 vec3 m2=texture(tRelief,(p*.86-par*2.2+vec2(.13,-.09))/2.3+.5).gba;
 if(uPx>360.&&uSize==2)m2.x=grainAt(p*.86-par*2.2+vec2(.13,-.09));
 if(uSize==2){float a2=pow(sat(.5+.5*cos(m2.x*47.-dot(N.xy,ax)*2.-h2*2.)),2.);c+=fireHue((fract(m2.x*5.1)-.5)*1.3,.55)*m2.y*(1.-I)*a2*.16*quiet;}
 // the light that entered pools on the far wall, in the body's hue
 c+=tone(PRI(0),.55,1.9)*farWall(s)*.22*(1.-.5*I);
 // the star: light held in the silk of each flame, broken at the seams between them
 {vec3 S=starLight(p,(vec2(h2,h3)-.5)*.055,mix(.82,1.22,fract(id*53.7)));
  float sm_=smallness();
  float seam=mix(mix(.62,.70,sm_),1.,smoothstep(.0,.55,fl));
  float silk=mix(.72+.56*smoothstep(.20,.86,tex),1.,sm_*.55);
  float ray=S.x*mix(.86,1.18,fract(id*41.3))*seam*silk;
  ray*=smoothstep(.02,.20,s.d);                                          // every arm dies inside the stone
  ray*=1.-uGlyph*(1.-smoothstep(-.05,.07,p.y-uGbox.y-uGbox.w))*smoothstep(uGbox.z+.22,uGbox.z,abs(p.x-uGbox.x));
  float L=sat(ray*1.25),hot=sat(L*1.7-.45)*(1.-.45*S.z);
  float fib=noise(vec2(dot(p,vec2(cos(id*6.283),sin(id*6.283)))*120.,dot(p,vec2(-sin(id*6.283),cos(id*6.283)))*10.)+uSeed);
  float two=uEmo>1?S.y:0.;
  vec3 rc=mix(armTone(PRI(0),hot),armTone(PRI(1),hot),two);
  // the arm breathes in brightness only: its shape never changes with the tilt
  float ph=two*3.1416+id*2.;
  float br=1.+.11*(cos(ph+dot(uTilt,vec2(2.0,1.5)))-cos(ph));
  rc=mix(rc,vec3(1.10,1.06,.96),max(sq(hot)*.30,.55*sm_));
  c*=1.-.22*sm_*(1.-L)*smoothstep(.62,.05,length(p-starC()));   // a dimmer sky round a small star
  c=mix(c,rc*(.80+.34*tex)*br,L*mix(.62,.94,sm_));
  c+=rc*L*(.12+.62*fib*(1.-.6*sm_))*(.5+.6*tex)*br;
  float ht=exp(-dot(p-starC(),p-starC())/sq(max(.052,2.0/uPx)));c+=mix(rc,vec3(1.,.97,.90),.4)*ht*(.16+.34*fib);}
 // the glitter, thickest where the fire is and along the arms, never on the sign
 {float free_=smoothstep(uGw*1.5,uGw*2.8,s.g.x)*smoothstep(.015,.07,s.d);
  float sm_=smallness();
  float drift=smoothstep(.36,.62,noise(p*2.6+uSeed*3.));                 // it settled in drifts
  float keep=mix(.10,.34,drift)*mix(.55,1.,sat(fl*1.3))*mix(1.,.50,calm*uGlyph);
  vec3 a=flakes(p,N.xy,13.,keep*.9,0.);
  vec3 b=uPx>70.?flakes(p,N.xy,25.,keep*1.1,1.):vec3(0.);
  vec3 d=uPx>150.?flakes(p,N.xy,47.,keep*.85,2.)*.70:vec3(0.);
  vec3 ca=mix(fireOf(PRI(0),(a.z-.5)*1.5,.88),vec3(1.10,1.07,1.),sat(.06+a.y));
  vec3 cb=mix(fireOf(uEmo>1?PRI(1):PRI(0),(b.z-.5)*1.3,.88),vec3(1.10,1.07,1.),sat(.10+b.y));
  vec3 cd=mix(fireOf(PRI(0),(d.z-.5)*1.7,.86),vec3(1.),sat(.12+d.y));
  c+=(ca*a.x+cb*b.x+cd*d.x)*free_*mix(1.25,.80,sm_);
  c+=vec3(1.10,1.06,.98)*glint(p,mix(4.6,3.4,sm_),mix(.34,.40,sm_))*free_*mix(1.,.12,smoothstep(.25,.8,calm)*uGlyph);}
 gildCut(c,s);
 skin(c,s);
 vec3 R=reflect(-s.v,N),Rl=R*tiltM();
 float F=fres(N.z,.05);
 c+=vec3(.60,.68,.80)*F*smoothstep(-.4,.9,Rl.y)*.50*mix(1.,.5,uNight);
 c+=paper()*F*smoothstep(-.2,-.9,Rl.y)*.30;
 c+=tone(SEC(0),.78,1.4)*smoothstep(.040,.004,s.d)*smoothstep(.2,.95,dot(normalize(N.xy+1e-4),vec2(.62,-.785)))*.35*smoothstep(.55,.78,noise(p*13.+uSeed));
 girdle(c,s);
 return c;}`

export const starryOpal: StoneConcept = {
  id: "starry-opal",
  stroke: 0.027,
  glyphFor,
  data: (context) => leafCutData(context, glyphFor),
  shaders: {
    common: CUT_COMMON + CRAZE + COLOURS,
    edge: EDGE,
    bake: BAKE,
    light: SKIN + GILD + LIGHT,
    ground: GROUND,
  },
}

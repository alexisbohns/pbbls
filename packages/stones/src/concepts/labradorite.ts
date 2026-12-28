/**
 * Labradorite, for a hard moment with only heavy feelings: a dark feldspar
 * where the engraving finds the light. Its blaze never moves; only the light
 * wakes it.
 */
import { shapeField } from "../fields"
import { remember } from "../cache"
import { pairRows, placedPoint, placeGlyph, SIGN_FLOOR } from "../glyph-layout"
import type { GlyphPlacementOptions, LayoutInput, Point, StoneConcept, Vec4 } from "../types"
import { basaltData, basaltGlyphFor, BASALT_COMMON, BASALT_EDGE, BASALT_GROUND, SIZE_INDEX } from "./shared/basalt"

const placements = new Map<string, GlyphPlacementOptions>()

/** On a large stone the sign gives up a little room and steps back from the break. */
function glyphFor(input: LayoutInput): GlyphPlacementOptions {
  const basalt = basaltGlyphFor(input)
  const { glyph } = input
  if (input.size !== "large" || !glyph) return basalt
  const key = [glyph.key, input.polarity, input.seed, input.emotions.length > 1].join()
  return remember(placements, key, 64, () => {
    const data = basaltData(input)
    const placement = placeGlyph(glyph, input.size, input.polarity, basalt)
    const [nx, ny] = data[9]
    return {
      margin: basalt.margin,
      max: Math.max(placement.s * 0.9, Math.min(placement.s, SIGN_FLOOR)),
      zone: { c: [placement.c[0] - nx * 0.1, placement.c[1] - ny * 0.1] },
    }
  })
}

/** The basalt's layout, with the break moved as far into the stone as the sign allows: the field of light is wider. */
function data(input: LayoutInput): Vec4[] {
  const out = basaltData(input)
  const size = SIZE_INDEX[input.size]
  if (!size) return out
  // No notch at the ends of the break: the outline stays one stone.
  out[16] = [0, 0, out[16][2], 0]
  const placement = input.glyph ? placeGlyph(input.glyph, input.size, input.polarity, glyphFor(input)) : null
  if (input.glyph && placement && size === 2) {
    const ends = input.glyph.ends
      .map((end) => placedPoint(placement, end))
      .slice(0, 16)
    const rows = pairRows(ends)
    for (let i = 0; i < 8; i++) out[1 + i] = rows[i] ?? [9, 9, 9, 9]
    out[0] = [out[0][0], placement.s, out[0][2], out[0][3]]
  }
  const field = shapeField(input.size, input.polarity)
  const centre = field.centre
  const [nx, ny, off, length] = out[9]
  const [ax, ay, ux, uy] = out[10]
  // How far the sign reaches toward the break.
  let furthest = -9
  if (input.glyph && placement) {
    for (const stroke of input.glyph.strokes) {
      for (const point of stroke) {
        const [x, y] = placedPoint(placement, point)
        furthest = Math.max(furthest, (x - centre[0]) * nx + (y - centre[1]) * ny)
      }
    }
  }
  const delta = Math.max(0, off - Math.max(furthest + (size === 2 ? 0.16 : 0.2), off - (size === 2 ? 0.3 : 0.09)))
  if (delta < 0.005) return out

  const cx = ax - nx * delta
  const cy = ay - ny * delta
  let lo: number | null = null
  let hi = 0
  for (let s = -1.7; s <= 1.7 + length; s += 0.01) {
    if (field.at(cx + ux * s, cy + uy * s) > 0) {
      lo ??= s
      hi = s
    }
  }
  if (lo === null) return out

  // Move the fracture line with the break, keeping its jags.
  const A: Point = [cx + ux * lo, cy + uy * lo]
  const span = hi - lo
  const stop = out[16][2]
  for (let i = 0; i < 12; i++) {
    const row = out[26 + (i >> 1)]
    const j = (i & 1) * 2
    const k = (i / 11) * stop
    const w = (row[j] - (ax + ux * length * k)) * nx + (row[j + 1] - (ay + uy * length * k)) * ny
    row[j] = A[0] + ux * span * k + nx * w
    row[j + 1] = A[1] + uy * span * k + ny * w
  }
  out[9] = [nx, ny, off - delta, span]
  out[10] = [...A, ux, uy]
  out[15] = [...A, A[0] + ux * span, A[1] + uy * span]
  return out
}

const COMMON = `
// the hidden light: second feeling's family (the first when alone), as luminous crystal at lightness L
vec3 schHue(float L,float drift){vec3 base=uEmo>1?PRI(1):PRI(0);vec3 k=toLab(base);float c=length(k.yz),h=atan(k.z,k.y);
 if(c<.04)return fromLab(vec3(L*1.05,-.006+drift*.012,-.022));
 float C=.14;
 if(h>.75&&h<1.45){h=1.12;C=.15;L*=1.04;} else if(h>.2&&h<=.75){h=.55;C=.18;L*=.94;} else if(h<=.2&&h>-.9){C=.18;}
 else if(h>2.){C=.14;L*=1.05;} else {C=.145;}
 h+=drift*.55;C*=1.-.35*smoothstep(.80,.96,L);
 return fromLab(vec3(L,C*cos(h),C*sin(h)));}
// the dark feldspar, barely tinted by the first feeling: the colour is in its flashes and its sign
vec3 rockHue(float L,float C){C*=.36;vec3 k=toLab(PRI(0));float c=length(k.yz),h=atan(k.z,k.y);
 if(c<.04)return fromLab(vec3(L*1.02,.0015,.004));
 float ch=.072;if(h>.75&&h<1.45){h=1.52-.26*smoothstep(.20,.55,L);ch=.150;L*=1.24;} else if(h>.2&&h<=.75){h=.48;ch=.105;} else if(h<=.2&&h>-.9){ch=.105;} else if(h>2.){ch=.075;}
 return fromLab(vec3(L,ch*C*cos(h),ch*C*sin(h)));}
`

const BAKE = `
float facetH(vec2 p){float m=9.;for(int i=17+uFrom;i<26;i++){vec4 F=uData[i];if(F.z>5.)continue;float t=(F.z-dot(F.xy,p))*F.w+.06;m=min(m,t);}return m;}
// one direction of cleavage for the whole crystal
vec2 cleave(){float a=-.45+(h11(uSeed+5.)-.5)*.7;return vec2(cos(a),sin(a));}
// short flat cleavage faces, each with its own place and its own slope: they catch the lamp one by one
void faces(vec2 p,float f,float keep,float amp,float calm,inout float h,inout float glint,inout float on,inout float tone){
 vec2 cd=cleave();vec2 q0=vec2(dot(p,cd),dot(p,vec2(-cd.y,cd.x)));vec2 c=q0*f+uSeed+f;c.x*=.62;vec2 i=floor(c),fr=fract(c)-.5;vec2 r=h22(i);if(r.x<keep)return;
 vec2 o=(h22(i+9.)-.5)*.30;vec2 q=fr-o;q.x+=q.y*(r.y-.5)*.9;q+=(vec2(noise(p*f*2.3),noise(p*f*2.3+4.))-.5)*.22;
 float s=max(abs(q.x)*(1.+.5*h11(r.y*31.)),abs(q.y)*(1.5+1.3*h11(r.x*17.)));float m=smoothstep(.36,.29,s);if(m<=0.)return;
 vec2 sl=h22(i+23.)-.5;h+=m*(dot(q,sl)*amp+(r.y-.45)*amp*.25)/f*(1.-calm);
 on=max(on,m*(1.-calm));glint=mix(glint,fract(r.x*13.7+r.y*5.3),m);tone=mix(tone,h11(r.y*9.+2.),m);}
// how far p lies inside the flaked opening: the break line, less the flakes of skin that stayed on
float skinAt(vec2 p,float sd,int sz){
 if(sz<1)return -9.;float t=1.-tinyF();if(t<.5)return sd;
 vec2 w=p+(vec2(noise(p*15.+uSeed),noise(p*15.+uSeed+3.))-.5)*.075;
 vec4 v=voro(w*(sz==2?5.6:8.)+uSeed*5.7);
 // a few angular flakes, all close to the lip, never scattered over the light
 if(v.w>.66&&sd<(sz==2?.13:.08))sd=min(sd,(.10+.12*v.z-v.y)/(sz==2?5.6:8.));
 return sd;}
void bake(vec2 p,float d,float dome,inout Bake b){
 float e=edgeOf(p,d),tiny=tinyF(),sm=max(smallness(),tiny);
 vec2 g=glyphAt(p);float D=dens();vec2 cd=cleave(),cn=vec2(-cd.y,cd.x);
 // ── the block (the basalt's volume) ──
 float warp=(fbm(p*3.1+uSeed,3)-.5);
 float dm=.40*pow(sat(dome),.62);
 float fc=facetH(p+vec2(warp*.15+(noise(p*11.+uSeed)-.5)*.065+(noise(p*28.+uSeed)-.5)*.022,(noise(p*5.+uSeed)-.5)*.17+(noise(p*19.+uSeed)-.5)*.035));
 float top=.338+dot(p,vec2(-.035,.04))+(fbm(p*1.6+uSeed*.3,3)-.5)*.11;
 float broken=smoothstep(.012,-.012,fc-min(dm,top));
 float h=min(min(dm,top),fc)*smoothstep(-.014,.05,e);
 vec2 bq=(p-uGbox.xy)/(uGbox.zw+uGw*4.);float box=1.-smoothstep(1.0,1.45,length(bq));
 vec2 gq=abs(p-uGbox.xy)/uGs;float gin=1.-smoothstep(.62,.96,max(gq.x,gq.y));
 float calm=max(max(smoothstep(uGw*9.,uGw*2.8,g.x)*gin,box*.55),sm*.6);
 h+=(ridge(p*4.2+uSeed,4)-.55)*(.050*broken+.014)*(1.-.75*calm)*smoothstep(.0,.2,dome);
 float gr=fbm(p*34.+uSeed,3),gr2=noise(p*88.+uSeed*3.);
 h+=((gr-.5)*.0100+(gr2-.5)*.0022)*(1.-.5*calm)*(1.-sm);
 // ── chips: shallow angular flake scars with a sharp edge ──
 float chipE=0.,chipIn=0.;
 if(tiny<.5){vec2 w=p+(vec2(noise(p*9.+uSeed),noise(p*9.+uSeed+2.))-.5)*.09;vec4 v=voro(w*vec2(4.6,6.2)+uSeed*2.3);
  if(v.w>.80){float k=(1.-.85*calm);chipIn=smoothstep(.02,.07,v.y)*k;h-=chipIn*(.010+.014*v.z)*(.4+1.2*sat(.5+dot(fract(w*4.6)-.5,cn)));chipE=exp(-sq((v.y-.025)/.018))*k;}}
 // ── colour of the feldspar: nearly black, clouded with interlocking crystals ──
 vec4 vc=voro(vec2(dot(p,cd)*5.5,dot(p,cn)*9.5)+uSeed+(vec2(noise(p*12.),noise(p*12.+3.))-.5)*.7);
 float mt=fbm(p*2.3+uSeed*1.3,4);
 vec3 a=mixLab(rockHue(.150,.50),rockHue(.260,.74),smoothstep(.36,.66,mt*.6+vc.z*.4));
 a*=.70+.60*gr;
 a=mix(a,rockHue(.46,.75),smoothstep(.70,.86,gr2)*.45*(1.-sm));       // pale specks of the groundmass
 a=mix(a,rockHue(.12,.6),smoothstep(.70,.82,noise(p*41.+uSeed*5.))*.7*(1.-sm)); // dark mafic grains
 // skin: dull matte patches beside satin ones
 float sat_=smoothstep(.43,.57,fbm(p*2.9+uSeed*6.,3));
 float rough=mix(.80,.40,sat_);
 a=mix(a*1.10+.0022,a*.86,sat_);
 float fresh=broken*smoothstep(.45,.60,noise(p*1.4+uSeed*7.));
 rough=mix(rough,.42,fresh);
 a=mix(a,a*1.5+.010,chipE*.6*(1.-sm));a*=1.-.12*chipIn;
 float glint=0.,on=0.,tn=.5;
 if(sm<.7){faces(p,8.,.52,.90,calm,h,glint,on,tn);faces(p+3.7,17.,.58,.9,calm*.8,h,glint,on,tn);
  a=mix(a,rockHue(mix(.14,.41,tn*tn),1.05)*(.45+1.1*gr)*(.55+.9*gr2),on*.55);rough=mix(rough,.40,on*.7);}
 float lath=on*step(.30,glint)*glint;
 vec3 pits=vec3(0);
 if(sm<.5){vec4 v=voro(p*17.+uSeed*4.);if(v.w>.86){float k=smoothstep(.16*v.z+.07,.03,v.x)*(1.-calm*.8);h-=k*.012;a*=1.-.6*k;}}
 // small sizes: one dense body that keeps its hue name
 a=mix(a,rockHue(.262,1.05)*(.75+.5*mt)*(.9+.2*gr),sm*.75);
 float sch=0.,dom=smoothstep(.34,.66,fbm(vec2(dot(p,cd)*1.6,dot(p,cn)*3.2)+uSeed*2.,3)),cutm=0.,lip=0.;
 // ── the velvet: what every opening shows. Fixed smoke streaks, cleavage lines, needles, grain ──
 vec2 u_=vec2(dot(p,cd),dot(p,cn));
 float wav=(noise(p*3.3+uSeed)-.5)*.10+(noise(p*11.+uSeed+2.)-.5)*.035;
 float smoke=fbm(vec2(u_.x*2.2,(u_.y+wav*1.6)*5.5)+uSeed*3.+(noise(p*5.+uSeed)-.5)*.8,4);
 // blocks of the crystal: elongated along the cleavage, each with its own strength and lean
 vec2 bw=vec2(u_.x*4.6,(u_.y+wav*.8)*11.5)+uSeed*1.9+(vec2(noise(p*17.),noise(p*17.+5.))-.5)*.55;
 vec4 bk=voro(bw);float seam_=smoothstep(.075,.010,bk.y)*smoothstep(.32,.62,noise(p*9.+uSeed+7.));
 float lam=noise(vec2(u_.x*1.3+uSeed,(u_.y+wav*.12)*44.));
 float line_=smoothstep(.31,.19,lam)*smoothstep(.22,.48,noise(vec2(u_.x*4.,u_.y*10.)+uSeed));
 float line2=smoothstep(.72,.86,noise(vec2(u_.x*5.+9.,(u_.y+wav*.4)*78.)));
 vec2 nq=rot(.9+(bk.w-.5)*.9)*u_*vec2(8.,30.);vec2 ni=floor(nq),nf=fract(nq)-.5;vec2 nr=h22(ni+uSeed);
 float needle=step(.91,nr.x)*smoothstep(.17,.05,abs(nf.y-(nr.y-.5)*.4))*smoothstep(.50,.22,abs(nf.x));
 float spot=smoothstep(.66,.80,noise(p*27.+uSeed*3.));
 float tex=(1.-.80*line_*(1.-sm))*(1.-.75*needle*(1.-sm))*(1.+.40*line2*(1.-sm))*(1.-.30*seam_*(1.-sm))*(1.-.60*spot*(1.-sm)*(1.-.7*step(.001,dot(p-uData[10].xy,uData[9].xy))*step(.5,float(uSize))))
   *mix((.55+.90*gr)*(.68+.64*bk.z),1.,sm)*(1.+.45*smoothstep(.74,.9,gr2)*(1.-sm));
 float texF=tex*(1.-.55*line_*(1.-sm))/(1.-.80*line_*(1.-sm));
  float bkH=(dot(fract(bw)-.5,h22(floor(bw)+3.)-.5)*.012+(bk.w-.5)*.009)-seam_*.004;
 // ── the flaked skin ──
 vec2 LD=vec2(-.62,.78);
 int sz=uSize;vec2 wn=uData[9].xy,A=uData[10].xy,au=uData[10].zw;float len=max(uData[9].w,.1);
 float along=dot(p-A,au)/len;
 float side=0.;float in_=0.,edgeW=9.;
 if(sz>0){
  float k=along;
  float jag=(noise(vec2(k*7.,uSeed+1.))-.5)*.11+(noise(vec2(k*19.,uSeed+2.))-.5)*.05;
  if(sz==2)jag+=min(0.,noise(vec2(k*3.1+2.,uSeed+11.))-.52)*.42;
  float sd=dot(p-A,wn)+jag+(noise(p*23.+uSeed)-.5)*.030*(1.-tiny)+(sz==2?.040:-.030)+(sz==1?.055*tiny:.035*tiny);
  float span=sz==2?1.:smoothstep(.98,.55,abs(k-.40)*2.);
  if(sz==1)sd-=(1.-span)*.22;
  // bays bitten back into the skin, scallop by scallop
  float bay_=((noise(p*4.4+uSeed*2.7)-.5)*(sz==2?.24:.09)+(noise(p*11.+uSeed*1.3)-.5)*.065*(1.-tiny));sd+=bay_;
  float ex_=skinAt(p,sd,sz);
  in_=smoothstep(-.004,.006+.01*tiny,ex_);edgeW=sd-bay_*.70;
  float sdL=sd+dot(wn,LD)*.055;
  // the lifted skin above throws its shadow into the opening
  float lipSh=(1.-smoothstep(-.012,.030,skinAt(p+LD*.055,sdL,sz)));
  if(in_>0.){
   // stepped cleavage terraces going down into the crystal, at uneven depths
   float st=(u_.y+wav*.6)*7.5+noise(p*4.+uSeed)*1.3;float fs=fract(st),id=floor(st);
   float terr=(smoothstep(.0,.10,fs)-fs)*.024+(h11(id+uSeed)-.5)*.018+dot(u_,vec2((h11(id*3.1)-.5)*.05,0.));
   float pan=noise(p*3.6+uSeed*4.1);
   float floorH=h-(sz==2?.070:.048)*(.55+1.1*pan)*smoothstep(0.,.030,ex_)*smoothstep(-.01,.14,e)+(ridge(p*8.+uSeed,3)-.55)*.036*(1.-smoothstep(.03,.16,e))*(1.-tiny)+terr*1.3+(bkH+(gr-.5)*.015)*(1.-tiny);
   h=mix(h,floorH,in_);
   // one long smoky blaze, its heart fixed: it rises out of the shade of the lip and dies into the black far side
   float kc=.46+(h11(uSeed+8.)-.5)*.16;
   float dep=sat(sd/(sz==2?.40:.21));
   float wobble=(noise(p*4.7+uSeed)-.5)*.55+(noise(p*11.+uSeed+4.)-.5)*.22;
   float ex=(along-kc)*len/(sz==2?.80:.44);
   float rimfade=smoothstep(.01,.30,e+wobble*.12);
   float heart=exp(-sq(ex+wobble*.4)*1.25)*smoothstep(.0,.26,dep+wobble*.2)*(1.-.80*smoothstep(.56,1.12,dep+wobble*.45))*mix(.05,1.,rimfade);
   float fold=noise(vec2(along*len*7.5+(smoke-.5)*3.+sd*2.2+uSeed,sd*1.3));
   float amp=heart*(.30+.75*smoothstep(.25,.75,fold)+.65*(smoke-.5))*1.22*(.62+.76*smoothstep(.3,.7,pan));
   // in a list the same plates, held apart a little harder: the fold's two or three bands and the broken floor
   amp*=mix(1.,(.42+.66*smoothstep(.34,.66,fold))*(.74+.36*smoothstep(.36,.64,pan)),tiny);
   amp*=(sz==2?1.14:1.05)*(1.-.88*lipSh);
   amp=max(amp,0.);
   vec3 deep=mix(rockHue(.085,.6),schHue(.30,0.)*.55,exp(-sq(ex)*.6)*.35*(1.-dep));
   a=mix(a,deep*(.6+.8*gr)*min(tex,1.3)*(1.-.7*lipSh),in_);rough=mix(rough,.46+.3*step(.6,bk.w),in_);
   lath=mix(lath,step(.62,bk.z)*bk.w*.30*(1.-tiny)*(1.-lipSh),in_);
   sch=mix(sch,amp*tex,in_);
   cutm=max(cutm,in_*max(1.-smoothstep(.0,.05,ex_),lipSh)*.95);}
  // the broken lip of the skin: a thin fresh edge, lighter, with its shadow below
  float lw=smoothstep(-.026,-.006,ex_)*(1.-in_)*(sz==1?span:1.);
  h+=lw*.022*(1.-tiny);a=mix(a,rockHue(.40,.7)*(.6+.8*gr),lw*smoothstep(.42,.70,noise(p*21.+uSeed))*.65*(1.-sm*.5));
  lip=max(lip,exp(-sq((ex_+.012)/.010))*(sz==1?span:1.)*smoothstep(.35,.7,noise(p*16.+uSeed))*(.35+.45*step(.0,dot(wn,vec2(.5,-.7))))*(1.-tiny));}
 // ── third feeling: one thin crystal seam of its own hue along the edge of the break ──
 if(uEmo>2){float s0=sz==0?-.22:.16,s1=sz==0?.56:.62;
  float sd;if(sz==0){sd=dot(p-A,wn)+(noise(vec2(along*6.,uSeed))-.5)*.10+(noise(p*19.)-.5)*.025;}else sd=edgeW+.006;
  float k=(along-s0)/(s1-s0);float w=mix(.029,.060,tiny)*sqrt(sat(1.-sq(2.*k-1.)))*mix(.55+.85*noise(vec2(along*23.,uSeed+3.)),1.,tiny);
  float c=sat((w-abs(sd-.004))/.012+.3*tiny)*step(0.,k)*step(k,1.)*step(.004,w);
  // the crystal sits at the bottom of a narrow open crack
  float gap=smoothstep(w+.030,w+.004,abs(sd-.004+(noise(p*37.+uSeed)-.5)*.022))*step(0.,k)*step(k,1.)*smoothstep(.0,.012,w)*(1.-tiny);
  float clear_=smoothstep(uGw*1.6,uGw*3.2,g.x);gap*=clear_;c*=clear_;
  h-=gap*.030;a*=1.-.78*gap;sch*=1.-.8*gap;cutm=max(cutm,gap*.8);
  if(c>0.){float cell=floor(along*len*17.+noise(p*14.)*1.4);float r=h11(cell+uSeed);
   vec4 sv=voro(p*26.+uSeed);vec3 col=gemHue(2,mix(.30,.80,sv.z*sv.z+.15*r),1.05);col*=1.-.55*smoothstep(.07,.0,sv.y)*(1.-tiny);col=mix(col,vec3(.62,.60,.66),step(.74,sv.w)*.40*(1.-tiny));h+=c*(sv.w-.5)*.020*(1.-tiny);if(tiny>.5)col=gemHue(2,.70,1.2);
   col*=1.-.45*smoothstep(.62,.80,gr2)*(1.-tiny);
   h+=c*(.008+dot(p-A,au*(r-.5)*.5+wn*(h11(cell*3.7)-.5)*.5)*.06*(1.-tiny));
   a*=1.-.5*smoothstep(0.,.4,c)*(1.-c);a=mix(a,col,c);rough=mix(rough,.30,c);sch*=1.-c;lath=mix(lath,.3+.7*r,c);cutm*=1.-c;}}
 // ── the cut: two bare walls, and on the floor the living crystal ──
 float e0=9.;for(int i=1+uFrom;i<9;i++){e0=min(e0,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
 float W=uGw*mix(1.92,1.28,D)*mix(.60,1.,smoothstep(0.,.15-.07*D,e0));
 W=mix(W,uGw*mix(1.80,1.26,D),sm);
 W*=1.+.20*(noise(vec2(g.y*mix(17.,31.,D),uSeed))-.5)*(1.-sm);
 // conchoidal chips bite the lips
 vec4 cv=voro(p*19.+uSeed*5.);float nick=step(.55,cv.w)*(1.-sm);
 vec4 sc=voro(p*10.5+uSeed*3.3);
 float dd=g.x+((noise(p*48.+uSeed)-.5)*.20+(noise(p*17.+uSeed)-.5)*.17)*W*(1.-sm);
 dd-=W*.30*step(.56,sc.w)*smoothstep(.62,.25,sc.x)*(1.-sm); // flakes knocked out of the lips
 float u=dd/W;
 float BED=mix(.68,.60,sm);
 float wall=sat((1.-u)/(1.-BED));
 if(u<1.9&&uGlyph>.5){
  float depth=W*mix(1.40,.8,sm);
  float flat0=min(min(dm,top),.37)*smoothstep(-.014,.05,e);
  h=mix(h,max(h,flat0),smoothstep(1.5,1.05,u));
  float bite_=nick*smoothstep(1.75,1.2,u)*smoothstep(.95,1.1,u)*smoothstep(.02,.09,cv.y);
  h-=bite_*W*.42;a=mix(a,rockHue(.43,.7)*(.7+.6*gr),bite_*.7);
  float floorT=smoothstep(.12,-.02,u-BED);
  float st=(u_.y+wav*.6)*24.+noise(p*9.+uSeed)*1.5;float terr=(smoothstep(0.,.14,fract(st))-fract(st))*.005+(gr-.5)*.009;
  h-=depth*wall-(terr+bkH*1.1)*floorT*(1.-sm);
  float inCut=smoothstep(1.06,.96,u);
  vec3 raw=rockHue(.33,.85)*(.55+.9*gr);
  a=mix(a,raw,inCut*(1.-sm*.6));a=mix(a,rockHue(.11,.7),inCut*sm*.85);
  float tear=(noise(p*31.+uSeed*5.)-.5)*.16+(noise(p*85.)-.5)*.10;
  float fl=smoothstep(BED+.09,BED-.05,u+tear*(1.-sm));
  // the black seam where the floor meets the walls
  a=mix(a,rockHue(.06,.5),smoothstep(BED+.26,BED+.04,u)*inCut*(1.-fl));
  if(inCut>0.){
   // what the near wall hides from the lamp: the same groove, sampled toward the light
   float reach=W*mix(.58,.52,sm)*(1.+.45*closeUp());   // a wider shade up close: the floor is sunk
   float shU=(glyphAt(p+LD*reach).x+((noise(p*34.+uSeed)-.5)*.30+(noise(p*13.+uSeed+9.)-.5)*.22)*W*(1.-sm))/W;
   float shad=smoothstep(BED-.10,BED+.20,shU);
   // two stretches of the drawing hold the light; the rest is nearly out
   float o=g.y+(noise(p*5.+uSeed*2.)-.5)*.16;
   float ga=.20+.22*h11(uSeed+21.),gb=.70+.20*h11(uSeed+22.);
   float live=max(exp(-sq((o-ga)/.17)),.85*exp(-sq((o-gb)/.12)));
   live=max(live,.9*smoothstep(.56,.72,noise(p*3.1+uSeed*6.)));
   // dark needles and open cleavage cracks crossing the floor
   vec2 cq=rot(1.15)*u_;
   float crack=smoothstep(.30,.12,noise(vec2(cq.x*1.6+uSeed,(cq.y+wav*.3)*26.)))*(1.-sm);
   vec2 mq=rot(-.55)*u_*vec2(5.,21.);vec2 mi=floor(mq),mf=fract(mq)-.5;vec2 mr=h22(mi+uSeed+4.);
   float ndl=step(.80,mr.x)*smoothstep(.20,.07,abs(mf.y-(mr.y-.5)*.5+mf.x*(mr.x-.8)*.8))*smoothstep(.52,.30,abs(mf.x))*(1.-sm);
   float cell=mix(.52+.96*bk.z,1.,.6*closeUp());   // up close the cells must not read as blocks
   float amp=(.66+.16*D+(.60-.16*D)*live)*mix(texF,max(texF,.45),.5)*mix(cell,1.,sm)*(1.-.45*crack)*(1.-.70*ndl)*(1.-.80*shad*(1.-sm*.15))*1.45;
   amp*=mix(.66,1.,smoothstep(0.,.20,e0));
   amp=mix(amp,mix(.76,.92,live)*(1.-.78*shad),sm*.80);
   amp=max(amp,.56*(1.-.45*shad)*(1.-sm));      // at rest no stroke of the large sign goes out
   sch=sch*(1.-inCut)+fl*amp;
   a=mix(a,schHue(.21,0.)*.45*min(tex,1.3)*(1.-.92*shad*(1.-sm*.5))*(1.-.6*max(crack,ndl)),fl);rough=mix(rough,.58,inCut);
   a*=1.-.80*shad*inCut*(1.-fl)*(1.-sm*.5);
   lath=mix(lath,step(.45,bk.z)*bk.w*fl*.42*(1.-sm)*(1.-shad),inCut);}
  cutm=max(cutm*(1.-inCut),inCut);
  float k=.006;vec2 gr_=vec2(glyphAt(p+vec2(k,0)).x-glyphAt(p-vec2(k,0)).x,glyphAt(p+vec2(0,k)).x-glyphAt(p-vec2(0,k)).x);
  gr_/=max(length(gr_),1e-4);
  float far=smoothstep(.0,.8,dot(gr_,normalize(vec2(.52,-.66))));
  lip=max(lip,exp(-sq((u-1.10)/.12))*far*(1.-inCut)*smoothstep(.24,.66,noise(p*27.))*1.5*(1.-sm*.6));
  }
 sch*=smoothstep(.0,.02,e);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=vec3(sch,sat(cutm),lip>.04?lip:-lath);}`

const LIGHT = `
float cutShadow(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
vec3 light(Surf s){vec3 L=keyDir(),N=s.n;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.34;q.f0=.040;vec3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.60,1.18,smoothstep(.16,.95,lam));
 float turn=dot(N.xy,uTilt);

 vec2 cd=vec2(cos(-.45+(h11(uSeed+5.)-.5)*.7),sin(-.45+(h11(uSeed+5.)-.5)*.7));
 float cut=sat(s.m.y);
 float dom=smoothstep(.34,.66,fbm(vec2(dot(s.p,cd)*1.6,dot(s.p,vec2(-cd.y,cd.x))*3.2)+uSeed*2.,3));
 c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*cut);
 // the feeling lives in the half-lights of the black feldspar
 c+=rockHue(.50,1.5)*sq(sat((lam-.52)*2.2))*.030*(1.-cut)*(1.-.5*sm);
 float sch=max(s.m.x,0.);
 float sh=1.;if(cut>.02)sh=cutShadow(s.p,s.h,L);
 vec2 lx=normalize(L.xy);float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.25,-.80,.55);
 c*=mix(1.,.25,(1.-sh)*cut);
 c+=sat(s.m.z)*rockHue(.70,.8)*.10*(.6+.8*noise(s.p*40.));
 // cleavage faces flash one by one, each at its own lean
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3);float f=pow(max(0.,cos(ph*6.2832+uTilt.x*3.6+uTilt.y*2.7)),18.);float brk=smoothstep(.30,.75,noise(s.p*38.+uSeed*2.));c+=f*mix(vec3(.16),s.albedo*3.0+rockHue(.62,1.6)*.20,.75)*(.15+1.3*brk)*smoothstep(.05,.3,lt);}
 // ── the light held inside: it wakes and dies where it is ──
 if(sch>.004){
  // one lean wakes the sign, another the field; at rest half the light sleeps
  float sign_=uGlyph>.5?smoothstep(uGw*2.6,uGw*1.8,s.g.x):0.;
  float a1=dot(uTilt,vec2(.90,.44)),a2=dot(uTilt,vec2(-.78,.62));
  float st=.5+.5*cos((s.g.y-h11(uSeed+21.))*7.); // the two live stretches do not wake together
  float wSign=.72+.74*exp(-sq((a1-mix(.56,.36,st))/.45));
  float wField=.22+1.15*exp(-sq((a2-.44+(dom-.5)*.30)/.47));
  wField=min(wField,1.25);
  float wake=mix(wField,wSign,sign_);
  wake=mix(wake,mix(mix(.92,1.02,sign_),wake,.30),sm);
  float k=sch*wake;
  k=mix(k,min(k,.80)+max(k-.80,0.)*.30,(1.-sign_)*(1.-sm));
  float drift=(noise(s.p*2.1+uSeed*5.)-.5)*.9+(dom-.5)*.35;
  float Lk=clamp(.29+.45*k+.03*(1.-sm)*sign_,0.,mix(.80,.74,sign_));
  vec3 col=schHue(Lk,drift)*sat(k*2.1);
  col+=schHue(.92,drift)*smoothstep(1.0,1.6,k)*.18*mix(.15,.4,sign_);
  col*=mix(1.,mix(.34,1.,sh),cut*(1.-sm*.7));
  // shame's light on the sign is plain silver, not blue
  col=mix(col,vec3(lum(col)),sign_*step(length(toLab(uEmo>1?PRI(1):PRI(0)).yz),.04));
  // joy is gold: its hue a step from amber toward the metal
  {vec3 j=toLab(uEmo>1?PRI(1):PRI(0));float hj=atan(j.z,j.y);if(length(j.yz)>.04&&hj>.75&&hj<1.45){vec3 k=toLab(col);k.yz=rot(-.17*sign_)*k.yz;col=fromLab(k);}}
  col=mix(col,dulled(col),sign_);c=c*(1.-.6*sat(k*1.5))+col;}
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=uNight*smoothstep(max(.020,uAA*1.6),.0,e)*rockHue(.70,1.3)*(.015+.19*up*up);
 // at night a list lifts the stone, not the sign, and the sign gives up what the small cut gains
 float inSign=uGlyph>.5?smoothstep(uGw*2.6,uGw*1.8,s.g.x):0.;
 c*=1.+uNight*tiny*.3*(1.-inSign);
 if(uNight*tiny*inSign>0.){vec3 k=toLab(c);float f=1.-.052*uNight*tiny*inSign;c=fromLab(k*vec3(f,mix(1.,f,.5),mix(1.,f,.5)));}
 return rawCut(c,s);}`

export const labradorite: StoneConcept = {
  id: "labradorite",
  glyphFor,
  data,
  shaders: { common: BASALT_COMMON + COMMON, edge: BASALT_EDGE, bake: BAKE, light: LIGHT, ground: BASALT_GROUND },
}

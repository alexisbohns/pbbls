/**
 * River nicolo, for mixed feelings in an ordinary moment: a milky skin over a
 * hidden bed that the cut reveals. The first emotion is the skin, the second the
 * bed, the third one thin bed between them.
 */
import type { StoneConcept } from "../types"
import { leafCutData } from "./shared/leaf-cut"

/** Where the sign sits, for the layout and for the ends of its strokes. */
const PLACE = { margin: 0.29, max: 0.48 }

const COMMON = `
 float isAmber(vec3 c){vec3 k=toLab(c);return exp(-sq((atan(k.z,k.y)-1.18)/.34))*smoothstep(.04,.08,length(k.yz));}
 float isGrey(vec3 c){return 1.-smoothstep(.02,.06,length(toLab(c).yz));}
 float isPink(vec3 c){vec3 k=toLab(c);float h=atan(k.z,k.y);return smoothstep(-.75,-.45,h)*(1.-smoothstep(-.05,.30,h))*step(.06,length(k.yz));}
 float isRed(vec3 c){vec3 k=toLab(c);float h=atan(k.z,k.y);return smoothstep(.22,.36,h)*(1.-smoothstep(.68,.82,h))*step(.06,length(k.yz));}
 // emotion i at value L; amber keeps its gold, grey gets a temperature of its own
 vec3 hue(int i,float L,float ch){vec3 c=PRI(i);float a=isAmber(c),g=isGrey(c);
  vec3 k=toLab(tone(c,L,ch));
  k.y-=.010*a*(1.-smoothstep(.55,.8,L));k.z+=.016*a;
  k.yz+=g*mix(vec2(-.001,-.006),vec2(.006,.012),smoothstep(.40,.70,L));
  return fromLab(k);}
 int i2(){return uEmo>1?1:0;}
 bool duo(){return uEmo>1;}
 // the skin is a grey chalcedony that leans toward the first feeling; the beds keep the colour
 const float SKIN=.40;
 vec3 skinTone(){vec3 c=PRI(0);float a=isAmber(c),g=isGrey(c),pk=isPink(c),r=isRed(c);
  float L=.565+.150*a+.035*pk-.020*r+.050*g+(uEmo>1?.015:0.);
  vec3 k=toLab(hue(0,L,(1.22+.05*a-.24*pk+.12*r)*SKIN));
  k.yz=rot(-.42*pk)*k.yz;return fromLab(k);}   // pride: from mauve to pink sandstone
 // the hidden bed, at the bottom of the cut: dark, whatever was felt
 vec3 floorTone(){return mixLab(hue(0,.25,.75),vec3(.022,.019,.018),.20);}`

const EDGE = `
 float relief(vec2 p,float dome){float u=sat(dome*1.06);return 1.-pow(1.-u,1.75);}       // 0 rim → 1 worn table
 vec2 dipDir(){float a=1.62+(h11(uSeed+2.3)-.5)*1.3;return vec2(cos(a),sin(a));}
 float edgeOf(vec2 p,float d){return d-(noise(p*3.3+uSeed*.7))*.010-noise(p*11.+uSeed)*.004;}`

const BAKE = `void bake(vec2 p,float d,float dome,inout Bake b){
 float k=relief(p,dome);
 vec2 dir=dipDir(), tg=vec2(-dir.y,dir.x);
 bool tiny=uPx<60.; float fade=smoothstep(70.,170.,uPx);
 int j=i2();
 vec2 pw=p+vec2(fbm(p*1.6+uSeed,3),fbm(p*1.6+uSeed+9.,3))*.26-.13;
 float warp=(fbm(pw*1.3+uSeed*1.7,3)-.5)*.34+(noise(pw*6.+uSeed)-.5)*.040+(noise(pw*17.+uSeed)-.5)*.014*fade;
 float side=dot(dir,p/uHalf), along=dot(p,tg);
 // nearly planar beds through a domed pebble: they cross it, they do not ring it
 float dip=uSize==0?.66:uSize==1?.70:.74;
 float z=.55*k+side*dip+.30+warp*.75;
 // a healed fault: everything below the skin steps across it
 float fx=along-(h11(uSeed+4.)<.5?-1.:1.)*uHalf.x*.34+(noise(p*4.+uSeed)-.5)*.11+(noise(p*13.+uSeed)-.5)*.035+dot(p,dir)*.62;
 if(uSize>0) z+=(uSize==2?.13:.085)*(smoothstep(-.004,.004,fx)-.5);
 float s0=uSize==0?.25:uSize==1?.45:.61;
 s0+=uEmo>1?(uSize==0?.08:.04):0.;
 float room=1.-smoothstep(.75,1.55,length((p-uGbox.xy)/(uGbox.zw+.11))+(noise(pw*3.1+uSeed)-.5)*.4);
 z=mix(z,max(z,s0+.17),room*uGlyph);
 float th=z-s0, t=-th;                                     // th: skin thickness, t: depth into the beds
 // ── the V cut ──
 vec2 g=glyphAt(p);
 float w=uGw*(uPx<30.?1.08:uPx<40.?1.18:tiny?1.30:1.55)*(.76+.48*noise(p*3.6+uSeed*.7))*(1.+(noise(p*14.+uSeed)-.5)*.16*fade);
 {float ed=9.;for(int i=1+uFrom;i<32;i++){if(i>=uDataN)break;ed=min(ed,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
  w*=mix(mix(.46,.70,float(tiny)),1.,smoothstep(0.,.13,ed))*.96;}           // the graver enters and leaves by a point
 float gx=g.x+((noise(p*52.+uSeed)-.5)*.13-smoothstep(.72,.90,noise(p*21.+uSeed*3.))*.20)*w*fade;
 float v=sat(1.-gx/w);
 float inCut=smoothstep(0.,.10,v);
 float e=max(uAA*1.4,.004);
 // ── palette ──
 vec3 skin=skinTone();
 vec3 white=mixLab(hue(0,.915,.16),hue(j,.915,.16),.4);
 float am=isAmber(PRI(j));
 vec3 bDark=duo()?hue(j,.385+.24*am,1.40+.15*am):hue(0,.235+.05*am,.95);
 vec3 bMid =duo()?hue(j,.505+.23*am,1.35+.2*am):hue(0,.415+.10*am,1.15);
 vec3 bDeep=duo()?hue(j,.285+.22*am,1.25+.2*am):hue(0,.165+.04*am,.80);
 vec3 bPale=mixLab(white,bMid,.42);
 float grain=(noise(vec2(z*52.+noise(pw*3.)*1.8,uSeed*.13+.5))-.5)+(noise(vec2(z*140.,3.7))-.5)*.6*fade;

 // ── skin: translucent chalcedony, the bed darkens it where it runs thin ──
 float cloud=fbm(pw*2.0+uSeed*3.,5), cl2=fbm(pw*5.0+uSeed,4), mist=fbm(pw*9.+uSeed*5.,4);
 vec3 lk=toLab(skin);
 vec3 lo=fromLab(vec3(lk.x*.74,lk.yz*.98)), hi=fromLab(vec3(min(.86,lk.x+.13),lk.yz*.72));
 vec3 col=mixLab(skin,hi,smoothstep(.50,.78,cloud)*.80);
 col=mixLab(col,lo,smoothstep(.52,.26,cloud)*.75);
 col=mixLab(col,hi,smoothstep(.56,.80,cl2)*.30*fade);
 col=mixLab(col,lo,smoothstep(.54,.76,mist)*.45*fade);
 // drowned inclusions, soft because they sit under the surface
 vec4 vo=voro(pw*13.+uSeed);
 col=mix(col,lo*.62,smoothstep(.30,.02,vo.x)*step(.80,vo.z)*.55*fade*(1.-room*.6));
 col*=1.+((noise(p*40.+uSeed)-.5)*.10+(noise(p*95.+uSeed)-.5)*.07)*fade;
 vec3 under=duo()?mixLab(skin,bDark,.72):mixLab(bDark,skin,.20);
 float thin=1.-smoothstep(-.01,(uSize==0?.26:.34),th+(cloud-.5)*.16);
 col=mixLab(col,under,thin*(duo()?.45-.2*am:.55));
 float trans=thin*.6+.25*(1.-thin);

 // ── beds ──
 vec3 bed=bDark; float hard=0., btr=0.;
 #define VAR(i,f) max(0.,2.5*noise(vec2(along*(f)+float(i)*7.31+uSeed*.37,float(i)*3.7+uSeed*.11+t*.8))-.25)
 #define LAY(at,c,H_,T_) { float m_=smoothstep((at)-e,(at)+e,t); bed=mix(bed,c,m_); hard=mix(hard,H_,m_); btr=mix(btr,T_,m_); }
 float a0=(uSize==0?.085:uSize==1?.100:.095)*(.60+.50*VAR(1,2.0));      // hidden bed
 float mid=1.+.8*(1.-fade);
 float a1=a0+(uSize==0?.055:.042)*VAR(2,2.6)*mid;                            // white
 float a2=a1+.055*VAR(3,1.7);                                            // mid
 float a3=a2+.014*VAR(4,3.5);                                            // milky thread
 float a4=a3+.085*(.4+.6*VAR(5,1.5));                                    // deep
 float a5=a4+(uSize==2?.045:.032)*VAR(6,3.0)*mid;                                            // white
 float a6=a5+.060*VAR(7,2.2);
 LAY(a0,white*(.80+grain*.22),1.,.9)
 LAY(a1,bMid*(1.+grain*.8),0.,.35)
 if(uSize>0) LAY(a2,bPale*(1.+grain*.3),1.,.7)
 LAY(a3,bDeep*(1.+grain*.9),0.,0.)
 if(uSize>0){ if(uSize>1) LAY(a4,white*(.70+grain*.3),1.,.8) LAY(a5,bDark*(1.+grain*.8),0.,.1) LAY(a6,bMid*(.85+grain*.9),0.,.2) }
 // the erosion surface: an older set lying at another angle, truncating under a pale pebbly skin
 float unc=(uSize==2?.27:.33)+(noise(vec2(along*2.3,uSeed*.7))-.5)*.20+(noise(vec2(along*9.,uSeed))-.5)*.035;
 if(uSize>0){ float t2=t-unc+along*.34*(h11(uSeed+6.)<.5?-1.:1.)+(noise(pw*3.+uSeed+4.)-.5)*.05;
   float band=noise(vec2(t2*19.,uSeed*.53+2.));
   vec3 old=mixLab(bDeep,bMid,smoothstep(.40,.68,band));
   old=mixLab(old,white*.75,smoothstep(.72,.79,band));
   old*=1.+grain*.7;
   float m_=smoothstep(unc-e,unc+e,t); bed=mix(bed,old,m_); hard*=1.-m_; btr*=1.-m_;
   bed=mix(bed,bPale,(1.-smoothstep(.004,.010,abs(t-unc)))*.75); }
 // a lens of quartz that begins and ends inside the hidden bed
 vec2 lq=vec2(along-uHalf.x*(h11(uSeed+12.)-.5)*.9+(noise(p*5.)-.5)*.1, t-a0*.55);
 float lens=1.-smoothstep(.8,1.1,length(lq/vec2(.22,.016))+(noise(p*21.+uSeed)-.5)*.5);
 bed=mix(bed,white*.82,lens*float(uSize>0));
 // third emotion: one thin bed between skin and hidden bed
 vec3 third=hue(uEmo>2?2:0,.60+.10*isAmber(PRI(uEmo>2?2:0)),1.65);
 if(uEmo>2) bed=mix(bed,third,1.-smoothstep(.038-e,.038+e,t-(noise(vec2(along*4.,uSeed))-.5)*.014));
 float below=1.-smoothstep(-e,e,th);

 if(tiny){
   // the same beds on the same growth coordinate as the large stone: same contour along the same rim,
   // same order of colours, only fewer and each at least a pixel and a half wide
   float aa=max(e,.55/uPx);
   float tt=t+(.95/uPx)*smoothstep(-.30,-.02,t);                  // about half a pixel bolder
   below=smoothstep(-aa,aa,tt);
   float w0=max(a0,2.0/uPx), w1=w0+max(a1-a0,2.6/uPx), w2=w1+max(a3-a1,3.0/uPx), w3=w2+max(a5-a4,2.6/uPx);
   bed=bDark; hard=0.; btr=0.;
   #define BAND(at,c,H_) { float m_=smoothstep((at)-aa,(at)+aa,tt); bed=mix(bed,c,m_); hard=mix(hard,H_,m_); }
   BAND(w0,white*(.82+grain*.12),1.)
   BAND(w1,bMid*(1.+grain*.4),0.)
   if(uSize>0){ BAND(w2,white*(.74+grain*.15),1.) BAND(w3,bDark*(1.+grain*.4),0.) }
   if(uEmo>2) bed=mix(bed,third,1.-smoothstep(-aa,aa,tt-max(.038,1.6/uPx)));
   btr=hard*.7;
 }
 col=mix(col,bed,below);
 trans=mix(trans,btr,below); hard*=below;
 // the skin's feathered edge: one broken milky seam
 float seam=(1.-smoothstep(.003,.020,abs(th-.008)))*(tiny?0.:1.);
 col=mix(col,white*.8,seam*.55*smoothstep(.38,.70,noise(pw*5.+uSeed)));
 if(uSize>0&&!tiny){float fl=(1.-smoothstep(uAA*.5,uAA*.5+.006,abs(fx)))*(1.-smoothstep(-.02,.10,th));col=mix(col,white*.75,fl*.55*smoothstep(.35,.6,noise(p*6.))*(1.-smoothstep(-.01,.03,th)));}
 // river bruises, never on the drawing
 float marks=0.;
 if(uPx>90.){vec2 q=p*8.5+uSeed*.37;vec2 id=floor(q),f2=fract(q)-.5-(h22(id)-.5)*.5;
   float r=.13+.12*h21(id+3.);f2=rot(h21(id+5.)*6.28)*f2;
   float arc=1.-smoothstep(.012,.05,abs(length(f2)-r)); arc*=smoothstep(.0,.16,f2.y);
   marks=arc*step(.87,h21(id+1.))*smoothstep(.45,.7,noise(p*2.4+uSeed+5.))*(1.-room)*smoothstep(.02,.2,th);}
 col=mix(col,hi,marks*.5);

 // ── the cut: the skin thins down the wall, the hidden bed comes through ──
 vec3 flo=floorTone();
 // around the lip the skin is already thinner
 float halo=(1.-smoothstep(w,w*2.3,g.x))*(1.-inCut)*(1.-below)*(tiny?0.:1.);
 col=mix(col,mixLab(col,under,.55),halo*.38);
 // the freshly cut wall: skin paling as it thins at the lip, then smoky where the bed shows through, then the bed
 vec3 ks=toLab(skin);
 vec3 lipC=fromLab(vec3(min(.84,ks.x+.17),ks.yz*.95));
 vec3 midC=mixLab(skin,flo,.45);
 vec3 wallC=mixLab(col,lipC,smoothstep(.0,.14,v)*(1.-below)*(tiny?0.:.62));
 wallC=mixLab(wallC,midC,smoothstep(.14,tiny?.22:.38,v));
 vec3 cutC=mixLab(wallC,flo,tiny?smoothstep(.34,.56,v):smoothstep(.34,.72,v));
 cutC*=1.+(noise(p*70.+uSeed)-.5)*.45*fade*smoothstep(.35,.6,v)+(noise(vec2(v*9.+noise(p*5.),uSeed))-.5)*.20*fade;
 if(!tiny){vec2 eg=vec2(glyphAt(p+vec2(.006,0)).x-glyphAt(p-vec2(.006,0)).x,glyphAt(p+vec2(0,.006)).x-glyphAt(p-vec2(0,.006)).x);
    float farW=smoothstep(-.05,.55,dot(eg/max(length(eg),1e-5),vec2(.55,-.83)));
    vec3 w5=mix(mix(col*.50,flo,.45),col*(.62+.36*noise(p*44.+uSeed)),farW);
    cutC=mix(w5,flo*(.80+.50*noise(p*60.+uSeed)),smoothstep(.34,.60,v));}
 col=mix(col,cutC,inCut);
 // ── height ──
 float lumps=(fbm(p*2.1+uSeed,3)-.5)*.052+(noise(p*6.5+uSeed)-.5)*.010;
 float ledge=(hard*.010-(1.-hard)*below*.006)*(tiny?0.:1.);
 b.h=.34*k+(lumps+ledge)*(1.-inCut)-v*w*(tiny?1.15:1.35)-marks*.003
   -(1.-smoothstep(0.,.016,abs(fx)))*.004*float(uSize>0&&!tiny)*(1.-smoothstep(-.02,.10,th));
 b.albedo=col;
 b.rough=mix(mix(.39+(cl2-.5)*.30+(mist-.5)*.16,.46,below),.62,smoothstep(.45,.7,v))+marks*.2;
 // growth coordinate of the skin (agate fortification), read back with parallax under tilt
 float gz=.55*k+side*.34+warp*1.05+(noise(pw*2.6+uSeed*2.)-.5)*.16;
 b.m=vec3(inCut,sat(trans*(1.-inCut)),gz);}`

const LIGHT = `
 float shade3(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.2);float r=1.;for(int i=1+uFrom;i<=3;i++){float t=.027*float(i)-.012;float k=(H(p+dir*t)-(h+t*.9))/(t+.006);r=min(r,1.-sat(k*1.6));}return r;}
 vec3 light(Surf s){Pbr q=pbrDefaults();q.shadow=0.;s.rough=mix(max(s.rough,.60),s.rough,s.m.x);q.f0=.030;q.sss=.22*(.35+s.m.y);q.sssCol=tone(PRI(0),.80,1.3*SKIN);q.envGain=.20;q.coat=.013*(1.-s.m.x);
 vec3 L=keyDir();
 vec3 c=pbr(s,q);
 float cut=s.m.x;
 float sh=cut>.01?shade3(s.p,s.h,L):1.;
 c*=mix(1.,.46+.54*sh,sat(cut*1.6+.20));
 // V walls: the wall under the light falls dark, the far wall drinks it
 vec2 Lx=normalize(L.xy);
 float face=dot(s.n.xy,Lx);
 c*=1.-cut*sat(-face*1.5)*.46;
 c+=s.albedo*cut*sat(face*1.3)*(uEmo>1&&isAmber(PRI(0))>.5?.55:.85);
 float lip=smoothstep(0.,.10,cut)*(1.-smoothstep(.35,.95,cut))*smoothstep(.30,.75,face);
 c+=tone(SEC(0),.93,.45)*lip*.10*mix(1.,.55,uNight)*smoothstep(60.,120.,uPx);
 // inside the stone: a second look a little below the surface. The layers never move; each stretch of a layer has its own slope and lights when it faces the lamp
 vec2 off=vec2(.008,-.014);
 float gz=texR((s.p+off)/2.3+.5).a;
 float skinM=(1.-cut)*smoothstep(.02,.28,s.dome)*(1.-.0*s.m.y);
 float ph=gz*58.+sin(gz*23.)*2.2+sin(gz*9.7)*1.1;
 float rings=smoothstep(-.35,.85,sin(ph))-.5;
 float fine=sin(ph*2.7+1.)*.22;
 vec2 gd=vec2(texR((s.p+off+vec2(.05,0.))/2.3+.5).a-gz,texR((s.p+off+vec2(0.,.05))/2.3+.5).a-gz);gd/=max(length(gd),.022);
 float slope=dot(gd,Lx)*.62+dot(gd,uTilt)*.55+dot(s.n.xy,Lx)*.5;float band=pow(sat(.42+.58*slope),2.6);
 float show=smoothstep(40.,110.,uPx);
 c*=1.+skinM*(rings+fine*.6)*(.055+band*.62)*show;
 c+=tone(SEC(0),.82,SKIN)*skinM*band*sat(rings*2.+fine)*.17*mix(1.,.65,uNight)*show;
 // translucency: light that entered up-left pools against the far wall, in the body colour
 float far=sat(.5-dot(s.p/uHalf,Lx)*.8);
 c+=tone(PRI(0),.66,1.5*SKIN)*cabGlow(s)*(1.-cut)*(.10+.05*band)*mix(1.,.7,uNight);
 c+=tone(SEC(0),.80,SKIN)*s.m.y*(far*.035+band*.10)*(1.-cut)*mix(1.,.55,uNight);
 c=max(c,s.albedo*.62*(1.-cut)*smoothstep(.15,.55,s.dome)*mix(1.,.55,uNight));
 return c;}`

const GROUND = `vec4 ground(vec2 p,float d){vec3 L=keyDir();vec2 off=-L.xy/max(L.z,.45)*.5;
 float con=smoothstep(-.022,.012,inside(p-off*.022+vec2(0,.006))),near=smoothstep(-.07,.05,inside(p-off*.06)),far=smoothstep(-.20,.14,inside(p-off*.12));
 float a=sat(con*.52+near*.22+far*.12)*mix(1.,1.5,uNight);
 return vec4(mix(vec3(.055,.038,.022),vec3(0),uNight)*a,a)*.6;}`

export const nicolo: StoneConcept = {
  id: "nicolo",
  // One face: the sign keeps the place it has on the large stone, at every size.
  glyph: PLACE,
  data: (context) => leafCutData(context, () => PLACE),
  shaders: { common: COMMON, edge: EDGE, bake: BAKE, light: LIGHT, ground: GROUND },
}

/**
 * Mended with gold: the basalt breaks, molten metal in the colour of the sign's
 * emotion pours along the crack, and the sign is cut as it passes. The last frame is the stone
 * at rest.
 */
import { mendedBasalt } from "../concepts/mended-basalt"
import { placedPoint, placeGlyph } from "../glyph-layout"
import { bump, hypot } from "../math"
import type { LayoutContext, Point, StoneConcept, Vec4 } from "../types"
import type { RevealKind, StoneReveal } from "./types"
import { wrapReveal } from "./wrap"

/**
 * The fracture restated outside the bake (same jitter as the basalt's, so gap and
 * pour sit exactly in its crack), and the loose side of the stone.
 */
const BREAK = `
float gBake=0.,gRaw=0.,gOn=0.,gGap=0.,gLip=9.;vec2 gQ=vec2(0),gDir=vec2(1,0);
vec3 crkAt(vec2 p){float m=9.,t=0.,sd=1.;gDir=vec2(1,0);if(uData[16].x<=0.)return vec3(9.,0.,1.);
 vec2 q=p+((vec2(noise(p*13.+uSeed),noise(p*13.+uSeed+5.))-.5)*.040+(vec2(noise(p*37.),noise(p*37.+3.))-.5)*.014)*smoothstep(56.,66.,uPx);
 for(int i=0;i<11;i++){vec4 A=uData[26+i/2],B=uData[26+(i+1)/2];vec2 a=(i%2==0)?A.xy:A.zw,b=((i+1)%2==0)?B.xy:B.zw;
  vec2 v=b-a,w=q-a;float k=clamp(dot(w,v)/(dot(v,v)+1e-6),0.,1.);float d=length(w-v*k);if(d<m){m=d;t=(float(i)+k)/11.;sd=sign(v.x*w.y-v.y*w.x);gDir=(w-v*k)/max(d,1e-4);}}
 return vec3(m,t,sd);}
// + inside the side that breaks away
float pieceSd(vec2 p){vec3 fr=crkAt(p);vec2 n=uData[9].xy,u=uData[10].zw;
 float side=fr.x<.16?fr.z*sign(u.x*n.y-u.y*n.x):dot(p-uData[10].xy,n);return side>=0.?fr.x:-fr.x;}
// how far the loose side stands out: it jumps, holds, and is set back before the gold
float liftAmp(){if(uData[16].x<=0.||uSize==0)return 0.;
 float on=smoothstep(.190,.200,uK)*(1.+.22*exp(-((uK-.202)/.008)*((uK-.202)/.008)));
 return (uSize==2?.026:.028)*on*(1.-smoothstep(.405,.440,uK));}
vec2 offAt(vec2 p,float A){float f=1.;if(uSize==1){float t=crkAt(p).y/max(uData[16].z,.5);f=clamp(1.-t,0.,1.);f*=f;}return uData[9].xy*A*f;}
`

const EDGE_OUT = `
float edgeOf(vec2 p,float d){
 if(gBake>.5||gRaw>.5)return rawEdge(p,d);
 gOn=0.;gGap=0.;gLip=9.;gQ=p;float A=liftAmp();if(A<=0.)return rawEdge(p,d);
 vec2 o=offAt(p-uData[9].xy*A,A);float r=rawEdge(p,d);if(length(o)<.006)return r;
 vec2 q=p-o;float dP=min(rawEdge(q,inside(q)),pieceSd(q)),dS=min(r,-pieceSd(p));
 // between the two lips you look down into the stone; only at the mouth, on the rim, has it parted right through
 // (a stopped crack is not through anywhere)
 float mouth=uSize==1?0.:.022+.050*noise(p*23.+uSeed);
 if(max(dP,dS)<r&&r>mouth&&max(dP,dS)<uAA&&length(o)<.08){
  gGap=smoothstep(-uAA,uAA,-max(dP,dS));
  // how far from the lip whose broken face looks toward the lamp
  gLip=max(0.,dot(uData[9].xy,keyDir().xy)>=0.?-dS:-dP);if(dP>dS&&dP>0.){gOn=1.;gQ=q;}return r;}
 if(dP>dS){gOn=1.;gQ=q;return dP;}return dS;}
`

const KIND_COMMON = `
float woundSd(vec2 p,vec3 fr){float wob=(noise(p*4.3+uSeed*3.)-.5)*.17+(noise(p*13.+uSeed)-.5)*.055;return .135+.045*sq(2.*fr.y-1.)+.012*(1.-smoothstep(56.,66.,uPx))-fr.x+wob;}
`

const LIGHT = `
// molten gold lying in a groove: flat in the middle, a meniscus at the walls, its reflection broken by the grain.
// lamp = +1 on the half that lies under the lamp-side wall (that wall throws its shade on the metal)
vec3 liquid(float T,vec3 n,float rr,float lamp,vec2 p){
 vec3 L=keyDir(),Hh=normalize(L+vec3(0,0,1));
 float broad=noise(p*11.+uSeed*3.)-.5,grain=noise(p*42.+uSeed)-.5;
 float m_=sat(dot(n,L)*1.5-.50+broad*1.1+.50*T);
 vec3 c=mix(sgnMetal(.52,1.),sgnMetal(.74,1.1),m_);
 c=mix(c,sgnMetal(.85,1.)*1.06,sat((T-.42)*1.8)*(.45+.9*m_));
 c*=1.+grain*(.75-.35*sat(T))+broad*.45;
 c+=sgnMetal(.95,.45)*1.15*pow(sat(dot(n,Hh)),mix(34.,70.,sat(T)))*(.35+.75*T)*smoothstep(.38,.70,noise(p*27.+uSeed+4.));
 c*=1.-.45*smoothstep(.76,1.,rr);
 c*=1.-.60*smoothstep(.52,.78,rr)*sat(lamp);
 return c;}
vec3 grainN(vec2 p){return vec3(vec2(noise(p*38.),noise(p*38.+7.))-.5,0.)*.45;}
// the path of the hairline, across its own run: linear between random knots, so it turns in corners
float crackLine(float x,out float slope){float o=0.;slope=0.;
 for(int i=0;i<2;i++){float f=i==0?9.:27.,a=i==0?.085:.028;float u_=x*f+float(i)*7.3,j=floor(u_),r0=h11(j*3.17+uSeed)-.5,r1=h11((j+1.)*3.17+uSeed)-.5;
  o+=mix(r0,r1,u_-j)*a;slope+=(r1-r0)*a*f;}
 return o;}
vec3 light(Surf s){float k=uK;if(k>=1.)return base_light(s);
 vec2 p0=s.p;bool onP=gOn>.5;float A=liftAmp();if(onP)s=surf(gQ);
 float tiny=1.-smoothstep(56.,66.,uPx),aa=uAA;
 bool line=uData[16].x>0.,broken=uSize>0||uEmo>1,solo=uEmo<2,pourCrack=uSize==2&&solo;
 vec2 n=uData[9].xy,u=uData[10].zw;vec3 fr=crkAt(s.p);vec2 dir=gDir;float stop=max(uData[16].z,.5),t=fr.y/stop;
 // ── the crack runs: a point of the fracture opens when the head has passed its own length along it
 float hd=sat((k-.160)/.032)*1.30;
 bool opened=false;
 if(broken){if(line)opened=t+fr.x*.55+(noise(s.p*24.+uSeed)-.5)*.04<hd;
  else opened=dot(s.p-uData[0].zw,vec2(-n.y,n.x))+(noise(s.p*14.+uSeed)-.5)*.10<mix(-.75,.75,sat((k-.180)/.20));}
 // with two feelings the crust does not fall at once: it comes away in chips, outward from the break, as it stands open
 float crust=1.;
 if(!solo&&line&&uSize>0){vec4 v=voro(s.p*13.+uSeed*5.);
  float far=fr.x+(v.w-.5)*.085+(t-.5)*.07,reach=mix(-.03,.29,sat((k-.185)/.215));
  opened=opened&&far<reach;if(k<.405)crust=mix(.30,1.,sat((reach-far)/.035));}
 // ── when the gold reaches each point of the sign
 float g0=pourCrack?max(.585,mix(.428,.575,uData[13].w)+.065):(uSize==0&&solo?.22:.46), g1=pourCrack?.740:(uSize==0&&solo?.70:.735);
 float y0=uData[14].z,y1=max(uData[14].w,y0+.05);bool mainS=s.g.y>=y0-.004&&s.g.y<=y1+.004;
 float lead=mainS?mix(g0,g1,sat((s.g.y-y0)/(y1-y0))):g1+.012+.030*s.g.y;
 float gz=uGlyph>.5?step(s.g.x,uGw*2.9):0.;
 // the sign's cut opens with a pointed tip, not a squared end
 bool mended=gz>.5?s.g.x<uGw*2.9*sat((k-lead+.012)/.012):opened;
 // ── the pour along the break
 bool fl=uData[13].z>.5;float tc=fl?1.-t:t;
 float c0=.428,c1=.575;float tHead=sat((k-c0)/(c1-c0))*1.04-.02;
 float wc=max(uGw*.74,2./uPx*1.05)*(.60+.85*noise(vec2(fr.y*12.,uSeed)))*(1.+.4*smoothstep(.58,.84,noise(vec2(fr.y*6.,uSeed+9.)))*(1.-tiny));
 wc=mix(wc,2./uPx*1.15,tiny);
 float x=fr.x+((noise(s.p*30.+uSeed*8.)-.5)*.55+(noise(s.p*11.+uSeed*2.)-.5)*.35)*wc*(1.-tiny);
 float len=uData[9].w*stop;
 float ahead=(tc-tHead)*len;
 bool twig=pourCrack&&s.m.x<0.&&fr.x>wc*1.7;
 if(twig)ahead=max((uData[13].z>.5?.48:.52)-tHead,0.)*len+(tHead>.5?fr.x-(k-mix(c0,c1,.5))*3.:fr.x);
 float age=max(k-mix(c0,c1,sat(tc)),0.);
 float bulb=1.-smoothstep(.02,.11,-ahead);
 float lv=mix(.68,.88,bulb)+.74*ss_(.800,.850,k);
 float rc=ahead>0.?length(vec2(ahead*.85,x)):x;if(twig)rc=wc*.35;
 float fillC=pourCrack&&tHead>-.015?smoothstep(lv*wc+aa,lv*wc-aa,rc):0.;
 if(twig)fillC=step(ahead,0.);
 if(k>.850)fillC=1.;
 // ── the sign's groove filling from the bottom up
 float gAge=max(k-lead,0.);
 // the metal stays below the lips until it cools; its two ends are needles, not caps
 float cooled=ss_(.800,.850,k),point=sat(gAge/.015);
 if(mainS)point*=mix(.55,1.,sat((s.g.y-y0)/.028))*mix(.55,1.,sat((y1-s.g.y)/.022));
 float lg=mix(mix(.42,.80,ss_(0.,.035,gAge))*point,1.9,cooled);
 float fillG=k>=lead+.003?smoothstep(lg*uGw*1.15+aa,lg*uGw*1.15-aa,s.g.x):0.;
 if(k>.850)fillG=1.;
 // ── the stone at this point: whole, or broken (never both)
 Surf f=s;float gold=0.,mend=0.;
 if(!mended){gBlank=1.;f=surf(s.p);gBlank=0.;}
 else{gold=sat(s.m.x);mend=sat(-s.m.x);f.m.x=gold*fillG-mend*fillC;}
 gRaw=1.;gBlank=!mended&&gz>.5?1.:0.;vec3 c=base_light(f);gBlank=0.;gRaw=0.; // no sign before its turn
 if(mended&&gz<.5)c*=crust;
 vec3 L=keyDir();
 // ── the fresh break: a near-black core, a pale broken lip on the wall that faces the lamp
 if(broken&&line&&opened){
  float past=uSize==1?step(fr.y,uData[16].z-.004):1.;
  float tip=sat((hd-t)/.14);
  float shut=uSize==1?1.-ss_(.405,.450,k):1.-ss_(.800,.855,k);
  float gw=(solo?wc*(uSize==1?1.25:1.1)*(uSize==1?1.-.75*sq(t):1.):.016*(1.-ss_(.205,.29,k)))*tip*past*shut*(1.+.5*exp(-sq((k-.198)/.012)));
  if(gw>.0008){
   float core=smoothstep(gw+aa,gw-aa,x)*(1.-fillC*mend);
   float lit=step(dot(dir,L.xy),0.);
   float lipW=mix(.010,2.4/uPx,tiny)*mix(sat(noise(s.p*13.+uSeed+7.)*3.2-1.1),1.,tiny)*(.5+1.1*noise(s.p*31.+uSeed));
   float lip=smoothstep(gw-aa,gw+aa,x)*smoothstep(gw+lipW+aa,gw+lipW-aa,x)*(1.-fillC)*(1.-sat(A*40.)*(1.-tiny));
   vec3 pale=mix(vec3(.09,.083,.078),vec3(.34,.32,.30),noise(s.p*55.+uSeed+2.));
   pale=mix(pale,vec3(.46,.44,.41)*(1.-.3*uNight),tiny);
   c=mix(c,pale,lip*lit*.92);c*=1.-.55*lip*(1.-lit);
   // once the piece has parted, the lip the lamp looks past is the gap itself: no painted black beside its broken face
   if(solo&&A>0.&&(onP?dot(n,L.xy)<=0.:dot(n,L.xy)>=0.))core*=mix(tiny,1.,1.-sat((length(offAt(s.p,A))-.006)/.012));
   c=mix(c,vec3(.0025,.0018,.0015),core);}}
 // ── the loose side: one rigid piece, its two fresh walls, and the tight shadow it drops
 if(A>0.){
  vec2 o=offAt(p0-n*A,A);float lf=sat(length(o)/.04);
  float farLit=onP?step(dot(n,L.xy),0.):step(0.,dot(n,L.xy)); // is this side the one the lamp looks into?
  if(!onP){vec2 q=p0-offAt(p0-n*A,A)-vec2(.022,-.034)*lf;float sh=smoothstep(-.006,.008,pieceSd(q))*smoothstep(-.006,.008,inside(q));c*=1.-.55*sh*lf;}
  // one break, not a ribbon: a black wall on the lamp's side, a black floor, and facing the lamp a single wall of
  // fresh rock that climbs from the dark to a crisp, chipped lip
  float ww=(solo&&uSize==2?wc*1.25:.016)*(.75+.6*noise(s.p*11.+uSeed+4.));
  float up=fr.x/ww+(noise(s.p*47.+uSeed)-.5)*.30,tight=1.-sat((length(offAt(s.p,A))-.006)/.012),nearW=smoothstep(1.+aa/ww,1.-aa/ww,up)*smoothstep(.0,.012,A);
  if(nearW>0.){vec4 fv=voro(s.p*26.+uSeed*2.);
   vec3 rock=stoneHue(.47,.66,.3)*(.16+1.7*fv.w*fv.w)*(.7+.6*noise(s.p*90.+uSeed))*sat(up*1.3-.22);
   vec3 wallC=mix(vec3(.0024,.0017,.0014),rock,farLit*tight*(1.-.4*uNight)*(uSize==1?.6:1.));
   c=mix(c,wallC,nearW*mix(1.,tight,farLit*(1.-tiny)*(solo?1.:0.)));}
  c=mix(c,stoneHue(.64,.5,.4),farLit*smoothstep(.006+aa,.001,abs(fr.x-ww))*smoothstep(.46,.66,noise(s.p*24.+uSeed+9.))*.6*tight*smoothstep(.0,.012,A)*(1.-.5*uNight)*(1.-tiny));
  if(gGap>0.){
   float lw=.038;
   vec4 fv=voro(s.p*24.+uSeed*2.),fw=voro(s.p*55.+uSeed);
   // fresh broken facets, each with its own slant and its own depth, so the wall steps down into black
   float dl=gLip+((fv.w-.5)*.030+(fw.w-.5)*.012)*(1.-tiny);
   vec3 face=stoneHue(.47,.66,.3)*(.05+2.3*fv.w*fv.w)*(.65+.7*fw.w)*(.8+.4*noise(s.p*90.+uSeed));
   face+=stoneHue(.70,.5,.3)*pow(sat(dot(normalize(vec3(h33(vec3(fw.w*91.,3.,uSeed)).xy-.5,.55)),normalize(keyDir()+vec3(0,0,1)))),14.)*.6;
   face*=mix(.28+.9*smoothstep(.30,.68,noise(s.p*17.+uSeed+6.)),1.,tiny);
   face*=(1.-tiny)*(solo?1.:0.); // under 56 px the pale lip beside the gap reads instead; with crystals as walls the gap stays black
   vec3 gc=mix(face*mix(1.35,1.1,uNight),vec3(.0022,.0016,.0013),smoothstep(.55,.95,dl/lw));
   gc=mix(gc,stoneHue(.66,.45,.4),smoothstep(.006+aa,.002,gLip)*smoothstep(.56,.76,noise(s.p*22.+uSeed+9.))*(1.-tiny)*(solo?.8:0.));
   c=mix(c,gc,gGap);}}
 float peak=exp(-sq((k-g1-.006)/.016));
 float cool=1.-ss_(.790,.850,k);
 // ── gold in the break
 if(pourCrack&&mended&&fillC>0.&&mend>0.&&cool>0.){
  float T=(.30+.70*exp(-age*11.))*cool*(1.+.35*peak);
  float rr=sat(rc/(lv*wc+1e-4));
  vec2 tg=u*(fl?-1.:1.);
  vec3 nn=normalize(vec3(dir*pow(rr,4.)*1.3+tg*pow(sat(ahead/wc),2.)*.9,1.)+grainN(s.p));
  c=mix(c,liquid(T,nn,rr,dot(dir,L.xy)*3.,s.p),fillC*mend*sat(cool*1.6));
  // its own heat on the walls, only inside the groove
  c+=s.albedo*sgnMetal(.70,1.1)*1.7*exp(-max(x-wc,0.)/.014)*(1.-mend)*T*sat(exp(-age*14.));}
 // ── the sign: a fresh cut (the stone's own colour, the far wall in the light), then the gold lying in it
 if(uGlyph>.5&&mended&&gz>.5&&cool>0.&&s.g.x<uGw*1.4){
  float e=.007;vec2 gg=vec2(glyphAt(s.p+vec2(e,0.)).x-s.g.x,glyphAt(s.p+vec2(0.,e)).x-s.g.x);gg/=max(length(gg),1e-4);
  float r0=s.g.x/(uGw*1.12),lamp=dot(gg,normalize(L.xy+1e-4));
  float dry=(1.-fillG*gold)*smoothstep(1.+aa/uGw,1.-aa/uGw,r0)*(1.-cooled);
  if(dry>0.){vec3 cut=stoneHue(.40,.55,.3)*(.55+.8*noise(s.p*44.+uSeed))*(.55+.45*r0);
   cut=mix(cut,stoneHue(.54,.55,.45)*(.35+1.3*noise(s.p*60.+uSeed)),smoothstep(.45,.80,r0)*sat(-lamp*1.6));
   cut*=1.-.80*smoothstep(.12,.55,r0)*sat(lamp*1.8);
   c=mix(c,cut,dry*.94);}
  if(fillG>0.&&gold>0.){
   float T=(.28+.72*exp(-gAge*12.))*cool*(mainS?1.+.45*peak:.55);
   float W=max(lg*uGw*1.15,1e-4);float rr=sat(s.g.x/W);
   float front=mainS?exp(-sq((k-lead)/.008)):0.;
   vec3 nn=normalize(vec3(gg*pow(rr,4.)*1.3,1.)+grainN(s.p));
   c=mix(c,liquid(T+.18*front,nn,rr,lamp*1.8*(1.-cooled),s.p)*(mainS?1.:.80),fillG*gold*sat(cool*1.6));}}
 // ── the thread: the blow also opens a hairline from the break toward the sign; the gold wicks along it, then it closes
 if(pourCrack&&uGlyph>.5&&k>.188&&k<.855&&s.g.x>uGw*.9){
  float kj=mix(c0,c1,uData[13].w);
  vec2 G=uData[13].xy,J=uData[14].xy;vec2 v=G-J;float len_=max(length(v),1e-3);vec2 e=v/len_,pe=vec2(-e.y,e.x),w=s.p-J;
  float al=dot(w,e),h=al/len_;
  if(h>-.02&&h<1.04){
   // straight runs and sharp kinks, two sizes of them
   float env_=sat(min(h,1.-h)*5.),slope,off=crackLine(al,slope)*env_;
   float y=dot(w,pe)-off,d=abs(y)/sqrt(1.+slope*slope);
   // a short barb that leaves it and dies in the rock
   float ab=al-len_*.42;float barb=9.;if(ab>0.&&ab<.13){float sl2;float o2=crackLine(len_*.42,sl2)*sat(.42*5.);barb=abs(dot(w,pe)-o2-ab*.85-(crackLine(ab*1.7+3.,sl2))*.5*sat(ab*20.))/1.35+ab*.05;}
   float opn=sat((k-.188)/.040)*1.25,pr=sat((k-kj)/max(g0-kj,.02));
   float shut=1.-ss_(.775,.850,k);
   // it pinches almost shut, pools in the kinks, and ends in a needle
   float kn=al*9.,pool=exp(-sq((kn-floor(kn+.5))/(9.*.016)))*step(.35,h11(floor(kn+.5)*5.7+uSeed));
   float wt=max(uGw*.30,.75/uPx)*mix(1.5,.3,sat(h))*(.3+1.5*sq(noise(vec2(al*23.,uSeed)))+.8*pool)*shut;
   if(h<opn&&wt>.0004){
    float hw=wt*mix(.62,1.,step(h,pr))*sat((opn-h)*6.);
    float cut=smoothstep(hw*1.7+aa,hw*1.7-aa,d);
    float bc=smoothstep(wt*.55+aa,wt*.55-aa,barb)*sat((opn-.55)*4.)*sat(1.-ab/.13);
    c=mix(c,vec3(.003,.002,.0015),max(cut*.92,bc*.85)*shut);
    // a pale lip on the side that faces the lamp
    c=mix(c,stoneHue(.55,.5,.5),exp(-sq((d-hw*2.3)/(aa*.9+hw*.5)))*step(y*dot(pe,L.xy),0.)*.60*shut*(1.-tiny));
    if(k>kj&&h<=pr){float m_=smoothstep(hw+aa,hw-aa,d),rr=sat(d/max(hw,1e-4));
     float age_=max(k-mix(kj,g0,sat(h)),0.),head=exp(-sq((h-pr)/.07))*step(pr,.999);
     float T=(.34+.45*exp(-age_*14.)+.5*head)*(1.-ss_(.76,.85,k));
     vec3 Hh=normalize(L+vec3(0,0,1));vec3 gn=normalize(vec3(pe*sign(y)*rr*.8,1.));
     vec3 au=mix(sgnMetal(.52,1.),sgnMetal(.75,1.1),sat(T))*(.45+1.1*noise(s.p*55.+uSeed));
     au+=sgnMetal(.90,.8)*pow(sat(dot(gn,Hh)),30.)*(.15+.6*T)+sgnMetal(.89,.8)*head*.5;
     au*=mix(1.,.35,smoothstep(-.25,.25,y/max(hw,1e-4)*sign(dot(pe,L.xy)))*(1.-tiny)); // down in the crack
     c=mix(c,au,m_);
     c+=sgnMetal(.62,1.1)*exp(-d/.012)*head*(1.-m_)*.35;}}}}
 // ── two or three feelings: the gold still mends, a thin seam along the lip of the crystal wound
 if(!solo&&line&&mended&&uSize>0&&!onP&&pieceSd(s.p)<0.){
  float wd=uSize==2?woundSd(s.p,fr):mix(.31,.03,smoothstep(0.,1.,t))*(1.+.2*tiny)-fr.x+(noise(s.p*4.3+uSeed*3.)-.5)*.17*sat(1.-t*.8)+(noise(s.p*13.+uSeed)-.5)*.055*sat(1.-t*.8);
  float pr=sat((k-.445)/.135)*1.05;
  float wt=max(uGw*.42,.9/uPx)*(.6+.8*noise(s.p*17.+uSeed))*(1.-ss_(.820,.920,k));
  float d=abs(wd+.012);
  if(t<pr&&wt>.0006&&t<.985&&s.g.x>uGw*2.){
   float m_=smoothstep(wt+aa,wt-aa,d);float rr=sat(d/wt);
   c*=1.-.6*smoothstep(wt*2.,wt,d);
   float T=(.30+.6*exp(-max(k-mix(.445,.58,t),0.)*10.))*(1.-ss_(.80,.90,k));
   c=mix(c,liquid(T,normalize(vec3(dir*pow(rr,4.)*1.3,1.)+grainN(s.p)),rr*.8,dot(dir,L.xy)*2.,s.p),m_);}}
 return c;}`

const GROUND = `vec4 ground(vec2 p,float d){vec4 g=base_ground(p,d);float A=liftAmp();
 if(A<=0.)return g;
 // the loosened side drops its own shadow, short and hard
 vec2 o=offAt(p-uData[9].xy*A,A);float lf=sat(length(o)/.04);vec2 q=p-o-vec2(.020,-.032)*lf;
 float a=smoothstep(-.022,.022,min(pieceSd(q),inside(q)))*lf*.26*mix(1.,1.4,uNight);
 vec3 tint=mix(vec3(.022,.018,.016),vec3(0),uNight);
 return vec4(g.rgb*(1.-a)+tint*a,g.a*(1.-a)+a);}`

/** A few angular crumbs of the same rock and one short puff; all gone before the still beat. */
const ABOVE = `vec4 above(vec2 p,float d){vec4 o=base_above(p,d);float k=uK;if(k<.174||k>.300||uData[16].x<=0.)return o;
 float t=sat((k-.180)/.105);float ft=1.-(1.-t)*(1.-t);
 vec2 A=uData[10].xy,B=uData[15].zw,u=uData[10].zw,n=uData[9].xy;
 vec3 col=vec3(0);float al=0.;
 // chips of the same basalt: irregular five-sided splinters, a fresh top face, broken bevels round it, each face
 // lit by its own slant, a dark thickness under them and a short shadow on the paper
 vec3 body=stoneHue(.43,.72,.3),L=keyDir();
 for(int i=0;i<6;i++){if(uSize==1&&i>2)break;float fi=float(i);vec3 r=h33(vec3(fi*3.1+1.,uSeed*.37,7.));
  bool atB=uSize==2&&i>2;vec2 E=atB?B:A;vec2 out_=atB?u:-u;
  vec2 c=E+out_*(.020+(.040+.090*r.x)*ft)+vec2(-out_.y,out_.x)*((mod(fi,3.)-1.)*(.026+.056*ft)+(r.y-.5)*.02)+vec2(0.,-.06*t*t*(.4+r.z));
  float sz=(.030+.030*r.z*r.z)*(mod(fi,3.)==0.?1.15:.82)*(1.-ss_(.262,.297,k))*step(.176+.008*r.y,k);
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
  vec3 cc=body*(.10+1.5*nl*nl)*(.55+.9*noise(p*95.+fi*3.))*(1.-.35*smoothstep(.62,.80,noise(p*52.+fi*9.)));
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
  if (!source.includes(from)) throw new Error(`stones: gold mending, basalt changed, missing ${from}`)
  return source.split(from).join(to)
}

/** Where the pour leaves the crack for the sign: the start of the longest stroke and the nearest point of the break. */
function pourData(context: LayoutContext): Vec4[] {
  const out: Vec4[] = (mendedBasalt.data?.(context) ?? []).map((row) => [row[0], row[1], row[2], row[3]])
  // The broken stone's bake reads the wound's reach from here instead of row 14.
  const reach = out[14][0]
  let start: Point = [9, 9]
  let joint: Point = [9, 9]
  let flip = 0
  let jointAt = 1
  let y0 = 0
  let y1 = 1
  if (context.glyph) {
    const strokes = context.glyph.strokes
    const placement = placeGlyph(context.glyph, context.size, context.polarity, mendedBasalt.glyphFor?.(context))
    const lengths = strokes.map((stroke) =>
      stroke.reduce((sum, p, i) => (i ? sum + hypot(p[0] - stroke[i - 1][0], p[1] - stroke[i - 1][1]) : 0), 0),
    )
    const total = lengths.reduce((a, b) => a + b, 0) || 1
    const longest = lengths.indexOf(Math.max(...lengths))
    // The main pour: the longest stroke and the long ones drawn right next to it; the short ones are islands.
    let first = longest
    let last = longest
    while (first > 0 && lengths[first - 1] >= 0.3 * lengths[longest]) first--
    while (last < strokes.length - 1 && lengths[last + 1] >= 0.3 * lengths[longest]) last++
    const before = (n: number) => lengths.slice(0, n).reduce((a, b) => a + b, 0)
    y0 = before(first) / total
    y1 = before(last + 1) / total
    start = placedPoint(placement, strokes[first][0])
    if (out[16][0] > 0) {
      const line: Point[] = []
      for (let i = 0; i < 6; i++) line.push([out[26 + i][0], out[26 + i][1]], [out[26 + i][2], out[26 + i][3]])
      let nearest = 1e9
      for (let i = 0; i < 11; i++) {
        for (let q = 0; q <= 1; q += 0.1) {
          const s = (i + q) / 11
          if (s < 0.1 || s > 0.9) continue
          const x: Point = [line[i][0] + (line[i + 1][0] - line[i][0]) * q, line[i][1] + (line[i + 1][1] - line[i][1]) * q]
          const d = hypot(x[0] - start[0], x[1] - start[1])
          if (d < nearest) {
            nearest = d
            joint = x
            jointAt = s
          }
        }
      }
      flip = jointAt < 0.5 ? 1 : 0
      jointAt = flip ? 1 - jointAt : jointAt
    }
  }
  out[13] = [start[0], start[1], flip, jointAt]
  out[14] = [joint[0], joint[1], y0, y1]
  out[25] = [reach, 0, 9, 1]
  return out
}

/** Makes the basalt able to show itself whole (before the tool) and to lose its chips during the film. */
function breakable(concept: StoneConcept): StoneConcept {
  let edge = concept.shaders.edge ?? ""
  edge = swap(edge, "bite(p,uData[10].xy,uData[10].zw,uData[16].x)", "bite(p,uData[10].xy,uData[10].zw,uData[16].x)+(1.-brokenE())*.3")
  edge = swap(edge, "bite(p,uData[15].zw,-uData[10].zw,uData[16].y)", "bite(p,uData[15].zw,-uData[10].zw,uData[16].y)+(1.-brokenE())*.3")
  edge = swap(edge, "-jg)-w);", "-jg)-w*brokenE()+(1.-brokenE())*.3);")
  edge = swap(edge, "float edgeOf(vec2 p,float d){", "float rawEdge(vec2 p,float d){")
  edge = BREAK + "float brokenE(){if(gBake>.5)return uBlank>.5?0.:1.;return step(.186,uK);}\n" + edge + EDGE_OUT

  let bake = concept.shaders.bake
  bake = swap(bake, "void bake(vec2 p,float d,float dome,inout Bake b){", "void base_bake(vec2 p,float d,float dome,inout Bake b){")
  bake = swap(bake, "if(uEmo<2){", "if(uBlank>.5){}else if(uEmo<2){")
  bake = swap(bake, "if(uEmo>2){", "if(uEmo>2&&uBlank<.5){")
  bake += "\nvoid bake(vec2 p,float d,float dome,inout Bake b){gBake=1.;base_bake(p,d,dome,b);}"
  bake = swap(bake, "uData[14].x", "uData[25].x")

  return { ...concept, data: pourData, shaders: { ...concept.shaders, edge, bake } }
}

const kind: RevealKind = {
  id: "gold-mending",
  duration: 3.8,
  room: (k) => 1 - 0.09 * bump(k, 0.4, 0.5, 0.78, 0.9),
  shaders: { common: KIND_COMMON, light: LIGHT, ground: GROUND, above: ABOVE },
}

export function goldMending(): StoneReveal {
  return wrapReveal(breakable(mendedBasalt), kind)
}

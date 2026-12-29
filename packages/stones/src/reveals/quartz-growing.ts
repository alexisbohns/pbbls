/**
 * The quartz grows: a hairline runs through the veined pebble and barely opens,
 * a crust of tiny crystals thickens from both walls until the vein is whole,
 * then the sign is cut. Nothing of the rock moves.
 */
import { veinedPebble } from "../concepts/veined-pebble"
import { breathAt, puff } from "./common"
import type { RevealKind, StoneReveal } from "./types"
import { wrapReveal } from "./wrap"

/** A patch of the pebble's GLSL; fails loudly if the stone's source has moved. */
function swap(source: string, from: string, to: string): string {
  if (!source.includes(from)) throw new Error(`stones: quartz film, veined pebble changed, missing ${from}`)
  return source.replace(from, to)
}

const WISPS = ` if(uBlank<.5&&!tiny){
  float band=smoothstep(max(.016,3.2/uPx),.0,halo)*(1.-cov)*(.55+.45*smoothstep(.2,.7,noise(p*11.+so*2.)));
  a*=hs>0.?1.-.46*band:1.+.24*band;
  float seam=abs(U+(noise(vec2(T*9.,so+3.))-.5)*1.1+(noise(vec2(T*37.,so))-.5)*.35);
  a*=1.-.38*cov*smoothstep(max(.17,1.6/(uPx*max(W,.02))),.02,seam)*smoothstep(.54,.70,noise(vec2(T*6.5,so+4.)));
 }
 // ── third emotion: ONE pocket`

/** The pebble's bake, able to show the rock before the vein, with a shadowed lip and the seam's wisps. */
function openableBake(source: string): string {
  let bake = source
  bake = swap(bake, "int nv=int(uData[8].x);", "int nv=uBlank>.5?0:int(uData[8].x);")
  bake = swap(bake, "if(uSize==2&&!tiny){", "if(uSize==2&&!tiny&&uBlank<.5){")
  const pocket = /if\(uEmo>2\)\{(\s+float R=)/
  if (!pocket.test(bake)) throw new Error("stones: quartz film, veined pebble changed, pocket not found")
  bake = bake.replace(pocket, "if(uEmo>2&&uBlank<.5){$1")
  bake = swap(bake, "float cov=0.,U=0.,T=0.,W=1.,halo=9.,", "float hs=0.,cov=0.,U=0.,T=0.,W=1.,halo=9.,")
  bake = swap(
    bake,
    `  halo=min(halo,e);
 }`,
    `  if(e<halo){halo=e;hs=sign(s)*dot(normalize(uData[2*k].xy+vec2(1e-5,0)),vec2(-.62,.79));}
 }`,
  )
  return swap(bake, " // ── third emotion: ONE pocket", WISPS)
}

const LIGHT = `
vec3 Tv3(int i){return normalize(cross(uData[2*i].xyz,vec3(0,0,1)));}
// the planes of r4-veine's veins, read the same way the bake reads them
void cvVein(int k,vec3 Q,out float s,out float t,out float w){vec4 A=uData[2*k],B=uData[2*k+1];
 s=dot(A.xyz,Q)-A.w;vec3 T=normalize(cross(A.xyz,vec3(0,0,1)));t=dot(Q,T);
 float sw=noise(vec2(t*2.3+B.y,B.y*.7)),sw2=noise(vec2(t*7.+B.y*2.,3.1));
 float var=uEmo>1&&k==0?.55:1.;
 w=B.x*(1.+var*(-.50+.95*sw+.34*(sw2-.5)));
 s+=(noise(vec2(t*3.7+B.y,9.))-.5)*min(B.x,.05)*.9;}
vec3 light(Surf s){float k=uK;if(k>=.985)return base_light(s);
 float so=uSeed*.173,aa=uAA*1.1+.0012,px=2./uPx;bool tiny=uPx<60.;
 // ── where the crack is: the nearest vein, in the bake's own warped space
 vec3 P=vec3(s.p,ZS*s.dome);
 vec3 Qf=vec3(noise3(P*8.+so)-.5,noise3(P*8.+so+5.)-.5,noise3(P*8.+so+9.)-.5)*.030*smoothstep(40.,110.,uPx);
 vec3 Q=P+vec3(noise3(P*2.4+so)-.5,noise3(P*2.4+so+7.)-.5,noise3(P*2.4+so+13.)-.5)*.080+Qf;
 int nv=int(uData[8].x);
 float s1=-1.,t1,w1;if(nv>1)cvVein(1,Q,s1,t1,w1);
 float E=9.,S=0.,T=0.,W=.03,K=0.;vec2 N=vec2(1,0),Tv=vec2(0,-1);
 for(int i=0;i<3;i++){if(i>=nv)break;float vs,vt,vw;vec3 Qi=Q;if(i==0&&nv>1)Qi+=uData[0].xyz*(.055*smoothstep(-.004,.004,s1));
  cvVein(i,Qi,vs,vt,vw);float e=abs(vs)-vw;if(e<E){E=e;S=vs;T=vt;W=vw;K=float(i);N=normalize(uData[2*i].xy+vec2(1e-5,0));
   Tv=normalize(cross(uData[2*i].xyz,vec3(0,0,1))).xy;}}
 float dir=fract(uSeed*.37)<.5?-1.:1.,along=T*dir;
 float lag=K*.028;
 // ── the two stones
 gBlank=1.;Surf b0=surf(s.p);vec3 before=base_light(b0);gBlank=0.;
 vec3 after=before;if(k>.30)after=base_light(s);
 float third=k>.30?sat(-s.m.z*1.4-.3):0.,qz=k>.30?smoothstep(.04,.26,s.m.x)*(1.-third):0.;
 float open_=uGlyph<.5?1.:smoothstep(uGw*2.4,uGw*3.2,s.g.x);   // 0 where the sign will be cut
 vec3 c=before;
 vec3 keyL=keyDir(),Hh=normalize(keyL+vec3(0,0,1));vec2 Ld=normalize(keyL.xy);
 float nightK=mix(1.,.6,uNight);
 // ── the fissure: a hairline that runs, then a narrow ragged opening, pinched here and bitten there
 float t0=tiny?.06:.09;
 float front=mix(-1.45,1.45,ss_(0.,.19,k-t0-lag));
 float ran=smoothstep(0.,.35,front-along);
 float open=ss_(t0+.07,t0+.23,k-lag);
 float zig=(noise(vec2(T*13.,so+K*5.))-.5)*.020+(noise(vec2(T*41.,so))-.5)*.010;
 float hair=max(.0028,px*(tiny?.9:.42))*(.45+.55*noise(vec2(T*7.,so+2.)));
 float sideW=sign(S+zig*(1.-open));
 float pinch=smoothstep(.22,.72,noise(vec2(T*7.5+K*3.,so+11.)));
 float wide=W*(tiny?.55:.08+.32*pinch);
 float bite=((noise(vec2(T*26.,sideW*3.+so))-.5)*.85+(noise(vec2(T*67.,sideW*5.+so))-.5)*.45)*min(W,.07)*(tiny?0.:.22);
 float half_=mix(hair,max(max(wide+bite,tiny?px*1.6:.0035),hair),open);
 float sc=S+zig*(1.-open*.7);
 float live=step(.001,ran)*step(along,front)*step(t0+lag,k);
 float gap=smoothstep(aa,-aa,abs(sc)-half_)*live*min(1.,.35+ran);
 float side=sign(sc+1e-6);
 float facing=-side*dot(N,Ld);                                   // >0: this wall looks at the lamp
 float x=sat(abs(sc)/max(half_,.001));
 // the broken rock: two different walls, grain on the lit one, depth only at the heart
 vec3 slot=before*.42;
 if(gap>0.&&k<.74){
 vec4 br=voro(vec2(T*38.,sc*70.)+so*3.);
 float grain=.72+.56*br.z+.45*(noise(s.p*62.+so)-.5);
 vec3 litW=before*(1.02*grain)+vec3(.030,.028,.026)*grain;
 vec3 shW=before*(.20+.16*br.w)+vec3(.003);
 slot=mix(shW,litW,smoothstep(-.35,.35,facing+(br.z-.5)*.35));
 float lens=smoothstep(.45,.85,pinch);                            // only the pinched-open lenses have a dark heart
 slot=mix(mix(before*.46,before*.15+vec3(.003),lens),slot,smoothstep(.04,.62,x+(br.w-.5)*.34));
 if(tiny)slot=mix(before*.12,before*.75,smoothstep(-.3,.5,facing)*x);
 slot=mix(before*.6,slot,open);
 }
 if(k<.74){
  c=mix(c,slot,gap);
  // the lips: one faint bright edge and one faint dark
  float out_=abs(sc)-half_;
  float lip=exp(-sq((out_-px*.6)/(px*.7)))*ran*live*(1.-ss_(.40,.56,k));
  c*=1.+lip*(facing>0.?-.20:.24)*(tiny?1.4:1.);
 }
 // ── the quartz: a ragged crust of tiny crystals, thickening from both walls until they meet
 // every crystal is a fixed cell of (length along the vein, distance across): it only appears, then keeps its place
 int iv=int(K+.5);float T0=dot(P,Tv3(iv));
 float cs=sc>0.?1.:-1.;                                          // which wall
 float sp=max(.021,px*3.1);
 vec4 cr=vec4(.3,.2,.5,.5),cf=cr;
 vec3 stain=uEmo>1?tone(PRI(1),.80,1.5):vec3(.80,.80,.77);
 float settle=ss_(.50,.60,k);                                    // by here the growth is the resting vein
 if(k>.29&&k<.61&&E<.09){
  vec2 cq=vec2(T0/sp,sc/(sp*.80));
  cq+=(vec2(noise(cq*.9+so),noise(cq*.9+so+5.))-.5)*.75;
  if(!tiny){cr=voro(cq+so*3.+cs*11.);cf=voro(cq*2.15+so*5.);}
  // how far this point is from its own wall, and when the front reaches it: tongues, then crystal points
  float half0=max(half_,px);
  float inward=sat((half0-abs(sc))/half0),outward=sat((abs(sc)-half0)/max(W*1.05-half0,.012));
  float tau=(abs(sc)<half0?.06+.86*inward:.10+.55*outward)
    +(noise(vec2(T0*3.5,so+K))-.5)*.55                          // shared by both walls
    +(noise(vec2(T0*7.+cs*4.7,so+K))-.5)*.50+(noise(vec2(T0*23.+cs*1.9,so+cs))-.5)*.30
    +(tiny?0.:(cr.z-.5)*.30+(cr.x-.45)*.34+(cf.z-.5)*.10);
  float tg=sat((k-.315-lag)/.285);
  float g=mix(tg,tg*tg*(3.-2.*tg),.5)*1.34+ss_(.52,.59,k-lag*.4)*1.3;
  float alive=smoothstep(-.012,.012,g-tau)*step(.315+lag,k);
  float where=max(gap,qz*ss_(.34,.50,k-lag)*smoothstep(.034,.008,E));   // the splinters seed later
  float cov=alive*where;
  // the crust stands in the slot and throws a narrow shadow just ahead of itself
  c*=1.-.45*smoothstep(-.16,0.,g-tau)*(1.-alive)*gap*step(.315+lag,k);
  if(cov>0.){
   float age=sat((g-tau)/.55);                                   // the young front is glassy, the foot turns milky
   vec3 nm=normalize(vec3((fract(cr.z*7.7)-.5)*1.7+(fract(cf.z*5.1)-.5)*.6,(fract(cr.w*5.3)-.5)*1.7+(fract(cf.w*3.3)-.5)*.6,.72));
   // the foot of the comb is older, milkier and calmer than the points; broad clouds run through the whole crust
   nm=normalize(mix(nm,vec3(0,0,1),.55*ss_(.25,1.,age)));
   float lm=.30+.86*sat(dot(nm,keyL));
   vec3 base_=mix(vec3(.60,.62,.62),stain*.80,.25);
   vec3 own=base_*lm*nightK;
   own=mix(own,slot*1.3+own*.55,.34);                             // clear at the points
   // the matter is the resting vein itself; each crystal only holds the lamp its own way
   float facet=mix((.34+.90*sat(dot(nm,keyL)))/(.34+.90*sat(keyL.z*.9+.1)),1.,settle);
   float fade=1.-settle;
   vec3 q=after*facet;
   q=mix(q,own,(1.-ss_(.0,.55,age))*.85*fade);
   if(!tiny){q*=1.-fade*(.34-.16*age)*smoothstep(.11,.0,cr.y);                   // the joints between neighbours
    q*=1.-.16*fade*smoothstep(.09,.0,cf.y);
    q+=fade*vec3(.14)*exp(-sq((cr.y-.11)/.05))*step(.55,fract(cr.z*3.9))*lm;
    q+=fade*vec3(.40)*pow(sat(dot(nm,Hh)),34.)*step(.66,fract(cf.w*7.3));}
   q+=fade*vec3(.12)*(1.-ss_(.0,.14,g-tau))*(.4+.6*fract(cf.z*13.));   // the newest points catch the light
   c=mix(c,q,cov);
  }
 }
 // ── the vein takes its shoulder in the rock as the crust closes; after that, nothing changes until the sign
 float nearV=smoothstep(.10,.045,E);
 float off=smoothstep(.012,.030,E);
 c=mix(c,after,ss_(.48,.595,k-lag*.4)*nearV*max(open_,qz));
 // splinters and short lenses off the lode seed grain by grain
 if(qz*off>0.){float seed_=k>.60?1.:k<.45?0.:ss_(.0,.018,k-(.45+.12*voro(s.p*(tiny?9.:24.)+so*3.).z));
  c=mix(c,after,qz*off*seed_);}
 c=mix(c,after,ss_(.56,.61,k)*max(nearV,qz)*max(open_,qz));
 // ── third emotion: the pocket's crystals nucleate one after another
 if(third>0.){vec4 v=voro(s.p*(tiny?7.:19.)+so*4.);c=mix(c,after,third*ss_(-.006,.012,k-(.51+.07*v.z)));}
 // ── the one peak: a few fixed points wink once, then all is still
 {float onV=max(qz*smoothstep(.035,.0,E),third);
  if(onV>.0&&k>.625&&k<.71){
   vec4 vr=voro(vec2(T0,S)/(sp*1.6)+so*1.7);
   float tc=.645+.040*fract(vr.w*5.3+vr.z*2.1);
   float fl=exp(-sq((k-tc)/.009));
   float pt=smoothstep(.52,.16,vr.x);
   c+=vec3(.55,.53,.47)*pt*fl*onV*step(uSize==0?.94:.982,fract(vr.w*11.7))*mix(1.,.7,uNight);}}
 // ── the sign, cut with the graver, after a beat
 float a=uCut;
 float Wg=uGw*3.2;
 if(k>.79&&s.g.x<Wg&&uGlyph>.5){vec2 cv=carve(s,a);
  c=mix(c,mix(before,after,cv.x),smoothstep(Wg,Wg*.8,s.g.x)*smoothstep(.0,.02,E));
  // the point of the tool throws up one hard flake
  vec4 tc_=voro(s.p/max(.012,px*.9)+so);
  c=mix(c,before*1.5+vec3(.05),cv.y*step(.55,tc_.z)*smoothstep(uGw*1.6,uGw*1.0,s.g.x)*smoothstep(.0,.08,tc_.y));}
 c=mix(c,after,ss_(.90,.93,k));
 c=dusted(s,b0,c,k>.79?carve(s,a).x:0.,0.,${breathAt(.90,.98)});
 // ── stone chips: broken off under the groove, they lie there a moment, then drop
 if(k>.80&&uGlyph>.5){
  for(int L=0;L<2;L++){float fl=float(L);
   float cell=max(L==0?.068:.042,px*(L==0?3.4:2.4));
   float col=floor(s.p.x/cell+fl*.5);
   float h=h21(vec2(col,fl*9.+so));
   float ft=max(k-(.885+.045*h),0.);
   vec2 q=s.p+vec2(0.,ft*ft*(20.+14.*h));
   vec2 id=vec2(col,floor(q.y/cell)+fl*31.);vec2 r=h22(id+so);
   vec2 ctr=vec2(col-fl*.5+.30+.40*r.x,floor(q.y/cell)+.30+.40*r.y)*cell;
   vec2 gl=glyphAt(ctr+vec2(0.,uGw*2.1));
   if(gl.x>uGw*1.7)continue;
   if(h21(id*1.7+so)<.30)continue;
   if(a*1.04-.02<gl.y)continue;
   float rad=max(cell*(L==0?.20+.14*r.y:.17+.12*r.x),px*.75);
   vec2 dq=rot(r.x*6.283)*(q-ctr)*vec2(1.,1.25+.5*r.y);
   float pl=max(max(dq.y,-.5*dq.y+.866*dq.x),-.5*dq.y-.866*dq.x)*1.35;
   pl=max(pl,dot(dq,vec2(.6,.8))*1.05);
   float m=smoothstep(aa,-aa,pl-rad*.8);
   float vis=(1.-ss_(.085,.120,ft))*(1.-ss_(.962,.984,k));
   float sh=smoothstep(rad*1.25,rad*.55,length(q-ctr-vec2(.55,-.85)*rad*.75))*(1.-m);
   c*=1.-sh*.55*vis;
   float face=dot(dq,vec2(.5,.87))>rad*(r.y-.6)*.5?1.45:.72;
   vec3 dust=(before*1.35+vec3(.045,.042,.038))*face*nightK;
   c=mix(c,dust,m*vis);}
 }
 return c;}`

export function quartzGrowing(): StoneReveal {
  const kind: RevealKind = {
    id: "quartz-growing",
    shader: "quartz-growing",
    ownBake: true,
    course: {
      before: [[0.795, 3.2]],
      cut: [0.795, 0.885],
      after: [
        [0.98, 1.7],
        [1, 0.6],
      ],
    },
    shaders: { bake: openableBake(veinedPebble.shaders.bake), light: LIGHT, above: puff(0.9, 0.98) },
  }
  // The growth leaves a seam and a lip the resting stone does not have: they fade at the very end.
  return { ...wrapReveal(veinedPebble, kind), settle: { into: veinedPebble, from: 0.96 } }
}

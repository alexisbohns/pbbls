/**
 * Mended basalt, for a hard moment with mixed feelings: broken, then repaired
 * with metal. The rock has the colour of the first feeling; the metal inlaid in
 * the sign (and in the seam) takes the hue of the second, or of the only one.
 */
import type { StoneConcept } from "../types"
import { basaltData, basaltGlyphFor, BASALT_COMMON, BASALT_GROUND } from "./shared/basalt"

/** The metals: joy gold, pride rose, peace green-gold, sadness blued steel, fear violet, anger copper, shame silver. */
const METAL = `
// which family the sign speaks for: 0 joy 1 pride 2 anger 3 fear 4 shame 5 sadness 6 peace
// (read from the hue, with no loop: a loop over the palettes made the GPU compiler leave a hairline on the film's end)
int sgnFam(){vec3 k=toLab(PRI(uEmo>1?1:0));if(length(k.yz)<.035)return 4;float h=atan(k.z,k.y);
 if(h>1.9||h<-2.3)return 6;if(h>.8)return 0;if(h>.07)return 2;if(h>-.61)return 1;if(h>-1.27)return 3;return 5;}
// the metal of that family at a value L (OKLab), chroma scaled by k
vec3 sgnMetal(float L,float k){int f=sgnFam();
 vec3 m=vec3(.035,.132,1.45);                  // joy: gold          (lift, chroma, hue)
 if(f==1)m=vec3(.000,.168,6.12);               // pride: rose-magenta metal
 if(f==2)m=vec3(-.005,.145,.72);               // anger: red copper
 if(f==3)m=vec3(-.010,.150,5.24);              // fear: violet anodised
 if(f==4)m=vec3(.035,.004,4.40);               // shame: silver
 if(f==5)m=vec3(.000,.100,4.36);               // sadness: blued steel
 if(f==6)m=vec3(.025,.118,2.34);               // peace: green gold
 float l=L+m.x,C=m.y*k;
 if(f==0)m.z+=(L-.70)*1.5;                       // gold: redder in its shade, paler in its light
return fromLab(vec3(l,C*cos(m.z),C*sin(m.z)));}
// one of r4's gold tones, turned into the speaking metal: same value, another hue (gold itself stays untouched)
vec3 sgnTone(vec3 g){int f=sgnFam();if(f==0)return g;
 vec2 m=vec2(1.20,6.12);                        // pride: (chroma kept, hue)
 if(f==2)m=vec2(1.12,.72);                      // anger
 if(f==3)m=vec2(1.08,5.24);                     // fear
 if(f==4)m=vec2(.04,4.40);                      // shame
 if(f==5)m=vec2(.78,4.36);                      // sadness
 if(f==6)m=vec2(.85,2.34);                      // peace
 vec3 k=toLab(g);float C=length(k.yz)*m.x;return max(fromLab(vec3(k.x,C*cos(m.y),C*sin(m.y))),0.);}
`

const EDGE = `
float bite(vec2 p,vec2 a,vec2 dir,float w){vec2 q=p-a+(vec2(noise(p*17.+uSeed),noise(p*17.+uSeed+3.))-.5)*w*.55;float L=w*1.25,k=clamp(dot(q,dir),0.,L);return length(q-dir*k)-w*(1.-k/L*.92);}
float edgeOf(vec2 p,float d){float tiny=1.-smoothstep(46.,66.,uPx);
 d-=(noise(p*7.+uSeed)*.030+noise(p*24.+uSeed)*.012+sq(noise(p*3.+uSeed*2.))*.022)*(1.-tiny*.7);
 if(uData[16].x>0.)d=min(d,bite(p,uData[10].xy,uData[10].zw,uData[16].x));
 if(uData[16].y>0.)d=min(d,bite(p,uData[15].zw,-uData[10].zw,uData[16].y));
 float tn=0.;
 if(uEmo<2&&uSize==1&&uData[16].x>0.){vec2 q=p-uData[10].xy,u=uData[10].zw;float len=uData[9].w,k=clamp(dot(q,u)/(len*.62),0.,1.);
  float jg=(noise(vec2(dot(q,u)*5.,uSeed))-.5)*.16*sat(k*3.);float w=2.4/uPx*(1.-k*.55)*tn;
  if(tn>.01&&dot(q,u)<len*.62)d=min(d,abs(dot(q,vec2(-u.y,u.x))-jg)-w);}
 return d;}`

const BAKE = `
float facetH(vec2 p){float m=9.;for(int i=17+uFrom;i<26;i++){vec4 F=uData[i];if(F.z>5.)continue;float t=(F.z-dot(F.xy,p))*F.w+.06;m=min(m,t);}return m;}
vec3 fracAt(vec2 p){ // distance, position along, side
 float m=9.,t=0.,sd=1.;if(uData[16].x<=0.)return vec3(9.,0.,1.);
 vec2 q=p+((vec2(noise(p*13.+uSeed),noise(p*13.+uSeed+5.))-.5)*.040+(vec2(noise(p*37.),noise(p*37.+3.))-.5)*.014)*(1.-tinyF());
 for(int i=uFrom;i<11;i++){vec4 A=uData[26+i/2],B=uData[26+(i+1)/2];vec2 a=(i%2==0)?A.xy:A.zw,b=((i+1)%2==0)?B.xy:B.zw;
  vec2 v=b-a,w=q-a;float k=clamp(dot(w,v)/(dot(v,v)+1e-6),0.,1.);float d=length(w-v*k);if(d<m){m=d;t=(float(i)+k)/11.;sd=sign(v.x*w.y-v.y*w.x);}}
 return vec3(m,t,sd);}
// signed distance into the filled wound (+ inside) for two or three feelings
float woundAt(vec2 p,vec3 fr){if(uEmo<2)return -9.;vec2 C=uData[0].zw,n=uData[9].xy,t=vec2(-n.y,n.x);
 float wob=(noise(p*4.3+uSeed*3.)-.5)*.17+(noise(p*13.+uSeed)-.5)*.055;
 if(uSize==0){vec2 q=p-C-n*(uData[14].x-.10);vec2 e=vec2(dot(q,t)/.74,dot(q,n)/.47);return (1.-length(e))*.45+wob*.8;}
 if(uSize==1){float k=fr.y/uData[16].z;float w=mix(.31,.03,smoothstep(.0,1.,k))*(1.+.2*tinyF());float wid=w-fr.x+wob*sat(1.-k*.8);return k>.985?-1.:wid;}
 float w=.135+.045*sq(2.*fr.y-1.)+.012*tinyF();return w-fr.x+wob;}
// one population of gas bubbles: depth, inner mask, wall shading, id
void bubbles(vec2 p,float f,float keep,float rmin,float rmax,float calm,inout float h,inout float inner,inout float rim,inout float id,inout float wallS){
 vec2 q=rot(h11(uSeed+2.)*3.)*p;q*=vec2(.82,1.12); q+=(vec2(noise(p*f*1.7),noise(p*f*1.7+7.))-.5)*.40/f;
 vec4 v=voro(q*f+uSeed*1.7+f);if(v.w<keep)return;float r=mix(rmin,rmax,v.z*v.z)*(1.-calm);if(r<.05)return;
 float u=v.x/r;if(u<1.){float side=clamp((voro(q*f+uSeed*1.7+f+rot(h11(uSeed+2.)*3.)*vec2(-.62,.78)*.06).x-v.x)/.06,-1.,1.);float k=sqrt(1.-u*u*.92);h-=(k-.10)*r/f*1.5*sat((1.-u)*7.);float in_=smoothstep(1.,.82,u);if(in_>inner){inner=in_;id=fract(v.z*7.31+v.w*3.);wallS=side*smoothstep(.15,.75,u);}}
 rim=max(rim,exp(-sq((u-1.04)/.10)));}
// a row of crystals of very uneven sizes, rooted on a lip (t=0) and pointing inward. s runs along the lip.
void teeth(float s,float t,float freq,float len,float seed,inout float best,inout vec3 info){
 float x=s*freq+(noise(vec2(s*freq*.8,seed))-.5)*.8;float i=floor(x);
 for(int j=-1+uFrom;j<=1;j++){float id=i+float(j);float r1=h11(id*7.13+seed),r2=h11(id*3.71+seed*1.7),r3=h11(id*5.33+seed*.3+2.);
  float hw=(.24+.95*r2*r2)/freq,L=len*(.30+1.20*r3*r3);
  float c=(x-id-.15-.7*r1)/freq-(r1-.5)*.9*t;
  float side=hw-abs(c),tip=(L-t)*.80-abs(c)*.45;
  float v=min(side,tip)+(r2-.5)*.012;
  if(v>best){best=v;info=vec3(r1,r3,tip<side?0.:sign(c));}}}
void bake(vec2 p,float d,float dome,inout Bake b){
 float e=edgeOf(p,d),tiny=tinyF(),sm=max(smallness(),tiny);
 vec2 g=glyphAt(p);float D=dens();
 // ── the block: a dressed face, then broken faces around it ──
 float warp=(fbm(p*3.1+uSeed,3)-.5);
 float dm=.40*pow(sat(dome),.62);
 float fc=facetH(p+vec2(warp*.15+(noise(p*11.+uSeed)-.5)*.065+(noise(p*28.+uSeed)-.5)*.022,(noise(p*5.+uSeed)-.5)*.17+(noise(p*19.+uSeed)-.5)*.035));
 float top=.338+dot(p,vec2(-.035,.04))+(fbm(p*1.6+uSeed*.3,3)-.5)*.11;
 float broken=smoothstep(.012,-.012,fc-min(dm,top));
 float h=min(min(dm,top),fc)*smoothstep(-.014,.05,e);
 vec2 bq=(p-uGbox.xy)/(uGbox.zw+uGw*4.);float box=1.-smoothstep(1.0,1.45,length(bq));
 vec2 gq=abs(p-uGbox.xy)/uGs;float gin=1.-smoothstep(.62,.96,max(gq.x,gq.y));
 float calm=max(max(smoothstep(uGw*9.,uGw*2.8,g.x)*gin,box*.55),sm*.6);
 float rimz=smoothstep(.46,.08,d);
 h+=(ridge(p*4.2+uSeed,4)-.55)*(.046*broken+.009)*(1.-.75*calm)*smoothstep(.0,.2,dome);
 float gr=fbm(p*31.+uSeed,3);
 h+=(gr-.5)*.0105*(1.-.55*calm)*(1.-sm);
 // ── vesicles: a few large, many small, in drifts ──
 float inner=0.,rim=0.,vid=0.,wallS=0.;
 float drift=smoothstep(.30,.66,fbm(p*1.5+uSeed*4.,3));
 if(tiny<.5){
  float shy=(1.-(1.-smoothstep(uGw*3.,uGw*8.,g.x))*gin)*(1.-.75*box);
  bubbles(p,3.2,.57-.14*drift-.06*rimz,.14,.40,1.-shy,h,inner,rim,vid,wallS);
  bubbles(p,8.5,.66-.30*drift,.15,.38,calm*.85,h,inner,rim,vid,wallS);
  if(sm<.5)bubbles(p,21.,.72-.25*drift,.15,.34,calm*.65,h,inner,rim,vid,wallS);}
 // ── colour of the rock ──
 float mt=fbm(p*2.3+uSeed*1.3,4),mt2=fbm(p*6.+uSeed*2.9,4);
 vec3 mass=stoneHue(.245,.48,.1),mass2=stoneHue(.325,.64,.4);
 vec3 a=mixLab(mass,mass2,smoothstep(.40,.62,mt));
 a*=.74+.52*gr;
 // weathered skin: the hue lives in the oxidised crust, thick on old faces
 float crust=smoothstep(.50,.63,mt*.55+mt2*.45+.07*rimz+.07*broken*(noise(p*2.+uSeed)-.3)*3.);
 vec3 skin=stoneHue(.43,.76,.9)*(.62+.76*fbm(p*19.+uSeed,3));
 a=mix(a,skin,crust*.85*(1.-.35*calm)*smoothstep(.25,.62,noise(p*29.+uSeed)+crust*.3));
 float fresh=broken*smoothstep(.50,.62,noise(p*1.4+uSeed*7.));
 a=mix(a,stoneHue(.23,.55,0.)*(.8+.4*gr),fresh*.85);
 float rough=mix(.68,.55,fresh);
 // crystals of the groundmass: feldspar laths that flash, coloured grains glinting
 float lath=0.;
 if(sm<.7){vec2 c=p*23.+uSeed;vec2 i=floor(c),f=fract(c)-.5;vec2 r=h22(i);if(r.x>.86){vec2 q=rot(r.y*6.28)*(f-(h22(i+9.)-.5)*.4);lath=smoothstep(.34,.20,abs(q.x))*smoothstep(.090,.03,abs(q.y));}
  a=mix(a,stoneHue(.58,.45,.3),lath*.68*(1.-calm*.7));lath*=.3+.7*h11(dot(i,vec2(7.,13.)));
  vec4 v=voro(p*13.+uSeed*3.);float ol=step(.85,v.w)*smoothstep(.24,.11,v.x+(noise(p*60.)-.5)*.16);
  float fa=step(.5,fract(v.x*23.+dot(p,vec2(19.,11.))));
  a=mix(a,stoneHue(.57,1.08,.7)*(.65+.65*fa),ol*.9*(1.-calm*.85));lath=max(lath,ol*(.4+.5*v.z)*fa*(1.-calm));}
 // inside the pores: a lining of secondary mineral, a few filled with pale crystal
 if(inner>0.){float filled=step(.92,vid),lined=step(.52,vid);
  vec3 dk=stoneHue(.13,.6,0.);
  vec3 lin=mix(dk,stoneHue(.47,.92,.8)*(.55+.9*noise(p*85.)),lined*(.35+.55*noise(p*24.+uSeed)));
  vec3 fill=stoneHue(.55,.65,.6)*(.55+.9*noise(p*30.));
  vec3 cav=lin*clamp(1.-wallS*1.5,.22,2.1);a=mix(a,mix(cav,fill,filled),inner);
  if(filled>.5){h+=inner*.012;}
  lath=max(lath,inner*step(.66,noise(p*75.+uSeed))*lined);rough=mix(rough,mix(.8,.45,filled),inner);}
 a=mix(a,a*1.5+.008,rim*(1.-inner)*.6*(1.-sm));
 // small: one dense body that keeps its hue name, still mottled
 vec3 flatc=stoneHue(.375,.94,.5)*(.70+.60*mt2)*(.9+.2*gr);
 a=mix(a,flatc,sm*.75);
 { vec3 pl=toLab(PRI(0));float hh=atan(pl.z,pl.y);if(hh>.75&&hh<1.45&&length(pl.yz)>.05)a*=1.-mix(.28,.40,sm)*smoothstep(uGw*mix(9.,6.,sm),uGw*2.,g.x)*gin; }
 float gold=0.,cutm=0.,lip=0.;
 // ── the wound ──
 vec3 fr=fracAt(p);float wd=woundAt(p,fr);
 vec2 wn=uData[9].xy;
 if(uEmo<2){
  float px=2./uPx;
  if(uSize==2){ // broken through, mended generously with gold set below the lips
   float piece=fr.x<.16?step(.0,fr.z*sign(uData[10].z*wn.y-uData[10].w*wn.x)):step(0.,dot(p-uData[10].xy,wn));
   h+=piece*.038*smoothstep(-.014,.05,e)*(1.-.5*box);
   a*=mix(1.,1.12+.45*tiny,piece);
   float pool=.7*smoothstep(.58,.84,noise(vec2(fr.y*6.,uSeed+9.)))*(1.-tiny);
   float w=max(uGw*.74,px*1.05)*(.60+.85*noise(vec2(fr.y*12.,uSeed)))*(1.+1.0*pool);
   w=mix(w,px*1.5,tiny);
   float x=fr.x+((noise(p*30.+uSeed*8.)-.5)*.55+(noise(p*11.+uSeed*2.)-.5)*.35)*w*(1.-tiny);
   float u=x/w;
   float cut=smoothstep(1.55,1.05,u);
   h-=mix(w*1.15,.03,tiny)*sat((1.55-u)/.65);
   float leaf=smoothstep(mix(1.12,.82,tiny),mix(.94,.50,tiny),u);
   leaf*=1.-.8*smoothstep(.68,.76,noise(p*13.+uSeed*5.))*(1.-tiny)*(1.-pool);
   a=mix(a,stoneHue(.11,.5,0.),smoothstep(1.9,1.2,u));
   // a side hair that leaves the seam and stops
   float hb=abs(fr.x-.62*max(0.,abs(fr.y-.52)-.03)-.008)+(noise(p*40.)-.5)*.010;
   float hair=smoothstep(max(.012,px*.6),.003,hb)*step(.30,fr.y)*step(fr.y,.72)*step(0.,fr.z*sign(uData[10].z*wn.y-uData[10].w*wn.x))*(1.-tiny);
   h-=hair*.014;a=mix(a,stoneHue(.10,.5,0.),hair);
   gold=min(gold,-max(leaf,hair*.8));cutm=max(cutm,max(cut,hair)*(1.-tiny*.6));
   lip=max(lip,exp(-sq((u-1.6)/.22))*step(0.,-fr.z)*.45*(1.-tiny));
  }else if(uSize==1){ // a crack that started at the rim and stopped
   float k=sat(fr.y/uData[16].z);
   float w=mix(max(uGw*1.05,px*1.1)*pow(sat(1.-k*k*k),.7)*(.7+.6*noise(vec2(fr.y*17.,uSeed))),px*1.5*(1.-.45*k*k),tiny);
   float c=sat(1.-fr.x/(w+1e-4))*step(fr.y,uData[16].z-.002);
   h-=mix(w*2.2,.04,tiny)*smoothstep(0.,.8,c);h+=fr.z*.010*smoothstep(.12,0.,fr.x)*(1.-k)*(1.-tiny);cutm=max(cutm,smoothstep(.0,.3,c)*(1.-tiny));
   a=mix(a,stoneHue(.09,.6,0.),smoothstep(0.,.3,c));
   float l=smoothstep(w*.7,w*1.1,fr.x)*smoothstep(mix(w*2.2,w+px*1.1,tiny),w*1.3,fr.x)*step(fr.z,0.)*(1.-k)*step(fr.y,uData[16].z-.002);
   a=mix(a,stoneHue(.68,.45,.8),l*.62*(1.-.7*tiny));lip=max(lip,l*.5);}
 }else if(wd>-.12){ // the second feeling: a geode seam grown in the wound, under its broken lip
  float in_=smoothstep(-.005,.007+.012*tiny,wd);
  float lipw=smoothstep(mix(-.050,-.035,tiny),-.010,wd)*(1.-in_);
  a=mix(a,stoneHue(.40,.45,.6)*(.65+.8*gr),lipw*.85);h-=lipw*.012;
  cutm=max(cutm,lipw*.7);
  vec2 ld=vec2(-.52,.66);
  float shad=1.-smoothstep(-.025,.035,woundAt(p+ld*mix(.065,.05,tiny),fracAt(p+ld*mix(.065,.05,tiny))));
  if(in_>0.){
   float s,side=1.;
   if(uSize==0){vec2 q=p-uData[0].zw-wn*(uData[14].x-.10);s=atan(dot(q,vec2(-wn.y,wn.x))/.74,-dot(q,wn)/.47)*.56;}
   else{side=fr.z;s=dot(p-uData[10].xy,uData[10].zw)+side*3.7;}
   float t=max(wd,0.);
   float best=0.;vec3 info=vec3(0);
   float freq=mix(7.6,4.2,tiny);
   float len=uSize==0?.30:uSize==1?.24:.20;
   teeth(s,t,freq,len*mix(1.,1.3,tiny),uSeed*.13+side*11.,best,info);
   if(tiny<.5)teeth(s+.37,t,freq*2.3,len*.62,uSeed*.31+side*5.+40.,best,info);
   // the floor: a dark drusy crust of tiny points
   float dz=noise(p*46.+uSeed),dz2=noise(p*17.+uSeed*2.);
   float floorH=h-mix(.085,.05,tiny)*smoothstep(0.,.05,wd);
   float druse=(dz-.5)*.020*(1.-tiny);
   float xt=sat(best/.010);
   float hc=floorH+druse*(1.-xt)+min(best,.07)*mix(.95,.45,tiny);
   hc=min(hc,h-.008);
   h=mix(h,hc,in_);
   vec3 bed=gemHue(1,.25+.36*tiny+(dz2-.5)*.18,1.0);bed=mix(bed,gemHue(1,.72,.7),smoothstep(.72,.86,dz)*(1.-tiny)*.8);
   float val=mix(.54,.66,tiny)+(info.x-.5)*mix(.34,.14,tiny);
   val*=info.z==0.?1.08:info.z<0.?1.0:.76;
   vec3 gem=gemHue(1,min(val,.86),1.0);
   gem=mix(gem,gemHue(1,min(val*1.3,.90),.55),smoothstep(.55,.95,t/(len*(.28+1.15*info.y*info.y)+1e-3))*.42*(1.-tiny));   // paler toward the point
   gem=mix(gemHue(1,val*.6,1.1),gem,smoothstep(.004,.055,t));                                                        // deeper at the root
   vec3 col=mix(bed,gem,xt);
   col*=1.-.42*exp(-sq((best-.002)/.005))*(1.-tiny)*step(.0005,best);
   col*=1.-shad*mix(.62,.25,tiny);
   col*=1.+(noise(p*70.+uSeed)-.5)*.30*(1.-tiny);
   a=mix(a,col,in_);rough=mix(rough,.78,in_);
   lath=mix(lath,xt*(1.-shad)*fract(info.x*3.7+info.z*.31)*step(.3,info.y)*(1.-tiny*.6),in_);
   cutm=max(cutm,in_*shad*.8);}
  lip=max(lip,exp(-sq((wd+.012)/.010))*(1.-shad)*.20*(1.-tiny));}
 // ── third feeling: one or two crystals rooted in the lining ──
 if(uEmo>2){for(int i=11+uFrom;i<13;i++){vec4 C=uData[i];if(C.z>5.)continue;vec2 dir=vec2(cos(C.w),sin(C.w));vec2 q=p-C.xy;float L=C.z;
   float al=dot(q,dir),c=dot(q,vec2(-dir.y,dir.x))+((noise(p*14.+uSeed)-.5)*.012+(noise(p*44.+uSeed)-.5)*.006)*(1.-tiny);
   float w=L*mix(.25,.34,tiny)*(1.-.10*sat(al/L));
   float side=w-abs(c),tip=(L-al)*.78-abs(c)*.50+(c>0.?.012:-.008),root=al+.03+(noise(p*26.+uSeed)-.5)*.09*(1.-tiny);
   float v=min(min(side,tip),root);
   if(v>-.035){
    float shadow=exp(-sq(min(v,0.)/.020))*step(v,0.)*(.45+.55*step(0.,dot(q-dir*L*.4,vec2(.52,-.66))));
    a*=1.-.82*shadow*smoothstep(-.11,-.08,wd);a=mix(a,gemHue(2,.18,.8),(1.-smoothstep(.004,.012,abs(v)))*.75*smoothstep(-.11,-.08,wd)*step(.0,al)*(1.-tiny));
    float cr=smoothstep(-.004,.006+.008*tiny,v);
    cr*=smoothstep(-.11,-.08,wd);
    if(cr>0.){float face=tip<side?0.:(c>w*.34?1.:c<-w*.30?-1.:.35);
     h=mix(h,h+.030+min(v,w*.55)*1.10,cr);
     float val=face==0.?.76:face<0.?.68:face>.9?.36:.54;
     vec3 col=gemHue(2,val,1.0)*mix(.46,1.,smoothstep(-.02,L*.50,al));col*=1.-.30*smoothstep(.55,.75,noise(p*vec2(23.,31.)+uSeed))*(1.-tiny);
     col*=1.+.65*exp(-sq((c-w*.34)/.005))*step(.0,tip-.012)*(1.-tiny)+.45*exp(-sq((tip-side)/.006))*(1.-tiny);col*=1.-.45*exp(-sq((c+w*.30)/.005))*step(.0,tip-.012)*(1.-tiny);
     col=mix(col,a,smoothstep(L*.22,-.02,al)*.45*(1.-tiny));col*=1.+(noise(p*70.+uSeed+9.)-.5)*.22*(1.-tiny);a=mix(a,col,cr);rough=mix(rough,.66,cr);lath=mix(lath,.2+.3*step(face,.1),cr);gold*=1.-cr;cutm*=1.-cr*.7;lip*=1.-cr;}}}}
 // ── the cut: two bare walls, a flat floor, the leaf on the floor only ──
 float e0=9.;for(int i=1+uFrom;i<9;i++){e0=min(e0,min(length(p-uData[i].xy),length(p-uData[i].zw)));}
 float W=uGw*mix(1.62,1.08,D)*mix(.52,1.,smoothstep(0.,.15-.07*D,e0));
 W=mix(W,uGw*mix(1.75,1.22,D),sm);
 W*=1.+.16*(noise(vec2(g.y*mix(17.,31.,D),uSeed))-.5)*(1.-sm);
 float dd=g.x+((noise(p*48.+uSeed)-.5)*.09+(noise(p*17.+uSeed)-.5)*.08)*W*(1.-sm);
 float u=dd/W;
 float BED=mix(.57,.63,sm);
 float wall=sat((1.-u)/(1.-BED));
 if(u<1.6&&uGlyph>.5){
  float depth=W*mix(1.35,.8,sm);
  float chisel=(noise(vec2(g.y*mix(70.,120.,D),g.x*40.))-.5)*W*.16*wall*(1.-wall)*(1.-sm);
  float flat0=min(min(dm,top),.37)*smoothstep(-.014,.05,e);
  h=mix(h,max(h,flat0),smoothstep(1.5,1.05,u));
  h-=depth*wall+chisel*2.;
  float inCut=smoothstep(1.06,.96,u);
  vec3 raw=mixLab(stoneHue(.29,.72,.4),stoneHue(.38,.70,.5),noise(vec2(g.y*90.,g.x*55.)))*(.8+.4*gr);
  a=mix(a,raw,inCut*(1.-sm*.6));a=mix(a,stoneHue(.20,.7,0.),inCut*sm*.8);
  float tear=(noise(p*31.+uSeed*5.)-.5)*.12+(noise(p*85.)-.5)*.08;
  float leaf=smoothstep(BED+.05,BED-.05,u+tear*(1.-sm));
  float loss=smoothstep(.68,.73,fbm(p*9.+uSeed*9.,3))*smoothstep(.45,.6,noise(p*30.))*(1.-sm);
  a=mix(a,stoneHue(.15,.6,0.),smoothstep(BED+.18,BED,u)*inCut);
  if(inCut>0.){gold=max(gold*(1.-inCut),leaf*(1.-loss));}
  cutm=max(cutm,inCut);
  float k=.006;vec2 gr2=vec2(glyphAt(p+vec2(k,0)).x-glyphAt(p-vec2(k,0)).x,glyphAt(p+vec2(0,k)).x-glyphAt(p-vec2(0,k)).x);
  gr2/=max(length(gr2),1e-4);
  float far=smoothstep(.0,.8,dot(gr2,normalize(vec2(.52,-.66))));
  lip=max(lip,exp(-sq((u-1.08)/.085))*far*(1.-sat(gold))*.4*(1.-sm));
  rough=mix(rough,.82,inCut);lath*=1.-inCut;}
 gold*=smoothstep(.0,.02,e);
 b.h=h;b.albedo=a;b.rough=rough;
 b.m=vec3(gold,cutm,lip>.04?lip:-lath*(1.-sat(gold)));}`

const LIGHT = `
float cutShadow(vec2 p,float h,vec3 L){vec2 dir=L.xy/max(L.z,.15);float o=0.;for(int i=1+uFrom;i<=4;i++){float t=.060*float(i)/4.-.007;o=max(o,(H(p+dir*t)-(h+t)-.0010)/(t+.005));}return 1.-sat(o*3.0);}
vec3 light(Surf s){vec3 L=keyDir(),N=s.n,V=s.v;float tiny=tinyF(),sm=max(smallness(),tiny);
 Pbr q=pbrDefaults();q.shadow=0.;q.envGain=.32;q.f0=.035;vec3 c=pbr(s,q);
 float lam=dot(N,L);c*=mix(.62,1.15,smoothstep(.16,.95,lam));
 // the faces of the block turn with the hand
 float turn=dot(N.xy,uTilt);c*=1.+clamp(turn*1.9,-.45,.75)*(1.-.5*sat(s.m.y));
 float gold=sat(s.m.x),mend=sat(-s.m.x),cut=sat(s.m.y);
 float sh=1.;if(cut>.02||abs(s.m.x)>.02)sh=cutShadow(s.p,s.h,L);
 vec2 lx=normalize(L.xy);
 float side=dot(N.xy,lx);
 c*=1.+cut*clamp(side*1.15,-.72,.45);
 c*=mix(1.,.30,(1.-sh)*cut);
 c+=sat(s.m.z)*stoneHue(.62,.35,1.)*.035*(.75+.25*noise(s.p*30.));
 float lt=sat(-s.m.z);if(lt>.05){float ph=fract(lt*5.3+s.p.x*.7);float f=pow(max(0.,cos(ph*6.2832+uTilt.x*4.2+uTilt.y*3.1)),24.);c+=f*mix(vec3(.75),s.albedo*2.8,.5)*.9*smoothstep(.05,.3,lt);
  // a band of light crosses the grains and crystals as the stone leans
  float band=exp(-sq((dot(s.p,vec2(.80,.60))-uTilt.x*.9-uTilt.y*.6-.35)/.13));c+=band*(s.albedo*2.2+.035)*smoothstep(.05,.45,lt);}
 float head=.46+uTilt.x*.42+uTilt.y*.26;
 float amber=0.;{vec3 b0=toLab(PRI(0));float hb=atan(b0.z,b0.y);amber=step(.75,hb)*step(hb,1.45)*step(.05,length(b0.yz));}
 if(uGlyph>.5&&sm>0.&&s.g.x<uGw*4.6){vec2 k=vec2(.008,0);vec2 gg=vec2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float side_=smoothstep(-.35,.6,dot(gg/max(length(gg),1e-4),lx));
  float wall=smoothstep(uGw*mix(2.6,4.2,amber),uGw*mix(1.7,2.2,amber),s.g.x)*(1.-gold);
  c*=1.-sm*wall*mix(.55*side_*cut,.63+.20*side_,amber);
  gold*=1.-sm*.55*side_*smoothstep(uGw*.75,uGw*1.05,s.g.x);}
 if(gold>.0){
  // a thin flat leaf: one value, pressed creases, no profile of its own
  float wr=noise(s.p*24.+uSeed)-.5,wr2=noise(s.p*70.+uSeed+4.)-.5;
  float tone_=sat(.55+(wr*1.0+wr2*.45)*(1.-sm)+dot(uTilt,lx)*.35);
  vec3 lo=sgnTone(vec3(.36,.17,.018)),md=sgnTone(vec3(.66,.36,.040)),hi=sgnTone(vec3(1.0,.66,.13)),wh=sgnTone(vec3(1.0,.88,.52));
  vec3 m=mix(lo,md,smoothstep(.15,.55,tone_));m=mix(m,hi,smoothstep(.55,.92,tone_)*.75);
  // the glint runs along the writing, on the side of the floor that faces the lamp
  float dg=s.g.y-head;float run=sat(exp(-sq(dg/.10))+exp(-sq((dg+.48)/.045))*.6);
  vec2 k=vec2(.008,0);vec2 gg=vec2(glyphAt(s.p+k.xy).x-s.g.x,glyphAt(s.p+k.yx).x-s.g.x);
  float farF=smoothstep(-.3,.7,dot(gg/max(length(gg),1e-4),-lx));
  m=mix(m,mix(hi*1.15,wh,.6),run*mix(farF,1.,sm*.6)*.9);
  m*=mix(.30,1.,sh);
  // up close the floor lies in the shade of the wall by the lamp, or it reads as laid on top
  m*=1.-.66*smoothstep(.40,.95,glyphAt(s.p+normalize(vec2(-.52,.66))*uGw*.85).x/(uGw*1.45))*closeUp();
  m=mix(m,sgnTone(vec3(.66,.36,.040))*mix(.55,.775,sh)*(1.+.12*run)/sq(1.+.20*uNight*tiny),sm*.82);
  m*=mix(1.,.95,uNight)/(1.+.20*uNight*tiny*(1.-sm*.82));
  c=mix(c,dulled(m),gold);}
 if(mend>0.){
  float t=dot(s.p-uData[10].xy,uData[10].zw)/max(uData[9].w,.1);
  float run=exp(-sq((t-head)/.09));
  float wr=noise(s.p*22.+uSeed)-.5,wr2=noise(s.p*64.+uSeed+7.)-.5;
  float tone_=sat(.50+(wr*1.25+wr2*.6)*(1.-tiny)+dot(uTilt,lx)*.35+dot(N.xy,lx)*.7);
  vec3 m=mix(sgnTone(vec3(.10,.046,.006)),sgnTone(vec3(.30,.155,.020)),smoothstep(.12,.55,tone_));m=mix(m,sgnTone(vec3(.50,.27,.030)),smoothstep(.62,.95,tone_));
  m=mix(m,sgnTone(vec3(.84,.50,.085)),run*.6);
  m*=mix(.42,1.,sh);m=mix(m,sgnTone(vec3(.30,.155,.020))*(1.+.5*run)*mix(.75,1.15,sh)/sq(1.+.25*uNight),tiny);
  c=mix(c,m,mend);}
 // night: a hairline of light on the lamp side only, so dark hues keep their outline and the rock runs to its edge
 float e=edgeOf(s.p,s.d);
 float up=sat(.55+.6*dot(normalize(s.p+1e-4),lx));
 c+=uNight*smoothstep(max(.020,uAA*1.6),.0,e)*hueAt(PRI(0),.72,.55)*(.02+.22*up*up)*mix(1.35,.55,smoothstep(.08,.30,lum(PRI(0))));
 c*=1.+uNight*tiny*.25;
 return rawCut(c,s);}`

export const mendedBasalt: StoneConcept = {
  id: "mended-basalt",
  glyphFor: basaltGlyphFor,
  data: basaltData,
  shaders: { common: BASALT_COMMON + METAL, edge: EDGE, bake: BAKE, light: LIGHT, ground: BASALT_GROUND },
}

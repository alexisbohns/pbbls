/** GLSL every reveal may call: easing, the carving front, the stone before the tool. */

export const COMMON = `
float ss_(float a,float b,float x){float t=sat((x-a)/(b-a));return t*t*(3.-2.*t);}
float easeO(float t){t=sat(t);return 1.-pow(1.-t,3.);}
// distance to the glyph, continued outside its texture so a halo has no box
float glyphFar(vec2 p){if(uGlyph<.5)return 9.;vec2 h=vec2(uGs*.98),c=clamp(p,uGbox.xy-h,uGbox.xy+h);return signAt(c).x+length(p-c);}
// carved(k): 1 where the tool has already passed. tip: brightness of the point being cut.
vec2 carve(Surf s,float a){float W=uGw*3.2;if(s.g.x>W*1.3||uGlyph<.5)return vec2(1.,0.);float q=a*(1.+2.*uSoft)-uSoft;return vec2(smoothstep(q+uSoft,q-uSoft,s.g.y),exp(-sq((s.g.y-q)/(uSoft*1.1)))*step(.001,a)*step(a,.999));}
// The light of the bare stone and of the finished one, only those asked. w: the bare stone here, or s when it is not asked.
// One call in a loop from a uniform: a phone's compiler copies the whole light out at each call, and takes seconds for each.
void lights(Surf s,bool bare,bool whole,out Surf w,out vec3 u,out vec3 c){w=s;u=vec3(0);c=vec3(0);
 for(int i=uFrom;i<2;i++){bool first=i==0;if(first?!bare:!whole)continue;Surf q=s;if(first){gBlank=1.;q=surf(s.p);w=q;}
  vec3 l=base_light(q);gBlank=0.;if(first)u=l;else c=l;}}
// The bare stone, and the finished one where m says so.
vec3 between(Surf s,float m,out Surf w){vec3 u,c;lights(s,m<1.,m>.001,w,u,c);return m>=1.?c:m>.001?mix(u,c,m):u;}
vec3 staged(Surf s,float a,out float cv,out float tip){vec2 c=carve(s,a);cv=c.x;tip=c.y;Surf w;return between(s,uK>=1.||cv>.999?1.:cv,w);}
vec3 hueL(float L,float C){return tone(PRI(0),L,C);}
// The dust the tool makes, on any stone. It falls just under the strokes already cut, creeps outward as they age,
// lies in clumps and leaves bare patches; it veils the sign like the stone. br: 0 it lies there, 1 the breath took it all.
float breathFront(vec2 p,float br){return dot(p/uHalf,normalize(vec2(.90,.32)))+(fbm(p*2.6+uSeed,4)-.5)*.75-mix(-1.7,1.9,br*br*(3.-2.*br));}
// w: the bare stone at this point, which the caller already has.
vec3 dusted(Surf s,Surf w,vec3 b,float cv,float tip,float br){if(uCut<=0.||br>=1.||uGlyph<.5)return b;
 float left=br<=0.?1.:1.-smoothstep(.16,-.16,breathFront(s.p,br));if(left<=0.)return b;
 vec3 pn=mix(w.n,s.n,cv);float pa=mix(w.ao,s.ao,cv);
 vec2 up=s.p+vec2(-.012,.038),h=vec2(uGs*.98),at=clamp(up,uGbox.xy-h,uGbox.xy+h),g=signAt(at);g.x+=length(up-at);
 float age=uCut*1.12-g.y,pile=exp(-max(g.x-uGw*.5,0.)/(uGw*mix(1.8,5.,sat(age*1.6))))*smoothstep(0.,.12,age);
 float clump=smoothstep(.36,.68,fbm(s.p*5.2+uSeed*1.7,3)),fine=noise(s.p*70.+uSeed),grit=noise(s.p*31.+uSeed*3.);
 float cover=pile*(.22+.50*clump)+uCut*uCut*(.02+.24*clump)+.16*(1.-pa)*uCut;
 cover=min(cover*(.55+.55*fine+.35*grit),.60)*(.45+.55*pn.z)*(uPol<0?.62:uPol>0?.72:1.);
 cover*=left;
 float nl=sat(dot(normalize(pn+vec3(noise(s.p*30.)-.5,noise(s.p*30.+7.)-.5,0.)*.35),keyDir()));
 vec3 powder=mixLab(vec3(.70,.67,.61),hueL(.78,.8),.45)*(.42+.62*nl)*mix(.6,1.,pa)*(1.-.25*uNight);
 b=mix(b,powder,cover);
 return mix(b,powder*1.05,tip*smoothstep(uGw*2.2,uGw*.4,s.g.x)*.40);}
`

/** How far the breath has gone, between two moments of the film. */
export const breathAt = (from: number, to: number) => `sat((k-${from})/${(to - from).toFixed(4)})`

/**
 * What the breath carries off, seen over the stone and beside it: one cloud, riding
 * just ahead of the front that clears the dust (`breathFront`), never on its own.
 */
export const puff = (from: number, to: number) => `vec4 above(vec2 p,float d){vec4 a=base_above(p,d);float t=(uK-${from})/${(to - from).toFixed(4)};if(t<=0.||t>=1.||uGlyph<.5)return a;
 vec2 dir=normalize(vec2(.90,.32)),per=vec2(-dir.y,dir.x);float pos=mix(-1.7,1.9,t*t*(3.-2.*t)),al=dot(p,dir),ac=dot(p,per);
 float f=dot(p/uHalf,dir)-pos;
 float w=smoothstep(-.12,.22,f)*smoothstep(1.05,.25,f)*exp(-sq(ac/.60))*smoothstep(-.95,-.10,pos)*smoothstep(1.75,.85,pos);
 float n=fbm(vec2(al*1.7-pos*1.5,ac*3.2)+uSeed,4);
 float v=smoothstep(.30,.80,n)*w*.42*smoothstep(1.82,1.2,length(p));
 vec3 c=enc(vec3(.72,.69,.63));return vec4(a.rgb*(1.-v)+c*v,a.a*(1.-v)+v);}`

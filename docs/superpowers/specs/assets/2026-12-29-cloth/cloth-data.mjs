// The patches: a shape, three threads, and how far the sewing has gone (1 to 5).
export const FILS={sapin:[[44,76,64],[216,172,88],[245,238,219]],garance:[[152,54,46],[238,224,198],[247,240,224]],nuit:[[40,53,86],[218,150,96],[245,238,219]],ocre:[[210,156,70],[70,48,38],[60,42,36]],prune:[[98,58,86],[228,172,152],[246,230,214]],ecru:[[241,232,211],[40,53,86],[152,54,46]],ciel:[[134,166,182],[246,239,222],[36,50,76]],rose:[[230,180,172],[122,50,62],[122,50,62]],encre:[[44,42,46],[198,96,68],[234,204,156]]}
export const FORMES=['rond','galet','pentagone','hexagone','feston','ecu']
const T={mara31:['mara','galet','sapin',3,31],mara36:['mara','galet','sapin',3,36],mara50:['mara','galet','sapin',3,50],mara27:['mara','galet','sapin',3,27],bea27:['bea','hexagone','ciel',2,27],toi62:['toi','pentagone','garance',3,62]}
for(let i=1;i<6;i++)T['palier'+i]=['toi',i<5?'pentagone':'pentafeston','garance',i,54]
FORMES.forEach(f=>{T['forme-'+f]=['toi',f,'garance',3,50]});Object.keys(FILS).forEach(f=>{T['fil-'+f]=['toi','pentagone',f,3,46]})
;['trait','point','fouillis','mot','coin','spirale','long','points','epais'].forEach((d,i)=>{T['dur-'+d]=[d,FORMES[i%6],Object.keys(FILS)[i],3,46]})
export const FESTONS={or:[[214,166,74]],ivoire:[[240,228,204]],nuit:[[46,60,98]],sapin:[[54,92,76]],rose:[[226,168,160]],duo:[[238,224,198],[70,100,132]]}
export const FONDS=['uni','chevrons','vagues','semis','soleil']
FONDS.forEach((f,i)=>{T['fond-'+f]=['toi','pentagone','garance',4,54,f];T['fondm-'+f]=['mara','galet','sapin',4,46,f];T['fondx-'+f]=[['fouillis','spirale','mot','epais','points'][i],['hexagone','rond','ecu','pentagone','galet'][i],['nuit','ciel','ocre','prune','ecru'][i],4,46,f]})
Object.keys(FESTONS).forEach(f=>{T['fest-'+f]=['toi','pentagone','garance',4,50,'vagues',f]})
;['rond','galet','pentagone','hexagone','ecu'].forEach((f,i)=>{T['festf-'+f]=['mara',f,['sapin','nuit','prune','ciel','encre'][i],4,50,['uni','chevrons','vagues','soleil','soleil'][i],['or','duo','rose','ivoire','or'][i]]})
for(let i=1;i<5;i++){T['cout-'+i]=['toi','pentagone','garance',i,50,'vagues'];T['coutf-'+i]=['toi','pentagone','garance',i,50,'vagues','or']}
Object.assign(T,{pl_mara31:['mara','galet','sapin',4,31,'soleil','or'],pl_mara50:['mara','galet','sapin',4,50,'soleil','or'],pl_mara36:['mara','galet','sapin',4,36,'soleil','or'],pl_mara27:['mara','galet','sapin',4,27,'soleil','or'],pl_bea27:['bea','hexagone','ciel',2,27],pl_toi62:['toi','pentagone','garance',4,62,'soleil','duo']})
Object.assign(T,{so_encre:['toi','rond','encre',4,31,'soleil'],so_nuit:['bea','hexagone','nuit',4,31,'soleil','nuit'],so_ecru:['mara','pentagone','ecru',4,31,'soleil','duo']})
export const TILES=T
const B=(w,h,marks,ends,y)=>({w,h,marks,ends,y})
export const BANDS={cover:B(367,82,[['vide',79.5,52],['elio',183.5,52],['jules',287.5,52]],true),page:B(250,118,[['vide',125,82]],true),pebble:B(393,190,[['vide',88,64],['elio',196.5,64],['bruno',305,64]],false,128),toi:B(232,100,[['vide',116,76]],true),gens:B(393,84,[['vide',52,46],['elio',124,46],['jules',196.5,46],['bruno',269,46],['vide',341,46]],false)}

// The band after dark: cloth (low, high), embroidery, hem stitches.
export const TEINTES={charbon:[[44,43,46],[68,67,71],[240,231,212],[128,125,124]],azur:[[44,43,46],[68,67,71],[158,180,220],[128,125,124]],ardoise:[[36,42,56],[57,65,84],[240,231,212],[122,134,162]],noyer:[[60,48,41],[88,72,61],[242,230,206],[150,126,104]],bis:[[126,118,106],[154,145,131],[30,38,62],[104,96,84]]}
const NU={};for(const [k,dye] of Object.entries(TEINTES)){NU['nuit-'+k]={...BANDS.cover,dye};NU['noir-'+k]={...B(367,82,[['vide',56,52],['vide',141,52],['vide',226,52],['elio',311,52]],true),dye}}
for(const k of ['page','pebble','toi','gens'])NU['ng-'+k]={...BANDS[k],dye:TEINTES.charbon}
NU['ng-mara']={...BANDS.page,marks:[['mara',125,82]],dye:TEINTES.charbon}
export const NUITS=NU

// People for the pebble page: name, drawing, patch when connected.
export const QUI={mara:['Mara','mara',['mara','galet','sapin',4,30,'soleil','or']],alexandre:['Alexandre','hugo'],mamie:['Grand-Maman','dora'],elio:['Elio','elio'],bruno:['Bruno','bruno'],bea:['Béa','bea',['bea','hexagone','ciel',3,29,'soleil']],jules:['Jules','jules'],ines:['Inès','ines']}
const C=TEINTES.charbon,SIX=['alexandre','mara','mamie','elio','bea','bruno']
export const RUBANS={}
for(const [n,who] of Object.entries({six:SIX,un:['mamie'],deux:['alexandre','mamie'],trois:['alexandre','mamie','bea']}))for(const f of ['droit','cursif']){RUBANS[n+'-'+f]={who,face:f};RUBANS[n+'-'+f+'-nuit']={who,face:f,dye:C}}
for(const f of ['droit','cursif','sans'])for(const n of ['','-nuit'])RUBANS['essai-'+f+n]={who:['alexandre','mamie','bruno'],face:f==='sans'?'droit':f,names:f!=='sans',h:f==='sans'?82:112,cy:f==='sans'?41:42,gap:30,dye:n?C:undefined}

for(const n of ['','-nuit']){const dye=n?C:undefined;for(const [k,ls] of [['a','0.3px'],['b','0px'],['c','-0.15px'],['d','-0.35px']])RUBANS['lettres-'+k+n]={who:['alexandre','mamie','bruno'],h:112,cy:42,gap:30,ls,dye}
RUBANS['couv'+n]={who:['mara','elio','jules'],w:367,ends:true,h:112,cy:43,ny:91,side:52,gap:38,dye};RUBANS['profil'+n]={who:['mara','alexandre','elio','mamie','bea','bruno'],h:112,cy:42,ny:91,side:48,gap:32,dye}}

QUI.toi=['','vide',TILES.pl_toi62.map((v,i)=>i===4?58:v)]
// The profile without the wraps: the patch alone, or a band tall enough to hold it.
for(const [k,R] of [['pl_toi84',84],['pl_toi58',58]])TILES[k]=TILES.pl_toi62.map((v,i)=>i===4?R:v)
for(const n of ['','-nuit'])RUBANS['toi'+n]={who:['toi'],names:false,h:176,cy:88,side:116,dye:n?C:undefined}

// A tongue of cloth from the top of the screen, round or split, holding the profile patch.
QUI.toi60=['','vide',TILES.pl_toi62.map((v,i)=>i===4?60:v)]
for(const n of ['','-nuit'])for(const [k,h,tongue] of [['rond',250,{hw:86,end:'rond'}],['fendu',282,{hw:82,end:'fendu',cut:36}]])RUBANS['langue-'+k+n]={who:['toi60'],names:false,w:200,h,cy:k==='rond'?162:158,side:120,tongue,dye:n?C:undefined}

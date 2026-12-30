'use strict';
const fs=require('fs'),path=require('path'),assert=require('assert');
const {parseDXF,exportOBJ,exportGLB,cleanMText,exportDXF}=require('../src/dxf.js');
const {offsetPrim}=require('../src/geom.js');
const numerals=require('../src/numerals.js');
const sample=fs.readFileSync(path.join(__dirname,'..','samples','mimar-sample.dxf'),'utf8');
const m=parseDXF(sample);
console.log('entities',m.entityCount,'prims',m.prims.length,'segments',m.segments,
  'layers',m.layers.length,'bounds',JSON.stringify(m.bounds),'unsupported',JSON.stringify(m.unsupported),'parseMs',m.parseMs);
require('./find.test.js');
require('./i18n.test.js');
// العيّنة الأصلية الجديدة (مركز حيّ ثقافي، tools/gen_mimar_sample.py):
// 19 طبقة دلالية، 518 بدائية بعد توسع الكتل، صفر غير مدعوم
assert(m.layers.length===19,'layers==19, got '+m.layers.length);
assert(m.entityCount>=400,'entities>=400, got '+m.entityCount);
assert(Object.keys(m.unsupported).length===0,'no unsupported in sample: '+JSON.stringify(m.unsupported));
const texts=m.prims.filter(p=>p.kind==='text').map(p=>p.text).join(' | ');
for(const s of ['المكتبة','Library','مركز الحيّ الثقافي','الواجهة الجنوبية']) assert(texts.includes(s),'text: '+s);
assert(m.prims.some(p=>p.kind==='fill'),'solid hatch fill');
const rectFill=m.prims.find(p=>p.kind==='fill'&&p.layer==='A-FLOOR');
assert(rectFill&&rectFill.pts.length===12,'hatch rect keeps all 4 vertices, got '+(rectFill&&rectFill.pts.length/3));
assert(m.prims.some(p=>p.kind==='hatch'),'pattern hatch');
assert(m.bounds.maxX>=44&&m.bounds.maxY>=18&&m.bounds.minY<=-13,'bounds cover plan+elevation+section');
assert(cleanMText('{\\fArial|b1;Hi} %%d 45\\Pnext')==='Hi ° 45\nnext','mtext clean');
// synthetic: bulge, insert rotation, arc, ellipse, dimension-less, layer off
const dxf=['0','SECTION','2','TABLES','0','TABLE','2','LAYER','0','LAYER','2','OFFL','70','0','62','-3','0','ENDTAB','0','ENDSEC',
'0','SECTION','2','BLOCKS','0','BLOCK','8','0','2','B1','10','0','20','0','0','LINE','8','0','10','0','20','0','11','2','21','0','0','ENDBLK','0','ENDSEC',
'0','SECTION','2','ENTITIES',
'0','LWPOLYLINE','8','0','90','2','70','0','10','0','20','0','42','1','10','2','20','0',
'0','INSERT','8','0','2','B1','10','5','20','5','41','2','42','2','50','90',
'0','CIRCLE','8','OFFL','10','0','20','0','40','3',
'0','ARC','8','0','10','0','20','0','40','1','50','0','51','90',
'0','ELLIPSE','8','0','10','0','20','0','11','4','21','0','40','0.5','41','0','42','6.283185307',
'0','WIPEOUT','8','0','14','0','24','0','14','4','24','0','14','4','24','4',
'0','FOOBAR','8','0','10','0','20','0',
'0','ENDSEC','0','EOF'].join('\n');
const m2=parseDXF(dxf);
assert(m2.layers.find(l=>l.name==='OFFL').visible===false,'negative ACI layer off');
assert(m2.unsupported.FOOBAR===1,'unsupported counted, not silent');
assert(m2.prims.some(p=>p.kind==='mask'),'wipeout mask (synthetic)');
const ins=m2.prims.find(p=>p.kind==='line'&&Math.abs(p.pts[0]-5)<1e-9&&Math.abs(p.pts[1]-5)<1e-9);
assert(ins&&Math.abs(ins.pts[3]-5)<1e-9&&Math.abs(ins.pts[4]-9)<1e-9,'insert rot90 scale2: (5,5)->(5,9) got '+JSON.stringify(ins&&ins.pts));
const bulge=m2.prims[0]; let minY=1e9; for(let i=1;i<bulge.pts.length;i+=3)minY=Math.min(minY,bulge.pts[i]);
// DXF: positive bulge = counterclockwise arc, so eastward (0,0)->(2,0)
// bulges right of travel = below the baseline (sagitta -1), not above.
assert(Math.abs(minY+1)<0.05,'bulge=1 semicircle sagitta=-1, got '+minY);
// R2000 LWPOLYLINE, bulge on the LAST vertex (ezdxf discussion #1609):
// [(0,0,0),(20,0,1)] format xyb. close=true -> 20x10 D, semicircle above
// the baseline; close=false -> straight 20 line. Re-save must keep both.
for(const bulgeVal of [1,-1]) for(const closed of [true,false]){
  // bulge=+1 closed: semicircle above (maxY 10); bulge=-1 closed: mirrored
  // below (minY -10); open: straight line either way (ezdxf #1609 follow-up).
  const expMinY=closed&&bulgeVal<0?-10:0, expMaxY=closed&&bulgeVal>0?10:0;
  const d=['0','SECTION','2','HEADER','9','$ACADVER','1','AC1015','9','$INSUNITS','70','4','0','ENDSEC',
    '0','SECTION','2','ENTITIES','0','LWPOLYLINE','8','0','90','2','70',closed?'1':'0',
    '10','0','20','0','10','20','20','0','42',String(bulgeVal),'0','ENDSEC','0','EOF'].join('\n');
  const mm=parseDXF(d);
  assert(mm.prims.length===1&&mm.bounds.minX===0&&mm.bounds.maxX===20&&
    Math.abs(mm.bounds.minY-expMinY)<0.05&&Math.abs(mm.bounds.maxY-expMaxY)<0.05,
    'last-vertex bulge='+bulgeVal+' closed='+closed+' '+JSON.stringify(mm.bounds));
  const mm2=parseDXF(exportDXF(mm));
  assert(Math.abs(mm2.bounds.minY-expMinY)<0.05&&Math.abs(mm2.bounds.maxY-expMaxY)<0.05&&mm2.bounds.maxX===20,
    'last-vertex bulge='+bulgeVal+' survives re-save closed='+closed+' '+JSON.stringify(mm2.bounds));
}
// exporters
const vis=new Set(m.layers.filter(l=>l.visible).map(l=>l.name));
const obj=exportOBJ(m,vis,'sample'); assert(obj.includes('\nv ')&&obj.includes('\nl '),'OBJ v/l');
const glb=exportGLB(m,vis,'sample');
assert(glb[0]===0x67&&glb[1]===0x6c&&glb[2]===0x54&&glb[3]===0x46,'GLB magic glTF');
const dv=new DataView(glb.buffer,glb.byteOffset,glb.byteLength);
assert(dv.getUint32(8,true)===glb.length,'GLB total length');
const jl=dv.getUint32(12,true); const gltf=JSON.parse(new TextDecoder().decode(glb.slice(20,20+jl)));
assert(gltf.meshes[0].primitives[0].mode===1,'GLB LINES mode');
console.log('OBJ bytes',obj.length,'GLB bytes',glb.length,'GLB verts',gltf.accessors[0].count,'idx',gltf.accessors[2].count);

// ---------- OFFSET (geom.js) ----------
const P=(a,c)=>({kind:'line',closed:!!c,pts:a.flatMap(p=>[p[0],p[1],0])});
const bbOf=r=>{let a=[1e18,1e18,-1e18,-1e18];for(let i=0;i<r.pts.length;i+=3){
  a[0]=Math.min(a[0],r.pts[i]);a[1]=Math.min(a[1],r.pts[i+1]);
  a[2]=Math.max(a[2],r.pts[i]);a[3]=Math.max(a[3],r.pts[i+1]);}return a;};
const near=(a,b,eps=1e-9)=>Math.abs(a-b)<=eps;
// open line, both sides
assert(JSON.stringify(offsetPrim(P([[0,0],[10,0]]),2,[5,5]).pts)==='[0,2,0,10,2,0]','offset line up');
assert(JSON.stringify(offsetPrim(P([[0,0],[10,0]]),2,[5,-5]).pts)==='[0,-2,0,10,-2,0]','offset line down');
// diagonal: perpendicular distance preserved exactly
{ const r=offsetPrim(P([[0,0],[3,4]]),2.5,[10,0]);
  const d=Math.abs((r.pts[0]*4-r.pts[1]*3))/5; // distance from origin line 4x-3y=0
  assert(near(d,2.5,1e-12),'offset diagonal distance 2.5, got '+d); }
// open polyline miter corner exact
assert(JSON.stringify(offsetPrim(P([[0,0],[10,0],[10,10]]),1,[5,-5]).pts)==='[0,-1,0,11,-1,0,11,10,0]','offset L miter');
// closed rectangle outward/inward, CCW and CW
for(const rect of [P([[0,0],[40,0],[40,25],[0,25]],1),P([[0,0],[0,25],[40,25],[40,0]],1)]){
  assert(JSON.stringify(bbOf(offsetPrim(rect,2,[50,12.5])))==='[-2,-2,42,27]','offset rect out');
  assert(JSON.stringify(bbOf(offsetPrim(rect,2,[20,12.5])))==='[2,2,38,23]','offset rect in');
  assert(offsetPrim(rect,12.5,[20,12.5]).error==='collapse','offset rect at collapse limit refused');
  assert(offsetPrim(rect,13,[20,12.5]).error==='collapse','offset rect past centre refused, not inverted');
}
// tessellated circle (as parser emits): radius grows/shrinks by distance
{ const circ=[];for(let i=0;i<72;i++){const a=i/72*2*Math.PI;circ.push([20+8*Math.cos(a),12.5+8*Math.sin(a)]);}
  const out=bbOf(offsetPrim(P(circ,1),2,[40,12.5])),inn=bbOf(offsetPrim(P(circ,1),2,[20,12.5]));
  assert(near(out[2]-out[0],20,0.01)&&near(inn[2]-inn[0],12,0.01),'offset circle diameter 20/12, got '+(out[2]-out[0])+'/'+(inn[2]-inn[0]));
  assert(offsetPrim(P(circ,1),9,[20,12.5]).error,'offset circle inward past centre refused'); }
// concave polygon: small outward ok; outward into 2-wide notch refused
{ const conc=P([[0,0],[10,0],[10,10],[6,10],[6,4],[4,4],[4,10],[0,10]],1);
  assert(JSON.stringify(bbOf(offsetPrim(conc,0.5,[20,5])))==='[-0.5,-0.5,10.5,10.5]','offset concave small');
  assert(offsetPrim(conc,1.5,[20,5]).error,'offset into narrow notch refused, not self-crossing'); }
// sharp spike: bevel join bounds the corner (no 100x miter spike)
{ const r=offsetPrim(P([[0,0],[10,0],[0,1]]),1,[5,-5]);
  assert(!r.error&&r.pts.length/3===4,'offset spike bevels to 4 vertices');
  for(const i of [3,6]) // the two bevel vertices at the spike
    assert(Math.hypot(r.pts[i]-10,r.pts[i+1])<=1.01,'bevel vertex at distance from spike'); }
// invalid inputs are explicit errors, never silent geometry
assert(offsetPrim(P([[0,0],[10,0]]),0,[5,5]).error==='distance','offset zero distance');
assert(offsetPrim(P([[0,0],[10,0]]),-1,[5,5]).error==='distance','offset negative distance');
assert(offsetPrim(P([[0,0],[10,0]]),NaN,[5,5]).error==='distance','offset NaN distance');
assert(offsetPrim({kind:'text',x:0,y:0,h:1,text:'x'},1,[5,5]).error==='unsupported','offset text refused');
assert(offsetPrim(P([[0,0],[10,0]]),1,[5,0]).error==='side','offset side on line refused');
assert(offsetPrim(P([[0,0],[0,0]]),1,[5,5]).error==='degenerate','offset degenerate refused');
// duplicate vertices cleaned; z preserved
{ const r=offsetPrim({kind:'line',closed:false,pts:[0,0,7, 0,0,7, 10,0,7]},1,[5,5]);
  assert(JSON.stringify(r.pts)==='[0,1,7,10,1,7]','offset dedupe+z'); }
// DXF round-trip: offset result saved and re-parsed keeps geometry
{ const r=offsetPrim(P([[0,0],[40,0],[40,25],[0,25]],1),2,[50,12.5]);
  const model={prims:[{kind:'line',pts:r.pts,closed:true,layer:'0',color:'#ffffff'}],
    layers:[{name:'0',color:'#ffffff',visible:true,count:1}],insunits:6,
    bounds:{minX:-2,minY:-2,maxX:42,maxY:27}};
  const back=parseDXF(exportDXF(model,null));
  assert(back.prims.length===1&&back.prims[0].closed,'offset DXF round-trip closed prim');
  assert(near(back.bounds.minX,-2)&&near(back.bounds.maxX,42)&&near(back.bounds.maxY,27),
    'offset DXF round-trip bounds '+JSON.stringify(back.bounds)); }
console.log('OFFSET tests pass');

console.log('ALL TESTS PASS');

// numerals: western default, eastern only by explicit choice
assert(numerals.resolve(null)==='western'&&numerals.resolve('junk')==='western','numerals default western');
assert(numerals.resolve('eastern')==='eastern','numerals eastern choice');
assert(numerals.convert('1234567890',false)==='1234567890','western digits unchanged');
assert(numerals.convert('1234567890',true)==='١٢٣٤٥٦٧٨٩٠','eastern digits');
assert(numerals.convert('١٢٣٤٥٦٧٨٩٠',false)==='1234567890','eastern back to western');
assert(numerals.convert('X 10.5, Y -3',true)==='X ١٠.٥, Y -٣','mixed text eastern');
console.log('numerals ok');

// ---------- AI (ai.js): all provider routes + action validation ----------
const AI=require('../src/ai.js');
assert(AI.PROVIDERS.length>=12,'ai providers>=12');
for(const id of ['openai','anthropic','gemini','deepseek','groq','openrouter','mistral','xai','ollama','lmstudio','custom','manual'])
  assert(AI.provider(id).id===id,'provider '+id);
const msgs=[{role:'system',content:'S'},{role:'user',content:'draw'}];
let r=AI.buildRequest({provider:'openai',key:'k1'},msgs);
assert(r.url==='https://api.openai.com/v1/chat/completions'&&r.headers.authorization==='Bearer k1','openai req');
r=AI.buildRequest({provider:'anthropic',key:'k2'},msgs);
assert(r.url.endsWith('/messages')&&r.headers['x-api-key']==='k2'&&r.body.system==='S'&&r.body.messages.length===1,'anthropic req');
r=AI.buildRequest({provider:'gemini',key:'k3'},msgs);
assert(r.url.includes(':generateContent')&&r.headers['x-goog-api-key']==='k3'&&r.body.contents[0].role==='user','gemini req');
r=AI.buildRequest({provider:'ollama'},msgs);
assert(r.url==='http://localhost:11434/api/chat'&&!r.headers.authorization,'ollama local no key');
r=AI.buildRequest({provider:'custom',base:'http://localhost:8080/v1/',model:'m'},msgs);
assert(r.url==='http://localhost:8080/v1/chat/completions','custom endpoint');
assert(AI.buildRequest({provider:'manual'},msgs).manual===true,'manual route');
assert(AI.parseResponse({provider:'openai'},{choices:[{message:{content:'hi'}}]})==='hi','parse openai');
assert(AI.parseResponse({provider:'anthropic'},{content:[{type:'text',text:'hi'}]})==='hi','parse anthropic');
assert(AI.parseResponse({provider:'gemini'},{candidates:[{content:{parts:[{text:'hi'}]}}]})==='hi','parse gemini');
assert(AI.parseResponse({provider:'ollama'},{message:{content:'hi'}})==='hi','parse ollama');
assert(AI.parseModels({provider:'ollama'},{models:[{name:'llama3.1'}]})[0]==='llama3.1','models ollama');
let pa=AI.parseActions('```json\n{"reply":"ok","actions":[{"type":"rect","from":[0,0],"to":[10,5]},{"type":"circle","center":[5,2.5],"radius":2},{"type":"eval","code":"x"},{"type":"line","from":[0,0],"to":[1e99,0]}]}\n```');
assert(pa.reply==='ok'&&pa.actions.length===2,'actions whitelist+huge coord dropped: '+pa.actions.length);
pa=AI.parseActions('plain answer, no drawing');
assert(pa.actions.length===0&&pa.reply.includes('plain'),'prose reply');
assert(AI.validateAction({type:'text',at:[1,2],text:'باب'})!==null,'text action');
assert(AI.validateAction({type:'circle',center:[0,0],radius:-1})===null,'negative radius rejected');
assert(AI.checkBaseUrl('https://api.openai.com/v1',true)===null,'https public ok');
assert(AI.checkBaseUrl('http://api.example.com/v1',false).startsWith('CLEARTEXT_BLOCKED'),'http public blocked');
assert(AI.checkBaseUrl('http://192.168.1.5:11434',false)===null,'lan ollama ok');
assert(AI.checkBaseUrl('http://192.168.1.5:1234/v1',true).startsWith('KEY_OVER_CLEARTEXT'),'key over lan http blocked');
assert(AI.checkBaseUrl('http://localhost:1234/v1',true)===null,'key loopback ok');
assert(AI.checkBaseUrl('http://0x08080808/v1',false)!==null,'encoded public ip blocked');
let threw=false; try{ AI.buildRequest({provider:'custom',base:'http://api.example.com/v1',model:'m',key:'k'},msgs); }catch(e){ threw=/CLEARTEXT_BLOCKED/.test(e.message); }
assert(threw,'buildRequest enforces cleartext gate');
assert(AI.checkBaseUrl('http://[fd00::1]:11434',false)===null,'ipv6 ula local ok');
assert(AI.checkBaseUrl('http://[fc:1::1]:11434',false)!==null,'malformed ipv6 prefix blocked');
assert(AI.checkBaseUrl('http://[fe80::1]:11434',false)===null,'ipv6 link-local ok');
console.log('AI OK');

// Windows-1256 Arabic DXF must not become replacement characters
{ const { decodeDxfBytes } = require('../src/dxf.js');
  const arabic = Buffer.from([0xc8,0xc7,0xc8]); // باب in windows-1256
  const head = Buffer.from('0\nSECTION\n2\nHEADER\n9\n$DWGCODEPAGE\n3\nANSI_1256\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n0\nTEXT\n8\n0\n10\n0\n20\n0\n40\n1\n1\n','ascii');
  const tail = Buffer.from('\n0\nENDSEC\n0\nEOF\n','ascii');
  const decoded = decodeDxfBytes(Buffer.concat([head, arabic, tail]));
  const parsed = parseDXF(decoded);
  const txt = parsed.prims.find(p=>p.kind==='text');
  assert(txt && txt.text==='باب', 'ANSI_1256 Arabic text, got '+JSON.stringify(txt && txt.text));
  const utf = Buffer.from('0\nSECTION\n2\nENTITIES\n0\nTEXT\n8\n0\n10\n0\n20\n0\n40\n1\n1\nباب\n0\nENDSEC\n0\nEOF\n','utf8');
  const u = parseDXF(decodeDxfBytes(utf)).prims.find(p=>p.kind==='text');
  assert(u && u.text==='باب', 'UTF-8 Arabic stays UTF-8, got '+JSON.stringify(u && u.text));
  console.log('codepage ok');
}
// OCS extrusion (210/220/230). (0,0,1) unchanged; (0,0,-1) mirrors X.
function ocsDxf(ents){ return ['0','SECTION','2','ENTITIES',...ents,'0','ENDSEC','0','EOF'].join('\n'); }
function xsOf(p){ const xs=[]; for(let i=0;i<p.pts.length;i+=3) xs.push(p.pts[i]); return xs; }
{ const normal=parseDXF(ocsDxf(['0','CIRCLE','8','0','10','5','20','0','40','2','210','0','220','0','230','1']));
  assert(Math.abs(normal.bounds.minX-3)<1e-6 && Math.abs(normal.bounds.maxX-7)<1e-6,'circle extrusion +Z unchanged');
  const mir=parseDXF(ocsDxf(['0','CIRCLE','8','0','10','5','20','0','40','2','210','0','220','0','230','-1']));
  assert(Math.abs(mir.bounds.minX+7)<1e-6 && Math.abs(mir.bounds.maxX+3)<1e-6,'circle extrusion -Z mirrors x '+JSON.stringify(mir.bounds));
  const arc=parseDXF(ocsDxf(['0','ARC','8','0','10','0','20','0','40','10','50','0','51','90','210','0','220','0','230','-1']));
  assert(arc.bounds.maxX<1e-6 && arc.bounds.minX<-9.9 && arc.bounds.minY>-1e-6 && arc.bounds.maxY>9.9,'arc -Z is upper-left '+JSON.stringify(arc.bounds));
  const lw=parseDXF(ocsDxf(['0','LWPOLYLINE','8','0','90','2','70','1','10','0','20','0','10','20','20','0','42','1','210','0','220','0','230','-1']));
  assert(Math.abs(lw.bounds.minX+20)<1e-6 && Math.abs(lw.bounds.maxX)<1e-6 && lw.bounds.maxY>9.9,'lwpolyline -Z mirrors x '+JSON.stringify(lw.bounds));
  const tx=parseDXF(ocsDxf(['0','TEXT','8','0','10','10','20','2','40','1','1','A','210','0','220','0','230','-1'])).prims.find(p=>p.kind==='text');
  assert(tx && Math.abs(tx.x+10)<1e-9 && Math.abs(tx.rot-180)<1e-6,'text -Z x=-10 rot=180 '+JSON.stringify(tx));
}
console.log('ocs ok');
// export keeps LWPOLYLINE bulge and writes CIRCLE/ARC instead of segments
function expDxf(ents){ return ['0','SECTION','2','ENTITIES',...ents,'0','ENDSEC','0','EOF'].join('\n'); }
{ const m=parseDXF(expDxf(['0','LWPOLYLINE','8','0','90','2','70','1','10','0','20','0','10','20','20','0','42','1']));
  const out=exportDXF(m,null);
  assert(/(^|\n)42\n1(\n|$)/.test(out),'export writes bulge 1');
  const back=parseDXF(out);
  assert(Math.abs(back.bounds.maxY-10)<0.05 && Math.abs(back.bounds.minY)<1e-6,'bulge +1 round trip '+JSON.stringify(back.bounds));
  const n=parseDXF(expDxf(['0','LWPOLYLINE','8','0','90','2','70','1','10','0','20','0','10','20','20','0','42','-1']));
  const nout=exportDXF(n,null);
  assert(/(^|\n)42\n-1(\n|$)/.test(nout),'export writes bulge -1');
  const nb=parseDXF(nout);
  assert(Math.abs(nb.bounds.minY+10)<0.05 && Math.abs(nb.bounds.maxY)<1e-6,'bulge -1 round trip '+JSON.stringify(nb.bounds));
  const c=exportDXF(parseDXF(expDxf(['0','CIRCLE','8','0','10','5','20','1','40','2'])),null);
  assert(/(^|\n)CIRCLE\n/.test(c) && !/(^|\n)LWPOLYLINE\n/.test(c),'circle exported as CIRCLE');
  const a=exportDXF(parseDXF(expDxf(['0','ARC','8','0','10','0','20','0','40','5','50','0','51','90'])),null);
  assert(/(^|\n)ARC\n/.test(a),'arc exported as ARC');
  const moved=parseDXF(expDxf(['0','CIRCLE','8','0','10','0','20','0','40','2']));
  for(let i=0;i<moved.prims[0].pts.length;i+=3) moved.prims[0].pts[i]+=10;
  const mout=exportDXF(moved,null);
  assert(!/(^|\n)CIRCLE\n/.test(mout),'edited circle falls back to polyline');
}
console.log('export curves ok');

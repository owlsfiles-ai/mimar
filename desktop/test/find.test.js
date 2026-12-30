'use strict';
const assert=require('assert');
const {parseDXF}=require('../src/dxf.js');
const F=require('../src/find.js');

function dxf(entities){
  const pairs=[[0,'SECTION'],[2,'TABLES'],[0,'TABLE'],[2,'LAYER'],
    [0,'LAYER'],[2,'Hidden'],[62,-1],[6,'CONTINUOUS'],[0,'ENDTAB'],[0,'ENDSEC'],
    [0,'SECTION'],[2,'ENTITIES']];
  for(const e of entities)pairs.push(...e);
  pairs.push([0,'ENDSEC'],[0,'EOF']);
  return pairs.map(([c,v])=>c+'\n'+v).join('\n')+'\n';
}
const text=(type,s,x,y,layer='Rooms')=>[[0,type],[8,layer],[10,x],[20,y],[40,2],[1,s]];
const m=parseDXF(dxf([
  text('TEXT','غرفة نوم رئيسية',10,20),
  text('TEXT','غرفة نوم',40,20),
  text('MTEXT','Kitchen\\PRoom 12',70,30),
  text('TEXT','كــافيه Café',100,30),
  text('TEXT','<img src=x onerror=alert(1)>',120,30),
  text('TEXT','غرفة نوم سرية',150,30,'Hidden'),
  [[0,'LINE'],[8,'Walls'],[10,0],[20,0],[11,200],[21,0]]
]));
const visible=new Set(m.layers.filter(l=>l.visible).map(l=>l.name));
assert(!visible.has('Hidden'),'hidden layer fixture');
assert.deepStrictEqual(F.search(m,'',visible),[]);
assert.deepStrictEqual(F.search(m,'   ',visible),[]);
assert.deepStrictEqual(F.search(null,'room',visible),[]);
assert.deepStrictEqual(F.search(m,'ـَ',visible),[]);
let hits=F.search(m,'غرفه نوم',visible);
assert.deepStrictEqual(hits.map(h=>h.label),['غرفة نوم','غرفة نوم رئيسية'],'Arabic normalization and exact match first');
assert.equal(F.search(m,'غُرْفَة',visible).length,2,'ignore Arabic diacritics');
assert.equal(F.search(m,'غرفة',visible,true).length,3,'include hidden layers');
assert.equal(F.search(m,'KITCHEN room ١٢',visible)[0].prim.kind,'text');
assert.equal(F.search(m,'۱۲',visible).length,1,'Persian digits');
assert.equal(F.search(m,'cafe',visible).length,1,'Latin accents');
assert.equal(F.search(m,'كافيه',visible).length,1,'tatweel');
assert.equal(F.search(m,'رئيسية غرفة',visible).length,1,'multiple terms in any order');
assert.equal(F.search(m,'[.*]',visible).length,0,'query is literal text');
assert.equal(F.search(m,'<img',visible)[0].label,'<img src=x onerror=alert(1)>');
assert.deepStrictEqual(F.search(m,'walls',visible).map(h=>h.kind),['layer']);
assert.deepStrictEqual(F.hitBounds(F.search(m,'walls',visible)[0],m),[0,0,200,0]);

const p=m.prims.find(p=>p.text==='غرفة نوم');
p.text='Balcony';
assert.equal(F.search(m,'balcony',visible).length,1,'cache follows text edits');
assert.equal(F.search(m,'غرفة',visible).length,1);
p.text='غرفة نوم';

assert.equal(F.step(-1,3,1),0);
assert.equal(F.step(-1,3,-1),2);
assert.equal(F.step(2,3,1),0);
assert.equal(F.step(0,3,-1),2);
assert.equal(F.step(0,0,1),-1);

for(const h of F.search(m,'a',visible,true).concat(F.search(m,'غرفة',visible),F.search(m,'walls',visible))){
  const b=F.hitBounds(h,m),v=F.focusView(b,900,600,h,380);
  assert(v&&[v.cx,v.cy,v.scale].every(Number.isFinite)&&v.scale>0);
  assert((b[2]-b[0])*v.scale<=(900-380)+1e-6);
  assert((b[3]-b[1])*v.scale<=600+1e-6);
  assert(Math.abs(v.cx-(b[0]+b[2])/2)<1e-8);
}
const rotated={kind:'text',x:5,y:5,h:2,text:'ABCD',rot:90};
const rb=F.textBounds(rotated);
assert(rb[3]>rb[1]&&rb[3]-rb[1]>rb[2]-rb[0],'rotated text bounds');
assert.equal(F.focusView(null,900,600),null);
assert(F.focusView([1,1,1,1],900,600).scale<=1e8);
console.log('Find tests OK');

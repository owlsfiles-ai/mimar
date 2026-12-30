'use strict';
/* Mi'mar Desktop — DXF parser + OBJ/GLB exporters.
   GPL-3.0-or-later. Original implementation (DXF group-code format is a
   public interchange spec); no third-party CAD code copied. Patterns
   (layer panel, counted-loss reporting) follow the project survey in
   ../DESKTOP-OSS-ADAPTATION.md. Works in Electron renderer and Node. */

// AutoCAD Color Index 1..255 (standard palette approximations).
const ACI = ['#000000','#ff0000','#ffff00','#00ff00','#00ffff','#0000ff','#ff00ff','#ffffff',
'#808080','#c0c0c0','#ff0000','#ff7f7f','#a52a00','#a57f6a','#7f0000','#7f3f3f','#680000','#685a4a',
'#4c0000','#4c2626','#ff3f00','#ff9f7f','#a52900','#a5896a','#7f1f00','#7f4f3f','#681a00','#685a4a',
'#4c1300','#4c2a26','#ff7f00','#ffbf7f','#a55200','#a58f6a','#7f3f00','#7f5f3f','#683400','#685f4a',
'#4c2600','#4c3526','#ffbf00','#ffdf7f','#a57c00','#a5956a','#7f5f00','#7f6f3f','#684e00','#68644a',
'#4c3900','#4c4026','#ffff00','#ffff7f','#a5a500','#a5a56a','#7f7f00','#7f7f3f','#686800','#68684a',
'#4c4c00','#4c4c26','#bfff00','#dfff7f','#7ca500','#95a56a','#5f7f00','#6f7f3f','#4e6800','#64684a',
'#394c00','#404c26','#7fff00','#bfff7f','#52a500','#8fa56a','#3f7f00','#5f7f3f','#346800','#5f684a',
'#264c00','#354c26','#3fff00','#9fff7f','#29a500','#89a56a','#1f7f00','#4f7f3f','#1a6800','#5a684a',
'#134c00','#2a4c26','#00ff00','#7fff7f','#00a500','#6aa56a','#007f00','#3f7f3f','#006800','#4a684a',
'#004c00','#264c26','#00ff3f','#7fff9f','#00a529','#6aa589','#007f1f','#3f7f4f','#00681a','#4a685a',
'#004c13','#264c2a','#00ff7f','#7fffbf','#00a552','#6aa58f','#007f3f','#3f7f5f','#006834','#4a685f',
'#004c26','#264c35','#00ffbf','#7fffdf','#00a57c','#6aa595','#007f5f','#3f7f6f','#00684e','#4a6864',
'#004c39','#264c40','#00ffff','#7fffff','#00a5a5','#6aa5a5','#007f7f','#3f7f7f','#006868','#4a6868',
'#004c4c','#264c4c','#00bfff','#7fdfff','#007ca5','#6a95a5','#005f7f','#3f6f7f','#004e68','#4a6468',
'#00394c','#26404c','#007fff','#7fbfff','#0052a5','#6a8fa5','#003f7f','#3f5f7f','#003468','#4a5f68',
'#00264c','#26354c','#003fff','#7f9fff','#0029a5','#6a89a5','#001f7f','#3f4f7f','#001a68','#4a5a68',
'#00134c','#262a4c','#0000ff','#7f7fff','#0000a5','#6a6aa5','#00007f','#3f3f7f','#000068','#4a4a68',
'#00004c','#26264c','#3f00ff','#9f7fff','#2900a5','#896aa5','#1f007f','#4f3f7f','#1a0068','#5a4a68',
'#13004c','#2a264c','#7f00ff','#bf7fff','#5200a5','#8f6aa5','#3f007f','#5f3f7f','#340068','#5f4a68',
'#26004c','#35264c','#bf00ff','#df7fff','#7c00a5','#956aa5','#5f007f','#6f3f7f','#4e0068','#64684a',
'#39004c','#40264c','#ff00ff','#ff7fff','#a500a5','#a56aa5','#7f007f','#7f3f7f','#680068','#684a68',
'#4c004c','#4c264c','#ff00bf','#ff7fdf','#a5007c','#a56a95','#7f005f','#7f3f6f','#68004e','#684a64',
'#4c0039','#4c2640','#ff007f','#ff7fbf','#a50052','#a56a8f','#7f003f','#7f3f5f','#680034','#684a5f',
'#4c0026','#4c2635','#ff003f','#ff7f9f','#a50029','#a56a89','#7f001f','#7f3f4f','#68001a','#684a5a',
'#4c0013','#4c262a','#333333','#5b5b5b','#848484','#adadad','#d6d6d6','#ffffff'];
function aciColor(i){ return ACI[Math.max(0,Math.min(255,i|0))] || '#ffffff'; }
function trueColor(v){ const n=v|0; return '#'+((n>>16&255).toString(16).padStart(2,'0'))+((n>>8&255).toString(16).padStart(2,'0'))+(n&255).toString(16).padStart(2,'0'); }

// Split DXF text into [code, value] pairs. Handles CRLF, trailing spaces.
function pairs(text){
  const lines = text.split(/\r\n|\r|\n/);
  const out = [];
  for(let i=0;i+1<lines.length;i+=2){
    const code = parseInt(lines[i].trim(),10);
    if(Number.isNaN(code)){ i--; continue; } // resync on stray line
    out.push([code, lines[i+1]]);
  }
  return out;
}

// Group pairs into entities: each starts at code 0.
function entitiesOf(prs){
  const ents=[]; let cur=null;
  for(const [c,v] of prs){
    if(c===0){ cur={type:v.trim(), g:[]}; ents.push(cur); }
    else if(cur) cur.g.push([c,v]);
  }
  return ents;
}
function get(e,code,def){ for(const [c,v] of e.g) if(c===code) return v; return def; }
function dxfNum(e,code,def=0){ const v=get(e,code); const n=v===undefined?def:parseFloat(v); return Number.isFinite(n)?n:def; }
function allNum(e,code){ const r=[]; for(const [c,v] of e.g) if(c===code){ const n=parseFloat(v); if(Number.isFinite(n)) r.push(n);} return r; }
// Ordered point list from repeating 10/20(/30) triples, optionally with bulge 42.
function points(e, base=10){
  const pts=[]; let cur=null;
  for(const [c,v] of e.g){
    if(c===base){ cur=[parseFloat(v)||0,0,0,0]; pts.push(cur); }
    else if(cur && c===base+10) cur[1]=parseFloat(v)||0;
    else if(cur && c===base+20) cur[2]=parseFloat(v)||0;
    else if(cur && c===42) cur[3]=parseFloat(v)||0;
  }
  return pts;
}

const DEG=Math.PI/180;
function arcPts(cx,cy,cz,r,a0,a1,seg){
  let sweep=a1-a0; while(sweep<=0)sweep+=360; if(sweep>360)sweep=360;
  const n=seg||Math.max(4,Math.min(96,Math.ceil(sweep/9)));
  const pts=[]; for(let i=0;i<=n;i++){ const a=(a0+sweep*i/n)*DEG; pts.push([cx+r*Math.cos(a),cy+r*Math.sin(a),cz,0]); }
  return pts;
}
// Expand bulge segments of a polyline vertex list into dense points.
function bulgeExpand(vs,closed){
  if(!vs.some(v=>v[3])) return vs;
  const out=[]; const n=vs.length; const lim=closed?n:n-1;
  for(let i=0;i<lim;i++){
    const p=vs[i], q=vs[(i+1)%n]; out.push(p);
    const b=p[3]; if(!b) continue;
    const dx=q[0]-p[0], dy=q[1]-p[1], chord=Math.hypot(dx,dy); if(!chord) continue;
    const sag=b*chord/2, r=(chord*chord/4+sag*sag)/(2*Math.abs(sag));
    const mx=(p[0]+q[0])/2, my=(p[1]+q[1])/2;
    const d=Math.sqrt(Math.max(0,r*r-chord*chord/4));
    const sgn=b>0?1:-1; // centre opposite the bulge side
    const cx=mx - sgn*dy/chord*d, cy=my + sgn*dx/chord*d;
    let a0=Math.atan2(p[1]-cy,p[0]-cx), a1=Math.atan2(q[1]-cy,q[0]-cx);
    let sweep=a1-a0;
    // DXF bulge sign: positive = counterclockwise arc from p to q
    // (bulges right of travel), negative = clockwise. The sweep must
    // carry that sign; it was inverted, mirroring every bulge arc.
    if(b>0){ while(sweep<0)sweep+=2*Math.PI; } else { while(sweep>0)sweep-=2*Math.PI; }
    const steps=Math.max(2,Math.min(48,Math.ceil(Math.abs(sweep)/0.15)));
    for(let k=1;k<steps;k++){ const a=a0+sweep*k/steps; out.push([cx+r*Math.cos(a),cy+r*Math.sin(a),p[2],0]); }
  }
  if(!closed && n) out.push(vs[n-1]);
  return out;
}

function cleanMText(s){
  return (s||'').replace(/\\P/g,'\n').replace(/\\~|\\ /g,' ')
    .replace(/\\[A-Za-z][^;\\]*;/g,'').replace(/[{}]/g,'')
    .replace(/%%[dD]/g,'°').replace(/%%[cC]/g,'⌀').replace(/%%[pP]/g,'±').replace(/%%%/g,'%')
    .replace(/\\U\+([0-9A-Fa-f]{4})/g,(m,h)=>String.fromCharCode(parseInt(h,16))).trim();
}


// Decode DXF bytes. UTF-8 is used when the bytes are valid UTF-8.
// Otherwise honor $DWGCODEPAGE (ANSI_1256 is common for Arabic drawings).
// Reading every file as UTF-8 turned Windows-1256 Arabic into U+FFFD.
const DXF_CODEPAGES = {
  ANSI_1256: 'windows-1256', CP1256: 'windows-1256',
  ANSI_1252: 'windows-1252', CP1252: 'windows-1252',
  ANSI_1250: 'windows-1250', ANSI_1251: 'windows-1251',
  ANSI_1253: 'windows-1253', ANSI_1254: 'windows-1254',
  ANSI_1255: 'windows-1255', ANSI_1257: 'windows-1257',
  ANSI_1258: 'windows-1258'
};
function decodeDxfBytes(buf) {
  const bytes = buf instanceof Uint8Array ? buf : new Uint8Array(buf);
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch (e) {
    const head = Buffer.from(bytes.subarray(0, Math.min(bytes.length, 65536))).toString('latin1');
    const m = head.match(/\$DWGCODEPAGE\s*\r?\n\s*3\s*\r?\n\s*([A-Za-z0-9_]+)/);
    const cp = ((m && m[1]) || '').toUpperCase();
    const label = DXF_CODEPAGES[cp] || 'windows-1252';
    try { return new TextDecoder(label).decode(bytes); }
    catch (e2) { return Buffer.from(bytes).toString('utf8'); }
  }
}
// OCS / extrusion (groups 210/220/230), Arbitrary Axis Algorithm.
// Default (0,0,1) is identity, so ordinary drawings stay unchanged.
function ocsOf(e){
  if(get(e,210)===undefined && get(e,220)===undefined && get(e,230)===undefined) return null;
  let nx=dxfNum(e,210,0), ny=dxfNum(e,220,0), nz=dxfNum(e,230,1);
  let len=Math.hypot(nx,ny,nz);
  if(!Number.isFinite(len) || len<1e-12) return null;
  nx/=len; ny/=len; nz/=len;
  if(Math.abs(nx)<1e-12 && Math.abs(ny)<1e-12 && nz>0) return null;
  let ax, ay, az;
  if(Math.abs(nx)<1/64 && Math.abs(ny)<1/64){ ax=[nz,0,-nx]; }
  else { ax=[-ny,nx,0]; }
  let al=Math.hypot(ax[0],ax[1],ax[2]);
  if(al<1e-12){ ax=[1,0,0]; al=1; }
  ax=[ax[0]/al, ax[1]/al, ax[2]/al];
  ay=[ny*ax[2]-nz*ax[1], nz*ax[0]-nx*ax[2], nx*ax[1]-ny*ax[0]];
  const det=ax[0]*ay[1]-ay[0]*ax[1];
  return {ax, ay, az:[nx,ny,nz], mirror:det<0};
}
function ocsMap(o,p){
  if(!o) return p;
  const x=p[0], y=p[1], z=p[2]||0;
  return [x*o.ax[0]+y*o.ay[0]+z*o.az[0], x*o.ax[1]+y*o.ay[1]+z*o.az[1], x*o.ax[2]+y*o.ay[2]+z*o.az[2], p[3]||0];
}
function ocsPts(o,vs){ return o? vs.map(p=>ocsMap(o,p)) : vs; }
function ocsRot(o,deg){
  if(!o) return deg;
  const r=deg*DEG;
  const dx=Math.cos(r)*o.ax[0]+Math.sin(r)*o.ay[0];
  const dy=Math.cos(r)*o.ax[1]+Math.sin(r)*o.ay[1];
  return Math.atan2(dy,dx)/DEG;
}
function ptsSignature(pts){
  if(!pts) return '';
  let s=pts.length+':';
  for(let i=0;i<pts.length;i++) s+=(+pts[i]).toFixed(6)+',';
  return s;
}
function transformVertex(T,x,y,z){
  z=z||0;
  return [T.a*x+T.c*y+T.tx, T.b*x+T.d*y+T.ty];
}
function uniformTransform(T){
  const sx=Math.hypot(T.a,T.b), sy=Math.hypot(T.c,T.d);
  if(!(sx>0)||!(sy>0)) return false;
  if(Math.abs(sx-sy)>1e-9*Math.max(sx,sy)) return false;
  if(Math.abs(T.a*T.c+T.b*T.d)>1e-9*sx*sy) return false;
  return true;
}
function transformDet(T){ return T.a*T.d-T.b*T.c; }

function parseDXF(text){
  if(text.startsWith('AutoCAD Binary DXF')) throw new Error('BINARY_DXF');
  const t0=Date.now();
  const prs=pairs(text);
  // Sections
  const sections={}; let sec=null;
  for(let i=0;i<prs.length;i++){
    const [c,v]=prs[i];
    if(c===0 && v.trim()==='SECTION'){ sec=(prs[i+1]&&prs[i+1][1]||'').trim(); sections[sec]=sections[sec]||[]; i++; continue; }
    if(c===0 && v.trim()==='ENDSEC'){ sec=null; continue; }
    if(sec) sections[sec].push([c,v]);
  }
  const layers=new Map(); // name -> {name,color,visible,count}
  const ensureLayer=(name)=>{ if(!layers.has(name)) layers.set(name,{name,color:'#ffffff',visible:true,count:0}); return layers.get(name); };
  ensureLayer('0');
  let insunits=null;
  const hdr=sections.HEADER||[];
  for(let i=0;i<hdr.length;i++) if(hdr[i][0]===9 && hdr[i][1].trim()==='$INSUNITS' && hdr[i+1]) insunits=parseInt(hdr[i+1][1],10);
  for(const e of entitiesOf(sections.TABLES||[])){
    if(e.type!=='LAYER') continue;
    const name=(get(e,2)||'0').trim(); const L=ensureLayer(name);
    const ci=dxfNum(e,62,7); L.color=aciColor(Math.abs(ci)); if(ci<0)L.visible=false;
    if(dxfNum(e,70,0)&1)L.visible=false; // frozen
    const tc=get(e,420); if(tc!==undefined)L.color=trueColor(parseInt(tc,10));
  }
  // Blocks: name -> {base:[x,y,z], ents:[raw entities]}
  const blocks=new Map();
  { let cur=null;
    for(const e of entitiesOf(sections.BLOCKS||[])){
      if(e.type==='BLOCK'){ const name=(get(e,2)||'').trim(); cur={name,base:[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)],ents:[]}; blocks.set(name.toUpperCase(),cur); }
      else if(e.type==='ENDBLK') cur=null;
      else if(cur) cur.ents.push(e);
    } }
  const prims=[]; const unsupported={}; let entityCount=0;
  const bounds={minX:Infinity,minY:Infinity,maxX:-Infinity,maxY:-Infinity};
  const PRIM_CAP=1500000; let capHit=false;
  function addPrim(p){
    if(prims.length>=PRIM_CAP){ if(!capHit){capHit=true;unsupported['EXPANSION-CAP']=(unsupported['EXPANSION-CAP']||0)+1;} return; }
    prims.push(p);
    const L=ensureLayer(p.layer); L.count++;
    if(p._hidden) return;
    if(p.pts) for(let i=0;i<p.pts.length;i+=3){ const x=p.pts[i],y=p.pts[i+1];
      if(x<bounds.minX)bounds.minX=x; if(x>bounds.maxX)bounds.maxX=x;
      if(y<bounds.minY)bounds.minY=y; if(y>bounds.maxY)bounds.maxY=y; }
    if(p.kind==='text'){ const w=(p.text||'').length*p.h*0.62;
      if(p.x<bounds.minX)bounds.minX=p.x; if(p.x+w>bounds.maxX)bounds.maxX=p.x+w;
      if(p.y<bounds.minY)bounds.minY=p.y; if(p.y+p.h>bounds.maxY)bounds.maxY=p.y+p.h; }
    return p;
  }
  // transform: {a,b,c,d,tx,ty}  x'=a x + c y + tx ; y'=b x + d y + ty ; z scaled by sz
  const IDENT={a:1,b:0,c:0,d:1,tx:0,ty:0,sz:1,tz:0};
  function compose(outer,inner){ return {
    a:outer.a*inner.a+outer.c*inner.b, b:outer.b*inner.a+outer.d*inner.b,
    c:outer.a*inner.c+outer.c*inner.d, d:outer.b*inner.c+outer.d*inner.d,
    tx:outer.a*inner.tx+outer.c*inner.ty+outer.tx,
    ty:outer.b*inner.tx+outer.d*inner.ty+outer.ty,
    sz:outer.sz*inner.sz, tz:outer.sz*inner.tz+outer.tz }; }
  function xf(T,p){ return [T.a*p[0]+T.c*p[1]+T.tx, T.b*p[0]+T.d*p[1]+T.ty, T.sz*(p[2]||0)+T.tz]; }
  function flat(T,vs){ const r=[]; for(const v of vs){ const q=xf(T,v); r.push(q[0],q[1],q[2]); } return r; }

  function colorOf(e,layer,inherit){
    const tc=get(e,420); if(tc!==undefined) return trueColor(parseInt(tc,10));
    const ci=get(e,62); if(ci===undefined) return ensureLayer(layer).color;
    const n=parseInt(ci,10);
    if(n===256) return ensureLayer(layer).color;
    if(n===0) return inherit||ensureLayer(layer).color;
    return aciColor(Math.abs(n));
  }

  function convert(e,T,inheritColor,depth,attribs){
    const hiddenEnt=dxfNum(e,67,0)===1||dxfNum(e,60,0)===1;
    let layer=(get(e,8)||'0').trim(); if(layer==='0'&&attribs&&attribs.__layer)layer=attribs.__layer; ensureLayer(layer);
    const color=colorOf(e,layer,inheritColor);
    const line=(vs,closed,kind)=>{ if(vs.length>=2)
      addPrim({kind:kind||'line',pts:flat(T,vs),closed:!!closed,layer,color,_hidden:hiddenEnt||!ensureLayer(layer).visible}); };
    switch(e.type){
      case 'LINE': line([[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)],[dxfNum(e,11),dxfNum(e,21),dxfNum(e,31)]]); break;
      case 'POINT': { const q=xf(T,ocsMap(ocsOf(e),[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)]));
        addPrim({kind:'point',pts:q,layer,color}); break; }
      case 'CIRCLE': {
        const before=prims.length;
        const o=ocsOf(e);
        line(ocsPts(o,arcPts(dxfNum(e,10),dxfNum(e,20),dxfNum(e,30),dxfNum(e,40),0,360)),true);
        if(prims.length>before && uniformTransform(T)){
          const pr=prims[prims.length-1];
          const c=xf(T,ocsMap(o,[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)]));
          pr.curve={type:'CIRCLE',cx:c[0],cy:c[1],r:Math.abs(dxfNum(e,40))*Math.hypot(T.a,T.b)};
          pr.curveSig=ptsSignature(pr.pts);
        }
        break; }
      case 'ARC': {
        const before=prims.length;
        const o=ocsOf(e);
        line(ocsPts(o,arcPts(dxfNum(e,10),dxfNum(e,20),dxfNum(e,30),dxfNum(e,40),dxfNum(e,50),dxfNum(e,51))));
        // زوايا القوس تتغير مع OCS غير الافتراضي؛ صدّره مقاطع إن وُجد بثق.
        if(prims.length>before && !o && uniformTransform(T) && transformDet(T)>0){
          const pr=prims[prims.length-1];
          const c=xf(T,[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)]);
          const base=Math.atan2(T.b,T.a)/DEG;
          pr.curve={type:'ARC',cx:c[0],cy:c[1],r:Math.abs(dxfNum(e,40))*Math.hypot(T.a,T.b),
            a0:dxfNum(e,50)+base,a1:dxfNum(e,51)+base};
          pr.curveSig=ptsSignature(pr.pts);
        }
        break; }
      case 'ELLIPSE': { const cx=dxfNum(e,10),cy=dxfNum(e,20),cz=dxfNum(e,30);
        const mx=dxfNum(e,11),my=dxfNum(e,21),ratio=dxfNum(e,40,1);
        let a0=dxfNum(e,41),a1=dxfNum(e,42); if(a1<=a0)a1+=2*Math.PI;
        const rot=Math.atan2(my,mx), R=Math.hypot(mx,my), vs=[];
        const n=Math.max(8,Math.min(128,Math.ceil((a1-a0)/0.12)));
        for(let i=0;i<=n;i++){ const t=a0+(a1-a0)*i/n, ex=R*Math.cos(t), ey=R*ratio*Math.sin(t);
          vs.push([cx+ex*Math.cos(rot)-ey*Math.sin(rot), cy+ex*Math.sin(rot)+ey*Math.cos(rot), cz,0]); }
        line(vs, Math.abs(a1-a0-2*Math.PI)<1e-6); break; }
      case 'LWPOLYLINE': { const vs=points(e); const closed=!!(dxfNum(e,70,0)&1);
        const z=dxfNum(e,38,0); vs.forEach(v=>v[2]=z);
        const before=prims.length;
        const o=ocsOf(e);
        line(ocsPts(o,bulgeExpand(vs,closed)),closed);
        // الانتفاخ وإحداثيات المصدر في OCS؛ لا نحفظها للتصدير إن طُبّق البثق.
        if(prims.length>before && !o && vs.some(v=>v[3]) && transformDet(T)>0){
          const pr=prims[prims.length-1];
          pr.srcPoly={closed, verts:vs.map(v=>{ const q=transformVertex(T,v[0],v[1],v[2]); return {x:q[0],y:q[1],bulge:v[3]||0}; })};
          pr.curveSig=ptsSignature(pr.pts);
        }
        break; }
      case 'POLYLINE': break; // vertices follow as VERTEX, handled by caller grouping
      case 'SOLID': case '3DFACE': { let vs=[[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)],[dxfNum(e,11),dxfNum(e,21),dxfNum(e,31)],
          [dxfNum(e,12),dxfNum(e,22),dxfNum(e,32)],[dxfNum(e,13),dxfNum(e,23),dxfNum(e,33)]];
        // DXF SOLID order is 1,2,4,3 for a quad
        if(e.type==='SOLID') vs=[vs[0],vs[1],vs[3],vs[2]];
        if(vs[3][0]===vs[2][0]&&vs[3][1]===vs[2][1]) vs=vs.slice(0,3);
        if(e.type==='SOLID') vs=ocsPts(ocsOf(e),vs);
        addPrim({kind:'fill',pts:flat(T,vs),closed:true,layer,color}); break; }
      case 'TEXT': case 'ATTRIB': case 'ATTDEF': {
        let s=(get(e,1)||'').trim();
        if(e.type==='ATTDEF'){ const tag=(get(e,2)||'').trim();
          s=(attribs&&attribs[tag])||s; if(!s) break; }
        if(!s) break;
        const aligned=(dxfNum(e,72,0)!==0||dxfNum(e,73,0)!==0)&&get(e,11)!==undefined;
        const o=ocsOf(e);
        const q=xf(T,ocsMap(o,aligned?[dxfNum(e,11),dxfNum(e,21),dxfNum(e,31)]:[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)]));
        const scale=Math.hypot(T.a,T.b)||1;
        addPrim({kind:'text',x:q[0],y:q[1],h:Math.max(dxfNum(e,40,1)*scale,1e-9),
          text:cleanMText(s),rot:(ocsRot(o,dxfNum(e,50,0))+Math.atan2(T.b,T.a)/DEG),layer,color}); break; }
      case 'MTEXT': { const parts=[]; for(const [c,v] of e.g) if(c===3||c===1) parts.push(v);
        const s=cleanMText(parts.join('')); if(!s)break;
        const aligned=(dxfNum(e,72,0)!==0||dxfNum(e,73,0)!==0)&&get(e,11)!==undefined;
        const o=ocsOf(e);
        const q=xf(T,ocsMap(o,aligned?[dxfNum(e,11),dxfNum(e,21),dxfNum(e,31)]:[dxfNum(e,10),dxfNum(e,20),dxfNum(e,30)]));
        const scale=Math.hypot(T.a,T.b)||1;
        addPrim({kind:'text',x:q[0],y:q[1],h:Math.max(dxfNum(e,40,1)*scale,1e-9),
          text:s,rot:(ocsRot(o,dxfNum(e,50,0))+Math.atan2(T.b,T.a)/DEG),layer,color}); break; }
      case 'SPLINE': { const ctrl=points(e,10), fit=points(e,11);
        let vs=(fit.length>=2?fit:ctrl);
        if(fit.length<2&&ctrl.length>2){ // Chaikin smoothing toward true curve
          for(let it=0;it<3;it++){ const out=[vs[0]];
            for(let i=0;i<vs.length-1;i++){const a=vs[i],b=vs[i+1];
              out.push([a[0]*0.75+b[0]*0.25,a[1]*0.75+b[1]*0.25,a[2],0],
                       [a[0]*0.25+b[0]*0.75,a[1]*0.25+b[1]*0.75,a[2],0]);}
            out.push(vs[vs.length-1]); vs=out; } }
        if(vs.length>=2) line(vs,!!(dxfNum(e,70,0)&1)); break; }
      case 'HATCH': convertHatch(e,T,layer,color); break;
      case 'WIPEOUT': { const vs=points(e,14); if(vs.length>=3)
        addPrim({kind:'mask',pts:flat(T,vs),closed:true,layer,color:'#0b1410'}); break; }
      case 'DIMENSION': {
        const dname=(get(e,2)||'').trim(); const dblk=blocks.get(dname.toUpperCase());
        if(!dblk){ unsupported['DIMENSION(missing-block)']=(unsupported['DIMENSION(missing-block)']||0)+1; break; }
        convertList(dblk.ents,T,color,depth+1,attribs,true);
        break; }
      case 'INSERT': {
        const name=(get(e,2)||'').trim(); const blk=blocks.get(name.toUpperCase());
        if(!blk){ unsupported[e.type+'(missing-block)']=(unsupported[e.type+'(missing-block)']||0)+1; break; }
        if(depth>16){ unsupported['INSERT(depth)']=(unsupported['INSERT(depth)']||0)+1; break; }
        const cols=Math.max(1,dxfNum(e,70,1)|0), rows=Math.max(1,dxfNum(e,71,1)|0);
        const csx=dxfNum(e,44,0), csy=dxfNum(e,45,0);
        const oIns=ocsOf(e);
        const sx=dxfNum(e,41,1); let sy=dxfNum(e,42,1); const sz=dxfNum(e,43,1);
        let rot=dxfNum(e,50,0)*DEG;
        let ix=dxfNum(e,10), iy=dxfNum(e,20);
        if(oIns){
          const ip=ocsMap(oIns,[ix,iy,dxfNum(e,30)]);
          ix=ip[0]; iy=ip[1];
          rot=ocsRot(oIns,dxfNum(e,50,0))*DEG;
          if(oIns.mirror) sy=-sy;
        }
        const cos=Math.cos(rot), sin=Math.sin(rot);
        const at=Object.assign({},attribs||{},{__layer:layer==='0'?(attribs&&attribs.__layer):layer});
        for(let rI=0;rI<rows;rI++) for(let cI=0;cI<cols;cI++){
          const local={a:cos*sx,b:sin*sx,c:-sin*sy,d:cos*sy,
            tx:ix+cI*csx*Math.cos(rot)-rI*csy*Math.sin(rot),
            ty:iy+cI*csx*Math.sin(rot)+rI*csy*Math.cos(rot),sz,tz:dxfNum(e,30)};
          const base={a:1,b:0,c:0,d:1,tx:-blk.base[0],ty:-blk.base[1],sz:1,tz:-blk.base[2]};
          const TT=compose(T,compose(local,base));
          convertList(blk.ents,TT,color,depth+1,at,true);
        }
        break; }
      case 'LEADER': { const vs=points(e); if(vs.length>=2)line(vs); break; }
      case 'MLINE': { const vs=points(e,11); if(vs.length>=2)line(vs,!!(dxfNum(e,70,0)&2)); break; }
      case 'SEQEND': case 'VERTEX': case 'ENDBLK': case 'BLOCK': break;
      default: unsupported[e.type]=(unsupported[e.type]||0)+1;
    }
  }

  function convertHatch(e,T,layer,color){
    // Walk group codes: 91 nPaths; per path 92 type, 93 count, then edges/vertices.
    const g=e.g; let i=0; const solid=dxfNum(e,70,0)===1;
    const find=(code,from)=>{ for(let k=from;k<g.length;k++) if(g[k][0]===code) return k; return -1; };
    let p91=find(91,0); if(p91<0) return;
    const nPaths=parseInt(g[p91][1],10)||0; i=p91+1;
    for(let p=0;p<nPaths;p++){
      const i92=find(92,i); if(i92<0)break;
      const ptype=parseInt(g[i92][1],10)||0; i=i92+1;
      let vs=[];
      if(ptype&2){ // polyline boundary
        let hasBulge=0,closed=1,n=0;
        while(i<g.length && g[i][0]!==93){ if(g[i][0]===72)hasBulge=parseInt(g[i][1],10); if(g[i][0]===73)closed=parseInt(g[i][1],10); i++; }
        if(i>=g.length)break; n=parseInt(g[i][1],10)||0; i++;
        let cur=null;
        while(i<g.length){
          const [c,v]=g[i];
          if(vs.length>=n && c!==20 && c!==42) break;
          if(c===97||c===75||c===98) break;
          i++;
          if(c===10){ if(vs.length>=n)break; cur=[parseFloat(v)||0,0,0,0]; vs.push(cur); }
          else if(cur&&c===20)cur[1]=parseFloat(v)||0;
          else if(cur&&c===42)cur[3]=parseFloat(v)||0;
        }
        vs=bulgeExpand(vs,!!closed);
        if(vs.length>=3) addPrim({kind:solid?'fill':'hatch',pts:flat(T,vs),closed:true,layer,color});
      } else {
        const i93=find(93,i); if(i93<0)break;
        const nEdges=parseInt(g[i93][1],10)||0; i=i93+1;
        for(let ed=0;ed<nEdges;ed++){
          const i72=find(72,i); if(i72<0){i=g.length;break;}
          const etype=parseInt(g[i72][1],10)||0; i=i72+1;
          const seg={type:'_',g:[]};
          while(i<g.length && g[i][0]!==72 && g[i][0]!==97 && g[i][0]!==75 && g[i][0]!==92){ seg.g.push(g[i]); i++; }
          if(etype===1){ vs.push([dxfNum(seg,10),dxfNum(seg,20),0,0],[dxfNum(seg,11),dxfNum(seg,21),0,0]); }
          else if(etype===2){ const ccw=dxfNum(seg,73,1);
            let pts=arcPts(dxfNum(seg,10),dxfNum(seg,20),0,dxfNum(seg,40),dxfNum(seg,50),dxfNum(seg,51));
            if(!ccw)pts.reverse(); vs.push(...pts); }
          else if(etype===3){ const cx=dxfNum(seg,10),cy=dxfNum(seg,20),mx=dxfNum(seg,11),my=dxfNum(seg,21),ratio=dxfNum(seg,40,1);
            let a0=dxfNum(seg,50)*DEG,a1=dxfNum(seg,51)*DEG; if(a1<a0)a1+=2*Math.PI;
            const rot=Math.atan2(my,mx),R=Math.hypot(mx,my),n=32;
            for(let k=0;k<=n;k++){const t=a0+(a1-a0)*k/n,ex=R*Math.cos(t),ey=R*ratio*Math.sin(t);
              vs.push([cx+ex*Math.cos(rot)-ey*Math.sin(rot),cy+ex*Math.sin(rot)+ey*Math.cos(rot),0,0]);} }
          else if(etype===4){ const fit=points(seg,11),ctrl=points(seg,10);
            vs.push(...(fit.length>=2?fit:ctrl)); }
        }
        // Dedupe consecutive duplicates from edge joins
        vs=vs.filter((v,k)=>k===0||Math.abs(v[0]-vs[k-1][0])>1e-12||Math.abs(v[1]-vs[k-1][1])>1e-12);
        if(vs.length>=3) addPrim({kind:solid?'fill':'hatch',pts:flat(T,vs),closed:true,layer,color});
      }
      // skip source-boundary-object refs (97 count + 330 handles)
      const i97=find(97,i); const i92n=find(92,i);
      if(i97>=0 && (i92n<0||i97<i92n)){ const cnt=parseInt(g[i97][1],10)||0; i=i97+1+cnt; }
    }
  }

  function convertList(list,T,inheritColor,depth,attribs,inBlock){
    for(let idx=0;idx<list.length;idx++){
      const e=list[idx];
      if(!inBlock) entityCount++;
      if(e.type==='POLYLINE'){
        const vs=[]; let j=idx+1;
        while(j<list.length && list[j].type==='VERTEX'){
          const v=list[j]; vs.push([dxfNum(v,10),dxfNum(v,20),dxfNum(v,30),dxfNum(v,42,0)]); j++; }
        const closed=!!(dxfNum(e,70,0)&1);
        let layer=(get(e,8)||'0').trim(); if(layer==='0'&&attribs&&attribs.__layer)layer=attribs.__layer; ensureLayer(layer);
        const is3d=!!(dxfNum(e,70,0)&8);
        const o=is3d?null:ocsOf(e);
        if(vs.length>=2){
          const pr=addPrim({kind:'line',pts:flat(T,is3d?bulgeExpand(vs,closed):ocsPts(o,bulgeExpand(vs,closed))),closed,layer,color:colorOf(e,layer,inheritColor)});
          if(pr && !o && vs.some(v=>v[3]) && transformDet(T)>0){
            pr.srcPoly={closed, verts:vs.map(v=>{ const q=transformVertex(T,v[0],v[1],v[2]); return {x:q[0],y:q[1],bulge:v[3]||0}; })};
            pr.curveSig=ptsSignature(pr.pts);
          }
        }
        idx=j-1; continue;
      }
      if(e.type==='INSERT'){
        // collect following ATTRIBs until SEQEND
        const at={}; let j=idx+1;
        { while(j<list.length && list[j].type==='ATTRIB'){
          at[(get(list[j],2)||'').trim()]=(get(list[j],1)||'').trim(); j++; } }
        convert(e,T,inheritColor,depth,at);
        idx=(j>idx+1?j-1:idx); continue;
      }
      convert(e,T,inheritColor,depth,attribs);
    }
  }

  convertList(entitiesOf(sections.ENTITIES||[]),IDENT,null,0,null,false);
  if(!Number.isFinite(bounds.minX)){ bounds.minX=0;bounds.minY=0;bounds.maxX=1;bounds.maxY=1; }
  // Per-primitive bbox for viewport culling
  for(const p of prims){
    if(p.kind==='text'){ p.bb=[p.x,p.y,p.x,p.y]; continue; }
    let a=Infinity,b=Infinity,c=-Infinity,d=-Infinity;
    for(let i=0;i<p.pts.length;i+=3){ const x=p.pts[i],y=p.pts[i+1];
      if(x<a)a=x; if(x>c)c=x; if(y<b)b=y; if(y>d)d=y; }
    p.bb=[a,b,c,d];
  }
  let segments=0;
  for(const p of prims) if(p.pts) segments+=Math.max(0,p.pts.length/3-1)+(p.closed?1:0);
  return { prims, layers:[...layers.values()].sort((a,b)=>a.name.localeCompare(b.name)),
    bounds, insunits, entityCount, segments, unsupported,
    parseMs:Date.now()-t0 };
}

// ---------- Exporters (visible layers only) ----------
function visiblePrims(model,visible){
  return model.prims.filter(p=>p.pts && p.kind!=='mask' && visible.has(p.layer));
}
function exportOBJ(model,visible,name){
  const out=[`# Mi'mar Desktop — ${name||'drawing'} (GPL-3.0-or-later)`];
  let base=1; const byLayer=new Map();
  for(const p of visiblePrims(model,visible)){
    if(!byLayer.has(p.layer)) byLayer.set(p.layer,[]);
    byLayer.get(p.layer).push(p);
  }
  for(const [layer,ps] of byLayer){
    out.push(`o ${layer.replace(/\s+/g,'_')}`);
    for(const p of ps){
      const n=p.pts.length/3;
      for(let i=0;i<n;i++) out.push(`v ${p.pts[i*3]} ${p.pts[i*3+1]} ${p.pts[i*3+2]}`);
      if(n>=2){ const idx=[]; for(let i=0;i<n;i++)idx.push(base+i);
        if(p.closed)idx.push(base);
        out.push('l '+idx.join(' ')); }
      base+=n;
    }
  }
  return out.join('\n')+'\n';
}
function hexRGB(h){ return [parseInt(h.slice(1,3),16)/255,parseInt(h.slice(3,5),16)/255,parseInt(h.slice(5,7),16)/255]; }
function exportGLB(model,visible,name){
  const pos=[],col=[],idx=[]; let vb=0;
  const min=[Infinity,Infinity,Infinity],max=[-Infinity,-Infinity,-Infinity];
  for(const p of visiblePrims(model,visible)){
    const n=p.pts.length/3; if(n<2)continue;
    const [r,g,b]=hexRGB(p.color&&p.color[0]==='#'?p.color:'#ffffff');
    for(let i=0;i<n;i++){ const x=p.pts[i*3],y=p.pts[i*3+1],z=p.pts[i*3+2];
      pos.push(x,y,z); col.push(r,g,b,1);
      if(x<min[0])min[0]=x; if(y<min[1])min[1]=y; if(z<min[2])min[2]=z;
      if(x>max[0])max[0]=x; if(y>max[1])max[1]=y; if(z>max[2])max[2]=z; }
    const lim=p.closed?n:n-1;
    for(let i=0;i<lim;i++){ idx.push(vb+i, vb+(i+1)%n); }
    vb+=n;
  }
  const posArr=new Float32Array(pos), colArr=new Float32Array(col), idxArr=new Uint32Array(idx);
  const binLen=posArr.byteLength+colArr.byteLength+idxArr.byteLength;
  const bin=new Uint8Array(binLen);
  bin.set(new Uint8Array(posArr.buffer),0);
  bin.set(new Uint8Array(colArr.buffer),posArr.byteLength);
  bin.set(new Uint8Array(idxArr.buffer),posArr.byteLength+colArr.byteLength);
  const gltf={asset:{version:'2.0',generator:"Mi'mar Desktop"},scene:0,
    scenes:[{nodes:[0]}],nodes:[{mesh:0,name:name||'drawing'}],
    meshes:[{primitives:[{attributes:{POSITION:0,COLOR_0:1},indices:2,mode:1,material:0}]}],
    materials:[{pbrMetallicRoughness:{metallicFactor:0,roughnessFactor:1},doubleSided:true}],
    accessors:[
      {bufferView:0,componentType:5126,count:posArr.length/3,type:'VEC3',min,max},
      {bufferView:1,componentType:5126,count:colArr.length/4,type:'VEC4'},
      {bufferView:2,componentType:5125,count:idxArr.length,type:'SCALAR'}],
    bufferViews:[
      {buffer:0,byteOffset:0,byteLength:posArr.byteLength},
      {buffer:0,byteOffset:posArr.byteLength,byteLength:colArr.byteLength},
      {buffer:0,byteOffset:posArr.byteLength+colArr.byteLength,byteLength:idxArr.byteLength}],
    buffers:[{byteLength:binLen}]};
  const json=new TextEncoder().encode(JSON.stringify(gltf));
  const pad4=n=>(4-(n%4))%4;
  const total=12+8+json.length+pad4(json.length)+8+binLen+pad4(binLen);
  const out=new Uint8Array(total); const dv=new DataView(out.buffer);
  dv.setUint32(0,0x46546C67,true); dv.setUint32(4,2,true); dv.setUint32(8,total,true);
  dv.setUint32(12,json.length+pad4(json.length),true); dv.setUint32(16,0x4E4F534A,true);
  out.set(json,20); for(let i=0;i<pad4(json.length);i++)out[20+json.length+i]=0x20;
  const bo=20+json.length+pad4(json.length);
  dv.setUint32(bo,binLen+pad4(binLen),true); dv.setUint32(bo+4,0x004E4942,true);
  out.set(bin,bo+8);
  return out;
}

const api={parseDXF,exportOBJ,exportGLB,aciColor,cleanMText,decodeDxfBytes};
if(typeof module!=='undefined'&&module.exports) module.exports=api;
if(typeof window!=='undefined') window.MimarDXF=api;

// ---------- DXF writer (save edited drawing, R12-compatible subset) ----------
function exportDXF(model, visible){
  const L=[]; const p=(c,v)=>{L.push(String(c));L.push(String(v));};
  p(0,'SECTION');p(2,'HEADER');p(9,'$ACADVER');p(1,'AC1009');
  if(model.insunits!=null){p(9,'$INSUNITS');p(70,model.insunits);}
  p(0,'ENDSEC');
  p(0,'SECTION');p(2,'TABLES');p(0,'TABLE');p(2,'LAYER');p(70,model.layers.length);
  for(const ly of model.layers){ p(0,'LAYER');p(2,ly.name);p(70,0);p(62,7);p(6,'CONTINUOUS'); }
  p(0,'ENDTAB');p(0,'ENDSEC');
  p(0,'SECTION');p(2,'ENTITIES');
  const hex2aci=h=>{let best=7,bd=1e18;const r=parseInt(h.slice(1,3),16),g=parseInt(h.slice(3,5),16),b=parseInt(h.slice(5,7),16);
    for(let i=1;i<256;i++){const c=ACI[i];const d=(parseInt(c.slice(1,3),16)-r)**2+(parseInt(c.slice(3,5),16)-g)**2+(parseInt(c.slice(5,7),16)-b)**2;
      if(d<bd){bd=d;best=i;}}return best;};
  for(const pr of model.prims){
    if(visible && !visible.has(pr.layer)) continue;
    if(pr.kind==='mask') continue;
    const col=pr.color&&pr.color[0]==='#'?hex2aci(pr.color):7;
    if(pr.kind==='text'){
      p(0,'TEXT');p(8,pr.layer);p(62,col);p(10,pr.x);p(20,pr.y);p(30,0);p(40,pr.h||1);
      p(1,(pr.text||'').replace(/\n/g,' ')); if(pr.rot)p(50,pr.rot);
    } else if(pr.kind==='point'&&pr.pts){
      p(0,'POINT');p(8,pr.layer);p(62,col);p(10,pr.pts[0]);p(20,pr.pts[1]);p(30,pr.pts[2]||0);
    } else if(pr.curve && pr.curveSig===ptsSignature(pr.pts) && pr.curve.type==='CIRCLE'){
      p(0,'CIRCLE');p(8,pr.layer);p(62,col);p(10,pr.curve.cx);p(20,pr.curve.cy);p(30,0);p(40,pr.curve.r);
    } else if(pr.curve && pr.curveSig===ptsSignature(pr.pts) && pr.curve.type==='ARC'){
      p(0,'ARC');p(8,pr.layer);p(62,col);p(10,pr.curve.cx);p(20,pr.curve.cy);p(30,0);p(40,pr.curve.r);
      p(50,pr.curve.a0);p(51,pr.curve.a1);
    } else if(pr.srcPoly && pr.curveSig===ptsSignature(pr.pts)){
      const vs=pr.srcPoly.verts;
      p(0,'LWPOLYLINE');p(8,pr.layer);p(62,col);p(90,vs.length);p(70,pr.srcPoly.closed?1:0);
      for(const v of vs){ p(10,v.x); p(20,v.y); if(v.bulge) p(42,v.bulge); }
    } else if(pr.pts&&pr.pts.length>=6){
      p(0,'LWPOLYLINE');p(8,pr.layer);p(62,col);p(90,pr.pts.length/3);p(70,pr.closed?1:0);
      for(let i=0;i<pr.pts.length;i+=3){p(10,pr.pts[i]);p(20,pr.pts[i+1]);}
    }
  }
  p(0,'ENDSEC');p(0,'EOF');
  return L.join('\n')+'\n';
}
function exportSVG(model, visible){
  const b=model.bounds,w=Math.max(1e-9,b.maxX-b.minX),h=Math.max(1e-9,b.maxY-b.minY);
  const out=[`<svg xmlns="http://www.w3.org/2000/svg" viewBox="${b.minX} ${-b.maxY} ${w} ${h}">`,
    `<rect x="${b.minX}" y="${-b.maxY}" width="${w}" height="${h}" fill="#101812"/>`];
  for(const pr of model.prims){
    if(visible&&!visible.has(pr.layer))continue;
    const c=pr.color==='#000000'?'#e9f2ec':(pr.color||'#fff');
    if(pr.kind==='text'){out.push(`<text x="${pr.x}" y="${-pr.y}" fill="${c}" font-size="${pr.h}">${(pr.text||'').replace(/&/g,'&amp;').replace(/</g,'&lt;')}</text>`);continue;}
    if(!pr.pts||pr.pts.length<6)continue;
    let d='';for(let i=0;i<pr.pts.length;i+=3)d+=(i===0?'M':'L')+pr.pts[i]+' '+(-pr.pts[i+1])+' ';
    if(pr.closed)d+='Z';
    out.push(`<path d="${d}" fill="${pr.kind==='fill'||pr.kind==='hatch'?c:'none'}" fill-opacity="${pr.kind==='hatch'?0.28:0.85}" stroke="${c}" stroke-width="${w/900}"/>`);
  }
  out.push('</svg>');return out.join('\n');
}
api.exportDXF=exportDXF; api.exportSVG=exportSVG;

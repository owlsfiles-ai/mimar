'use strict';
/* Find text and layers in a desktop drawing. GPL-3.0-or-later. */
(function(g){
  const cache=new WeakMap();
  function normalize(s){
    return String(s==null?'':s).normalize('NFD')
      .replace(/\p{Mn}|[ـ\u200b-\u200f\u202a-\u202e\u2066-\u2069]/gu,'')
      .replace(/[أإآٱ]/g,'ا').replace(/ة/g,'ه').replace(/[ىی]/g,'ي')
      .replace(/ؤ/g,'و').replace(/ئ/g,'ي').replace(/ک/g,'ك')
      .replace(/[٠-٩]/g,d=>String(d.charCodeAt(0)-0x660))
      .replace(/[۰-۹]/g,d=>String(d.charCodeAt(0)-0x6f0))
      .toLowerCase().replace(/\s+/g,' ').trim();
  }
  function normalizedText(p){
    const raw=String(p.text==null?'':p.text);
    const c=cache.get(p);
    if(c&&c.raw===raw)return c.norm;
    const norm=normalize(raw);cache.set(p,{raw,norm});return norm;
  }
  function search(model,query,visible,includeHidden=false){
    const q=normalize(query);
    if(!model||!q)return [];
    const terms=q.split(' ');
    const matches=s=>terms.every(term=>s.includes(term));
    const shown=layer=>includeHidden||!visible||visible.has(layer);
    const exact=[],partial=[],layers=[];
    for(const p of model.prims||[]){
      if(!p||p.kind!=='text'||!shown(p.layer))continue;
      if(!Number.isFinite(p.x)||!Number.isFinite(p.y))continue;
      const n=normalizedText(p);
      if(!matches(n))continue;
      (n===q?exact:partial).push({kind:'text',prim:p,layer:p.layer,label:String(p.text)});
    }
    for(const L of model.layers||[]){
      if(!shown(L.name)||!matches(normalize(L.name)))continue;
      layers.push({kind:'layer',layer:L.name,label:String(L.name)});
    }
    // Only offer layers that contain something to zoom to.
    if(layers.length){
      const wanted=new Set(layers.map(l=>l.layer)),present=new Set();
      for(const p of model.prims||[]){
        if(p&&wanted.has(p.layer))present.add(p.layer);
        if(present.size===wanted.size)break;
      }
      return exact.concat(partial,layers.filter(l=>present.has(l.layer)));
    }
    return exact.concat(partial);
  }
  function step(index,count,delta){
    if(count<=0)return -1;
    if(index<0||index>=count)return delta<0?count-1:0;
    return ((index+delta)%count+count)%count;
  }
  function textBounds(p,width,measure){
    const h=Number.isFinite(p.h)&&p.h>0?p.h:1;
    const lines=String(p.text==null?'':p.text).split('\n');
    const w=Number.isFinite(width)&&width>0?width:
      Math.max(1,...lines.map(l=>l.length))*h*0.62;
    const bottom=-(lines.length-1)*h*1.25-h*0.25;
    const top=h;
    // Canvas draws with its default left-to-start alignment, as in renderScene.
    let left=0,right=w;
    if(measure){
      const measured=measure(p,lines,h);
      if(measured){left=measured[0];right=measured[1];}
    }
    const a=(Number(p.rot)||0)*Math.PI/180,c=Math.cos(a),s=Math.sin(a);
    let x0=Infinity,y0=Infinity,x1=-Infinity,y1=-Infinity;
    for(const [x,y] of [[left,bottom],[left,top],[right,bottom],[right,top]]){
      const X=p.x+x*c-y*s,Y=p.y+x*s+y*c;
      x0=Math.min(x0,X);y0=Math.min(y0,Y);x1=Math.max(x1,X);y1=Math.max(y1,Y);
    }
    return [x0,y0,x1,y1];
  }
  function hitBounds(hit,model,measure){
    if(hit.kind==='text')return textBounds(hit.prim,undefined,measure);
    let b=[Infinity,Infinity,-Infinity,-Infinity];
    for(const p of model.prims||[]){
      if(!p||p.layer!==hit.layer)continue;
      const q=p.kind==='text'?textBounds(p,undefined,measure):p.bb;
      if(!q||!q.every(Number.isFinite))continue;
      b[0]=Math.min(b[0],q[0]);b[1]=Math.min(b[1],q[1]);
      b[2]=Math.max(b[2],q[2]);b[3]=Math.max(b[3],q[3]);
    }
    return b.every(Number.isFinite)?b:null;
  }
  function focusView(bounds,W,H,hit,panelWidth=0){
    if(!bounds||!bounds.every(Number.isFinite))return null;
    W=Math.max(50,W);H=Math.max(50,H);
    const [x0,y0,x1,y1]=bounds;
    const bw=Math.max(x1-x0,1e-9),bh=Math.max(y1-y0,1e-9);
    // Leave part of the canvas clear of the floating search panel when possible.
    const reserved=panelWidth>0&&W-panelWidth>=W*0.4?panelWidth:0;
    const fit=Math.min((W-reserved)/bw,H/bh)*0.8;
    let scale=fit;
    if(hit&&hit.kind==='text'){
      const h=Number.isFinite(hit.prim.h)&&hit.prim.h>0?hit.prim.h:1;
      scale=Math.min(fit,Math.max(24/h,Math.min((W-reserved)/(bw*3),H/(bh*3))),300/h);
    }
    scale=Math.max(1e-7,Math.min(1e8,scale));
    return {cx:(x0+x1)/2,cy:(y0+y1)/2,scale};
  }
  const api={normalize,search,step,textBounds,hitBounds,focusView};
  if(typeof module!=='undefined'&&module.exports)module.exports=api;
  if(typeof window!=='undefined')window.MimarFind=api;
})(typeof window!=='undefined'?window:globalThis);

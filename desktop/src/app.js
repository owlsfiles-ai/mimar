'use strict';
function escHtml(s){return String(s==null?'':s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;').replace(/'/g,'&#39;');}
function safeHexColor(c,fb='#ffffff'){return typeof c==='string'&&/^#[0-9a-fA-F]{6}$/.test(c)?c:fb;}
/* Mi'mar Desktop CAD editor — GPL-3.0-or-later.
   Layout/tools follow the professional CAD pattern surveyed from
   LibreCAD/QCAD/DWG FastView/AutoCAD (menu, ribbon, palette, dock,
   command line, status toggles); implementation is original. */
const $=id=>document.getElementById(id);
const I18N={
ar:{'app':'مِعمار','file':'ملف','edit':'تحرير','view':'عرض','draw':'رسم','modify':'تعديل','tools':'أدوات','open':'فتح…','newD':'جديد','sample':'العيّنة','saveDxf':'حفظ DXF','exportPng':'تصدير PNG','exportSvg':'تصدير SVG','undo':'تراجع','redo':'إعادة','del':'حذف','selAll':'تحديد الكل','selNone':'إلغاء التحديد','fit':'ملاءمة الكل','zoomW':'تكبير بنافذة','zoomIn':'تكبير','zoomOut':'تصغير','zoomP':'العرض السابق','pan':'تحريك','line':'خط','pline':'خط متعدد','rect':'مستطيل','circle':'دائرة','arc':'قوس','text':'نص','point':'نقطة','move':'نقل','copy':'نسخ','rotate':'تدوير','mirror':'مرآة','offset':'إزاحة موازية','measure':'قياس مسافة','area':'قياس مساحة','erase':'ممحاة','layers':'الطبقات','props':'الخصائص','info':'معلومات','addLayer':'+ طبقة','all':'الكل','none':'لا شيء','isolate':'عزل','layer':'الطبقة','count':'العدد','current':'الحالية','search':'بحث في الطبقات…','drop':'أفلت مخطط DXF أو DWG هنا','drop2':'أو افتح ملفًا — وابدأ الرسم مباشرة بأدوات اليسار','ready':'جاهز','entities':'كيانًا','segments':'قطعة','layersN':'طبقة','parse':'التحليل','unsupported':'لم يُرسم (محسوب لا صامت)','units':'وحدة الإدخال','noFile':'افتح مخططًا أو ارسم أولًا','noDwg':'DWG يحتاج محوّل LibreDWG المضمّن ولم يُعثر عليه في هذه النسخة — لم يُفتح شيء. حوّل إلى DXF أو أعد تثبيت مِعمار.','dwgFail':'فشل تحويل DWG: ','readFail':'تعذّرت قراءة الملف: ','binaryDxf':'DXF الثنائي غير مدعوم بعد؛ احفظه DXF نصيًا.','saved':'حُفظ: ','dist':'المسافة','areaL':'المساحة','perim':'المحيط','viaDwg':'حُوّل من DWG عبر LibreDWG','cmd':'أمر:','cmdHint':'LINE · OFFSET · CIRCLE · 10,20 · @5,0 · Esc إلغاء','pFirst':'حدّد النقطة الأولى','pNext':'حدّد النقطة التالية (Enter إنهاء)','pCenter':'حدّد المركز','pRadius':'حدّد نصف القطر أو انقر نقطة','pCorner':'حدّد الركن المقابل','pText':'انقر موضع النص ثم اكتبه في سطر الأوامر','pBase':'حدّد نقطة الأساس','pDest':'حدّد نقطة الوجهة','pAngle':'حدّد زاوية التدوير أو انقر','pOffsetDist':'اكتب مسافة الإزاحة في سطر الأوامر ثم Enter','pOffsetPick':'انقر الكيان المراد إزاحته','pOffsetSide':'انقر جهة الإزاحة','offsetFail':'تعذّرت الإزاحة: ','offsetCollapse':'المسافة أكبر من أن يحتملها الشكل (ينهار أو يتقاطع مع نفسه)','offsetUnsupported':'هذا النوع لا يُزاح (خط/متعدد/مغلق فقط)','offsetSideErr':'انقر بعيدًا عن الخط نفسه لتحديد الجهة','sel':'محدد','noSel':'لا تحديد — انقر كيانًا أو اسحب نافذة','type':'النوع','color':'اللون','length':'الطول','bbox':'الإطار','vertices':'الرؤوس','grid':'شبكة','snap':'تثبيت','ortho':'تعامد','polar':'قطبي','fileGroup':'ملف','drawGroup':'رسم','modGroup':'تعديل','viewGroup':'عرض','measGroup':'قياس','expGroup':'تصدير','newLayerName':'اسم الطبقة الجديدة:','textPrompt':'النص:','modified':'معدّل غير محفوظ','ai':'الذكاء الاصطناعي','theme':'المظهر','numerals':'الأرقام','language':'اللغة','findTitle':'بحث في المخطط','findPlaceholder':'ابحث عن غرفة أو نص أو طبقة…','findPrev':'النتيجة السابقة (Shift+Enter)','findNext':'النتيجة التالية (Enter)','findClose':'إغلاق البحث','findHidden':'تضمين الطبقات المخفية','findNone':'لا نتائج','findLayer':'طبقة','findHiddenLayer':'مخفية','findMore':'تُعرض مجموعة من النتائج؛ تنقّل بالأسهم للوصول إلى الباقي.','aipProvider':'المزوّد','aipBase':'عنوان API','aipModel':'النموذج','aipKey':'مفتاح API','aipKeySet':'المفتاح محفوظ مشفرًا — اتركه فارغًا للإبقاء عليه','aipKeyEnv':'المفتاح من متغير بيئة','aipSave':'حفظ','aipModels':'جلب النماذج','aipCtx':'إرفاق ملخص المخطط','aipAsk':'اسأل / ارسم… مثال: ارسم مستطيلًا 10×5 عند الأصل ودائرة نصف قطرها 2 في مركزه','aipSend':'إرسال','aipAudit':'تدقيق المخطط','aipApply':'تطبيق الإجراءات','aipDiscard':'تجاهل','aipCopy':'نسخ الموجّه','aipPaste':'لصق الرد','aipThinking':'يفكر…','aipApplied':'طُبّق','aipActions':'إجراء مقترح — راجعه ثم طبّق (تراجع متاح)','aipManual':'الوضع اليدوي: انسخ الموجّه لأي محادثة ذكاء اصطناعي ثم الصق ردها هنا','aipErr':'خطأ: ','aipSavedCfg':'حُفظت إعدادات الذكاء الاصطناعي','aipNoKey':'أدخل مفتاح API أو اختر مزوّدًا محليًا/يدويًا','aipPrivacy':'لا يُرسل شيء إلا عند الإرسال، وملخص المخطط فقط إن فعّلته. المفتاح يُحفظ مشفرًا بسلسلة مفاتيح النظام.','provLocal':'محلي','provCustom':'نقطة نهاية مخصصة','provManual':'يدوي: نسخ ولصق','auditPrompt':'افحص هذا الرسم: الطبقات والنصوص وأي نقص أو تعارض ظاهر، واقترح التصحيحات دون رسم ما لم يُطلب.','find':'بحث في المخطط','findResults':'نتائج','langAuto':'تلقائي'},
en:{'app':'Mi\'mar','file':'File','edit':'Edit','view':'View','draw':'Draw','modify':'Modify','tools':'Tools','open':'Open…','newD':'New','sample':'Sample','saveDxf':'Save DXF','exportPng':'Export PNG','exportSvg':'Export SVG','undo':'Undo','redo':'Redo','del':'Delete','selAll':'Select all','selNone':'Clear selection','fit':'Zoom extents','zoomW':'Zoom window','zoomIn':'Zoom in','zoomOut':'Zoom out','zoomP':'Previous view','pan':'Pan','line':'Line','pline':'Polyline','rect':'Rectangle','circle':'Circle','arc':'Arc','text':'Text','point':'Point','move':'Move','copy':'Copy','rotate':'Rotate','mirror':'Mirror','offset':'Offset','measure':'Distance','area':'Area','erase':'Erase','layers':'Layers','props':'Properties','info':'Info','addLayer':'+ Layer','all':'All','none':'None','isolate':'Isolate','layer':'Layer','count':'Count','current':'Current','search':'Search layers…','drop':'Drop a DXF or DWG drawing here','drop2':'or open a file — drawing tools are on the left','ready':'Ready','entities':'entities','segments':'segments','layersN':'layers','parse':'parse','unsupported':'not rendered (counted, not silent)','units':'INSUNITS','noFile':'Open a drawing or draw first','noDwg':'DWG needs the bundled LibreDWG converter, not found in this build — nothing was opened. Convert to DXF or reinstall Mi\'mar.','dwgFail':'DWG conversion failed: ','readFail':'Could not read file: ','binaryDxf':'Binary DXF is not supported yet; save as ASCII DXF.','saved':'Saved: ','dist':'Distance','areaL':'Area','perim':'Perimeter','viaDwg':'converted from DWG via LibreDWG','cmd':'Command:','cmdHint':'LINE · OFFSET · CIRCLE · 10,20 · @5,0 · Esc cancels','pFirst':'Specify first point','pNext':'Specify next point (Enter to finish)','pCenter':'Specify center','pRadius':'Specify radius or pick a point','pCorner':'Specify opposite corner','pText':'Pick text position, then type it in the command line','pBase':'Specify base point','pDest':'Specify destination point','pAngle':'Specify rotation angle or pick','pOffsetDist':'Type the offset distance in the command line, then Enter','pOffsetPick':'Click the object to offset','pOffsetSide':'Click the side to offset toward','offsetFail':'Offset failed: ','offsetCollapse':'distance too large for this shape (it would collapse or self-intersect)','offsetUnsupported':'this type cannot be offset (line/polyline/closed only)','offsetSideErr':'click away from the line itself to choose a side','sel':'selected','noSel':'Nothing selected — click an entity or drag a window','type':'Type','color':'Color','length':'Length','bbox':'Bounding box','vertices':'Vertices','grid':'GRID','snap':'SNAP','ortho':'ORTHO','polar':'POLAR','fileGroup':'File','drawGroup':'Draw','modGroup':'Modify','viewGroup':'View','measGroup':'Measure','expGroup':'Export','newLayerName':'New layer name:','textPrompt':'Text:','modified':'modified, unsaved','ai':'AI','theme':'Theme','numerals':'Numerals','language':'Language','findTitle':'Find in drawing','findPlaceholder':'Find a room, text or layer…','findPrev':'Previous result (Shift+Enter)','findNext':'Next result (Enter)','findClose':'Close search','findHidden':'Include hidden layers','findNone':'No results','findLayer':'Layer','findHiddenLayer':'hidden','findMore':'Showing some results; use the arrows to reach the others.','aipProvider':'Provider','aipBase':'API base URL','aipModel':'Model','aipKey':'API key','aipKeySet':'Key saved encrypted — leave blank to keep it','aipKeyEnv':'Key from environment variable','aipSave':'Save','aipModels':'Fetch models','aipCtx':'Attach drawing summary','aipAsk':'Ask / draw… e.g. draw a 10x5 rectangle at origin with a radius-2 circle at its centre','aipSend':'Send','aipAudit':'Audit drawing','aipApply':'Apply actions','aipDiscard':'Discard','aipCopy':'Copy prompt','aipPaste':'Paste reply','aipThinking':'Thinking…','aipApplied':'Applied','aipActions':'proposed action(s) — review, then apply (undo available)','aipManual':'Manual mode: copy the prompt to any AI chat, then paste its reply here','aipErr':'Error: ','aipSavedCfg':'AI settings saved','aipNoKey':'Enter an API key, or choose a local/manual provider','aipPrivacy':'Nothing is sent until you press Send, and only the drawing summary if enabled. The key is stored encrypted in the OS keychain.','provLocal':'local','provCustom':'Custom endpoint','provManual':'Manual: copy and paste','auditPrompt':'Audit this drawing: layers, text, visible omissions or conflicts, and suggest corrections without drawing unless asked.','find':'Find in drawing','findResults':'results','langAuto':'Auto'}};
const LANGS=[['auto','تلقائي / Auto'],['ar','العربية'],['en','English'],['fr','Français'],
 ['de','Deutsch'],['es','Español'],['ur','اردو'],['id','Bahasa Indonesia'],['fa','فارسی'],
 ['ps','پښتو'],['tr','Türkçe'],['pt','Português'],['zh-CN','简体中文'],['zh-TW','繁體中文'],
 ['ja','日本語'],['ko','한국어'],['fil','Filipino'],['bn','বাংলা'],['ru','Русский'],
 ['sw','Kiswahili'],['hi','हिन्दी']];
const RTL=new Set(['ar','ur','fa','ps']);
function autoLang(){ const n=(navigator.language||'ar').toLowerCase();
  if(n.startsWith('zh-tw')||n.startsWith('zh-hk'))return'zh-TW';
  if(n.startsWith('zh'))return'zh-CN';
  const base=n.split('-')[0];
  return LANGS.some(l=>l[0]===base)?base:'en'; }
let langPref=localStorage.getItem('mimar-lang')||'auto';
let lang=langPref==='auto'?autoLang():langPref;
if(window.MIMAR_I18N20)for(const k in window.MIMAR_I18N20)
  I18N[k]=Object.assign({},I18N.en,window.MIMAR_I18N20[k]);
let theme=localStorage.getItem('mimar-theme')||'dark';
let numerals=window.MimarNumerals.resolve(localStorage.getItem('mimar-numerals'));
const num=s=>window.MimarNumerals.convert(s,numerals==='eastern');
document.documentElement.dataset.theme=theme;
const t=k=>I18N[lang][k]||k;

// ---------- icons (original inline SVG, CAD conventions) ----------
const IC={
 open:'<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
 newD:'<path d="M6 3h8l5 5v13H6z"/><path d="M14 3v5h5"/>',
 save:'<path d="M5 3h12l4 4v14H5z"/><path d="M8 3v5h8V3M8 21v-7h8v7"/>',
 undo:'<path d="M9 14 4 9l5-5"/><path d="M4 9h10a6 6 0 0 1 0 12h-3"/>',
 redo:'<path d="m15 14 5-5-5-5"/><path d="M20 9H10a6 6 0 0 0 0 12h3"/>',
 select:'<path d="M6 3l14 8-6 2-3 6z"/>',
 pan:'<path d="M12 3v18M3 12h18M12 3l-3 3m3-3 3 3M12 21l-3-3m3 3 3-3M3 12l3-3M3 12l3 3M21 12l-3-3m3 3-3 3"/>',
 line:'<path d="M4 20 20 4"/><circle cx="4" cy="20" r="1.6"/><circle cx="20" cy="4" r="1.6"/>',
 pline:'<path d="M3 20 9 9l6 6 6-11"/><circle cx="3" cy="20" r="1.4"/><circle cx="9" cy="9" r="1.4"/><circle cx="15" cy="15" r="1.4"/>',
 rect:'<rect x="4" y="6" width="16" height="12"/>',
 circle:'<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="1.2"/>',
 arc:'<path d="M4 18a10 10 0 0 1 16-8"/><circle cx="4" cy="18" r="1.4"/><circle cx="20" cy="10" r="1.4"/>',
 text:'<path d="M5 5h14M12 5v14M9 19h6"/>',
 point:'<circle cx="12" cy="12" r="1.8"/><path d="M12 3v4M12 17v4M3 12h4M17 12h4"/>',
 move:'<path d="M12 3v18M3 12h18"/><path d="M8 7l4-4 4 4M8 17l4 4 4-4M7 8 3 12l4 4M17 8l4 4-4 4"/>',
 copy:'<rect x="8" y="8" width="12" height="12"/><path d="M16 8V4H4v12h4"/>',
 rotate:'<path d="M20 12a8 8 0 1 1-2.3-5.6"/><path d="M20 3v5h-5"/>',
 mirror:'<path d="M12 3v18" stroke-dasharray="3 3"/><path d="M9 7 4 12l5 5zM15 7l5 5-5 5z"/>',
 erase:'<path d="m7 20-4-4L15 4l5 5-9 11z"/><path d="M11 20h10"/>',
 offset:'<rect x="3" y="7" width="13" height="13"/><rect x="8" y="3" width="13" height="13" stroke-dasharray="3 2"/>',
 measure:'<path d="M3 17 17 3l4 4L7 21z"/><path d="m8 16 2 2M11 13l2 2M14 10l2 2"/>',
 area:'<path d="M4 20V8l8-4 8 6v10z"/><path d="M4 20h16"/>',
 fit:'<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/><rect x="9" y="9" width="6" height="6"/>',
 zoomW:'<rect x="3" y="5" width="13" height="13" stroke-dasharray="3 2"/><circle cx="17" cy="17" r="4"/><path d="m20 20 2 2M17 15v4M15 17h4"/>',
 zoomIn:'<circle cx="11" cy="11" r="7"/><path d="m21 21-4.5-4.5M11 8v6M8 11h6"/>',
 zoomOut:'<circle cx="11" cy="11" r="7"/><path d="m21 21-4.5-4.5M8 11h6"/>',
 png:'<rect x="3" y="5" width="18" height="14"/><circle cx="9" cy="10" r="1.6"/><path d="m5 19 5-5 3 3 3-3 3 3"/>',
 obj:'<path d="M12 3 21 8v8l-9 5-9-5V8z"/><path d="M3 8l9 5 9-5M12 13v8"/>',
 sample:'<path d="M4 21V9l8-5 8 5v12"/><path d="M9 21v-6h6v6M2 21h20"/>'};
const icon=n=>`<svg viewBox="0 0 24 24">${IC[n]||''}</svg>`;

// ---------- state ----------
let model=null,fileName='',visible=new Set(),visPrims=[],locked=new Set(),currentLayer='0';
let view={cx:0,cy:0,scale:8},prevViews=[];
let tool='select',draft=[],selection=new Set(),hoverPt=null,snapPt=null,mouse={x:0,y:0,wx:0,wy:0,in:false};
let toggles={grid:true,snap:true,ortho:false,polar:true};
let undoStack=[],redoStack=[],dirty=false,measurePts=[],dragState=null,spaceDown=false;
let offsetDist=null,offsetTarget=null; // OFFSET workflow state
const canvas=$('view'),ctx=canvas.getContext('2d');
let W=0,H=0,DPR=1;
const w2sx=x=>(x-view.cx)*view.scale+W/2, w2sy=y=>H/2-(y-view.cy)*view.scale;
const s2wx=x=>(x-W/2)/view.scale+view.cx, s2wy=y=>view.cy-(y-H/2)/view.scale;
function fmt(n){return num(Math.abs(n)>=10000?n.toFixed(0):Math.abs(n)>=100?n.toFixed(1):Math.abs(n)>=1?n.toFixed(3):n.toPrecision(3));}
function toast(msg,ms=5600){const el=$('toast');el.textContent=msg;el.hidden=false;
  clearTimeout(toast._h);toast._h=setTimeout(()=>el.hidden=true,ms);}
function setPrompt(s){$('cmdPrompt').textContent=s||t('cmd');}
function emptyModel(){return{prims:[],layers:[{name:'0',color:'#ffffff',visible:true,count:0}],
  bounds:{minX:-50,minY:-35,maxX:50,maxY:35},insunits:6,entityCount:0,segments:0,unsupported:{},parseMs:0};}
function recomputeBounds(){ if(!model||!model.prims.length)return;
  let a=1/0,b=1/0,c=-1/0,d=-1/0;
  for(const p of model.prims){ if(p.bb){a=Math.min(a,p.bb[0]);b=Math.min(b,p.bb[1]);c=Math.max(c,p.bb[2]);d=Math.max(d,p.bb[3]);} }
  if(isFinite(a))model.bounds={minX:a,minY:b,maxX:c,maxY:d}; }
function primBBox(p){ if(p.kind==='text')return[p.x,p.y,p.x,p.y];
  let a=1/0,b=1/0,c=-1/0,d=-1/0;
  for(let i=0;i<p.pts.length;i+=3){const x=p.pts[i],y=p.pts[i+1];
    if(x<a)a=x;if(x>c)c=x;if(y<b)b=y;if(y>d)d=y;}
  return[a,b,c,d]; }
function refreshCounts(){ const m=new Map();
  for(const p of model.prims)m.set(p.layer,(m.get(p.layer)||0)+1);
  for(const L of model.layers)L.count=m.get(L.name)||0;
  model.entityCount=model.prims.length;
  model.segments=model.prims.reduce((s,p)=>s+(p.pts?Math.max(0,p.pts.length/3-1)+(p.closed?1:0):0),0); }
function rebuildVisible(){ bumpScene(); visPrims=model?model.prims.filter(p=>visible.has(p.layer)):[]; queueFindRefresh(); }
function pushUndo(){ undoStack.push(JSON.stringify(model.prims)); if(undoStack.length>40)undoStack.shift(); redoStack=[]; }
function restorePrims(json){ model.prims=JSON.parse(json); selection.clear();
  for(const p of model.prims)p.bb=primBBox(p);
  refreshCounts();recomputeBounds();rebuildVisible();buildLayers();buildProps();buildSnapIndex();requestRender(); }
function afterEdit(){ dirty=true; refreshCounts(); recomputeBounds(); rebuildVisible();
  buildLayers(); buildProps(); buildSnapIndex(); updateFileName(); requestRender(); }
function updateFileName(){ $('fileName').textContent=(fileName||t('newD'))+(dirty?' • '+t('modified'):''); }

// ---------- chrome: menus, ribbon, palette, toggles ----------
const ACTIONS={
 open:{ic:'open',k:'Ctrl+O',fn:async()=>handleResult(await window.mimar.openDialog())},
 newD:{ic:'newD',k:'Ctrl+N',fn:()=>{resetFind();model=emptyModel();fileName='';dirty=false;selection.clear();draft=[];
   visible=new Set(['0']);currentLayer='0';undoStack=[];redoStack=[];
   rebuildVisible();buildLayers();buildProps();buildSnapIndex();fitView();updateInfo();updateFileName();
   $('dropHint').style.display='none';}},
 sample:{ic:'sample',fn:async()=>{const r=await window.mimar.sample();handleResult(r);}},
 saveDxf:{ic:'save',k:'Ctrl+S',fn:()=>exportDXF()},
 exportPng:{ic:'png',fn:()=>exportPNG()},exportSvg:{ic:'png',fn:()=>exportSVG()},
 exportObj:{ic:'obj',fn:()=>exportOBJ()},exportGlb:{ic:'obj',fn:()=>exportGLB()},
 find:{ic:'zoomIn',k:'Ctrl+F',fn:()=>openFind()},
 undo:{ic:'undo',k:'Ctrl+Z',fn:()=>{if(!undoStack.length)return;redoStack.push(JSON.stringify(model.prims));restorePrims(undoStack.pop());dirty=true;updateFileName();}},
 redo:{ic:'redo',k:'Ctrl+Y',fn:()=>{if(!redoStack.length)return;undoStack.push(JSON.stringify(model.prims));restorePrims(redoStack.pop());dirty=true;updateFileName();}},
 del:{ic:'erase',k:'Del',fn:deleteSelection},
 selAll:{ic:'select',k:'Ctrl+A',fn:()=>{selection=new Set(visPrims.filter(p=>!locked.has(p.layer)));buildProps();requestRender();}},
 selNone:{ic:'select',k:'Esc',fn:()=>{selection.clear();buildProps();requestRender();}},
 fit:{ic:'fit',k:'Z E',fn:()=>fitView(true)},
 zoomW:{ic:'zoomW',fn:()=>setTool('zoomw')},
 zoomIn:{ic:'zoomIn',fn:()=>zoomAt(W/2,H/2,1.35)},
 zoomOut:{ic:'zoomOut',fn:()=>zoomAt(W/2,H/2,1/1.35)},
 zoomP:{ic:'undo',fn:()=>{const v=prevViews.pop();if(v){view=v;requestRender();}}},
 pan:{ic:'pan',k:'P',fn:()=>setTool('pan')},
 select:{ic:'select',k:'V',fn:()=>setTool('select')},
 line:{ic:'line',k:'L',fn:()=>setTool('line')},
 pline:{ic:'pline',k:'PL',fn:()=>setTool('pline')},
 rect:{ic:'rect',k:'REC',fn:()=>setTool('rect')},
 circle:{ic:'circle',k:'C',fn:()=>setTool('circle')},
 arc:{ic:'arc',k:'A',fn:()=>setTool('arc')},
 text:{ic:'text',k:'T',fn:()=>setTool('text')},
 point:{ic:'point',fn:()=>setTool('point')},
 move:{ic:'move',k:'M',fn:()=>setTool('move')},
 copy:{ic:'copy',k:'CO',fn:()=>setTool('copy')},
 rotate:{ic:'rotate',k:'RO',fn:()=>setTool('rotate')},
 mirror:{ic:'mirror',k:'MI',fn:()=>setTool('mirror')},
 offset:{ic:'offset',k:'O',fn:()=>setTool('offset')},
 erase:{ic:'erase',k:'E',fn:()=>setTool('erase')},
 measure:{ic:'measure',k:'DI',fn:()=>setTool('measure')},
 area:{ic:'area',fn:()=>setTool('area')}};
const MENUS=[['file',['open','newD','sample','-','saveDxf','exportPng','exportSvg','exportObj','exportGlb']],
 ['edit',['undo','redo','-','find','-','selAll','selNone','del']],
 ['view',['fit','zoomW','zoomIn','zoomOut','zoomP','pan']],
 ['draw',['line','pline','rect','circle','arc','text','point']],
 ['modify',['move','copy','rotate','mirror','offset','erase']],
 ['tools',['measure','area']]];
const RIBBON=[['fileGroup',['open','newD','sample','saveDxf']],
 ['drawGroup',['line','pline','rect','circle','arc','text','point']],
 ['modGroup',['move','copy','rotate','mirror','offset','erase','undo','redo']],
 ['viewGroup',['fit','zoomW','zoomIn','zoomOut','pan','find']],
 ['measGroup',['measure','area']],
 ['expGroup',['exportPng','exportSvg']]];
const PALETTE=['select','pan','-','line','pline','rect','circle','arc','text','point','-','move','copy','rotate','mirror','offset','erase','-','measure','area'];
function buildChrome(){
  $('appName').textContent=t('app');
  const mb=$('menubar');mb.innerHTML='';
  for(const [mk,items] of MENUS){
    const d=document.createElement('div');d.className='menu';
    const b=document.createElement('button');b.textContent=t(mk);
    const drop=document.createElement('div');drop.className='drop';drop.hidden=true;
    for(const it of items){ if(it==='-'){drop.appendChild(document.createElement('hr'));continue;}
      const ib=document.createElement('button');
      ib.innerHTML=`<span>${t(it)==it&&it==='exportObj'?'OBJ':t(it)==it&&it==='exportGlb'?'GLB':t(it)}</span><span class="k">${ACTIONS[it].k||''}</span>`;
      ib.onclick=()=>{drop.hidden=true;ACTIONS[it].fn();};
      drop.appendChild(ib); }
    b.onclick=e=>{e.stopPropagation();document.querySelectorAll('.menu .drop').forEach(x=>{if(x!==drop)x.hidden=true;});drop.hidden=!drop.hidden;};
    d.appendChild(b);d.appendChild(drop);mb.appendChild(d);
  }
  const rb=$('ribbon');rb.innerHTML='';
  for(const [gk,items] of RIBBON){
    const g=document.createElement('div');g.className='rgroup';
    const tools=document.createElement('div');tools.className='rtools';
    for(const it of items){ const b=document.createElement('button');b.className='rbtn';b.dataset.act=it;
      b.innerHTML=icon(ACTIONS[it].ic)+`<span>${it==='exportObj'?'OBJ':it==='exportGlb'?'GLB':t(it)}</span>`;
      b.title=t(it)+(ACTIONS[it].k?' ('+ACTIONS[it].k+')':'');
      b.onclick=()=>ACTIONS[it].fn();tools.appendChild(b); }
    const lab=document.createElement('div');lab.className='rlabel';lab.textContent=t(gk);
    g.appendChild(tools);g.appendChild(lab);rb.appendChild(g);
  }
  const pal=$('palette');pal.innerHTML='';
  for(const it of PALETTE){ if(it==='-'){const s=document.createElement('div');s.className='psep';pal.appendChild(s);continue;}
    const b=document.createElement('button');b.className='pbtn';b.dataset.act=it;
    b.innerHTML=icon(ACTIONS[it].ic);b.title=t(it)+(ACTIONS[it].k?' ('+ACTIONS[it].k+')':'');
    b.onclick=()=>ACTIONS[it].fn();pal.appendChild(b); }
  document.querySelectorAll('.dtab').forEach(b=>b.textContent=t(b.dataset.tab));
  $('btnAddLayer').textContent=t('addLayer');$('btnAllLayers').textContent=t('all');
  $('btnNoLayers').textContent=t('none');$('btnIsolate').textContent=t('isolate');
  $('layerSearch').placeholder=t('search');
  $('layerHead').innerHTML=`<span></span><span></span><span>${t('layer')}</span><span style="text-align:end">${t('count')}</span><span></span>`;
  $('cmdHint').textContent=t('cmdHint');setPrompt();
  $('dropHint').innerHTML=`<div class="big">🦉</div><div>${t('drop')}</div><div style="font-size:14px">${t('drop2')}</div>`;
  const tg=$('toggles');tg.innerHTML='';
  for(const k of ['grid','snap','ortho','polar']){ const b=document.createElement('button');
    b.className='tgl'+(toggles[k]?' on':'');b.textContent=t(k);b.title=k.toUpperCase()+' (F'+({grid:7,snap:3,ortho:8,polar:10}[k])+')';
    b.onclick=()=>{toggles[k]=!toggles[k];buildChrome();requestRender();};tg.appendChild(b); }
  markTool();
}
document.addEventListener('click',()=>document.querySelectorAll('.menu .drop').forEach(x=>x.hidden=true));
document.querySelectorAll('.dtab').forEach(b=>b.onclick=()=>{
  document.querySelectorAll('.dtab').forEach(x=>x.classList.toggle('active',x===b));
  for(const p of ['layers','props','info','ai'])$('tab-'+p).hidden=p!==b.dataset.tab;});
function markTool(){ document.querySelectorAll('[data-act]').forEach(b=>
  b.classList.toggle('active',b.dataset.act===tool)); }
function setTool(n){ tool=n;draft=[];measurePts=[];$('measureLabel').hidden=true;
  if(n==='offset'){offsetTarget=null;
    if(selection.size===1){const p=[...selection][0];if(p.kind==='line')offsetTarget=p;}}
  const prompts={line:t('pFirst'),pline:t('pFirst'),rect:t('pFirst'),circle:t('pCenter'),arc:t('pFirst'),
    text:t('pText'),point:t('pFirst'),measure:t('pFirst'),area:t('pFirst'),
    move:selection.size?t('pBase'):t('noSel'),copy:selection.size?t('pBase'):t('noSel'),
    rotate:selection.size?t('pBase'):t('noSel'),mirror:selection.size?t('pFirst'):t('noSel'),
    offset:offsetDist==null?t('pOffsetDist'):(offsetTarget?t('pOffsetSide'):t('pOffsetPick'))};
  setPrompt(prompts[n]?t(n==='zoomw'?'zoomW':n)+' — '+prompts[n]:undefined);
  markTool();requestRender(); }

// ---------- layers dock ----------
function buildLayers(){
  const list=$('layerList');list.innerHTML='';if(!model)return;
  const q=($('layerSearch').value||'').toLowerCase();
  for(const L of model.layers){
    if(q&&!L.name.toLowerCase().includes(q))continue;
    const row=document.createElement('div');
    row.className='layer'+(visible.has(L.name)?'':' off')+(L.name===currentLayer?' current':'');
    row.innerHTML=`<button class="ic" data-a="vis" title="👁">${visible.has(L.name)?'👁':'—'}</button>`+
      `<span class="sw" style="background:${safeHexColor(L.color,'#d4af37')}"></span>`+
      `<span class="nm" title="${escHtml(L.name)}">${escHtml(L.name)}</span>`+
      `<span class="ct">${num(L.count)}</span>`+
      `<button class="ic" data-a="lock" style="opacity:${locked.has(L.name)?1:.35}">${locked.has(L.name)?'🔒':'🔓'}</button>`;
    row.onclick=e=>{ const a=e.target.dataset&&e.target.dataset.a;
      if(e.target.classList.contains('sw')){
        const inp=document.createElement('input');inp.type='color';inp.value=L.color;
        inp.oninput=()=>{L.color=inp.value;buildLayers();bumpScene();requestRender();};
        inp.click();return; }
      if(a==='vis'){visible.has(L.name)?visible.delete(L.name):visible.add(L.name);rebuildVisible();}
      else if(a==='lock'){locked.has(L.name)?locked.delete(L.name):locked.add(L.name);}
      else{currentLayer=L.name;if(!visible.has(L.name)){visible.add(L.name);rebuildVisible();}}
      buildLayers();requestRender(); };
    row.ondblclick=()=>{currentLayer=L.name;buildLayers();};
    list.appendChild(row);
  }
  $('currentLayer').textContent=t('current')+': '+currentLayer;
}
$('layerSearch').addEventListener('input',buildLayers);
$('btnAllLayers').onclick=()=>{visible=new Set(model.layers.map(l=>l.name));rebuildVisible();buildLayers();requestRender();};
$('btnNoLayers').onclick=()=>{visible=new Set();rebuildVisible();buildLayers();requestRender();};
$('btnIsolate').onclick=()=>{visible=new Set([currentLayer]);rebuildVisible();buildLayers();requestRender();};
$('btnAddLayer').onclick=()=>{ const name=prompt(t('newLayerName'));if(!name)return;
  if(model.layers.some(l=>l.name===name)){currentLayer=name;}
  else{model.layers.push({name,color:'#d4af37',visible:true,count:0});visible.add(name);currentLayer=name;}
  buildLayers();requestRender(); };

// ---------- properties dock ----------
function primLength(p){ if(!p.pts)return 0;let s=0;const n=p.pts.length/3;
  for(let i=1;i<n;i++)s+=Math.hypot(p.pts[i*3]-p.pts[(i-1)*3],p.pts[i*3+1]-p.pts[(i-1)*3+1]);
  if(p.closed&&n>2)s+=Math.hypot(p.pts[0]-p.pts[(n-1)*3],p.pts[1]-p.pts[(n-1)*3+1]);return s; }
function primArea(p){ if(!p.pts||!p.closed)return 0;let s=0;const n=p.pts.length/3;
  for(let i=0;i<n;i++){const j=(i+1)%n;s+=p.pts[i*3]*p.pts[j*3+1]-p.pts[j*3]*p.pts[i*3+1];}
  return Math.abs(s/2); }
function buildProps(){
  const el=$('propsBody');if(!model){el.textContent='';return;}
  if(!selection.size){el.innerHTML=`<p style="color:var(--muted);line-height:1.7">${t('noSel')}</p>`;return;}
  const sel=[...selection];
  const totLen=sel.reduce((s,p)=>s+primLength(p),0),totArea=sel.reduce((s,p)=>s+primArea(p),0);
  let a=1/0,b=1/0,c=-1/0,d=-1/0;
  for(const p of sel){a=Math.min(a,p.bb[0]);b=Math.min(b,p.bb[1]);c=Math.max(c,p.bb[2]);d=Math.max(d,p.bb[3]);}
  const kinds={};for(const p of sel)kinds[p.kind]=(kinds[p.kind]||0)+1;
  const layerOpts=model.layers.map(L=>`<option value="${escHtml(L.name)}" ${sel.every(p=>p.layer===L.name)?'selected':''}>${escHtml(L.name)}</option>`).join('');
  el.innerHTML=`<table>
   <tr><td>${t('sel')}</td><td><b>${num(sel.length)}</b> — ${Object.entries(kinds).map(([k,v])=>escHtml(k)+'×'+num(v)).join(', ')}</td></tr>
   <tr><td>${t('layer')}</td><td><select id="propLayer">${layerOpts}</select></td></tr>
   <tr><td>${t('color')}</td><td><input type="color" id="propColor" value="${safeHexColor(sel[0].color,'#ffffff')}"></td></tr>
   <tr><td>${t('length')}</td><td dir="ltr">${fmt(totLen)}</td></tr>
   <tr><td>${t('areaL')}</td><td dir="ltr">${fmt(totArea)}</td></tr>
   <tr><td>${t('bbox')}</td><td dir="ltr">${fmt(c-a)} × ${fmt(d-b)}<br>(${fmt(a)}, ${fmt(b)})</td></tr>
   ${sel.length===1&&sel[0].kind==='text'?`<tr><td>${t('text')}</td><td>${escHtml(sel[0].text||'')}</td></tr>`:''}
  </table>`;
  $('propLayer').onchange=e=>{pushUndo();for(const p of sel)p.layer=e.target.value;afterEdit();};
  $('propColor').oninput=e=>{for(const p of sel)p.color=e.target.value;bumpScene();requestRender();};
  $('propColor').onchange=()=>{dirty=true;updateFileName();};
}
function updateInfo(){
  if(!model){$('infoBox').textContent='';return;}
  const un=Object.entries(model.unsupported||{});
  $('infoBox').textContent=`${fileName||t('newD')}\n${num(model.entityCount)} ${t('entities')} · ${num(model.segments)} ${t('segments')} · ${num(model.layers.length)} ${t('layersN')}`+
    (model.insunits!=null?`\n${t('units')}: ${num(model.insunits)}`:'')+
    (un.length?`\n${t('unsupported')}: `+un.map(([k,v])=>`${k}×${num(v)}`).join(', '):'');
}
function updateStatus(){
  if(!model){$('status').textContent=t('ready');return;}
  $('status').textContent=`${num(model.entityCount)} ${t('entities')} · ${num(model.segments)} ${t('segments')} · `+
    `${num(visible.size)}/${num(model.layers.length)} ${t('layersN')} · ${num(selection.size)} ${t('sel')} · ${t('parse')} ${num(model.parseMs)}ms · ${num(lastRenderMs.toFixed(1))}ms`;
}

// ---------- rendering (scene cache + overlays: grid, crosshair, snap, draft) ----------
let lastRenderMs=0,lastDrawn=0;
function resize(){ const r=canvas.getBoundingClientRect();DPR=Math.min(2,window.devicePixelRatio||1);
  W=Math.max(50,r.width);H=Math.max(50,r.height);
  canvas.width=W*DPR;canvas.height=H*DPR;
  for(const [id,w,h] of [['rulerTop',W,22],['rulerSide',22,H]]){
    const c=$(id);c.width=w*DPR;c.height=h*DPR;c.style.width=w+'px';c.style.height=h+'px';}
  bumpScene();requestRender(); }
new ResizeObserver(resize).observe($('canvasWrap'));
let renderQueued=false;
function requestRender(){ if(renderQueued)return;renderQueued=true;
  requestAnimationFrame(()=>{renderQueued=false;render();}); }
function renderScene(c,w,h,v){
  const sx=x=>(x-v.cx)*v.scale+w/2, sy=y=>h/2-(y-v.cy)*v.scale;
  c.fillStyle=theme==='light'?'#f7faf7':'#101812';c.fillRect(0,0,w,h);
  if(!model)return{drawn:0};
  const vx0=v.cx-w/2/v.scale,vx1=v.cx+w/2/v.scale,vy0=v.cy-h/2/v.scale,vy1=v.cy+h/2/v.scale;
  let drawn=0;
  const pathOf=p=>{const path=new Path2D();const n=p.pts.length/3;
    for(let i=0;i<n;i++){const X=sx(p.pts[i*3]),Y=sy(p.pts[i*3+1]);
      i===0?path.moveTo(X,Y):path.lineTo(X,Y);}
    if(p.closed)path.closePath();return path;};
  for(const p of visPrims){
    if(p.kind!=='fill'&&p.kind!=='hatch'&&p.kind!=='mask')continue;
    if(p.bb[2]<vx0||p.bb[0]>vx1||p.bb[3]<vy0||p.bb[1]>vy1)continue;
    c.globalAlpha=p.kind==='hatch'?0.28:0.85;
    c.fillStyle=p.kind==='mask'?(theme==='light'?'#f7faf7':'#101812'):p.color;
    c.fill(pathOf(p));drawn++; }
  c.globalAlpha=1;
  const byColor=new Map();
  for(const p of visPrims){
    if(p.kind!=='line'&&p.kind!=='hatch'&&p.kind!=='fill')continue;
    if(p.bb[2]<vx0||p.bb[0]>vx1||p.bb[3]<vy0||p.bb[1]>vy1)continue;
    const diag=Math.hypot(p.bb[2]-p.bb[0],p.bb[3]-p.bb[1])*v.scale;
    if(diag<(visPrims.length>30000?1.4:0.6)&&p.kind==='line')continue;
    if(!byColor.has(p.color))byColor.set(p.color,new Path2D());
    const path=byColor.get(p.color),n=p.pts.length/3;let lx=1e18,ly=1e18;
    for(let i=0;i<n;i++){const X=sx(p.pts[i*3]),Y=sy(p.pts[i*3+1]);
      if(i>0&&i<n-1&&Math.abs(X-lx)<0.8&&Math.abs(Y-ly)<0.8)continue;
      i===0?path.moveTo(X,Y):path.lineTo(X,Y);lx=X;ly=Y;}
    if(p.closed)path.closePath();drawn++; }
  c.lineWidth=1;c.lineJoin='round';
  for(const [color,path] of byColor){c.strokeStyle=color==='#000000'?'#e9f2ec':color;c.stroke(path);}
  c.fillStyle='#d4af37';
  for(const p of visPrims){ if(p.kind!=='point')continue;
    const X=sx(p.pts[0]),Y=sy(p.pts[1]);if(X<-5||Y<-5||X>w+5||Y>h+5)continue;
    c.fillRect(X-1.5,Y-1.5,3,3);drawn++; }
  c.textBaseline='alphabetic';
  for(const p of visPrims){
    if(p.kind!=='text')continue;
    const px=p.h*v.scale;if(px<5||px>400)continue;
    const X=sx(p.x),Y=sy(p.y);if(X<-300||Y<-60||X>w+60||Y>h+60)continue;
    c.save();c.translate(X,Y);if(p.rot)c.rotate(-p.rot*Math.PI/180);
    c.font=`${px}px "Noto Sans","Noto Sans Arabic",sans-serif`;
    c.fillStyle=p.color==='#000000'?'#e9f2ec':p.color;
    p.text.split('\n').forEach((ln,i)=>c.fillText(ln,0,i*px*1.25));
    c.restore();drawn++; }
  return{drawn};
}
let cacheCanvas=null,cacheView=null,cacheVersion=-1,sceneVersion=0,crispTimer=null,forceCrisp=true;
function bumpScene(){sceneVersion++;forceCrisp=true;}
function scheduleCrisp(){clearTimeout(crispTimer);
  crispTimer=setTimeout(()=>{forceCrisp=true;requestRender();},320);}
function gridStep(){ const target=64/view.scale;const pow=Math.pow(10,Math.floor(Math.log10(target)));
  for(const m of [1,2,5,10])if(pow*m>=target)return pow*m;return pow*10; }
function drawGrid(c){
  if(!toggles.grid)return;
  const step=gridStep();
  const x0=s2wx(0),x1=s2wx(W),y0=s2wy(H),y1=s2wy(0);
  c.lineWidth=1;
  for(let gx=Math.ceil(x0/step)*step;gx<=x1;gx+=step){
    const X=Math.round(w2sx(gx))+0.5,major=Math.abs(gx%(step*5))<step*0.01;
    c.strokeStyle=Math.abs(gx)<step*0.01?'#3f7d5c':major?'#22382a':'#18271e';
    c.beginPath();c.moveTo(X,0);c.lineTo(X,H);c.stroke(); }
  for(let gy=Math.ceil(y0/step)*step;gy<=y1;gy+=step){
    const Y=Math.round(w2sy(gy))+0.5,major=Math.abs(gy%(step*5))<step*0.01;
    c.strokeStyle=Math.abs(gy)<step*0.01?'#3f7d5c':major?'#22382a':'#18271e';
    c.beginPath();c.moveTo(0,Y);c.lineTo(W,Y);c.stroke(); }
}
function drawRulers(){
  const step=gridStep();
  const draw=(id,horiz)=>{ const c=$(id).getContext('2d');
    c.setTransform(DPR,0,0,DPR,0,0);c.fillStyle='#152219';
    c.fillRect(0,0,horiz?W:22,horiz?22:H);
    c.fillStyle='#9db8a9';c.font='9.5px sans-serif';c.strokeStyle='#2a4636';
    const a=horiz?s2wx(0):s2wy(H),b=horiz?s2wx(W):s2wy(0);
    for(let g=Math.ceil(a/step)*step;g<=b;g+=step){
      const p=horiz?w2sx(g):w2sy(g);
      c.beginPath();
      if(horiz){c.moveTo(p,14);c.lineTo(p,22);c.fillText(fmt(g),p+2,11);}
      else{c.moveTo(14,p);c.lineTo(22,p);c.save();c.translate(10,p-2);c.rotate(-Math.PI/2);c.fillText(fmt(g),0,0);c.restore();}
      c.stroke(); }
    // cursor marker
    c.fillStyle='#d4af37';
    if(mouse.in){ if(horiz)c.fillRect(mouse.x-0.5,0,1,22); else c.fillRect(0,mouse.y-0.5,22,1); } };
  draw('rulerTop',true);draw('rulerSide',false);
}
function strokePrim(c,p,color,width,dash){
  if(p.kind==='text'){const X=w2sx(p.x),Y=w2sy(p.y),px=Math.max(9,p.h*view.scale);
    c.strokeStyle=color;c.lineWidth=1;c.strokeRect(X-2,Y-px,px*0.62*(p.text||'').length+4,px+4);return;}
  if(!p.pts)return;
  c.strokeStyle=color;c.lineWidth=width;c.setLineDash(dash||[]);
  c.beginPath();const n=p.pts.length/3;
  for(let i=0;i<n;i++){const X=w2sx(p.pts[i*3]),Y=w2sy(p.pts[i*3+1]);
    i===0?c.moveTo(X,Y):c.lineTo(X,Y);}
  if(p.closed)c.closePath();c.stroke();c.setLineDash([]);
}
function render(){
  const t0=performance.now();
  const ratio=cacheView?view.scale/cacheView.scale:0;
  const offX=cacheView?Math.abs(cacheView.cx-view.cx)*view.scale:1e9;
  const offY=cacheView?Math.abs(cacheView.cy-view.cy)*view.scale:1e9;
  const canBlit=cacheCanvas&&cacheVersion===sceneVersion&&!forceCrisp&&
    ratio>0.45&&ratio<2.2&&offX<W*0.85&&offY<H*0.85;
  ctx.setTransform(1,0,0,1,0,0);
  if(canBlit){
    ctx.fillStyle=theme==='light'?'#f7faf7':'#101812';ctx.fillRect(0,0,canvas.width,canvas.height);
    const dw=cacheCanvas.width*ratio,dh=cacheCanvas.height*ratio;
    const dx=((cacheView.cx-view.cx)*view.scale+W/2)*DPR-dw/2;
    const dy=(H/2-(cacheView.cy-view.cy)*view.scale)*DPR-dh/2;
    ctx.drawImage(cacheCanvas,dx,dy,dw,dh);scheduleCrisp();
  }else{
    if(!cacheCanvas)cacheCanvas=document.createElement('canvas');
    cacheCanvas.width=Math.round(canvas.width*1.8);cacheCanvas.height=Math.round(canvas.height*1.8);
    const r=renderScene(cacheCanvas.getContext('2d'),cacheCanvas.width,cacheCanvas.height,
      {cx:view.cx,cy:view.cy,scale:view.scale*DPR});
    lastDrawn=r.drawn;cacheView={...view};cacheVersion=sceneVersion;forceCrisp=false;
    ctx.drawImage(cacheCanvas,(canvas.width-cacheCanvas.width)/2,(canvas.height-cacheCanvas.height)/2);
  }
  ctx.setTransform(DPR,0,0,DPR,0,0);
  drawGrid(ctx);
  // selection + grips
  for(const p of selection){ strokePrim(ctx,p,'#d4af37',1.8,[5,3]);
    if(p.pts){ctx.fillStyle='#d4af37';const n=p.pts.length/3;
      const idx=n<=12?[...Array(n).keys()]:[0,n-1];
      for(const i of idx)ctx.fillRect(w2sx(p.pts[i*3])-3,w2sy(p.pts[i*3+1])-3,6,6);} }
  drawFindHighlight();
  // draft preview
  if(draft.length&&mouse.in){
    const cur=effectivePoint(mouse.wx,mouse.wy);
    ctx.strokeStyle='#1f9d74';ctx.fillStyle='#1f9d74';ctx.lineWidth=1.6;
    ctx.beginPath();
    draft.forEach((p,i)=>{const X=w2sx(p[0]),Y=w2sy(p[1]);i===0?ctx.moveTo(X,Y):ctx.lineTo(X,Y);});
    if(tool==='circle'&&draft.length===1){
      const r=Math.hypot(cur[0]-draft[0][0],cur[1]-draft[0][1]);
      ctx.beginPath();ctx.arc(w2sx(draft[0][0]),w2sy(draft[0][1]),r*view.scale,0,7);ctx.stroke();
    }else if(tool==='rect'&&draft.length===1){
      ctx.strokeRect(w2sx(draft[0][0]),w2sy(draft[0][1]),
        w2sx(cur[0])-w2sx(draft[0][0]),w2sy(cur[1])-w2sy(draft[0][1]));
    }else if(tool==='arc'&&draft.length===2){
      const [a,b]=draft;const mx=(a[0]+b[0])/2,my=(a[1]+b[1])/2;
      const d=Math.hypot(b[0]-a[0],b[1]-a[1]);
      const hgt=((cur[0]-mx)*(b[1]-a[1])-(cur[1]-my)*(b[0]-a[0]))/Math.max(d,1e-9);
      ctx.quadraticCurveTo(w2sx(mx-(b[1]-a[1])/Math.max(d,1e-9)*hgt*2),
        w2sy(my+(b[0]-a[0])/Math.max(d,1e-9)*hgt*2),w2sx(b[0]),w2sy(b[1]));ctx.stroke();
    }else{ ctx.lineTo(w2sx(cur[0]),w2sy(cur[1]));ctx.stroke(); }
    for(const p of draft){ctx.beginPath();ctx.arc(w2sx(p[0]),w2sy(p[1]),3.5,0,7);ctx.fill();}
    updateDynTip(cur);
  } else $('dynTip').hidden=true;
  if(measurePts.length){
    ctx.strokeStyle='#d4af37';ctx.fillStyle='#d4af37';ctx.lineWidth=1.6;ctx.beginPath();
    measurePts.forEach((p,i)=>{const X=w2sx(p[0]),Y=w2sy(p[1]);i===0?ctx.moveTo(X,Y):ctx.lineTo(X,Y);});
    if(measurePts.length>1)ctx.stroke();
    for(const p of measurePts){ctx.beginPath();ctx.arc(w2sx(p[0]),w2sy(p[1]),4,0,7);ctx.fill();}
  }
  if(tool==='offset'&&offsetTarget&&offsetDist!=null&&mouse.in&&offsetTarget.pts.length<=15000){
    const r=window.MimarGeom.offsetPrim(offsetTarget,offsetDist,[mouse.wx,mouse.wy]);
    if(!r.error)strokePrim(ctx,{kind:'line',pts:r.pts,closed:r.closed},'#37e08b',1.6,[6,4]);
  }
  if(dragState&&dragState.box){
    const {x0,y0,x1,y1}=dragState.box;
    const crossing=x1<x0;
    ctx.fillStyle=crossing?'#1f9d7433':'#2a6fd433';
    ctx.strokeStyle=crossing?'#1f9d74':'#2a6fd4';ctx.lineWidth=1;
    ctx.fillRect(Math.min(x0,x1),Math.min(y0,y1),Math.abs(x1-x0),Math.abs(y1-y0));
    ctx.strokeRect(Math.min(x0,x1),Math.min(y0,y1),Math.abs(x1-x0),Math.abs(y1-y0));
  }
  // snap marker by type
  if(snapPt&&mouse.in){ const X=w2sx(snapPt[0]),Y=w2sy(snapPt[1]);
    ctx.strokeStyle='#37e08b';ctx.lineWidth=2;
    if(snapPt[2]==='mid'){ctx.beginPath();ctx.moveTo(X,Y-7);ctx.lineTo(X+7,Y+6);ctx.lineTo(X-7,Y+6);ctx.closePath();ctx.stroke();}
    else if(snapPt[2]==='center'){ctx.beginPath();ctx.arc(X,Y,7,0,7);ctx.stroke();}
    else ctx.strokeRect(X-6,Y-6,12,12); }
  // crosshair
  if(mouse.in){ ctx.strokeStyle='#5b7a68';ctx.lineWidth=1;
    ctx.beginPath();ctx.moveTo(0,mouse.y+0.5);ctx.lineTo(W,mouse.y+0.5);
    ctx.moveTo(mouse.x+0.5,0);ctx.lineTo(mouse.x+0.5,H);ctx.stroke();
    ctx.strokeStyle='#e9f2ec';ctx.strokeRect(mouse.x-6,mouse.y-6,12,12); }
  drawRulers();
  lastRenderMs=performance.now()-t0;updateStatus();
}
function updateDynTip(cur){
  const el=$('dynTip');if(!draft.length){el.hidden=true;return;}
  const a=draft[draft.length-1];
  const d=Math.hypot(cur[0]-a[0],cur[1]-a[1]);
  const ang=Math.atan2(cur[1]-a[1],cur[0]-a[0])*180/Math.PI;
  el.textContent=`${fmt(d)} · ${num(ang.toFixed(1))}°`;
  el.style.left=(mouse.x+26)+'px';el.style.top=(mouse.y+34)+'px';el.hidden=false;
}
function fitView(push){
  if(!model)return;if(push)prevViews.push({...view});
  const b=model.bounds,bw=Math.max(1e-9,b.maxX-b.minX),bh=Math.max(1e-9,b.maxY-b.minY);
  view.cx=(b.minX+b.maxX)/2;view.cy=(b.minY+b.maxY)/2;
  view.scale=Math.min(W/bw,H/bh)*0.94;requestRender();
}
function zoomAt(px,py,f){ const wx=s2wx(px),wy=s2wy(py);
  view.scale=Math.max(1e-7,Math.min(1e8,view.scale*f));
  view.cx=wx-(px-W/2)/view.scale;view.cy=wy+(py-H/2)/view.scale;requestRender(); }

// ---------- snap: endpoints / midpoints / centers ----------
let snapCells=new Map(),snapCell=1;
function buildSnapIndex(){
  snapCells=new Map();if(!model)return;
  const b=model.bounds;snapCell=Math.max(1e-9,Math.max(b.maxX-b.minX,b.maxY-b.minY)/256);
  const add=(x,y,kind)=>{const k=Math.floor(x/snapCell)+','+Math.floor(y/snapCell);
    if(!snapCells.has(k))snapCells.set(k,[]);snapCells.get(k).push([x,y,kind]);};
  for(const p of model.prims){ if(!p.pts||p.kind==='text')continue;
    const n=p.pts.length/3;if(!n)continue;
    add(p.pts[0],p.pts[1],'end');
    if(n>1)add(p.pts[(n-1)*3],p.pts[(n-1)*3+1],'end');
    if(n===2)add((p.pts[0]+p.pts[3])/2,(p.pts[1]+p.pts[4])/2,'mid');
    if(p.closed&&n>8)add((p.bb[0]+p.bb[2])/2,(p.bb[1]+p.bb[3])/2,'center');
  }
}
function snap(wx,wy){
  if(!toggles.snap)return null;
  const tol=13/view.scale;let best=null,bd=tol;
  const cx=Math.floor(wx/snapCell),cy=Math.floor(wy/snapCell);
  const span=Math.max(1,Math.ceil(tol/snapCell));
  for(let i=cx-span;i<=cx+span;i++)for(let j=cy-span;j<=cy+span;j++){
    const cell=snapCells.get(i+','+j);if(!cell)continue;
    for(const p of cell){const d=Math.hypot(p[0]-wx,p[1]-wy);if(d<bd){bd=d;best=p;}} }
  return best;
}
function effectivePoint(wx,wy){
  const s=snap(wx,wy);snapPt=s;
  let x=s?s[0]:wx,y=s?s[1]:wy;
  if(draft.length&&(toggles.ortho||toggles.polar)&&!s){
    const a=draft[draft.length-1];let ang=Math.atan2(y-a[1],x-a[0]);
    const step=toggles.ortho?Math.PI/2:Math.PI/4;
    const snapped=Math.round(ang/step)*step;
    if(toggles.ortho||Math.abs(snapped-ang)<0.06){
      const d=Math.hypot(x-a[0],y-a[1]);
      x=a[0]+d*Math.cos(snapped);y=a[1]+d*Math.sin(snapped); }
  }
  return[x,y];
}

// ---------- editing operations ----------
function layerColor(name){const L=model.layers.find(l=>l.name===name);return L?L.color:'#ffffff';}
function addPrim(p){ p.bb=primBBox(p);model.prims.push(p);visPrims.push(p); }
function newPrim(kind,pts,closed){ return{kind,pts,closed:!!closed,layer:currentLayer,color:layerColor(currentLayer)}; }
function deleteSelection(){ if(!selection.size)return;pushUndo();
  model.prims=model.prims.filter(p=>!selection.has(p));selection.clear();afterEdit(); }
function transformSelection(fn,copy){
  if(!selection.size)return;pushUndo();
  const targets=copy?[...selection].map(p=>JSON.parse(JSON.stringify(p))):[...selection];
  for(const p of targets){ fn(p);p.bb=primBBox(p); if(copy)model.prims.push(p); }
  if(copy)selection=new Set(targets);
  afterEdit();
}
function translatePrim(p,dx,dy){ if(p.kind==='text'){p.x+=dx;p.y+=dy;return;}
  for(let i=0;i<p.pts.length;i+=3){p.pts[i]+=dx;p.pts[i+1]+=dy;} }
function rotatePrim(p,cx,cy,ang){ const cos=Math.cos(ang),sin=Math.sin(ang);
  const rot=(x,y)=>[cx+(x-cx)*cos-(y-cy)*sin,cy+(x-cx)*sin+(y-cy)*cos];
  if(p.kind==='text'){[p.x,p.y]=rot(p.x,p.y);p.rot=(p.rot||0)+ang*180/Math.PI;return;}
  for(let i=0;i<p.pts.length;i+=3){const[x,y]=rot(p.pts[i],p.pts[i+1]);p.pts[i]=x;p.pts[i+1]=y;} }
function mirrorPrim(p,a,b){ const dx=b[0]-a[0],dy=b[1]-a[1],len2=dx*dx+dy*dy||1;
  const mir=(x,y)=>{const s=((x-a[0])*dx+(y-a[1])*dy)/len2;
    return[2*(a[0]+s*dx)-x,2*(a[1]+s*dy)-y];};
  if(p.kind==='text'){[p.x,p.y]=mir(p.x,p.y);return;}
  for(let i=0;i<p.pts.length;i+=3){const[x,y]=mir(p.pts[i],p.pts[i+1]);p.pts[i]=x;p.pts[i+1]=y;} }
function finishDraft(){
  if(tool==='pline'&&draft.length>=2){pushUndo();
    const pts=[];for(const p of draft)pts.push(p[0],p[1],0);
    addPrim(newPrim('line',pts,false));afterEdit();}
  if(tool==='area'&&draft.length>=3){
    let s=0,per=0;for(let i=0;i<draft.length;i++){const j=(i+1)%draft.length;
      s+=draft[i][0]*draft[j][1]-draft[j][0]*draft[i][1];
      per+=Math.hypot(draft[j][0]-draft[i][0],draft[j][1]-draft[i][1]);}
    toast(`${t('areaL')}: ${fmt(Math.abs(s/2))} · ${t('perim')}: ${fmt(per)}`);}
  draft=[];setPrompt();requestRender();
}
function pickAt(wx,wy){
  const tol=8/view.scale;let best=null,bd=tol;
  for(const p of visPrims){ if(locked.has(p.layer))continue;
    if(wx<p.bb[0]-tol||wx>p.bb[2]+tol||wy<p.bb[1]-tol||wy>p.bb[3]+tol)continue;
    if(p.kind==='text'){const d=Math.hypot(p.x-wx,p.y-wy);if(d<bd+ p.h){best=p;bd=d;}continue;}
    if(!p.pts)continue;const n=p.pts.length/3;
    for(let i=1;i<n;i++){
      const ax=p.pts[(i-1)*3],ay=p.pts[(i-1)*3+1],bx=p.pts[i*3],by=p.pts[i*3+1];
      const dx=bx-ax,dy=by-ay,l2=dx*dx+dy*dy;
      let s=l2?((wx-ax)*dx+(wy-ay)*dy)/l2:0;s=Math.max(0,Math.min(1,s));
      const d=Math.hypot(wx-(ax+s*dx),wy-(ay+s*dy));
      if(d<bd){bd=d;best=p;}
    }
    if(p.closed&&n>2){const ax=p.pts[(n-1)*3],ay=p.pts[(n-1)*3+1],bx=p.pts[0],by=p.pts[1];
      const dx=bx-ax,dy=by-ay,l2=dx*dx+dy*dy;let s=l2?((wx-ax)*dx+(wy-ay)*dy)/l2:0;
      s=Math.max(0,Math.min(1,s));const d=Math.hypot(wx-(ax+s*dx),wy-(ay+s*dy));
      if(d<bd){bd=d;best=p;}}
  }
  return best;
}
function handlePoint(pt,shift){
  const[x,y]=pt;
  switch(tool){
    case 'point': pushUndo();addPrim(newPrim('point',[x,y,0]));afterEdit();return;
    case 'line':
      if(!draft.length){draft=[[x,y]];setPrompt(t('line')+' — '+t('pNext'));}
      else{pushUndo();addPrim(newPrim('line',[draft[0][0],draft[0][1],0,x,y,0]));
        draft=shift?[]:[[x,y]];afterEdit();}
      return;
    case 'pline': case 'area':
      draft.push([x,y]);setPrompt(t(tool)+' — '+t('pNext'));requestRender();return;
    case 'rect':
      if(!draft.length){draft=[[x,y]];setPrompt(t('rect')+' — '+t('pCorner'));}
      else{pushUndo();const[a,b]=[draft[0],[x,y]];
        addPrim(newPrim('line',[a[0],a[1],0,b[0],a[1],0,b[0],b[1],0,a[0],b[1],0],true));
        draft=[];afterEdit();setPrompt();}
      return;
    case 'circle':
      if(!draft.length){draft=[[x,y]];setPrompt(t('circle')+' — '+t('pRadius'));}
      else{const r=Math.hypot(x-draft[0][0],y-draft[0][1]);pushUndo();
        const pts=[];for(let i=0;i<72;i++){const a=i/72*2*Math.PI;
          pts.push(draft[0][0]+r*Math.cos(a),draft[0][1]+r*Math.sin(a),0);}
        addPrim(newPrim('line',pts,true));draft=[];afterEdit();setPrompt();}
      return;
    case 'arc':
      draft.push([x,y]);
      if(draft.length===3){const[a,b,c]=draft;
        // circle through 3 points
        const d=2*(a[0]*(b[1]-c[1])+b[0]*(c[1]-a[1])+c[0]*(a[1]-b[1]));
        if(Math.abs(d)>1e-12){
          const ux=((a[0]**2+a[1]**2)*(b[1]-c[1])+(b[0]**2+b[1]**2)*(c[1]-a[1])+(c[0]**2+c[1]**2)*(a[1]-b[1]))/d;
          const uy=((a[0]**2+a[1]**2)*(c[0]-b[0])+(b[0]**2+b[1]**2)*(a[0]-c[0])+(c[0]**2+c[1]**2)*(b[0]-a[0]))/d;
          const r=Math.hypot(a[0]-ux,a[1]-uy);
          let a0=Math.atan2(a[1]-uy,a[0]-ux),a1=Math.atan2(c[1]-uy,c[0]-ux);
          const am=Math.atan2(b[1]-uy,b[0]-ux);
          const norm=v=>{while(v<0)v+=2*Math.PI;while(v>=2*Math.PI)v-=2*Math.PI;return v;};
          let sweep=norm(a1-a0);
          if(norm(am-a0)>sweep){sweep=sweep-2*Math.PI;}
          pushUndo();const pts=[];const n=48;
          for(let i=0;i<=n;i++){const an=a0+sweep*i/n;pts.push(ux+r*Math.cos(an),uy+r*Math.sin(an),0);}
          addPrim(newPrim('line',pts,false));afterEdit();
        }
        draft=[];setPrompt();
      } else setPrompt(t('arc')+' — '+t('pNext'));
      requestRender();return;
    case 'text': {
      const s=prompt(t('textPrompt'));if(!s)return;
      pushUndo();const h=Math.max((model.bounds.maxY-model.bounds.minY)/60,1e-6);
      addPrim({kind:'text',x,y,h,text:s,rot:0,layer:currentLayer,color:layerColor(currentLayer)});
      afterEdit();return; }
    case 'measure':
      measurePts.push([x,y]);
      if(measurePts.length===2){const[a,b]=measurePts;
        const dd=Math.hypot(b[0]-a[0],b[1]-a[1]);
        const ang=Math.atan2(b[1]-a[1],b[0]-a[0])*180/Math.PI;
        const lab=$('measureLabel');
        lab.textContent=`${t('dist')}: ${fmt(dd)} · ΔX ${fmt(b[0]-a[0])} · ΔY ${fmt(b[1]-a[1])} · ${num(ang.toFixed(1))}°`;
        lab.style.left=(w2sx((a[0]+b[0])/2)+22)+'px';lab.style.top=(w2sy((a[1]+b[1])/2)+22)+'px';
        lab.hidden=false;measurePts=[];
      } else setPrompt(t('measure')+' — '+t('pNext'));
      requestRender();return;
    case 'move': case 'copy':
      if(!selection.size){const p=pickAt(x,y);if(p){selection=new Set([p]);buildProps();}return;}
      if(!draft.length){draft=[[x,y]];setPrompt(t(tool)+' — '+t('pDest'));}
      else{const dx=x-draft[0][0],dy=y-draft[0][1];
        transformSelection(p=>translatePrim(p,dx,dy),tool==='copy');draft=[];setPrompt();}
      requestRender();return;
    case 'rotate':
      if(!selection.size){const p=pickAt(x,y);if(p){selection=new Set([p]);buildProps();}return;}
      if(!draft.length){draft=[[x,y]];setPrompt(t('rotate')+' — '+t('pAngle'));}
      else{const c=draft[0];const ang=Math.atan2(y-c[1],x-c[0]);
        transformSelection(p=>rotatePrim(p,c[0],c[1],ang),false);draft=[];setPrompt();}
      requestRender();return;
    case 'mirror':
      if(!selection.size){const p=pickAt(x,y);if(p){selection=new Set([p]);buildProps();}return;}
      draft.push([x,y]);
      if(draft.length===2){const[a,b]=draft;
        transformSelection(p=>mirrorPrim(p,a,b),shift);draft=[];setPrompt();}
      else setPrompt(t('mirror')+' — '+t('pNext'));
      requestRender();return;
    case 'offset': {
      if(!offsetTarget){
        const p=pickAt(x,y);
        if(!p)return;
        if(p.kind!=='line'){toast(t('offsetFail')+t('offsetUnsupported'));return;}
        offsetTarget=p;selection=new Set([p]);buildProps();
        setPrompt(t('offset')+' — '+(offsetDist==null?t('pOffsetDist'):t('pOffsetSide')));
        requestRender();return;
      }
      if(offsetDist==null){setPrompt(t('offset')+' — '+t('pOffsetDist'));return;}
      const r=window.MimarGeom.offsetPrim(offsetTarget,offsetDist,[x,y]);
      if(r.error){
        toast(t('offsetFail')+(r.error==='unsupported'?t('offsetUnsupported')
          :r.error==='side'?t('offsetSideErr'):t('offsetCollapse')));
        return; // keep target+distance so the user can pick another side
      }
      pushUndo();
      const np={kind:'line',pts:r.pts,closed:r.closed,
        layer:offsetTarget.layer,color:offsetTarget.color};
      addPrim(np);selection=new Set([np]);
      offsetTarget=null; // stay in OFFSET for the next object (CAD pattern)
      afterEdit();setPrompt(t('offset')+' — '+t('pOffsetPick'));
      return; }
    case 'erase': { const p=pickAt(x,y);
      if(p){pushUndo();model.prims=model.prims.filter(q=>q!==p);selection.delete(p);afterEdit();}
      return; }
  }
}

// ---------- pointer interaction ----------
canvas.addEventListener('pointerdown',e=>{
  canvas.setPointerCapture(e.pointerId);
  const wx=s2wx(e.offsetX),wy=s2wy(e.offsetY);
  dragState={x:e.offsetX,y:e.offsetY,moved:false,button:e.button,box:null};
  if(e.button===1||tool==='pan'||spaceDown){dragState.panning=true;return;}
  if(tool==='select'||tool==='zoomw')return;
});
canvas.addEventListener('pointermove',e=>{
  mouse.x=e.offsetX;mouse.y=e.offsetY;mouse.in=true;
  mouse.wx=s2wx(e.offsetX);mouse.wy=s2wy(e.offsetY);
  $('coords').textContent=`X ${fmt(mouse.wx)} · Y ${fmt(mouse.wy)} · ${fmt(view.scale)} px/u`;
  if(draft.length||['line','pline','rect','circle','arc','measure','area','move','copy','rotate','mirror','offset'].includes(tool))
    effectivePoint(mouse.wx,mouse.wy);
  if(dragState){
    const dx=e.offsetX-dragState.x,dy=e.offsetY-dragState.y;
    if(Math.abs(dx)+Math.abs(dy)>4)dragState.moved=true;
    if(dragState.panning&&dragState.moved){
      view.cx-=dx/view.scale;view.cy+=dy/view.scale;
      dragState.x=e.offsetX;dragState.y=e.offsetY;
    }else if((tool==='select'||tool==='zoomw')&&dragState.moved){
      dragState.box={x0:dragState.x,y0:dragState.y,x1:e.offsetX,y1:e.offsetY};
    }
  }
  requestRender();
});
canvas.addEventListener('pointerleave',()=>{mouse.in=false;snapPt=null;requestRender();});
canvas.addEventListener('pointerup',e=>{
  const ds=dragState;dragState=null;
  if(!ds||ds.panning){requestRender();return;}
  const wx=s2wx(e.offsetX),wy=s2wy(e.offsetY);
  if(ds.box){
    const[x0,x1]=[s2wx(ds.box.x0),s2wx(ds.box.x1)],[y0,y1]=[s2wy(ds.box.y0),s2wy(ds.box.y1)];
    const crossing=ds.box.x1<ds.box.x0;
    const[mnx,mxx]=[Math.min(x0,x1),Math.max(x0,x1)],[mny,mxy]=[Math.min(y0,y1),Math.max(y0,y1)];
    if(tool==='zoomw'){prevViews.push({...view});
      view.cx=(mnx+mxx)/2;view.cy=(mny+mxy)/2;
      view.scale=Math.min(W/Math.max(mxx-mnx,1e-9),H/Math.max(mxy-mny,1e-9));
      setTool('select');
    }else{
      if(!e.shiftKey)selection.clear();
      for(const p of visPrims){ if(locked.has(p.layer))continue;
        const inside=p.bb[0]>=mnx&&p.bb[2]<=mxx&&p.bb[1]>=mny&&p.bb[3]<=mxy;
        const touch=p.bb[2]>=mnx&&p.bb[0]<=mxx&&p.bb[3]>=mny&&p.bb[1]<=mxy;
        if(crossing?touch:inside)selection.add(p); }
      buildProps();
    }
    requestRender();return;
  }
  if(ds.moved)return;
  if(tool==='select'){
    const p=pickAt(wx,wy);
    if(!e.shiftKey)selection.clear();
    if(p){selection.has(p)&&e.shiftKey?selection.delete(p):selection.add(p);}
    buildProps();requestRender();return;
  }
  if(tool==='zoomw')return;
  handlePoint(tool==='offset'?[wx,wy]:effectivePoint(wx,wy),e.shiftKey);
  requestRender();
});
canvas.addEventListener('wheel',e=>{e.preventDefault();
  zoomAt(e.offsetX,e.offsetY,e.deltaY<0?1.18:1/1.18);},{passive:false});
canvas.addEventListener('dblclick',()=>{if(tool==='pline'||tool==='area')finishDraft();});

// ---------- command line ----------
const CMD={LINE:'line',L:'line',PLINE:'pline',PL:'pline',RECTANG:'rect',REC:'rect',
 CIRCLE:'circle',C:'circle',ARC:'arc',A:'arc',TEXT:'text',T:'text',POINT:'point',
 MOVE:'move',M:'move',COPY:'copy',CO:'copy',ROTATE:'rotate',RO:'rotate',
 MIRROR:'mirror',MI:'mirror',OFFSET:'offset',O:'offset',ERASE:'erase',E:'erase',DIST:'measure',DI:'measure',
 AREA:'area',PAN:'pan',P:'pan',SELECT:'select',V:'select'};
function runCommand(raw){
  const s=raw.trim();if(!s){if(draft.length)finishDraft();return;}
  const up=s.toUpperCase();
  if(CMD[up]){setTool(CMD[up]);return;}
  { const om=up.match(/^(?:OFFSET|O)\s+([\d.]+)$/);
    if(om){setTool('offset');offsetDist=parseFloat(om[1]);
      setPrompt(t('offset')+' — '+(offsetTarget?t('pOffsetSide'):t('pOffsetPick')));return;} }
  if(up==='ZOOM'||up==='Z'||up==='ZE'||up==='ZOOM E'){fitView(true);return;}
  if(up==='FIND'||up.startsWith('FIND ')){openFind(s.slice(4).trim());return;}
  if(up==='UNDO'||up==='U'){ACTIONS.undo.fn();return;}
  if(up==='REDO'){ACTIONS.redo.fn();return;}
  if(up==='ALL'){ACTIONS.selAll.fn();return;}
  if(up==='CLOSE'&&(tool==='pline')){ // close polyline
    if(draft.length>=3){pushUndo();const pts=[];for(const p of draft)pts.push(p[0],p[1],0);
      addPrim(newPrim('line',pts,true));draft=[];afterEdit();}return;}
  // coordinates: x,y | @dx,dy | @d<angle | plain number = distance along cursor / radius / angle
  let m=s.match(/^@?(-?[\d.]+)\s*,\s*(-?[\d.]+)$/);
  if(m){ let x=parseFloat(m[1]),y=parseFloat(m[2]);
    if(s.startsWith('@')&&draft.length){x+=draft[draft.length-1][0];y+=draft[draft.length-1][1];}
    handlePoint([x,y],false);requestRender();return; }
  m=s.match(/^@([\d.]+)<(-?[\d.]+)$/);
  if(m&&draft.length){const d=parseFloat(m[1]),a=parseFloat(m[2])*Math.PI/180;
    const base=draft[draft.length-1];
    handlePoint([base[0]+d*Math.cos(a),base[1]+d*Math.sin(a)],false);requestRender();return;}
  m=s.match(/^-?[\d.]+$/);
  if(m){ const v=parseFloat(s);
    if(tool==='offset'){ if(v>0){offsetDist=v;
        setPrompt(t('offset')+' — '+(offsetTarget?t('pOffsetSide'):t('pOffsetPick')));}
      else toast(t('offsetFail')+t('pOffsetDist')); requestRender();return; }
    if(tool==='circle'&&draft.length===1){handlePoint([draft[0][0]+v,draft[0][1]],false);}
    else if(tool==='rotate'&&draft.length===1){const c=draft[0];
      transformSelection(p=>rotatePrim(p,c[0],c[1],v*Math.PI/180),false);draft=[];setPrompt();}
    else if(draft.length){const base=draft[draft.length-1];
      const ang=Math.atan2(mouse.wy-base[1],mouse.wx-base[0]);
      handlePoint([base[0]+v*Math.cos(ang),base[1]+v*Math.sin(ang)],false);}
    requestRender();return; }
  toast('? '+s);
}
$('cmdInput').addEventListener('keydown',e=>{
  if(e.key==='Enter'){runCommand(e.target.value);e.target.value='';}
  if(e.key==='Escape'){e.target.value='';draft=[];setTool('select');}
  e.stopPropagation();
});
document.addEventListener('keydown',e=>{
  if(e.target.tagName==='INPUT'||e.target.tagName==='SELECT')return;
  const k=e.key.toLowerCase();
  if(e.code==='Space'){spaceDown=true;e.preventDefault();return;}
  if((e.ctrlKey||e.metaKey)&&k==='o'){e.preventDefault();ACTIONS.open.fn();return;}
  if((e.ctrlKey||e.metaKey)&&k==='s'){e.preventDefault();ACTIONS.saveDxf.fn();return;}
  if((e.ctrlKey||e.metaKey)&&k==='n'){e.preventDefault();ACTIONS.newD.fn();return;}
  if((e.ctrlKey||e.metaKey)&&k==='z'){e.preventDefault();ACTIONS.undo.fn();return;}
  if((e.ctrlKey||e.metaKey)&&k==='y'){e.preventDefault();ACTIONS.redo.fn();return;}
  if((e.ctrlKey||e.metaKey)&&k==='a'){e.preventDefault();ACTIONS.selAll.fn();return;}
  if(e.key==='Delete'||e.key==='Backspace'){deleteSelection();return;}
  if(e.key==='Escape'){draft=[];measurePts=[];selection.clear();buildProps();setTool('select');return;}
  if(e.key==='Enter'){if(draft.length)finishDraft();return;}
  const fkeys={F3:'snap',F7:'grid',F8:'ortho',F10:'polar'};
  if(fkeys[e.key]){e.preventDefault();toggles[fkeys[e.key]]=!toggles[fkeys[e.key]];buildChrome();requestRender();return;}
  const shortcuts={l:'line',c:'circle',a:'arc',t:'text',m:'move',e:'erase',p:'pan',v:'select'};
  if(shortcuts[k]&&!e.ctrlKey&&!e.metaKey&&!e.altKey)setTool(shortcuts[k]);
  if(k==='z')fitView(true);
});
document.addEventListener('keyup',e=>{if(e.code==='Space')spaceDown=false;});

// ---------- open / export ----------
function openText(name,text,viaDwg){
  const t0=performance.now();
  try{model=window.MimarDXF.parseDXF(text);}
  catch(e){toast(e.message==='BINARY_DXF'?t('binaryDxf'):t('readFail')+e.message);return false;}
  model.parseMs=Math.round(performance.now()-t0);
  fileName=name;dirty=false;selection.clear();draft=[];undoStack=[];redoStack=[];
  visible=new Set(model.layers.filter(l=>l.visible).map(l=>l.name));
  currentLayer=(model.layers.find(l=>l.count>0)||model.layers[0]).name;
  rebuildVisible();buildLayers();buildProps();buildSnapIndex();
  $('dropHint').style.display='none';
  updateFileName();fitView();updateInfo();updateStatus();
  resetFind();
  if(viaDwg)toast(t('viaDwg'),3000);
  return true;
}
function handleResult(r){
  if(!r)return;
  if(r.error==='NO_DWG_TOOL')return toast(t('noDwg'),9000);
  if(r.error==='DWG_CONVERT_FAILED')return toast(t('dwgFail')+(r.detail||''));
  if(r.error)return toast(t('readFail')+(r.detail||r.error));
  openText(r.name,r.text,r.viaDwg);
}
window.mimar.onOpenDrawing(handleResult);
window.mimar.onLocale(loc=>{if(langPref==='auto'&&loc&&loc.toLowerCase().startsWith('ar')&&lang!=='ar'){lang='ar';applyLang();}}); // Arabic-first only while following the system language
document.addEventListener('dragover',e=>e.preventDefault());
document.addEventListener('drop',async e=>{e.preventDefault();
  const f=e.dataTransfer.files[0];if(!f)return;
  const droppedPath=(window.mimar.pathForFile&&window.mimar.pathForFile(f))||f.path||'';
  if(window.mimar.readPath&&droppedPath)handleResult(await window.mimar.readPath(droppedPath));
  else openText(f.name,await f.text());});
function baseName(){return(fileName||'mimar-drawing').replace(/\.[^.]+$/,'');}
async function saveOut(name,data,isBinary,directPath){
  const saved=directPath?await window.mimar.saveFileDirect(directPath,data,isBinary)
    :await window.mimar.saveFile(name,data,isBinary);
  if(saved)toast(t('saved')+saved,3000);
  return saved?(isBinary?data.length:data.length):0;
}
async function exportDXF(directPath){
  if(!model)return toast(t('noFile'));
  const s=window.MimarDXF.exportDXF(model,null);
  const n=await saveOut(baseName()+'.dxf',s,false,directPath);
  if(n){dirty=false;updateFileName();}
  return n;
}
async function exportSVG(directPath){
  if(!model)return toast(t('noFile'));
  return saveOut(baseName()+'.svg',window.MimarDXF.exportSVG(model,visible),false,directPath);
}
async function exportPNG(directPath){
  if(!model)return toast(t('noFile'));
  const w=2400,b=model.bounds,bw=b.maxX-b.minX,bh=b.maxY-b.minY;
  const h=Math.max(200,Math.min(2400,Math.round(w*bh/Math.max(bw,1e-9))));
  const off=document.createElement('canvas');off.width=w;off.height=h;
  renderScene(off.getContext('2d'),w,h,
    {cx:(b.minX+b.maxX)/2,cy:(b.minY+b.maxY)/2,scale:Math.min(w/bw,h/bh)*0.96});
  const blob=await new Promise(r=>off.toBlob(r,'image/png'));
  return saveOut(baseName()+'.png',new Uint8Array(await blob.arrayBuffer()),true,directPath);
}
async function exportOBJ(directPath){
  if(!model)return toast(t('noFile'));
  return saveOut(baseName()+'.obj',window.MimarDXF.exportOBJ(model,visible,baseName()),false,directPath);
}
async function exportGLB(directPath){
  if(!model)return toast(t('noFile'));
  return saveOut(baseName()+'.glb',window.MimarDXF.exportGLB(model,visible,baseName()),true,directPath);
}
function providerLabel(p){
  if(p.id==='ollama')return 'Ollama ('+t('provLocal')+')';
  if(p.id==='lmstudio')return 'LM Studio ('+t('provLocal')+')';
  if(p.id==='custom')return t('provCustom');
  if(p.id==='manual')return t('provManual');
  return p.name;
}
function applyLang(){
  refreshFind();
  $('btnTheme').title=t('theme');$('btnTheme').setAttribute('aria-label',t('theme'));
  $('numSel').title=t('numerals');$('numSel').setAttribute('aria-label',t('numerals'));
  $('langSel').title=t('language');$('langSel').setAttribute('aria-label',t('language'));
  if(langSel.options.length)langSel.options[0].textContent=t('langAuto');
  document.documentElement.lang=lang;
  document.documentElement.dir=RTL.has(lang)?'rtl':'ltr';
  buildChrome();buildLayers();buildProps();updateInfo();updateStatus();updateFileName();if($('aiBox')&&$('aiBox').innerHTML)buildAi();
}
const langSel=$('langSel');
langSel.innerHTML=LANGS.map(l=>`<option value="${l[0]}">${l[1]}</option>`).join('');
langSel.value=langPref;
langSel.onchange=()=>{langPref=langSel.value;
  localStorage.setItem('mimar-lang',langPref);
  lang=langPref==='auto'?autoLang():langPref;applyLang();};
const numSel=$('numSel');numSel.value=numerals;
numSel.onchange=()=>{numerals=window.MimarNumerals.resolve(numSel.value);
  localStorage.setItem('mimar-numerals',numerals);applyLang();bumpScene();requestRender();};
$('btnTheme').onclick=()=>{theme=theme==='dark'?'light':'dark';
  document.documentElement.dataset.theme=theme;
  localStorage.setItem('mimar-theme',theme);bumpScene();requestRender();};


// ---------- AI assistant (all routes: cloud API, local, custom, manual) ----------
let aiHistory=[],aiPending=null,aiCfg=null;
const AI_L={
 ar:{provider:'المزوّد',base:'عنوان API',model:'النموذج',key:'مفتاح API',keySet:'المفتاح محفوظ مشفرًا — اتركه فارغًا للإبقاء عليه',keyEnv:'المفتاح من متغير بيئة',save:'حفظ',models:'جلب النماذج',ctx:'إرفاق ملخص المخطط',ask:'اسأل / ارسم… مثال: ارسم مستطيلًا 10×5 عند الأصل ودائرة نصف قطرها 2 في مركزه',send:'إرسال',audit:'تدقيق المخطط',apply:'تطبيق الإجراءات',discard:'تجاهل',copy:'نسخ الموجّه',paste:'لصق الرد',thinking:'يفكر…',applied:'طُبّق',actions:'إجراء مقترح — راجعه ثم طبّق (تراجع متاح)',manual:'الوضع اليدوي: انسخ الموجّه لأي محادثة ذكاء اصطناعي ثم الصق ردها هنا',err:'خطأ: ',savedCfg:'حُفظت إعدادات الذكاء الاصطناعي',noKey:'أدخل مفتاح API أو اختر مزوّدًا محليًا/يدويًا',privacy:'لا يُرسل شيء إلا عند الإرسال، وملخص المخطط فقط إن فعّلته. المفتاح يُحفظ مشفرًا بسلسلة مفاتيح النظام.'},
 en:{provider:'Provider',base:'API base URL',model:'Model',key:'API key',keySet:'Key saved encrypted — leave blank to keep it',keyEnv:'Key from environment variable',save:'Save',models:'Fetch models',ctx:'Attach drawing summary',ask:'Ask / draw… e.g. draw a 10x5 rectangle at origin with a radius-2 circle at its centre',send:'Send',audit:'Audit drawing',apply:'Apply actions',discard:'Discard',copy:'Copy prompt',paste:'Paste reply',thinking:'Thinking…',applied:'Applied',actions:'proposed action(s) — review, then apply (undo available)',manual:'Manual mode: copy the prompt to any AI chat, then paste its reply here',err:'Error: ',savedCfg:'AI settings saved',noKey:'Enter an API key, or choose a local/manual provider',privacy:'Nothing is sent until you press Send, and only the drawing summary if enabled. The key is stored encrypted in the OS keychain.'}};
const at=k=>t('aip'+k[0].toUpperCase()+k.slice(1));
function aiContext(){
  if(!model)return null;
  const texts=model.prims.filter(p=>p.kind==='text').map(p=>p.text);
  return window.MimarAI.contextText({file:fileName,entities:model.entityCount,
    bounds:model.bounds?[model.bounds.minX,model.bounds.minY,model.bounds.maxX,model.bounds.maxY]:null,
    layers:model.layers.map(l=>({name:l.name,count:l.count})),
    selection:selection.size,texts});
}
function aiLog(role,text){
  const log=$('aiLog');if(!log)return;
  const d=document.createElement('div');d.className='ai-msg '+role;d.textContent=text;
  log.appendChild(d);log.scrollTop=log.scrollHeight;
}
function ensureLayer(name,color){
  let L=model.layers.find(l=>l.name===name);
  if(!L){L={name,color:color||'#ffd166',visible:true,count:0};model.layers.push(L);visible.add(name);}
  else if(color)L.color=color;
  return L;
}
function applyAiActions(actions){
  if(!actions||!actions.length)return 0;
  pushUndo();let n=0;
  for(const a of actions){
    const layer=a.layer||currentLayer;
    if(a.type==='layer'){ensureLayer(a.name,a.color);currentLayer=a.name;n++;continue;}
    ensureLayer(layer);
    const mk=(kind,pts,closed)=>({kind,pts,closed:!!closed,layer,color:layerColor(layer)});
    if(a.type==='line')addPrim(mk('line',[a.from[0],a.from[1],0,a.to[0],a.to[1],0]));
    else if(a.type==='rect')addPrim(mk('line',[a.from[0],a.from[1],0,a.to[0],a.from[1],0,a.to[0],a.to[1],0,a.from[0],a.to[1],0],true));
    else if(a.type==='polyline'){const pts=[];for(const p of a.points)pts.push(p[0],p[1],0);addPrim(mk('line',pts,a.closed));}
    else if(a.type==='circle'){const pts=[];for(let i=0;i<72;i++){const t2=i/72*2*Math.PI;pts.push(a.center[0]+a.radius*Math.cos(t2),a.center[1]+a.radius*Math.sin(t2),0);}addPrim(mk('line',pts,true));}
    else if(a.type==='point')addPrim(mk('point',[a.at[0],a.at[1],0]));
    else if(a.type==='text')addPrim({kind:'text',x:a.at[0],y:a.at[1],
      h:a.height||Math.max((model.bounds.maxY-model.bounds.minY)/60,1),text:a.text,rot:0,layer,color:layerColor(layer)});
    else continue;
    n++;
  }
  afterEdit();buildLayers();fitView();return n;
}
function aiShowPending(parsed){
  aiPending=parsed.actions.length?parsed.actions:null;
  const bar=$('aiPending');
  if(bar){bar.hidden=!aiPending;
    if(aiPending)$('aiPendingTxt').textContent=num(aiPending.length)+' '+at('actions');}
}
function aiHandleReply(text){
  const parsed=window.MimarAI.parseActions(text);
  aiLog('assistant',parsed.reply);
  aiHistory.push({role:'assistant',content:text});
  aiShowPending(parsed);
}
async function aiSend(text){
  const q=(text||$('aiInput').value).trim();if(!q)return;
  $('aiInput').value='';aiLog('user',q);
  const msgs=[{role:'system',content:window.MimarAI.systemPrompt(lang)}];
  if($('aiCtx').checked){const c=aiContext();if(c)msgs.push({role:'system',content:c});}
  msgs.push(...aiHistory.slice(-12),{role:'user',content:q});
  aiHistory.push({role:'user',content:q});
  const prov=window.MimarAI.provider($('aiProvider').value);
  if(prov.kind==='manual'){
    const prompt=msgs.map(m=>m.content).join('\n\n');
    try{await navigator.clipboard.writeText(prompt);}catch(e){}
    aiLog('assistant',at('manual'));return;
  }
  aiLog('assistant',at('thinking'));
  try{
    const r=await window.mimar.aiChat(msgs);
    const log=$('aiLog');log.lastChild.remove();
    if(r.manual){aiLog('assistant',at('manual'));return;}
    aiHandleReply(r.text);
  }catch(e){
    const log=$('aiLog');if(log.lastChild)log.lastChild.remove();
    aiLog('assistant',at('err')+(e.message||e));
  }
}
async function buildAi(){
  const box=$('aiBox');if(!box||!window.MimarAI)return;
  if(!aiCfg){try{aiCfg=await window.mimar.aiGetConfig();}catch(e){aiCfg={};}}
  const provs=window.MimarAI.PROVIDERS;
  box.innerHTML=`
   <label class="ai-lab">${at('provider')}</label>
   <select id="aiProvider" class="ai-in">${provs.map(p=>`<option value="${p.id}">${escHtml(providerLabel(p))}</option>`).join('')}</select>
   <label class="ai-lab">${at('base')}</label><input id="aiBase" class="ai-in" dir="ltr">
   <label class="ai-lab">${at('model')}</label>
   <div class="ai-row"><input id="aiModel" class="ai-in" dir="ltr" list="aiModelList"><datalist id="aiModelList"></datalist>
   <button id="aiModels" class="sbtn">${at('models')}</button></div>
   <label class="ai-lab">${at('key')}</label><input id="aiKey" class="ai-in" type="password" dir="ltr" autocomplete="off">
   <div class="ai-note" id="aiKeyNote"></div>
   <div class="ai-row"><button id="aiSave" class="sbtn">${at('save')}</button>
   <label class="ai-check"><input type="checkbox" id="aiCtx" checked> ${at('ctx')}</label></div>
   <div class="ai-note">${at('privacy')}</div>
   <div id="aiLog"></div>
   <div id="aiPending" hidden><span id="aiPendingTxt"></span>
     <button id="aiApply" class="sbtn">${at('apply')}</button>
     <button id="aiDiscard" class="sbtn">${at('discard')}</button></div>
   <textarea id="aiInput" class="ai-in" rows="3" placeholder="${at('ask')}"></textarea>
   <div class="ai-row"><button id="aiSend" class="sbtn">${at('send')}</button>
   <button id="aiAudit" class="sbtn">${at('audit')}</button>
   <button id="aiCopy" class="sbtn">${at('copy')}</button>
   <button id="aiPaste" class="sbtn">${at('paste')}</button></div>`;
  const sel=$('aiProvider');
  sel.value=aiCfg.provider||'openai';
  const fill=()=>{const p=window.MimarAI.provider(sel.value);
    $('aiBase').value=aiCfg.base&&sel.value===aiCfg.provider?aiCfg.base:p.base;
    $('aiModel').value=aiCfg.model&&sel.value===aiCfg.provider?aiCfg.model:p.model;
    $('aiKey').placeholder=p.key?'sk-…':'';$('aiKey').disabled=!p.key&&sel.value!=='custom';
    $('aiKeyNote').textContent=aiCfg.keyFromEnv?at('keyEnv'):aiCfg.hasKey?at('keySet'):'';};
  sel.onchange=fill;fill();
  const save=async()=>{const cfg={provider:sel.value,base:$('aiBase').value.trim(),
      model:$('aiModel').value.trim()};
    const k=$('aiKey').value.trim();if(k)cfg.key=k;
    aiCfg=Object.assign({},aiCfg,cfg,await window.mimar.aiSetConfig(cfg));
    $('aiKey').value='';fill();toast(at('savedCfg'));};
  $('aiSave').onclick=save;
  $('aiModels').onclick=async()=>{await save();
    try{const r=await window.mimar.aiModels();
      const dl=$('aiModelList');dl.textContent='';for(const m of r.models){const o=document.createElement('option');o.value=String(m);dl.appendChild(o);}
      if(r.models.length&&!$('aiModel').value)$('aiModel').value=r.models[0];
      toast(num(r.models.length)+' '+at('model'));
    }catch(e){toast(at('err')+(e.message||e));}};
  $('aiSend').onclick=async()=>{await save();aiSend();};
  $('aiInput').addEventListener('keydown',e=>{
    if(e.key==='Enter'&&(e.ctrlKey||e.metaKey)){e.preventDefault();$('aiSend').click();}});
  $('aiAudit').onclick=async()=>{await save();
    aiSend(t('auditPrompt'));};
  $('aiCopy').onclick=async()=>{
    const msgs=[window.MimarAI.systemPrompt(lang)];
    if($('aiCtx').checked){const c=aiContext();if(c)msgs.push(c);}
    const q=$('aiInput').value.trim();if(q)msgs.push(q);
    try{await navigator.clipboard.writeText(msgs.join('\n\n'));toast(at('copy')+' ✓');}catch(e){toast(at('err')+e.message);}};
  $('aiPaste').onclick=async()=>{
    try{const text=await navigator.clipboard.readText();
      if(text)aiHandleReply(text);}catch(e){toast(at('err')+(e.message||e));}};
  $('aiApply').onclick=()=>{const n=applyAiActions(aiPending||[]);
    aiLog('assistant',at('applied')+': '+num(n));aiShowPending({actions:[]});};
  $('aiDiscard').onclick=()=>aiShowPending({actions:[]});
}

// ---------- find in drawing ----------
var findReady=false,findHits=[],findIndex=-1,findHit=null,findQueued=false;
const FIND_TEXT={
 ar:{title:'بحث في المخطط',placeholder:'ابحث عن غرفة أو نص أو طبقة…',prev:'النتيجة السابقة (Shift+Enter)',next:'النتيجة التالية (Enter)',close:'إغلاق البحث',hidden:'تضمين الطبقات المخفية',none:'لا نتائج',layer:'طبقة',hiddenLayer:'مخفية',results:'نتائج',more:'تُعرض مجموعة من النتائج؛ تنقّل بالأسهم للوصول إلى الباقي.'},
 en:{title:'Find in drawing',placeholder:'Find a room, text or layer…',prev:'Previous result (Shift+Enter)',next:'Next result (Enter)',close:'Close search',hidden:'Include hidden layers',none:'No results',layer:'Layer',hiddenLayer:'hidden',results:'results',more:'Showing some results; use the arrows to reach the others.'}
};
const FIND_KEY={title:'findTitle',placeholder:'findPlaceholder',prev:'findPrev',next:'findNext',close:'findClose',hidden:'findHidden',none:'findNone',layer:'findLayer',hiddenLayer:'findHiddenLayer',results:'findResults',more:'findMore'};
const ft=k=>t(FIND_KEY[k]||k);
IC.find='<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>';
ACTIONS.find.ic='find';

let findLayerCache={},findMeasureCanvas=null,findMeasureCache=new WeakMap();
function measureFindText(p,lines,h){
  const raw=lines.join('\n'),direction=document.documentElement.dir;
  const cached=findMeasureCache.get(p);
  if(cached&&cached.raw===raw&&cached.h===h&&cached.direction===direction)return cached.value;
  if(!findMeasureCanvas)findMeasureCanvas=document.createElement('canvas');
  const c=findMeasureCanvas.getContext('2d');
  c.font=`100px "Noto Sans","Noto Sans Arabic",sans-serif`;
  c.textAlign='left';
  c.direction=direction==='rtl'?'rtl':'ltr';
  let left=Infinity,right=-Infinity;
  for(const ln of lines){
    const m=c.measureText(ln);
    const l=Number.isFinite(m.actualBoundingBoxLeft)?-m.actualBoundingBoxLeft:0;
    const r=Number.isFinite(m.actualBoundingBoxRight)?m.actualBoundingBoxRight:m.width;
    left=Math.min(left,l,0);right=Math.max(right,r,m.width);
  }
  if(!Number.isFinite(left)||!Number.isFinite(right)||right<=left)return null;
  const value=[left*h/100,right*h/100];
  findMeasureCache.set(p,{raw,h,direction,value});
  return value;
}
function openFind(query){
  if(!model){toast(t('noFile'));return;}
  $('findPanel').hidden=false;
  if(typeof query==='string'&&query){
    if($('findInput').value!==query){findIndex=-1;findHit=null;}
    $('findInput').value=query;
  }
  refreshFind();
  $('findInput').focus();$('findInput').select();
}
function closeFind(){
  $('findPanel').hidden=true;findHit=null;findIndex=-1;
  if($('findPanel').contains(document.activeElement))document.activeElement.blur();
  requestRender();
}
function resetFind(){
  if(!findReady)return;
  $('findInput').value='';$('findHidden').checked=false;
  findHits=[];closeFind();
}
function queueFindRefresh(){
  if(!findReady||findQueued)return;
  findQueued=true;
  queueMicrotask(()=>{findQueued=false;if(!$('findPanel').hidden)refreshFind();});
}
function refreshFind(){
  if(!findReady)return;
  const input=$('findInput');
  // Find labels come from each language dictionary (key find).
  input.placeholder=ft('placeholder');input.setAttribute('aria-label',ft('title'));
  $('findPanel').setAttribute('aria-label',ft('title'));
  for(const [id,k] of [['findPrev','prev'],['findNext','next'],['findClose','close']]){
    $(id).title=ft(k);$(id).setAttribute('aria-label',ft(k));
  }
  $('findHiddenLabel').textContent=ft('hidden');
  if($('findPanel').hidden)return;
  const previous=findHit;
  findHits=window.MimarFind.search(model,input.value,visible,$('findHidden').checked);
  findIndex=previous?findHits.findIndex(h=>h.kind===previous.kind&&
    (h.kind==='text'?h.prim===previous.prim:h.layer===previous.layer)):-1;
  findHit=findIndex>=0?findHits[findIndex]:null;
  renderFindResults();requestRender();
}
function renderFindResults(){
  const list=$('findResults');const scroll=list.scrollTop;list.textContent='';
  const q=window.MimarFind.normalize($('findInput').value);
  $('findCount').textContent=!q?'':!findHits.length?ft('none'):
    (findIndex>=0?'\u2066'+num(findIndex+1)+' / '+num(findHits.length)+'\u2069':num(findHits.length));
  $('findPrev').disabled=$('findNext').disabled=!findHits.length;
  const pageSize=100,start=findIndex>=0?Math.floor(findIndex/pageSize)*pageSize:0;
  const end=Math.min(findHits.length,start+pageSize);
  for(let i=start;i<end;i++){
    const h=findHits[i],b=document.createElement('button');
    b.type='button';b.className='find-result'+(i===findIndex?' active':'');
    const label=document.createElement('span');const lb=document.createElement('bdi');lb.textContent=h.label;label.appendChild(lb);
    const sub=document.createElement('small');
    const sb=document.createElement('bdi');sub.appendChild(sb);sb.textContent=(h.kind==='layer'?ft('layer'):String(h.layer||''))+
      (visible.has(h.layer)?'':' · '+ft('hiddenLayer'));
    b.append(label,sub);b.title=h.label;
    if(i===findIndex)b.setAttribute('aria-current','true');
    b.onclick=()=>goToFind(i);
    list.appendChild(b);
  }
  $('findMore').textContent=findHits.length>pageSize?ft('more'):'';
  list.scrollTop=scroll;
  const active=list.querySelector('.active');
  if(active){
    const ar=active.getBoundingClientRect(),lr=list.getBoundingClientRect();
    if(ar.top<lr.top)list.scrollTop-=lr.top-ar.top;
    else if(ar.bottom>lr.bottom)list.scrollTop+=ar.bottom-lr.bottom;
  }
}
function goToFind(i){
  const h=findHits[i];if(!h||!model)return;
  const bounds=window.MimarFind.hitBounds(h,model,measureFindText);
  const panel=$('findPanel'),cr=canvas.getBoundingClientRect(),pr=panel.getBoundingClientRect();
  const panelLeft=pr.left<cr.left+cr.width/2;
  const reserved=panelLeft?Math.max(0,pr.right-cr.left):Math.max(0,cr.right-pr.left);
  const next=window.MimarFind.focusView(bounds,W,H,h,reserved);
  if(!next)return;
  prevViews.push({...view});
  if(!visible.has(h.layer)){
    visible.add(h.layer);visibleChangedByFind();
  }
  if(reserved>0&&W-reserved>=W*0.4)
    next.cx+=(panelLeft?-1:1)*(reserved/2)/next.scale;
  view=next;findIndex=i;findHit=h;
  forceCrisp=true;renderFindResults();requestRender();
}
function visibleChangedByFind(){rebuildVisible();buildLayers();}
function navigateFind(delta){
  if($('findPanel').hidden){openFind();return;}
  refreshFind();
  goToFind(window.MimarFind.step(findIndex,findHits.length,delta));
}
function drawFindHighlight(){
  if(!findReady||!findHit||$('findPanel').hidden||!visible.has(findHit.layer))return;
  let b;
  if(findHit.kind==='layer'){
    if(findLayerCache.hit!==findHit||findLayerCache.version!==sceneVersion)
      findLayerCache={hit:findHit,version:sceneVersion,bounds:window.MimarFind.hitBounds(findHit,model,measureFindText)};
    b=findLayerCache.bounds;
  }else b=window.MimarFind.hitBounds(findHit,model,measureFindText);
  if(!b)return;
  const x=w2sx(b[0]),y=w2sy(b[3]),w=(b[2]-b[0])*view.scale,h=(b[3]-b[1])*view.scale;
  ctx.save();ctx.setLineDash([]);
  ctx.fillStyle=theme==='light'?'#1f9d7422':'#d4af3730';
  ctx.strokeStyle=theme==='light'?'#126b4f':'#f0ce5a';ctx.lineWidth=2;
  ctx.fillRect(x-6,y-6,Math.max(w,1)+12,Math.max(h,1)+12);
  ctx.strokeRect(x-6,y-6,Math.max(w,1)+12,Math.max(h,1)+12);
  if(Math.hypot(w,h)<40){ctx.beginPath();ctx.arc(x+w/2,y+h/2,22,0,Math.PI*2);ctx.stroke();}
  ctx.restore();
}
$('findInput').addEventListener('input',()=>{findHit=null;findIndex=-1;refreshFind();});
$('findHidden').addEventListener('change',()=>refreshFind());
$('findPrev').onclick=()=>navigateFind(-1);
$('findNext').onclick=()=>navigateFind(1);
$('findClose').onclick=closeFind;
$('findPanel').addEventListener('keydown',e=>{
  if(e.isComposing){e.stopPropagation();return;}
  if(e.key==='Escape'){e.preventDefault();closeFind();}
  else if(e.key==='Enter'&&e.target.id==='findInput'){e.preventDefault();navigateFind(e.shiftKey?-1:1);}
  e.stopPropagation();
});
$('findPanel').addEventListener('keyup',e=>{if(e.code==='Space')spaceDown=false;e.stopPropagation();});
document.addEventListener('keydown',e=>{
  const k=String(e.key||'').toLowerCase();
  const isF=k==='f'||(e.code==='KeyF'&&!/^[a-z]$/.test(k));
  if((e.ctrlKey||e.metaKey)&&!e.altKey&&!e.shiftKey&&isF){
    e.preventDefault();e.stopImmediatePropagation();openFind();
  }else if(e.key==='Escape'&&!$('findPanel').hidden){
    e.preventDefault();e.stopImmediatePropagation();closeFind();
  }
},true);
findReady=true;

// ---------- init: new empty drawing so tools work immediately ----------
model=emptyModel();visible=new Set(['0']);
applyLang();buildAi();resize();rebuildVisible();buildLayers();buildProps();buildSnapIndex();
fitView();updateInfo();updateFileName();

// ---------- self-test API ----------
window.__mimarTest={
  state:()=>({file:fileName,entities:model?model.entityCount:0,prims:model?model.prims.length:0,
    segments:model?model.segments:0,layers:model?model.layers.length:0,
    visibleLayers:visible.size,parseMs:model?model.parseMs:null,
    renderMs:+lastRenderMs.toFixed(2),drawn:lastDrawn,scale:view.scale,
    unsupported:model?model.unsupported:{},lang,numerals,dir:document.documentElement.dir,
    tool,selection:selection.size,dirty}),
  openText:(n,txt)=>{openText(n,txt);return window.__mimarTest.state();},
  fit:()=>fitView(),
  drawDemo:()=>{ // exercise editor: line, rect, circle via command/coordinate path
    const before=model.prims.length;
    setTool('line');runCommand('0,0');runCommand('@40,0');
    setTool('rect');runCommand('0,0');runCommand('40,25');
    setTool('circle');runCommand('20,12.5');runCommand('8');
    setTool('select');ACTIONS.selAll.fn();
    const sel=selection.size;ACTIONS.undo.fn();
    return{before,after:model.prims.length,selected:sel,dirty};
  },
  offsetDemo:()=>{ // OFFSET via command+pick path, isolated far from sample
    const before=model.prims.length;
    setTool('rect');runCommand('200,200');runCommand('240,225');
    runCommand('OFFSET 2');
    handlePoint([240,212.5],false); // pick rectangle right edge
    handlePoint([250,212.5],false); // side: outside
    const np=model.prims[model.prims.length-1];
    const bbox=np&&np.bb?np.bb.map(v=>+v.toFixed(6)):null;
    const after=model.prims.length;
    ACTIONS.undo.fn();ACTIONS.undo.fn(); // remove offset + rect, restore sample
    setTool('select');
    return{before,after,restored:model.prims.length,bbox};
  },
  zoomPanMeasure:async()=>{
    const frames=[];
    for(let i=0;i<24;i++){const t0=performance.now();
      zoomAt(W/2,H/2,Math.pow(8,1/24));
      view.cx+=(model.bounds.maxX-model.bounds.minX)*0.004;
      render();frames.push(performance.now()-t0);
      await new Promise(r=>requestAnimationFrame(r));}
    const b=model.bounds;
    measurePts=[[b.minX,b.minY],[b.maxX,b.maxY]];
    const d=Math.hypot(b.maxX-b.minX,b.maxY-b.minY);
    const lab=$('measureLabel');lab.textContent=`${t('dist')}: ${fmt(d)}`;
    lab.style.left=(W/2+22)+'px';lab.style.top=(H/2+22)+'px';lab.hidden=false;render();
    return{avgFrameMs:+(frames.reduce((a,c)=>a+c,0)/frames.length).toFixed(2),
      maxFrameMs:+Math.max(...frames).toFixed(2),measureDiag:+d.toFixed(3),scale:view.scale};
  },
  zoomOutBenchmark:async()=>{
    const frames=[];const scaleBefore=view.scale;
    for(let i=0;i<24;i++){const t0=performance.now();
      zoomAt(W/2,H/2,Math.pow(1/8,1/24));render();
      frames.push(performance.now()-t0);
      await new Promise(r=>requestAnimationFrame(r));}
    return{avgFrameMs:+(frames.reduce((a,c)=>a+c,0)/frames.length).toFixed(2),
      maxFrameMs:+Math.max(...frames).toFixed(2),scaleBefore,scale:view.scale};
  },
  panBenchmark:async(n)=>{
    const frames=[];
    for(let i=0;i<n;i++){const t0=performance.now();
      view.cx+=(model.bounds.maxX-model.bounds.minX)*0.005;
      view.cy+=(model.bounds.maxY-model.bounds.minY)*0.004;
      render();frames.push(performance.now()-t0);
      await new Promise(r=>requestAnimationFrame(r));}
    const sorted=[...frames].sort((a,b)=>a-b);
    return{frames:n,avgMs:+(frames.reduce((a,c)=>a+c,0)/n).toFixed(2),
      p95Ms:+sorted[Math.floor(n*0.95)].toFixed(2),maxMs:+Math.max(...frames).toFixed(2),drawn:lastDrawn};
  },
  toggleFirstLayer:(name)=>{
    const L=model.layers.find(l=>l.name===name)||model.layers.find(l=>l.count>0)||model.layers[0];
    visible.has(L.name)?visible.delete(L.name):visible.add(L.name);
    rebuildVisible();buildLayers();render();
    return{toggled:L.name,visibleLayers:visible.size};
  },
  aiDemo:()=>{const before=model.prims.length;
    const parsed=window.MimarAI.parseActions('```json\n{"reply":"ok","actions":[{"type":"rect","from":[300,300],"to":[310,305],"layer":"AI"},{"type":"circle","center":[305,302.5],"radius":2},{"type":"bogus"}]}\n```');
    const n=applyAiActions(parsed.actions);
    const after=model.prims.length;ACTIONS.undo.fn();
    return{before,after,applied:n,restored:model.prims.length,providers:window.MimarAI.PROVIDERS.length};},
  exportAll:async(dir)=>{
    const sep=dir.includes('\\')?'\\':'/';
    return{pngBytes:await exportPNG(dir+sep+'export.png'),
      objBytes:await exportOBJ(dir+sep+'export.obj'),
      glbBytes:await exportGLB(dir+sep+'export.glb'),
      dxfBytes:await exportDXF(dir+sep+'export.dxf'),
      svgBytes:await exportSVG(dir+sep+'export.svg')};
  }
};

'use strict';
/* Mi'mar Desktop main process — GPL-3.0-or-later. */
const { app, BrowserWindow, dialog, ipcMain, Menu, safeStorage } = require('electron');
const http = require('http');
const https = require('https');
const AI = require('./ai.js');
const { decodeDxfBytes } = require('./dxf.js');
const fs = require('fs');
const path = require('path');
const os = require('os');
const { execFile } = require('child_process');

const SELFTEST = process.env.MIMAR_SELFTEST === '1';
let win = null;

function findDwg2Dxf() {
  if (process.env.MIMAR_DWG2DXF && fs.existsSync(process.env.MIMAR_DWG2DXF)) return process.env.MIMAR_DWG2DXF;
  // Bundled GNU LibreDWG converter shipped with Mi'mar (GPL-3.0-or-later):
  // tools/<platform>-<arch>/dwg2dxf[.exe] beside the app, in dev and packaged.
  const exe = process.platform === 'win32' ? 'dwg2dxf.exe' : 'dwg2dxf';
  const roots = [path.join(__dirname, '..'), process.resourcesPath || '',
    path.join(process.resourcesPath || '', 'app.asar.unpacked')];
  for (const root of roots) {
    if (!root) continue;
    for (const dir of [path.join(root, 'tools', process.platform + '-' + process.arch),
                       path.join(root, 'tools')]) {
      const p = path.join(dir, exe);
      if (fs.existsSync(p)) return p;
    }
  }
  const names = process.platform === 'win32' ? ['dwg2dxf.exe'] : ['dwg2dxf'];
  for (const dir of (process.env.PATH || '').split(path.delimiter)) {
    for (const n of names) { const p = path.join(dir, n); if (fs.existsSync(p)) return p; }
  }
  return null;
}

// DWG -> DXF via GNU LibreDWG's dwg2dxf when available on the system
// (GPL-3.0-or-later, same license family as Mi'mar). Never silent:
// returns a coded error the UI explains when no converter exists.
const MAX_DRAWING_BYTES = 512 * 1024 * 1024; // 512 MiB safety cap

function convertDwg(file) {
  return new Promise((resolve) => {
    const tool = findDwg2Dxf();
    if (!tool) return resolve({ error: 'NO_DWG_TOOL' });
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'mimar-dwg-'));
    const out = path.join(tmpDir, 'out.dxf');
    const resolved = path.resolve(file);
    execFile(tool, ['-o', out, resolved], { timeout: 120000, maxBuffer: 16 * 1024 * 1024 }, (err) => {
      if (err || !fs.existsSync(out)) {
        fs.rm(tmpDir, { recursive: true, force: true }, () => {});
        return resolve({ error: 'DWG_CONVERT_FAILED', detail: String(err && err.message || err) });
      }
      resolve({ dxfPath: out, tmpDir });
    });
  });
}

async function readDrawing(file) {
  if (typeof file !== 'string' || !file) return { error: 'READ_FAILED', detail: 'invalid path' };
  const ext = path.extname(file).toLowerCase();
  if (ext !== '.dxf' && ext !== '.dwg') {
    return { error: 'UNSUPPORTED_TYPE', detail: 'Only .dxf and .dwg files are allowed' };
  }
  const st = fs.statSync(file);
  if (!st.isFile()) return { error: 'READ_FAILED', detail: 'not a regular file' };
  if (st.size > MAX_DRAWING_BYTES) return { error: 'READ_FAILED', detail: 'file exceeds 512 MiB limit' };
  if (ext === '.dwg') {
    const r = await convertDwg(file);
    if (r.error) return r;
    try {
      const text = decodeDxfBytes(fs.readFileSync(r.dxfPath));
      return { name: path.basename(file), text, viaDwg: true };
    } finally {
      fs.rm(r.tmpDir, { recursive: true, force: true }, () => {});
    }
  }
  return { name: path.basename(file), text: decodeDxfBytes(fs.readFileSync(file)) };
}

function createWindow() {
  win = new BrowserWindow({
    width: 1400, height: 900, show: !SELFTEST || process.env.MIMAR_SELFTEST_SHOW === '1',
    backgroundColor: '#0b1410', title: "Mi'mar — مِعمار",
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true }
  });
  Menu.setApplicationMenu(null);
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (e) => e.preventDefault());
  win.loadFile(path.join(__dirname, 'index.html'));
  const fileArg = process.argv.slice(1).find(a => /\.(dxf|dwg)$/i.test(a));
  win.webContents.on('did-finish-load', async () => {
    win.webContents.send('locale', app.getLocale());
    if (fileArg && fs.existsSync(fileArg)) {
      const r = await readDrawing(fileArg).catch(e => ({ error: 'READ_FAILED', detail: String(e.message || e) }));
      win.webContents.send('open-drawing', r);
    }
    if (SELFTEST) runSelfTest().catch(e => { console.error('SELFTEST FAIL', e); app.exit(1); });
  });
}

async function runSelfTest() {
  const outDir = process.env.MIMAR_SELFTEST_OUT || os.tmpdir();
  fs.mkdirSync(outDir, { recursive: true });
  const wc = win.webContents;
  const wait = ms => new Promise(r => setTimeout(r, ms));
  await wait(600);
  const shot = async (name) => {
    const img = await wc.capturePage();
    fs.writeFileSync(path.join(outDir, name), img.toPNG());
  };
  // DWG-only mode: a .dwg file arg with no dwg2dxf on PATH shows the
  // explicit no-tool toast; capture it (07) and quit.
  if (process.env.MIMAR_SELFTEST_DWG_ONLY === '1') {
    await wait(800); await shot('07-dwg-no-tool-en.png');
    console.log('SELFTEST DWG OK');
    app.quit();
    return;
  }
  const metrics = {};
  // 1) sample already opened via file arg (or open explicitly)
  metrics.sample = await wc.executeJavaScript('window.__mimarTest.state()');
  if (metrics.sample.file === 'mimar-sample.dxf') {
    // bundled original sample (community centre): 19 layers, nothing unsupported
    if (metrics.sample.layers !== 19 || metrics.sample.entities < 400 ||
        Object.keys(metrics.sample.unsupported).length !== 0) {
      throw new Error('unexpected bundled sample state: ' + JSON.stringify(metrics.sample));
    }
  }
  await shot('01-sample.png');
  metrics.editor = await wc.executeJavaScript('window.__mimarTest.drawDemo()');
  metrics.offset = await wc.executeJavaScript('window.__mimarTest.offsetDemo()');
  if (metrics.offset.after !== metrics.offset.before + 2 ||
      metrics.offset.restored !== metrics.offset.before ||
      JSON.stringify(metrics.offset.bbox) !== JSON.stringify([198, 198, 242, 227])) {
    throw new Error('OFFSET self-test failed: ' + JSON.stringify(metrics.offset));
  }
  metrics.ai = await wc.executeJavaScript('window.__mimarTest.aiDemo()');
  if (metrics.ai.applied !== 2 || metrics.ai.after !== metrics.ai.before + 2 ||
      metrics.ai.restored !== metrics.ai.before || metrics.ai.providers < 12)
    throw new Error('AI self-test failed: ' + JSON.stringify(metrics.ai));
  await wc.executeJavaScript("document.querySelector('[data-tab=ai]').click()");
  await wait(300); await shot('01c-ai.png');
  await wait(300); await shot('01b-editor.png');
  await wc.executeJavaScript('window.__mimarTest.fit()');
  // 2) zoom in x8 around centre, pan, measure two points
  metrics.zoomPan = await wc.executeJavaScript('window.__mimarTest.zoomPanMeasure()');
  await wait(400); await shot('02-zoom-measure.png');
  // 2b) zoom back out /8; scale must return to ~1/8 of the zoomed scale
  metrics.zoomOut = await wc.executeJavaScript('window.__mimarTest.zoomOutBenchmark()');
  const expectScale = metrics.zoomOut.scaleBefore / 8;
  if (Math.abs(metrics.zoomOut.scale - expectScale) / expectScale > 0.01) {
    throw new Error('zoom-out scale mismatch: ' + JSON.stringify(metrics.zoomOut));
  }
  await wait(300); await shot('02b-zoom-out.png');
  // 3) fit, toggle a layer off/on (A-WALLS in the bundled sample)
  await wc.executeJavaScript('window.__mimarTest.fit()');
  metrics.layers = await wc.executeJavaScript("window.__mimarTest.toggleFirstLayer('A-WALLS')");
  await wait(300); await shot('03-layer-off.png');
  await wc.executeJavaScript("window.__mimarTest.toggleFirstLayer('A-WALLS'); window.__mimarTest.fit()");
  // 4) exports (written by renderer through save IPC test hook)
  metrics.exports = await wc.executeJavaScript(
    `window.__mimarTest.exportAll(${JSON.stringify(outDir)})`);
  if (!metrics.exports.pngBytes || !metrics.exports.objBytes || !metrics.exports.glbBytes || !metrics.exports.dxfBytes || !metrics.exports.svgBytes) {
    throw new Error('empty export: ' + JSON.stringify(metrics.exports));
  }
  // 5) large file
  const large = process.env.MIMAR_SELFTEST_LARGE;
  if (large && fs.existsSync(large)) {
    const t0 = Date.now();
    const r = await readDrawing(large);
    await wc.executeJavaScript(`window.__mimarTest.openText(${JSON.stringify(r.name)}, ${JSON.stringify(r.text)})`);
    metrics.largeOpenMs = Date.now() - t0;
    metrics.large = await wc.executeJavaScript('window.__mimarTest.state()');
    await wait(500); await shot('04-large-fit.png');
    metrics.largePan = await wc.executeJavaScript('window.__mimarTest.panBenchmark(60)');
    await shot('05-large-pan.png');
    metrics.largeZoom = await wc.executeJavaScript('window.__mimarTest.zoomPanMeasure()');
    await wait(300); await shot('06-large-zoom.png');
  }
  metrics.appMetrics = app.getAppMetrics().map(m => ({ type: m.type, cpu: m.cpu.percentCPUUsage, memKB: m.memory.workingSetSize }));
  metrics.totalMemMB = Math.round(metrics.appMetrics.reduce((s, m) => s + m.memKB, 0) / 1024);
  fs.writeFileSync(path.join(outDir, 'metrics.json'), JSON.stringify(metrics, null, 2));
  console.log('SELFTEST OK', JSON.stringify(metrics));
  app.quit();
}

ipcMain.handle('open-dialog', async () => {
  const r = await dialog.showOpenDialog(win, {
    properties: ['openFile'],
    filters: [{ name: 'CAD', extensions: ['dxf', 'dwg'] }, { name: 'All', extensions: ['*'] }]
  });
  if (r.canceled || !r.filePaths.length) return null;
  return readDrawing(r.filePaths[0]).catch(e => ({ error: 'READ_FAILED', detail: String(e.message || e) }));
});
ipcMain.handle('read-path', async (_e, file) =>
  readDrawing(file).catch(e => ({ error: 'READ_FAILED', detail: String(e.message || e) })));
ipcMain.handle('save-file', async (_e, name, data, isBinary) => {
  const r = await dialog.showSaveDialog(win, { defaultPath: name });
  if (r.canceled || !r.filePath) return null;
  fs.writeFileSync(r.filePath, isBinary ? Buffer.from(data) : data);
  return r.filePath;
});
if (SELFTEST) {
  ipcMain.handle('save-file-direct', async (_e, file, data, isBinary) => { // self-test hook only
    fs.writeFileSync(file, isBinary ? Buffer.from(data) : data);
    return file;
  });
}
ipcMain.handle('dwg-tool', async () => findDwg2Dxf());
ipcMain.handle('sample', async () => {
  const candidates = [path.join(__dirname, '..', 'samples', 'mimar-sample.dxf'),
    path.join(process.resourcesPath || '', 'app.asar.unpacked', 'samples', 'mimar-sample.dxf')];
  for (const p of candidates) if (fs.existsSync(p))
    return { name: 'mimar-sample.dxf', text: decodeDxfBytes(fs.readFileSync(p)) };
  return { error: 'READ_FAILED', detail: 'sample not found' };
});


// ---------- AI: every access route, key never in renderer storage ----------
// Config (provider/base/model) in userData/ai.json; the API key is
// encrypted with Electron safeStorage (OS keychain) when available.
// Environment overrides: MIMAR_AI_PROVIDER/BASE_URL/MODEL/API_KEY, or a
// provider key already in the environment (OPENAI_API_KEY etc.).
const ENV_KEYS = { openai:'OPENAI_API_KEY', anthropic:'ANTHROPIC_API_KEY',
  gemini:'GEMINI_API_KEY', deepseek:'DEEPSEEK_API_KEY', groq:'GROQ_API_KEY',
  openrouter:'OPENROUTER_API_KEY', mistral:'MISTRAL_API_KEY', xai:'XAI_API_KEY' };
function aiConfigPath(){ return path.join(app.getPath('userData'), 'ai.json'); }
function readStoredAiConfig(){
  let cfg = {};
  try { cfg = JSON.parse(fs.readFileSync(aiConfigPath(), 'utf8')); } catch(e) {}
  if (cfg.keyEnc && safeStorage.isEncryptionAvailable()) {
    try { cfg.key = safeStorage.decryptString(Buffer.from(cfg.keyEnc, 'base64')); } catch(e) { cfg.key=''; }
  }
  delete cfg.keyEnc;
  return cfg;
}
function readAiConfig(){
  const cfg = readStoredAiConfig();
  if (process.env.MIMAR_AI_PROVIDER) cfg.provider = process.env.MIMAR_AI_PROVIDER;
  if (process.env.MIMAR_AI_BASE_URL) cfg.base = process.env.MIMAR_AI_BASE_URL;
  if (process.env.MIMAR_AI_MODEL) cfg.model = process.env.MIMAR_AI_MODEL;
  if (process.env.MIMAR_AI_API_KEY) cfg.key = process.env.MIMAR_AI_API_KEY;
  else if (!cfg.key && cfg.provider && ENV_KEYS[cfg.provider] && process.env[ENV_KEYS[cfg.provider]])
    cfg.key = process.env[ENV_KEYS[cfg.provider]];
  return cfg;
}
function writeAiConfig(cfg){
  const out = { provider: cfg.provider||'', base: cfg.base||'', model: cfg.model||'',
    temperature: cfg.temperature };
  if (cfg.key) {
    if (safeStorage.isEncryptionAvailable())
      out.keyEnc = safeStorage.encryptString(cfg.key).toString('base64');
    else out.keyEnc = ''; // no keychain: keep key session-only, never plaintext on disk
  }
  fs.mkdirSync(path.dirname(aiConfigPath()), { recursive:true });
  fs.writeFileSync(aiConfigPath(), JSON.stringify(out, null, 2), { mode:0o600 });
}
let sessionKey = ''; // fallback when no OS keychain is available
function httpJson(req, timeoutMs){
  return new Promise((resolve, reject) => {
    let u; try { u = new URL(req.url); } catch(e){ return reject(new Error('BAD_URL')); }
    if (u.protocol !== 'https:' && u.protocol !== 'http:') return reject(new Error('BAD_URL'));
    const body = req.body ? JSON.stringify(req.body) : null;
    const lib = u.protocol === 'https:' ? https : http;
    const r = lib.request(u, { method: req.method || (body ? 'POST' : 'GET'),
      headers: Object.assign({}, req.headers||{},
        body ? { 'content-length': Buffer.byteLength(body) } : {}),
      timeout: timeoutMs || 120000 }, (res) => {
      let data=''; res.setEncoding('utf8');
      res.on('data', c => { data += c; if (data.length > 8*1024*1024) r.destroy(new Error('RESPONSE_TOO_LARGE')); });
      res.on('end', () => {
        let json=null; try { json = JSON.parse(data); } catch(e) {}
        if (res.statusCode < 200 || res.statusCode >= 300)
          return reject(new Error('HTTP_' + res.statusCode + ': ' +
            ((json && json.error && (json.error.message||json.error)) || data.slice(0,300))));
        if (!json) return reject(new Error('BAD_RESPONSE'));
        resolve(json);
      });
    });
    r.on('timeout', () => r.destroy(new Error('TIMEOUT')));
    r.on('error', reject);
    if (body) r.write(body);
    r.end();
  });
}
ipcMain.handle('ai-get-config', async () => {
  const c = readAiConfig();
  return { provider:c.provider||'', base:c.base||'', model:c.model||'',
    temperature:c.temperature, hasKey: !!(c.key||sessionKey),
    keyFromEnv: !!(process.env.MIMAR_AI_API_KEY ||
      (c.provider && ENV_KEYS[c.provider] && process.env[ENV_KEYS[c.provider]])) };
});
ipcMain.handle('ai-set-config', async (_e, cfg) => {
  const cur = readStoredAiConfig();
  const next = Object.assign({}, cur, cfg||{});
  if (cfg && cfg.key) { next.key = cfg.key; sessionKey = cfg.key; }
  if (cfg && cfg.clearKey) { next.key=''; sessionKey=''; }
  writeAiConfig(next);
  const eff = readAiConfig();
  return { ok:true, hasKey: !!(eff.key||sessionKey),
    keyStored: !!(next.key && safeStorage.isEncryptionAvailable()) };
});
ipcMain.handle('ai-chat', async (_e, messages) => {
  const cfg = readAiConfig();
  if (!cfg.key && sessionKey) cfg.key = sessionKey;
  const req = AI.buildRequest(cfg, Array.isArray(messages) ? messages.slice(-40) : []);
  if (req.manual) return { manual:true };
  const json = await httpJson(req);
  return { text: AI.parseResponse(cfg, json) };
});
ipcMain.handle('ai-models', async () => {
  const cfg = readAiConfig();
  if (!cfg.key && sessionKey) cfg.key = sessionKey;
  const req = AI.modelsRequest(cfg);
  if (!req) return { models: [] };
  const json = await httpJson(Object.assign({ method:'GET' }, req), 30000);
  return { models: AI.parseModels(cfg, json).slice(0, 500) };
});

app.whenReady().then(createWindow);
app.on('window-all-closed', () => app.quit());

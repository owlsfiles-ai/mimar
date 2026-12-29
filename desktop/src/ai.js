'use strict';
/* Mi'mar AI core — GPL-3.0-or-later.
   Pure logic (no Electron/DOM) so it is unit-testable in Node and reused
   by the renderer. Every access route a user may already have is a
   first-class preset: cloud API key, local model (Ollama / LM Studio),
   any OpenAI-compatible endpoint, Anthropic, Gemini, an environment
   variable key (handled in main), or manual copy-paste with any chat. */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.MimarAI = api;
})(typeof self !== 'undefined' ? self : this, function () {

  // kind: openai = OpenAI-compatible /chat/completions (covers most
  // providers and local servers), anthropic = /v1/messages,
  // gemini = generateContent, ollama = local /api/chat.
  const PROVIDERS = [
    { id: 'openai',    name: 'OpenAI',                 kind: 'openai',    base: 'https://api.openai.com/v1',                 model: 'gpt-4o-mini',        key: true,  local: false },
    { id: 'anthropic', name: 'Anthropic Claude',       kind: 'anthropic', base: 'https://api.anthropic.com/v1',              model: 'claude-sonnet-4-5',  key: true,  local: false },
    { id: 'gemini',    name: 'Google Gemini',          kind: 'gemini',    base: 'https://generativelanguage.googleapis.com/v1beta', model: 'gemini-2.5-flash', key: true, local: false },
    { id: 'deepseek',  name: 'DeepSeek',               kind: 'openai',    base: 'https://api.deepseek.com/v1',               model: 'deepseek-chat',      key: true,  local: false },
    { id: 'groq',      name: 'Groq',                   kind: 'openai',    base: 'https://api.groq.com/openai/v1',            model: 'llama-3.3-70b-versatile', key: true, local: false },
    { id: 'openrouter',name: 'OpenRouter',             kind: 'openai',    base: 'https://openrouter.ai/api/v1',              model: 'openai/gpt-4o-mini', key: true,  local: false },
    { id: 'mistral',   name: 'Mistral',                kind: 'openai',    base: 'https://api.mistral.ai/v1',                 model: 'mistral-small-latest', key: true, local: false },
    { id: 'xai',       name: 'xAI Grok',               kind: 'openai',    base: 'https://api.x.ai/v1',                       model: 'grok-3-mini',        key: true,  local: false },
    { id: 'ollama',    name: 'Ollama (محلي / local)',  kind: 'ollama',    base: 'http://localhost:11434',                    model: 'llama3.1',           key: false, local: true },
    { id: 'lmstudio',  name: 'LM Studio (محلي / local)', kind: 'openai',  base: 'http://localhost:1234/v1',                  model: 'local-model',        key: false, local: true },
    { id: 'custom',    name: 'مخصص / Custom endpoint', kind: 'openai',    base: '',                                          model: '',                   key: false, local: false },
    { id: 'manual',    name: 'يدوي: نسخ ولصق / Manual copy-paste', kind: 'manual', base: '',                            model: '',                   key: false, local: true }
  ];
  const provider = id => PROVIDERS.find(p => p.id === id) || PROVIDERS[0];

/* Cleartext gate (parity with Android Ai.kt): https for any public
     address; http only for local addresses (Ollama/LM Studio on the
     LAN); never send an API key over http except to loopback. */
  function ipv4Parts(host) {
    const parts = host.split('.');
    if (parts.length !== 4) return null;
    const nums = parts.map(x => (/^\d+$/.test(x) ? Number(x) : NaN));
    return nums.every(n => n >= 0 && n <= 255) ? nums : null;
  }
  function isLoopbackHost(raw) {
    const host = String(raw || '').toLowerCase().replace(/^\[|\]$/g, '').replace(/\.$/, '');
    if (host === 'localhost' || host === '::1' || host === '10.0.2.2') return true;
    const ip = ipv4Parts(host);
    return !!ip && (ip[0] === 127 || ip.every(n => n === 0));
  }
  function isLocalHost(raw) {
    const host = String(raw || '').toLowerCase().replace(/^\[|\]$/g, '').replace(/\.$/, '');
    if (isLoopbackHost(host) || host.endsWith('.local')) return true;
    if (!host.includes('.') && !host.includes(':'))
      return /[a-z]/.test(host) && !host.startsWith('0x');
    if (host.includes(':'))
      return host.startsWith('fc') || host.startsWith('fd') || /^fe[89ab]/.test(host);
    const ip = ipv4Parts(host);
    return !!ip && (ip[0] === 10 || (ip[0] === 172 && ip[1] >= 16 && ip[1] <= 31) ||
      (ip[0] === 192 && ip[1] === 168) || (ip[0] === 169 && ip[1] === 254));
  }
  /* null when allowed, else an error code shown to the user. */
  function checkBaseUrl(base, hasKey) {
    let u; try { u = new URL(String(base || '').trim()); } catch (e) { return 'BAD_BASE_URL: ' + base; }
    if (u.protocol === 'https:') return null;
    if (u.protocol !== 'http:') return 'BAD_BASE_URL: ' + base;
    if (!isLocalHost(u.hostname))
      return 'CLEARTEXT_BLOCKED: http is allowed only for local addresses; use https for ' + u.hostname;
    if (hasKey && !isLoopbackHost(u.hostname))
      return 'KEY_OVER_CLEARTEXT: refusing to send the API key over http to ' + u.hostname + '; use https';
    return null;
  }

  const trimSlash = s => String(s || '').replace(/\/+$/, '');

  /* Build one chat request. cfg: {provider, base, model, key, temperature}
     messages: [{role:'system'|'user'|'assistant', content}] */
  function buildRequest(cfg, messages) {
    const p = provider(cfg.provider);
    const base = trimSlash(cfg.base || p.base);
    const model = cfg.model || p.model;
    const key = cfg.key || '';
    const temp = typeof cfg.temperature === 'number' ? cfg.temperature : 0.2;
    if (p.kind === 'manual') return { manual: true };
    if (!base) throw new Error('NO_BASE_URL');
    if (!model) throw new Error('NO_MODEL');
    const blocked = checkBaseUrl(base, !!key && p.kind !== 'ollama');
    if (blocked) throw new Error(blocked);
    if (p.kind === 'anthropic') {
      const sys = messages.filter(m => m.role === 'system').map(m => m.content).join('\n\n');
      return {
        url: base + '/messages', method: 'POST',
        headers: { 'content-type': 'application/json', 'x-api-key': key, 'anthropic-version': '2023-06-01' },
        body: { model, max_tokens: 4096, temperature: temp, system: sys || undefined,
          messages: messages.filter(m => m.role !== 'system').map(m => ({ role: m.role, content: m.content })) }
      };
    }
    if (p.kind === 'gemini') {
      const sys = messages.filter(m => m.role === 'system').map(m => m.content).join('\n\n');
      return {
        url: base + '/models/' + encodeURIComponent(model) + ':generateContent',
        method: 'POST',
        headers: { 'content-type': 'application/json', 'x-goog-api-key': key },
        body: {
          systemInstruction: sys ? { parts: [{ text: sys }] } : undefined,
          contents: messages.filter(m => m.role !== 'system').map(m => ({
            role: m.role === 'assistant' ? 'model' : 'user', parts: [{ text: m.content }] })),
          generationConfig: { temperature: temp, maxOutputTokens: 4096 }
        }
      };
    }
    if (p.kind === 'ollama') {
      return {
        url: base + '/api/chat', method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: { model, stream: false, options: { temperature: temp },
          messages: messages.map(m => ({ role: m.role, content: m.content })) }
      };
    }
    // OpenAI-compatible (OpenAI, DeepSeek, Groq, OpenRouter, Mistral,
    // xAI, LM Studio, vLLM, llama.cpp server, any custom gateway…)
    const headers = { 'content-type': 'application/json' };
    if (key) headers.authorization = 'Bearer ' + key;
    return {
      url: base + '/chat/completions', method: 'POST', headers,
      body: { model, temperature: temp, max_tokens: 4096,
        messages: messages.map(m => ({ role: m.role, content: m.content })) }
    };
  }

  function parseResponse(cfg, json) {
    const p = provider(cfg.provider);
    if (!json || typeof json !== 'object') throw new Error('BAD_RESPONSE');
    if (json.error) {
      const e = json.error;
      throw new Error('API_ERROR: ' + (typeof e === 'string' ? e : (e.message || JSON.stringify(e).slice(0, 300))));
    }
    let text = '';
    if (p.kind === 'anthropic') {
      text = (json.content || []).filter(c => c.type === 'text').map(c => c.text).join('');
    } else if (p.kind === 'gemini') {
      const c = (json.candidates || [])[0];
      text = c && c.content ? (c.content.parts || []).map(x => x.text || '').join('') : '';
    } else if (p.kind === 'ollama') {
      text = json.message ? (json.message.content || '') : '';
    } else {
      const c = (json.choices || [])[0];
      text = c && c.message ? (c.message.content || '') : '';
    }
    if (!text) throw new Error('EMPTY_RESPONSE');
    return text;
  }

  /* Model listing where the API supports it (never for manual). */
  function modelsRequest(cfg) {
    const p = provider(cfg.provider);
    const base = trimSlash(cfg.base || p.base);
    if (!base || p.kind === 'manual') return null;
    if (checkBaseUrl(base, !!cfg.key && p.kind !== 'ollama')) return null;
    if (p.kind === 'ollama') return { url: base + '/api/tags', headers: {} };
    if (p.kind === 'gemini') return { url: base + '/models', headers: { 'x-goog-api-key': cfg.key || '' } };
    if (p.kind === 'anthropic') return { url: base + '/models', headers: { 'x-api-key': cfg.key || '', 'anthropic-version': '2023-06-01' } };
    const headers = {};
    if (cfg.key) headers.authorization = 'Bearer ' + cfg.key;
    return { url: base + '/models', headers };
  }
  function parseModels(cfg, json) {
    const p = provider(cfg.provider);
    if (!json) return [];
    if (p.kind === 'ollama') return (json.models || []).map(m => m.name).filter(Boolean);
    if (p.kind === 'gemini') return (json.models || []).map(m => String(m.name || '').replace(/^models\//, '')).filter(Boolean);
    return (json.data || []).map(m => m.id).filter(Boolean);
  }

  /* ---- CAD actions the model may propose (whitelist, validated) ---- */
  const ACTION_TYPES = ['line', 'polyline', 'rect', 'circle', 'point', 'text', 'layer'];
  const MAX_ACTIONS = 200, MAX_COORD = 1e9;
  const num = v => (typeof v === 'number' && isFinite(v) && Math.abs(v) <= MAX_COORD) ? v : null;
  const pt = v => (Array.isArray(v) && v.length >= 2 && num(v[0]) !== null && num(v[1]) !== null)
    ? [v[0], v[1]] : null;
  const str = (v, max) => typeof v === 'string' ? v.slice(0, max || 200) : null;

  function validateAction(a) {
    if (!a || typeof a !== 'object' || !ACTION_TYPES.includes(a.type)) return null;
    const layer = str(a.layer, 64) || undefined;
    switch (a.type) {
      case 'line': { const f = pt(a.from), t = pt(a.to);
        return f && t ? { type: 'line', from: f, to: t, layer } : null; }
      case 'polyline': {
        if (!Array.isArray(a.points)) return null;
        const pts = a.points.map(pt);
        if (pts.length < 2 || pts.length > 2000 || pts.includes(null)) return null;
        return { type: 'polyline', points: pts, closed: !!a.closed, layer }; }
      case 'rect': { const f = pt(a.from), t = pt(a.to);
        return f && t ? { type: 'rect', from: f, to: t, layer } : null; }
      case 'circle': { const c = pt(a.center), r = num(a.radius);
        return c && r !== null && r > 0 ? { type: 'circle', center: c, radius: r, layer } : null; }
      case 'point': { const at = pt(a.at);
        return at ? { type: 'point', at, layer } : null; }
      case 'text': { const at = pt(a.at), s = str(a.text, 500), h = num(a.height);
        return at && s ? { type: 'text', at, text: s, height: h && h > 0 ? h : undefined, layer } : null; }
      case 'layer': { const name = str(a.name, 64);
        return name ? { type: 'layer', name, color: /^#[0-9a-fA-F]{6}$/.test(a.color || '') ? a.color : undefined } : null; }
    }
    return null;
  }

  /* Extract {reply, actions} from model text: fenced JSON, bare JSON,
     or plain prose (reply only, no actions). Invalid actions drop. */
  function parseActions(text) {
    const raw = String(text || '');
    const candidates = [];
    const fence = raw.match(/```(?:json)?\s*([\s\S]*?)```/);
    if (fence) candidates.push(fence[1]);
    const brace = raw.indexOf('{'), last = raw.lastIndexOf('}');
    if (brace >= 0 && last > brace) candidates.push(raw.slice(brace, last + 1));
    for (const c of candidates) {
      try {
        const obj = JSON.parse(c);
        if (obj && typeof obj === 'object') {
          const actions = (Array.isArray(obj.actions) ? obj.actions : [])
            .slice(0, MAX_ACTIONS).map(validateAction).filter(Boolean);
          const reply = typeof obj.reply === 'string' && obj.reply.trim()
            ? obj.reply : raw.replace(/```[\s\S]*?```/, '').trim();
          return { reply: reply || raw.trim(), actions };
        }
      } catch (e) { /* try next candidate */ }
    }
    return { reply: raw.trim(), actions: [] };
  }

  function systemPrompt(lang) {
    const ar = lang === 'ar';
    return [
      ar ? 'أنت مساعد داخل مِعمار، برنامج CAD لفتح وتحرير DWG/DXF. أجب بلغة المستخدم.'
         : "You are the assistant inside Mi'mar, a DWG/DXF CAD viewer/editor. Answer in the user's language.",
      'When the user asks you to draw or modify geometry, reply with ONE JSON object only:',
      '{"reply":"<short explanation>","actions":[ ... ]}',
      'Action types (drawing units, absolute coordinates):',
      '{"type":"line","from":[x,y],"to":[x,y],"layer":"NAME"}',
      '{"type":"polyline","points":[[x,y],...],"closed":true,"layer":"NAME"}',
      '{"type":"rect","from":[x,y],"to":[x,y],"layer":"NAME"}',
      '{"type":"circle","center":[x,y],"radius":r,"layer":"NAME"}',
      '{"type":"point","at":[x,y],"layer":"NAME"}',
      '{"type":"text","at":[x,y],"text":"...","height":h,"layer":"NAME"}',
      '{"type":"layer","name":"NAME","color":"#rrggbb"}',
      'For questions/analysis with no drawing change, reply in plain text (no JSON).',
      'Never invent measurements of the existing drawing beyond the context given.',
      'The user reviews and confirms actions before anything is applied.'
    ].join('\n');
  }

  /* Compact drawing summary sent as context (only when user enables it).
     s: {file, entities, layers:[{name,count}], bounds, texts:[], selection} */
  function contextText(s) {
    if (!s) return '';
    const lines = ['[Drawing context]'];
    if (s.file) lines.push('File: ' + s.file);
    if (s.entities != null) lines.push('Entities: ' + s.entities);
    if (s.bounds) lines.push('Bounds: min(' + s.bounds[0] + ',' + s.bounds[1] +
      ') max(' + s.bounds[2] + ',' + s.bounds[3] + ')');
    if (s.layers && s.layers.length)
      lines.push('Layers: ' + s.layers.slice(0, 60).map(l => l.name + ' (' + l.count + ')').join(', '));
    if (s.selection) lines.push('Selected entities: ' + s.selection);
    if (s.texts && s.texts.length)
      lines.push('Texts in drawing: ' + s.texts.slice(0, 40).join(' | '));
    return lines.join('\n');
  }

  return { PROVIDERS, provider, buildRequest, parseResponse,
    modelsRequest, parseModels, checkBaseUrl, isLocalHost, validateAction, parseActions,
    systemPrompt, contextText, ACTION_TYPES, MAX_ACTIONS };
});

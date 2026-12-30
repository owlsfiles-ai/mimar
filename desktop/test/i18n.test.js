'use strict';
// Locale key parity for the desktop dictionaries.
// ar/en live in app.js; the other 18 languages live in i18n20.js and are
// merged over English at runtime, so every language must define every key
// itself rather than silently falling back to English.
const fs = require('fs');
const path = require('path');
const assert = require('assert');

function extractObject(src, marker) {
  const start = src.indexOf(marker);
  assert(start >= 0, 'missing ' + marker);
  let i = src.indexOf('{', start);
  let depth = 0;
  for (let j = i; j < src.length; j++) {
    const c = src[j];
    if (c === '{') depth++;
    else if (c === '}') {
      depth--;
      if (depth === 0) return eval('(' + src.slice(i, j + 1) + ')');
    } else if (c === "'" || c === '"') {
      const q = c;
      j++;
      while (j < src.length && src[j] !== q) {
        if (src[j] === '\\') j++;
        j++;
      }
    }
  }
  throw new Error('unterminated ' + marker);
}

const app = fs.readFileSync(path.join(__dirname, '..', 'src', 'app.js'), 'utf8');
const I18N = extractObject(app, 'const I18N=');
const w = {};
new Function('window', fs.readFileSync(path.join(__dirname, '..', 'src', 'i18n20.js'), 'utf8'))(w);
const extra = w.MIMAR_I18N20;

const expected = ['ar','en','fr','de','es','ur','id','fa','ps','tr','pt','zh-CN','zh-TW','ja','ko','fil','bn','ru','sw','hi'];
const dicts = { ar: I18N.ar, en: I18N.en };
for (const lang of Object.keys(extra)) dicts[lang] = extra[lang];
assert.deepStrictEqual(Object.keys(dicts).sort(), expected.slice().sort(), 'desktop languages');

const ref = Object.keys(I18N.en).sort();
assert(ref.length >= 140, 'English dictionary should include panel strings, got ' + ref.length);
const placeholders = s => (String(s).match(/%\d+\$[sd]|%\d+/g) || []).sort().join(',');

for (const lang of expected) {
  const d = dicts[lang];
  assert(d && typeof d === 'object', 'missing dictionary ' + lang);
  const keys = Object.keys(d).sort();
  assert.deepStrictEqual(keys, ref, lang + ' keys differ from English');
  for (const k of ref) {
    assert(typeof d[k] === 'string' && d[k].trim(), lang + ' empty ' + k);
    assert.strictEqual(placeholders(d[k]), placeholders(I18N.en[k]), lang + ' placeholders ' + k);
  }
}

// Panels must read the dictionaries, not Arabic/English-only tables.
assert(!/const at=k=>\(AI_L/.test(app), 'AI labels still use the ar/en-only table');
assert(!/lang==='ar'\?FIND_TEXT/.test(app), 'find labels still use the ar/en-only table');
assert(app.includes("t('auditPrompt')"), 'audit prompt is localized');
assert(app.includes('providerLabel'), 'provider names are localized');
assert(/dir=RTL\.has\(lang\)\?'rtl':'ltr'/.test(app), 'RTL direction follows the language');
assert(app.includes("const RTL=new Set(['ar','ur','fa','ps'])"), 'Arabic and other RTL languages stay RTL');
assert(/let langPref=localStorage\.getItem\('mimar-lang'\)\|\|'auto'/.test(app), 'language defaults to auto');
assert(app.includes('function autoLang()'), 'auto language follows the system');

const html = fs.readFileSync(path.join(__dirname, '..', 'src', 'index.html'), 'utf8');
assert(html.includes('id="langSel"'), 'desktop language selector exists');

console.log('Desktop locale parity OK:', expected.length, 'languages ×', ref.length, 'keys');

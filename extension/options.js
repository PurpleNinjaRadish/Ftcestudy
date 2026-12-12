const $ = s => document.querySelector(s);
const SITES = { instagram: 'Instagram', x: 'X (Twitter)', shorts: 'YouTube Shorts', tiktok: 'TikTok', facebook: 'Facebook', reddit: 'Reddit' };
const DEF = { mode: 'passive', minMin: 5, maxMin: 10, perMin: 1, perMax: 3, maxDebt: 15, snoozeMin: 30, sites: { instagram: true, x: true, shorts: true, tiktok: true, facebook: false, reddit: false }, pin: '' };
let S, unlocked = false;

async function hashPin(p) {
  const b = await crypto.subtle.digest('SHA-256', new TextEncoder().encode('dss:' + p));
  return [...new Uint8Array(b)].map(x => x.toString(16).padStart(2, '0')).join('');
}
const clamp = (v, a, b, d) => { v = Math.round(+v); return Number.isFinite(v) ? Math.min(b, Math.max(a, v)) : d; };

async function init() {
  const o = await chrome.storage.local.get(['settings']);
  S = { ...DEF, ...(o.settings || {}), sites: { ...DEF.sites, ...((o.settings || {}).sites || {}) } };
  unlocked = !S.pin;
  $('#pinGate').hidden = unlocked;
  $('#form').hidden = !unlocked;
  if (unlocked) fill();
}
function fill() {
  document.querySelectorAll('[name=mode]').forEach(r => r.checked = r.value === S.mode);
  ['minMin', 'maxMin', 'perMin', 'perMax', 'snoozeMin', 'maxDebt'].forEach(k => $('#' + k).value = S[k]);
  $('#sites').innerHTML = Object.entries(SITES).map(([k, n]) => `<label><input type="checkbox" data-site="${k}" ${S.sites[k] ? 'checked' : ''}> ${n}</label>`).join('');
  $('#pin').value = '';
  $('#pin').placeholder = S.pin ? 'PIN is set. Type a new one to change it' : 'New PIN (blank = none)';
  deckInfo(); stats();
}
async function deckInfo() {
  const { deck = [] } = await chrome.storage.local.get('deck');
  $('#deckInfo').textContent = `${deck.length} questions loaded.`;
}
function stats() {
  chrome.runtime.sendMessage({ t: 'status' }, st => {
    $('#stats').textContent = `${st.points} points · ${st.correct} of ${st.answered} right · ${st.debt} owed now · next break in about ${Math.max(1, Math.round(st.nextIn / 60))} min of scrolling.`;
  });
}

$('#unlock').onclick = async () => {
  if (await hashPin($('#pinTry').value) === S.pin) { unlocked = true; $('#pinGate').hidden = true; $('#form').hidden = false; fill(); }
  else $('#pinMsg').textContent = 'Wrong PIN.';
};
$('#save').onclick = async () => {
  if (!unlocked) return;
  S.mode = document.querySelector('[name=mode]:checked')?.value || 'passive';
  S.minMin = clamp($('#minMin').value, 1, 60, 5); S.maxMin = Math.max(S.minMin, clamp($('#maxMin').value, 1, 60, 10));
  S.perMin = clamp($('#perMin').value, 1, 5, 1); S.perMax = Math.max(S.perMin, clamp($('#perMax').value, 1, 5, 3));
  S.snoozeMin = clamp($('#snoozeMin').value, 5, 120, 30); S.maxDebt = clamp($('#maxDebt').value, 3, 50, 15);
  document.querySelectorAll('[data-site]').forEach(c => S.sites[c.dataset.site] = c.checked);
  const np = $('#pin').value.trim();
  if (np) S.pin = await hashPin(np);
  await chrome.storage.local.set({ settings: S });
  $('#saveMsg').textContent = 'Saved.'; setTimeout(() => $('#saveMsg').textContent = '', 2000);
  fill();
};

function parseCSV(t) {
  const rows = []; let row = [], f = '', q = false;
  for (let i = 0; i < t.length; i++) {
    const c = t[i];
    if (q) { if (c === '"') { if (t[i + 1] === '"') { f += '"'; i++; } else q = false; } else f += c; }
    else if (c === '"') q = true; else if (c === ',') { row.push(f); f = ''; }
    else if (c === '\n') { row.push(f); rows.push(row); row = []; f = ''; } else if (c !== '\r') f += c;
  }
  if (f || row.length) { row.push(f); rows.push(row); }
  const h = (rows.shift() || []).map(x => x.trim().toLowerCase()), ix = k => h.indexOf(k);
  if (ix('question') < 0) throw new Error('CSV needs a "question" column');
  return rows.filter(r => (r[ix('question')] || '').trim()).map((r, n) => ({
    id: 'csv' + n + '-' + (r[ix('question')] || '').length,
    q: r[ix('question')].trim(),
    choices: ['a', 'b', 'c', 'd'].map(k => (r[ix(k)] || '').trim()).filter(Boolean),
    answer: Math.max(0, 'ABCD'.indexOf(((r[ix('answer')] || 'A').trim().toUpperCase())[0])),
    explanation: ix('explanation') >= 0 ? (r[ix('explanation')] || '') : '',
    subtest: ix('subtest') >= 0 ? (r[ix('subtest')] || '') : ''
  }));
}
function normalize(j) {
  const arr = Array.isArray(j) ? j : j && j.questions;
  if (!Array.isArray(arr)) throw new Error('No questions found');
  const out = arr.map((x, n) => ({
    id: String(x.id || 'imp' + n),
    q: String(x.q || x.question || ''),
    choices: (x.choices || []).map(String),
    answer: +(x.answer ?? x.ans ?? 0),
    explanation: String(x.explanation || x.exp || ''),
    subtest: String(x.subtest || x.sub || '')
  })).filter(x => x.q && x.choices.length >= 2 && x.answer >= 0 && x.answer < x.choices.length);
  if (!out.length) throw new Error('No usable questions');
  return out;
}
async function saveDeck(qs) {
  await chrome.storage.local.set({ deck: qs, missed: [] });
  $('#deckMsg').textContent = `Imported ${qs.length} questions.`; deckInfo();
}
$('#deckFile').onchange = async e => {
  const f = e.target.files[0]; if (!f) return;
  try { const t = await f.text(); await saveDeck(f.name.toLowerCase().endsWith('.csv') ? normalize(parseCSV(t)) : normalize(JSON.parse(t))); }
  catch (err) { $('#deckMsg').textContent = 'Could not import: ' + err.message; }
  e.target.value = '';
};
$('#importBtn').onclick = async () => {
  try { await saveDeck(normalize(JSON.parse($('#deckText').value))); $('#deckText').value = ''; }
  catch (err) { $('#deckMsg').textContent = 'Could not import: ' + err.message; }
};
$('#starterBtn').onclick = async () => {
  const d = await (await fetch(chrome.runtime.getURL('deck.json'))).json(); await saveDeck(d.questions);
};
$('#clearBtn').onclick = () => { if (unlocked) chrome.runtime.sendMessage({ t: 'clear' }, stats); };
$('#testBtn').onclick = () => chrome.runtime.sendMessage({ t: 'checkNow' }, stats);
init();

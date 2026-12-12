// Doom Scroll Study - background service worker.
// Counts active scrolling time on blocked sites. At each checkpoint (random 5-10 min)
// it adds 1-3 owed questions ("debt"). Debt > 0 blocks the sites until paid,
// except during a passive-mode snooze (one 30-minute delay per debt cycle).

const DEF = {
  mode: 'passive',            // 'strict' | 'passive'
  minMin: 5, maxMin: 10,      // minutes of scrolling between checkpoints
  perMin: 1, perMax: 3,       // questions per checkpoint
  maxDebt: 15,                // cap on owed questions
  snoozeMin: 30,
  sites: { instagram: true, x: true, shorts: true, tiktok: true, facebook: false, reddit: false },
  pin: ''
};
const ST = { active: 0, next: 0, debt: 0, snoozeUntil: 0, snoozeUsed: false, points: 0, answered: 0, correct: 0, lastBeat: 0, checkpoints: 0 };
const r = (a, b) => a + Math.floor(Math.random() * (b - a + 1));

async function load() {
  const o = await chrome.storage.local.get(['settings', 'state']);
  const s = { ...DEF, ...(o.settings || {}), sites: { ...DEF.sites, ...((o.settings || {}).sites || {}) } };
  const st = { ...ST, ...(o.state || {}) };
  if (!st.next) st.next = r(s.minMin, s.maxMin) * 60;
  return { s, st };
}

function status(s, st) {
  const now = Date.now();
  return {
    block: st.debt > 0 && now >= st.snoozeUntil,
    debt: st.debt,
    mode: s.mode,
    canSnooze: s.mode === 'passive' && !st.snoozeUsed && st.debt > 0 && now >= st.snoozeUntil,
    snoozeUntil: st.snoozeUntil,
    snoozeMin: s.snoozeMin,
    nextIn: Math.max(0, st.next - st.active),
    points: st.points, answered: st.answered, correct: st.correct
  };
}

function badge(st) {
  try {
    chrome.action.setBadgeText({ text: st.debt ? String(st.debt) : '' });
    chrome.action.setBadgeBackgroundColor({ color: '#ff6b4a' });
  } catch (e) {}
}

chrome.runtime.onInstalled.addListener(async () => {
  const o = await chrome.storage.local.get(['settings', 'state', 'deck']);
  if (!o.settings) await chrome.storage.local.set({ settings: DEF });
  if (!o.state) await chrome.storage.local.set({ state: { ...ST, next: r(DEF.minMin, DEF.maxMin) * 60 } });
  if (!o.deck) {
    const d = await (await fetch(chrome.runtime.getURL('deck.json'))).json();
    await chrome.storage.local.set({ deck: d.questions });
  }
});

// Run handlers one at a time so several open tabs can't race on the state.
let chain = Promise.resolve();
const serial = fn => (chain = chain.then(fn, fn));

chrome.runtime.onMessage.addListener((m, sender, reply) => {
  serial(async () => {
    const { s, st } = await load();
    const now = Date.now();
    if (m.t === 'beat') {
      if (!s.sites[m.site]) return reply({ block: false, off: true });
      const blocked = st.debt > 0 && now >= st.snoozeUntil;
      // Count 5 s of scrolling per heartbeat, once across all tabs.
      if (m.active && !blocked && now - st.lastBeat >= 4000) {
        st.active += 5; st.lastBeat = now;
        if (st.active >= st.next) {
          st.debt = Math.min(s.maxDebt, st.debt + r(s.perMin, s.perMax));
          st.active = 0; st.next = r(s.minMin, s.maxMin) * 60; st.checkpoints++;
        }
      }
    } else if (m.t === 'answer') {
      const had = st.debt;
      st.answered++;
      if (m.ok) { st.correct++; st.points += 2; }
      st.debt = Math.max(0, st.debt - 1);
      if (had > 0 && st.debt === 0) { st.snoozeUsed = false; st.snoozeUntil = 0; st.points += 5; }
    } else if (m.t === 'snooze') {
      if (s.mode === 'passive' && !st.snoozeUsed && st.debt > 0) {
        st.snoozeUsed = true; st.snoozeUntil = now + s.snoozeMin * 60e3;
      }
    } else if (m.t === 'clear') {
      st.debt = 0; st.snoozeUsed = false; st.snoozeUntil = 0;
    } else if (m.t === 'checkNow') {
      st.debt = Math.min(s.maxDebt, st.debt + r(s.perMin, s.perMax)); st.active = 0; st.next = r(s.minMin, s.maxMin) * 60;
    }
    if (m.t !== 'status') await chrome.storage.local.set({ state: st });
    badge(st);
    reply(status(s, st));
  });
  return true;
});

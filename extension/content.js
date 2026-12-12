// Doom Scroll Study - runs on feed sites. Sends a heartbeat every 5 s while you scroll
// or watch, and covers the page with a practice break when questions are owed.
(() => {
  const H = location.hostname;
  const site = /(^|\.)instagram\.com$/.test(H) ? 'instagram'
    : /(^|\.)(x|twitter)\.com$/.test(H) ? 'x'
    : /(^|\.)youtube\.com$/.test(H) ? 'shorts'
    : /(^|\.)tiktok\.com$/.test(H) ? 'tiktok'
    : /(^|\.)facebook\.com$/.test(H) ? 'facebook'
    : /(^|\.)reddit\.com$/.test(H) ? 'reddit' : null;
  if (!site) return;

  let lastAct = Date.now(), host = null, ui = null, timers = [], saved = null;
  ['scroll', 'wheel', 'keydown', 'pointerdown', 'touchstart', 'mousemove'].forEach(e =>
    addEventListener(e, () => { lastAct = Date.now(); }, { passive: true, capture: true }));

  const onTarget = () => site !== 'shorts' || location.pathname.startsWith('/shorts');
  const videos = () => [...document.querySelectorAll('video')];
  const playing = () => videos().some(v => !v.paused && !v.ended && v.readyState > 2);

  function lockPage() {
    const de = document.documentElement, b = document.body;
    saved = { h: de.style.getPropertyValue('overflow'), b: b ? b.style.getPropertyValue('overflow') : '' };
    de.style.setProperty('overflow', 'hidden', 'important');
    if (b) b.style.setProperty('overflow', 'hidden', 'important');
  }
  function unlockPage() {
    if (!saved) return;
    document.documentElement.style.setProperty('overflow', saved.h);
    if (document.body) document.body.style.setProperty('overflow', saved.b);
    saved = null;
  }
  // Keep the feed from moving underneath the break.
  const swallow = e => {
    if (!host) return;
    if (e.composedPath().includes(host)) { if (e.type === 'keydown') e.stopPropagation(); return; }
    e.preventDefault(); e.stopImmediatePropagation();
  };
  ['keydown', 'wheel', 'touchmove'].forEach(t => addEventListener(t, swallow, { capture: true, passive: false }));

  function show(st) {
    if (host && ui && ui.done) hide(); // new questions owed after an "All clear" screen
    if (host) { if (!host.isConnected) document.documentElement.appendChild(host); return; }
    host = document.createElement('div');
    host.id = 'doomscroll-study';
    const shadow = host.attachShadow({ mode: 'closed' });
    document.documentElement.appendChild(host);
    lockPage();
    ui = DSQuiz.mount(shadow, st, { onClose: hide });
    timers.push(setInterval(() => {
      videos().forEach(v => { if (!v.paused) v.pause(); });          // stop autoplay
      if (host && !host.isConnected) document.documentElement.appendChild(host); // site re-rendered
    }, 400));
  }
  function hide() {
    timers.forEach(clearInterval); timers = [];
    if (host) host.remove();
    host = null; unlockPage();
  }

  async function beat() {
    if (!onTarget()) { if (host) hide(); return; }
    let st;
    try {
      st = await chrome.runtime.sendMessage({ t: 'beat', site, active: !document.hidden && (Date.now() - lastAct < 30000 || playing()) });
    } catch (e) { return; } // extension reloaded
    if (st && st.block) show(st);
  }
  beat();
  setInterval(beat, 5000);
})();

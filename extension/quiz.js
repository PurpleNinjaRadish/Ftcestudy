// Shared practice-break UI, used by the page overlay (content.js) and practice.html.
(() => {
  const CSS = `
  :host{all:initial}
  .ov{position:fixed;inset:0;z-index:2147483647;background:#0d3b45f2;display:grid;place-items:center;padding:16px;font:16px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:#f4fbf9;overflow:auto;-webkit-font-smoothing:antialiased}
  .box{background:#134e5a;border:3px solid #ffd166;border-radius:22px;padding:22px;max-width:520px;width:100%;box-shadow:0 20px 60px #0008}
  h2{font:700 26px/1.1 system-ui,sans-serif;margin:0 0 8px}
  p{margin:6px 0}.mute{color:#a7d3cd}.small{font-size:14px}
  .top{display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:10px;font-size:14px;color:#a7d3cd}
  .tag{background:#1b6371;border-radius:999px;padding:2px 10px;font-weight:700;color:#f4fbf9}
  .stem{font-size:18px;font-weight:700;margin:8px 0 12px}
  .ch{display:block;width:100%;text-align:left;margin:8px 0;padding:12px 14px;border-radius:14px;border:2px solid #1b6371;background:#0f4652;color:#f4fbf9;font:600 16px/1.4 system-ui,sans-serif;cursor:pointer;min-height:48px}
  .ch:hover{border-color:#7ad3c4}.ch.right{border-color:#7ad3c4;background:#1d6e66}.ch.wrong{border-color:#ff6b4a;background:#6a3a33}
  .ch:disabled{cursor:default}
  .row{display:flex;flex-wrap:wrap;gap:10px;margin-top:14px}
  button.b{border:0;border-radius:16px;padding:12px 20px;min-height:48px;font:700 17px system-ui,sans-serif;cursor:pointer;background:#1b6371;color:#f4fbf9}
  button.go{background:#ff6b4a;color:#fff;box-shadow:0 4px 0 #b8432b}
  button.b:disabled{opacity:.5;cursor:default}
  button:focus-visible{outline:3px solid #ffd166;outline-offset:2px}
  .bar{height:8px;background:#0d3b45;border-radius:4px;overflow:hidden;margin-top:4px}.bar i{display:block;height:100%;background:#ffd166}
  .exp{background:#0d3b45;border-radius:12px;padding:10px 12px;margin-top:8px}
  .pts{color:#ffd166;font-weight:800}`;

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const send = m => chrome.runtime.sendMessage(m);
  const recent = [];

  async function pickQ() {
    const { deck = [], missed = [] } = await chrome.storage.local.get(['deck', 'missed']);
    if (!deck.length) return null;
    let pool = deck;
    const miss = deck.filter(q => missed.includes(q.id));
    if (miss.length && Math.random() < 0.4) pool = miss;
    let c = pool.filter(q => !recent.includes(q.id));
    if (!c.length) c = pool;
    const q = c[Math.floor(Math.random() * c.length)];
    recent.push(q.id); if (recent.length > 20) recent.shift();
    return q;
  }
  async function markMissed(id, wrong) {
    const { missed = [] } = await chrome.storage.local.get('missed');
    const s = new Set(missed); wrong ? s.add(id) : s.delete(id);
    await chrome.storage.local.set({ missed: [...s].slice(-300) });
  }

  // root: element or shadow root. st: status from background. opts.onClose(), opts.inline (practice page)
  function mount(root, st, opts = {}) {
    root.innerHTML = `<style>${CSS}</style><div class="ov" part="ov"${opts.inline ? ' style="position:static;background:none;min-height:auto"' : ''}><div class="box" role="dialog" aria-modal="true" aria-label="Practice break"></div></div>`;
    const box = root.querySelector('.box');
    let total = Math.max(st.debt, 1), done = 0, cur = st;
    const voluntary = st.debt === 0;
    let finished = false;

    const intro = () => {
      const snooze = cur.canSnooze ? `<button class="b" data-a="snooze">Delay ${cur.snoozeMin} min (one time)</button>` : '';
      box.innerHTML = `<h2>Practice break</h2>
        <p>Answer <b>${cur.debt}</b> question${cur.debt > 1 ? 's' : ''} to keep scrolling.</p>
        ${cur.mode === 'passive' ? (cur.canSnooze
          ? `<p class="small mute">You can delay once. When the ${cur.snoozeMin} minutes are up, every question you owe has to be done before you can scroll again.</p>`
          : `<p class="small mute">Your delay is used up. Clear what you owe to get back in.</p>`)
          : '<p class="small mute">Strict mode: no delays.</p>'}
        <div class="row"><button class="b go" data-a="start">Start</button>${snooze}</div>`;
      box.querySelector('[data-a=start]').focus();
    };

    const ask = async () => {
      const q = await pickQ();
      if (!q) { box.innerHTML = '<h2>No questions loaded</h2><p>Import a deck in the extension settings.</p>'; return; }
      box.innerHTML = `<div class="top"><span class="tag">${esc(q.subtest || 'Practice')}</span><span>${voluntary ? `${done} answered · ${cur.points} pts` : `${done + 1} of ${total}`}</span></div>
        <div class="bar"><i style="width:${done / total * 100}%"></i></div>
        <p class="stem">${esc(q.q)}</p>
        ${q.choices.map((c, i) => `<button class="ch" data-i="${i}">${'ABCD'[i] || i + 1}. ${esc(c)}</button>`).join('')}
        <div id="fb"></div>`;
      box.querySelectorAll('.ch').forEach(b => b.onclick = () => answer(q, +b.dataset.i));
    };

    const answer = async (q, i) => {
      const ok = i === q.answer;
      box.querySelectorAll('.ch').forEach((b, j) => { b.disabled = true; if (j === q.answer) b.classList.add('right'); else if (j === i) b.classList.add('wrong'); });
      markMissed(q.id, !ok);
      const fb = box.querySelector('#fb');
      if (ok) {
        fb.innerHTML = `<p class="pts">Correct! +2</p>`;
        setTimeout(() => next(true), 900);
      } else {
        // Wrong answers still count, after 5 seconds with the explanation.
        let n = 5;
        fb.innerHTML = `<div class="exp"><b>Answer: ${esc(q.choices[q.answer])}</b>${q.explanation ? `<p class="small">${esc(q.explanation)}</p>` : ''}</div><div class="row"><button class="b go" disabled data-a="cont">Read it… ${n}</button></div>`;
        const btn = fb.querySelector('[data-a=cont]');
        const t = setInterval(() => { n--; if (n > 0) btn.textContent = `Read it… ${n}`; else { clearInterval(t); btn.disabled = false; btn.textContent = 'Continue'; btn.focus(); } }, 1000);
        btn.onclick = () => next(false);
      }
    };

    const next = async ok => {
      cur = await send({ t: 'answer', ok });
      done++;
      if (voluntary) return ask();
      if (cur.debt > 0) { if (done >= total) total = done + cur.debt; return ask(); }
      finished = true;
      box.innerHTML = `<h2>All clear!</h2><p class="pts">+5 bonus · ${cur.points} points total</p><p class="mute">Next practice break in about ${Math.max(1, Math.round(cur.nextIn / 60))} minutes of scrolling.</p><div class="row"><button class="b go" data-a="back">${opts.inline ? 'Done' : 'Back to scrolling'}</button></div>`;
      const b = box.querySelector('[data-a=back]'); b.focus(); b.onclick = () => opts.onClose && opts.onClose();
    };

    box.addEventListener('click', async e => {
      const a = e.target.closest('[data-a]')?.dataset.a;
      if (a === 'start') ask();
      if (a === 'snooze') { await send({ t: 'snooze' }); opts.onClose && opts.onClose(); }
    });
    st.debt > 0 && !opts.skipIntro ? intro() : ask();
    return { get done() { return finished; } };
  }

  globalThis.DSQuiz = { mount, esc };
})();

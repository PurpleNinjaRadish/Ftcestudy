chrome.runtime.sendMessage({ t: 'status' }, st => {
  document.getElementById('debt').textContent = st.debt;
  document.getElementById('next').textContent = Math.max(1, Math.round(st.nextIn / 60));
  document.getElementById('pts').textContent = st.points;
  const snoozing = st.snoozeUntil > Date.now();
  document.getElementById('info').textContent =
    (st.mode === 'strict' ? 'Strict mode.' : 'Passive mode.') +
    (snoozing ? ` Delayed until ${new Date(st.snoozeUntil).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })}.` : '') +
    (st.answered ? ` ${st.correct} of ${st.answered} right so far.` : '') +
    ' Minutes count only while you scroll or watch.';
});
document.getElementById('practice').onclick = () => chrome.tabs.create({ url: chrome.runtime.getURL('practice.html') });
document.getElementById('opts').onclick = () => chrome.runtime.openOptionsPage();

chrome.runtime.sendMessage({ t: 'status' }, st => {
  document.getElementById('lead').textContent = st.debt
    ? `You owe ${st.debt} question${st.debt > 1 ? 's' : ''}. Clear them here to unlock your feeds.`
    : 'Nothing owed. Extra practice earns points.';
  DSQuiz.mount(document.getElementById('q'), st, { inline: true, skipIntro: true, onClose: () => window.close() });
});

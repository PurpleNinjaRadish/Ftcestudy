/**
 * Beta relay for FTCE Study and StudyLock. It does two jobs; set up either one or both:
 *
 * 1. Problem reports (needs GITHUB_TOKEN): files in-app reports as GitHub issues, so beta users don't need
 *    a GitHub account. If someone gives a follow-up email, it is emailed privately to you, never posted.
 * 2. Free beta AI (needs GEMINI_KEY): FTCE Study's AI features work for testers with no key of their own.
 *    The relay asks Google Gemini with your key, with daily limits per device and for everyone together.
 *    FTCE Study only: it is for adults. StudyLock never uses it, because it is used by children and the
 *    Gemini API terms don't allow apps directed toward or likely to be used by people under 18.
 *
 * Keys stay in this script's properties (Project Settings → Script properties), never in the apps.
 * Setup: see README.md next to this file.
 */
const REPOS = { ftce: 'PurpleNinjaRadish/Ftcestudy', studylock: 'PurpleNinjaRadish/Doomscroll' };
const KIND_LABELS = { bug: 'bug', question: 'wrong answer', content: 'content', crash: 'crash', idea: 'enhancement' };
const PLATFORMS = ['web', 'android', 'ios'];
const MAX_PER_HOUR = 30;   // all users together; protects against spam
const MAX_PER_DAY = 150;

// ---- free beta AI ----
const AI_APPS = ['ftce'];
const AI_DEFAULTS = { AI_PER_DEVICE_DAY: 25, AI_PER_DAY: 200, AI_PER_MINUTE: 8 };   // change in Script properties
const AI_SYSTEM = 'You are the study helper inside FTCE Study, an app for adults preparing for the Florida Teacher ' +
  'Certification Examinations (FTCE). Write accurate, clear study material: practice questions, explanations, study ' +
  'notes and test-taking advice for FTCE exams. Follow the format the request asks for exactly. If a request has ' +
  'nothing to do with studying for a teacher certification exam, answer only: This free AI only helps with FTCE study.';

function doGet() {
  return json_({ ok: true, service: 'FTCE Study beta relay', tokenSet: !!token_(), aiSet: !!prop_('GEMINI_KEY') });
}

function doPost(e) {
  let d = {};
  try { d = JSON.parse((e && e.postData && e.postData.contents) || '{}'); } catch (err) { return json_({ ok: false, error: 'Bad request.' }); }
  if (d.action === 'ai') {
    try { return ai_(d); } catch (err) { return json_({ ok: false, error: 'The free AI ran into a problem: ' + err }); }
  }
  try {
    if (d.hp) return json_({ ok: true, number: 0, url: '' });                 // hidden field only bots fill in
    const repo = REPOS[d.app];
    if (!repo) return json_({ ok: false, error: 'Unknown app.' });
    const title = clean_(d.title, 140);
    const body = defang_(clean_(d.body, 30000));
    if (title.length < 5 || body.length < 20) return json_({ ok: false, error: 'The report is too short.' });
    const tk = token_();
    if (!tk) return json_({ ok: false, error: 'The report relay is not finished being set up (no GitHub token).' });
    if (!underLimit_()) return json_({ ok: false, error: 'Too many reports right now. Please try again in an hour.' });

    const labels = ['beta', KIND_LABELS[d.kind] || 'bug'];
    if (PLATFORMS.indexOf(d.platform) >= 0) labels.push(d.platform);
    const res = UrlFetchApp.fetch('https://api.github.com/repos/' + repo + '/issues', {
      method: 'post',
      contentType: 'application/json',
      muteHttpExceptions: true,
      headers: { Authorization: 'Bearer ' + tk, Accept: 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28' },
      payload: JSON.stringify({ title: title, body: body + '\n\n<sub>Sent from the in-app beta report form.</sub>', labels: labels })
    });
    const code = res.getResponseCode();
    let j = {};
    try { j = JSON.parse(res.getContentText() || '{}'); } catch (err) {}
    if (code >= 300) return json_({ ok: false, error: 'GitHub said ' + code + (j.message ? ': ' + j.message : '') + '.' });

    const contact = clean_(d.contact, 200);
    if (contact) {
      try {
        MailApp.sendEmail(Session.getEffectiveUser().getEmail(),
          'Beta report #' + j.number + ' (' + d.app + '): follow-up contact',
          'Contact: ' + contact + '\nReport: ' + j.html_url + '\n\nThis address was not posted on GitHub.');
      } catch (err) {}
    }
    return json_({ ok: true, number: j.number, url: j.html_url });
  } catch (err) {
    return json_({ ok: false, error: 'Could not file the report: ' + err });
  }
}

function token_() { return prop_('GITHUB_TOKEN'); }
function prop_(k) { return PropertiesService.getScriptProperties().getProperty(k); }
function num_(k) { const v = Number(prop_(k)); return v > 0 ? v : AI_DEFAULTS[k]; }

/** Free beta AI: one Gemini request for FTCE Study, within the limits. Answers {ok, text} or {ok:false, error}. */
function ai_(d) {
  if (AI_APPS.indexOf(d.app) < 0) return json_({ ok: false, error: 'The free AI is only for FTCE Study.' });
  const key = prop_('GEMINI_KEY');
  if (!key) return json_({ ok: false, noAi: true, error: "The free AI isn't switched on yet. You can add your own AI key instead." });
  const prompt = clean_(d.prompt, 30000);
  if (prompt.length < 10) return json_({ ok: false, error: 'There was nothing to send to the AI.' });
  const dev = String(d.device || '').replace(/[^A-Za-z0-9_-]/g, '').slice(0, 64) || 'unknown';
  const why = aiLimit_(dev);
  if (why) return json_({ ok: false, limit: true, error: why });
  const model = prop_('GEMINI_MODEL') || 'gemini-flash-latest';
  const res = UrlFetchApp.fetch('https://generativelanguage.googleapis.com/v1beta/models/' + encodeURIComponent(model) + ':generateContent', {
    method: 'post',
    contentType: 'application/json',
    muteHttpExceptions: true,
    headers: { 'x-goog-api-key': key },
    payload: JSON.stringify({
      systemInstruction: { parts: [{ text: AI_SYSTEM }] },
      contents: [{ role: 'user', parts: [{ text: prompt }] }],
      generationConfig: { maxOutputTokens: 8192 }
    })
  });
  const code = res.getResponseCode();
  let j = {};
  try { j = JSON.parse(res.getContentText() || '{}'); } catch (err) {}
  if (code === 429) return json_({ ok: false, busy: true, error: 'The free AI is busy right now. Try again in a minute.' });
  if (code >= 300) return json_({ ok: false, error: 'The AI service said ' + code + (j.error && j.error.message ? ': ' + j.error.message : '') + '.' });
  const parts = ((((j.candidates || [])[0] || {}).content || {}).parts) || [];
  const text = parts.filter(function (p) { return !p.thought; }).map(function (p) { return p.text || ''; }).join('');
  if (!text) return json_({ ok: false, error: 'The AI gave an empty answer (its safety filter may have blocked it). Try again.' });
  return json_({ ok: true, text: text });
}

/** Counts AI requests: per device per day, everyone per day, everyone per minute. Returns '' if allowed. */
function aiLimit_(dev) {
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const props = PropertiesService.getScriptProperties();
    const now = new Date();
    const day = Utilities.formatDate(now, 'America/Los_Angeles', 'yyyyMMdd');   // Gemini's daily quota resets at midnight Pacific
    if (props.getProperty('AI_COUNT_DAY') !== day) {
      Object.keys(props.getProperties()).forEach(function (k) { if (k.indexOf('aic_') === 0) props.deleteProperty(k); });
      props.setProperty('AI_COUNT_DAY', day);
    }
    const cache = CacheService.getScriptCache();
    const mk = 'aim' + Utilities.formatDate(now, 'UTC', 'yyyyMMddHHmm');
    const perMin = Number(cache.get(mk) || 0);
    const all = Number(props.getProperty('aic_all') || 0), mine = Number(props.getProperty('aic_' + dev) || 0);
    if (perMin >= num_('AI_PER_MINUTE')) return 'The free AI is busy right now. Try again in a minute.';
    if (all >= num_('AI_PER_DAY')) return 'The free AI has reached its limit for today. It resets overnight.';
    if (mine >= num_('AI_PER_DEVICE_DAY')) return "You've used today's free AI on this device. It resets overnight.";
    cache.put(mk, String(perMin + 1), 120);
    props.setProperty('aic_all', String(all + 1));
    props.setProperty('aic_' + dev, String(mine + 1));
    return '';
  } finally { lock.releaseLock(); }
}

function underLimit_() {
  const lock = LockService.getScriptLock();
  lock.waitLock(5000);
  try {
    const cache = CacheService.getScriptCache();
    const now = new Date();
    const h = 'h' + Utilities.formatDate(now, 'UTC', 'yyyyMMddHH');
    const dkey = 'd' + Utilities.formatDate(now, 'UTC', 'yyyyMMdd');
    const nh = Number(cache.get(h) || 0), nd = Number(cache.get(dkey) || 0);
    if (nh >= MAX_PER_HOUR || nd >= MAX_PER_DAY) return false;
    cache.put(h, String(nh + 1), 3700);
    cache.put(dkey, String(nd + 1), 21600);   // the cache keeps values 6 hours at most
    return true;
  } finally { lock.releaseLock(); }
}

function clean_(s, n) {
  return String(s || '').replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, '').slice(0, n).trim();
}

// Stops reports from @-mentioning (and notifying) random GitHub users.
function defang_(s) { return s.replace(/@(?=[A-Za-z0-9-])/g, '@​'); }

function json_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

/**
 * Run this from the editor to check the setup. It reads the repos (files nothing) and,
 * if GEMINI_KEY is set, asks the AI one tiny question.
 */
function checkSetup() {
  const gk = prop_('GEMINI_KEY');
  if (gk) {
    const model = prop_('GEMINI_MODEL') || 'gemini-flash-latest';
    const r = UrlFetchApp.fetch('https://generativelanguage.googleapis.com/v1beta/models/' + encodeURIComponent(model) + ':generateContent', {
      method: 'post', contentType: 'application/json', muteHttpExceptions: true, headers: { 'x-goog-api-key': gk },
      payload: JSON.stringify({ contents: [{ parts: [{ text: 'Reply with the single word OK.' }] }] })
    });
    Logger.log('Free beta AI (' + model + '): ' + r.getResponseCode() + (r.getResponseCode() === 200 ? ' OK' : ' ' + r.getContentText().slice(0, 300)));
  } else {
    Logger.log('Free beta AI: off (add GEMINI_KEY to switch it on).');
  }
  const tk = token_();
  if (!tk) { Logger.log('Reports: off (add GITHUB_TOKEN to switch them on).'); return; }
  Object.keys(REPOS).forEach(function (k) {
    const r = UrlFetchApp.fetch('https://api.github.com/repos/' + REPOS[k], {
      muteHttpExceptions: true, headers: { Authorization: 'Bearer ' + tk, Accept: 'application/vnd.github+json' }
    });
    Logger.log(REPOS[k] + ': ' + r.getResponseCode() + (r.getResponseCode() === 200 ? ' OK' : ' ' + r.getContentText().slice(0, 200)));
  });
}

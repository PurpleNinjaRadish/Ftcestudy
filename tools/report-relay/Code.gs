/**
 * Beta report relay for FTCE Study and StudyLock.
 *
 * The apps send in-app problem reports here; this script files them as GitHub issues, so beta users
 * don't need a GitHub account. The GitHub token is kept in this script's properties, never in the apps.
 * If someone gives a follow-up email, it is emailed privately to you and never posted on GitHub.
 *
 * Setup: see README.md next to this file.
 */
const REPOS = { ftce: 'PurpleNinjaRadish/Ftcestudy', studylock: 'PurpleNinjaRadish/Doomscroll' };
const KIND_LABELS = { bug: 'bug', question: 'wrong answer', content: 'content', crash: 'crash', idea: 'enhancement' };
const PLATFORMS = ['web', 'android', 'ios'];
const MAX_PER_HOUR = 30;   // all users together; protects against spam
const MAX_PER_DAY = 150;

function doGet() {
  return json_({ ok: true, service: 'FTCE Study beta report relay', tokenSet: !!token_() });
}

function doPost(e) {
  try {
    const d = JSON.parse((e && e.postData && e.postData.contents) || '{}');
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

function token_() { return PropertiesService.getScriptProperties().getProperty('GITHUB_TOKEN'); }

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
    cache.put(dkey, String(nd + 1), 21600 * 4);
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

/** Run this once from the editor to check the token can file issues (it reads the repos, files nothing). */
function checkSetup() {
  const tk = token_();
  if (!tk) throw new Error('Add GITHUB_TOKEN under Project Settings → Script properties.');
  Object.keys(REPOS).forEach(function (k) {
    const r = UrlFetchApp.fetch('https://api.github.com/repos/' + REPOS[k], {
      muteHttpExceptions: true, headers: { Authorization: 'Bearer ' + tk, Accept: 'application/vnd.github+json' }
    });
    Logger.log(REPOS[k] + ': ' + r.getResponseCode() + (r.getResponseCode() === 200 ? ' OK' : ' ' + r.getContentText().slice(0, 200)));
  });
}

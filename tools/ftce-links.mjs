#!/usr/bin/env node
/*
 * Finds the official FTCE pages for every test in the app's catalog and writes their addresses to
 * web/ftce-links.json. The web app shows them as "Download" links, one list per test.
 * Only the addresses are saved here, never the pages themselves: each student saves the pages on their own device.
 *
 * Run by .github/workflows/ftce-links.yml (monthly, or on demand). Needs Node 18+.
 */
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const html = fs.readFileSync(path.join(ROOT, 'web/index.html'), 'utf8');
const start = html.indexOf('const EXAMS=[');
const end = html.indexOf('}));', start);
if (start < 0 || end < 0) throw new Error('Exam catalog not found in web/index.html');
const EXAMS = vm.runInNewContext(html.slice(start, end + 4) + ';EXAMS');

const HOST = 'https://www.fl.nesinc.com';
const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36';
const sleep = ms => new Promise(r => setTimeout(r, ms));
async function get(url) {
  for (let i = 0; i < 3; i++) {
    try {
      const r = await fetch(url, { headers: { 'User-Agent': UA, Accept: 'text/html,*/*' }, redirect: 'follow' });
      if (r.ok) return await r.text();
      if (r.status === 404) return null;
    } catch (e) { /* retry */ }
    await sleep(1500 * (i + 1));
  }
  return null;
}
async function exists(url) { return (await get(url)) !== null; }

/* the same rules the apps use to decide which official pages belong to which test */
function belongs(e, u) {
  const others = EXAMS.filter(x => x.prep === e.prep && x.c !== e.c).flatMap(x => x.tok);
  return /^https:\/\/(www\.)?fl\.nesinc\.com\/(studyguide|Worksheets)\//i.test(u) && !/_bib_|FL_SG_about_|FL_SG_strategies_/i.test(u)
    && !(others.length && /FL_SG_obj_/i.test(u))
    && (!/Worksheets\//i.test(u) || !e.ws || u.includes(`FL${e.ws}_`))
    && (e.tok.some(t => u.includes(t)) || !others.some(t => u.includes(t)));
}

const out = { updated: new Date().toISOString().slice(0, 10), source: `${HOST}/prepPage.asp`, tests: {} };
const preps = new Map();
let failed = 0;
for (const e of EXAMS) {
  const prep = `${HOST}/prepPage.asp?test=${e.prep}`;
  if (!preps.has(e.prep)) { preps.set(e.prep, await get(prep)); await sleep(400); }
  const page = preps.get(e.prep);
  const files = [];
  if (page) {
    const hrefs = [...page.matchAll(/href\s*=\s*["']([^"']+)["']/gi)].map(m => { try { return new URL(m[1], prep).href.replace(/^http:/, 'https:'); } catch { return ''; } });
    const links = [...new Set(hrefs.filter(u => belongs(e, u)))];
    for (const u of links) {
      if (/Worksheets\//i.test(u)) files.push({ kind: 'skills', label: 'Competencies and skills', url: u });
      else if (/FL_SG_obj_/i.test(u)) files.push({ kind: 'blueprint', label: 'Competencies, skills and blueprint', url: u });
      else if (/\/intro\.asp$/i.test(u)) {
        const print = u.replace(/\/intro\.asp$/i, '/print.asp');
        const ok = await exists(print); await sleep(300);
        files.push({ kind: 'questions', label: 'Sample questions', url: ok ? print : u, onePage: ok });
      }
    }
  } else failed++;
  if (!files.some(f => f.kind === 'skills') && e.ws) files.unshift({ kind: 'skills', label: 'Competencies and skills', url: `${HOST}/Worksheets/FL${e.ws}_FrameworkWorksheet.html` });
  // the worksheet already has the competencies and percentages; keep the blueprint only when there is no worksheet
  const list = files.some(f => f.kind === 'skills') ? files.filter(f => f.kind !== 'blueprint') : files;
  const q = list.filter(f => f.kind === 'questions');
  if (q.length > 1) q.forEach((f, i) => { f.label = `Sample questions, part ${i + 1}`; });
  out.tests[e.c] = { prep, files: list };
  console.log(`${e.c.padEnd(5)} ${list.map(f => f.kind + (f.onePage === false ? '(intro)' : '')).join(', ') || 'none'}`);
}
if (failed === preps.size) throw new Error('Could not reach the FTCE site at all; keeping the old list.');
fs.writeFileSync(path.join(ROOT, 'web/ftce-links.json'), JSON.stringify(out, null, 1) + '\n');
console.log(`Saved links for ${Object.keys(out.tests).length} tests (${failed} preparation pages could not be read).`);

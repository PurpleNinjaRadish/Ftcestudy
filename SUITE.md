# Study Suite: FTCE Study + StudyLock (shared docs)

One codebase, two apps:

| | **FTCE Study** | **StudyLock** (parental control fork) |
| --- | --- | --- |
| Who it's for | You, studying for the FTCE | Students, set up by a parent |
| Study content | Study Time (cards, read aloud, quizzes, essay sprints…) from your own documents, plus AI questions from your notes | AI practice questions written from what the **school or parent assigned** (paste text or snap a worksheet photo) |
| Doomscroll mode (feed blocking) | **Optional.** Turn it on when you want help focusing | **Always on** |
| Default rules | Practice breaks (strict or passive) | Screen time credits: apps stay locked until time is earned |
| Android app id / iOS bundle | `com.mrt.ftcestudy` | `com.mrt.studylock` |

## How "update one, update the other" works

The code lives in two GitHub repos that hold the **same shared code**:

- **[Ftcestudy](https://github.com/PurpleNinjaRadish/Ftcestudy)** builds FTCE Study.
- **[Doomscroll](https://github.com/PurpleNinjaRadish/Doomscroll)** builds StudyLock.

When you push to `main` in either repo, the **Sync** workflow copies everything except `README.md` to the other repo, and that repo then builds its own app. Sync commits are tagged `[sync]` so they don't bounce back. Edit in one repo at a time, and pull before you start, because the newest push wins.

**One-time setup:** create a fine-grained GitHub token with *Contents: Read and write* on both repos. Add it as an Actions secret named `SYNC_TOKEN` in **both** repos (Settings → Secrets and variables → Actions). Until then, each repo still builds, but changes aren't copied.

Inside the code:

```
study-suite/
  web/index.html        Study Time. The SAME file is the published web app AND the FTCE Study app's Study Time tab
  android/app/src/main  ALL Android code, shared by both apps
  ios/App, ios/Shared   ALL iPhone code, shared by both apps (StudyLock is compiled with a FAMILY flag)
  extension/            Chrome extension (Doomscroll mode for computers)
  .github/workflows     Builds both Android apps and checks both iPhone apps on every push
```

- The only differences between the apps are a few settings: name, app id, default mode, and whether the blocker can be switched off (`BuildConfig.FAMILY` on Android, `#if FAMILY` on iPhone). Every feature and fix goes into the shared code, so the next build of **both** apps has it.
- On Android, both APKs come out of one build: `gradle assembleFtceDebug assembleFamilyDebug`. On iPhone, one Xcode project has two schemes: **FTCEStudy** and **StudyLock**.
- To update Study Time, edit `web/index.html`. Republish that file as the web app, and the next FTCE Study build bundles the same file.
- Inside the FTCE Study app, Study Time **syncs its questions to Doomscroll mode automatically** whenever documents are added or removed.

## FTCE Study: how official material is loaded

- **Phone app:** Library (or setup) → **Download official FTCE materials**. The app opens the test's official preparation page (`fl.nesinc.com/prepPage.asp?test=…`) and downloads:
  - the competencies and skills worksheet,
  - each Test Information Guide's **Print All Questions** page (the official sample questions with their correct responses),
  - the guide's preparation strategies page.

  For General Knowledge it keeps only the subtest you chose. Downloads can only reach `fl.nesinc.com` and `fldoe.org`.
- **Web version:** follow the links shown for the exam, save each page (Ctrl+S as HTML, or Print → Save as PDF on a phone) and load it. Pages are recognized as official automatically, and any source can be re-marked.
- **Indexing:** competencies come from lines like "Competency 2—Knowledge of …", with weights from "Approximate Percentage of Total … Questions". Official questions keep the competency they're listed under. Everything else (your files, passages, terms) is matched to the closest competency by its words.
- **AI** (marked AI everywhere) uses the AI key saved in the app's Doomscroll settings (Android) or Settings tab (iPhone). The web version uses Claude.

## AI practice from assignments

Settings (behind the parent PIN in StudyLock) → **Assignments**:

1. Enter a title, subject, who assigned it (School or Parent), and the grade.
2. Paste the assignment, reading passage or notes, and/or **add a photo of the worksheet**.
3. Tap **Generate practice**. AI writes 3–25 new multiple-choice questions that practice the same skills at that grade level, each with a short explanation.
4. Practice and practice breaks use every assignment that is **turned on**. Turn old ones off when the class moves on.

**AI provider:** the parent adds their own API key under **AI question writer**: Google Gemini (a free key from Google AI Studio), Anthropic Claude, or OpenAI. The default models are `gemini-flash-latest`, `claude-haiku-5-5` and `gpt-5.4-mini`; type another model name if a provider renames them. Only the assignment text and photo are sent to that provider. Progress, answers and settings stay on the phone.

## The rules (both apps)

- **Practice breaks:** every 5–10 minutes in a blocked app, 1–3 questions are owed and the app is covered until they're answered. *Strict*: no delays. *Passive*: one 30-minute delay, and when it ends everything owed (skipped ones included) must be done.
- **Screen time credits:** apps stay locked until time is earned. The parent sets the minutes per correct answer (default 3), free minutes per day, the daily earning cap, and can give a bonus.
- **Wrong answers** count only after the explanation has been on screen for 5 seconds.
- **Parent PIN** locks the settings, rules, assignments and AI key.

## Android (`android/`)

**Build:** push to GitHub. The **Build Android APK** workflow builds this repo's app: **FTCE-Study-apk** in Ftcestudy, **StudyLock-apk** in Doomscroll, under the run's Artifacts. Or open `android/` in Android Studio or Antigravity and pick the `ftceDebug` or `familyDebug` build variant.

**Install:** install the APK → open it → **Open Accessibility settings** → turn the app on. On Android 13+, if the switch is greyed out: **Open App info** → ⋮ → **Allow restricted settings**. In FTCE Study, Doomscroll mode stays off until you switch it on.

**Emulator:** use a Google Play or Google APIs image. Drag the APK onto it, turn on the accessibility service, and test with YouTube (untick "Shorts only") or Instagram. Use 1–1 minute timing, or credits mode with 0 free minutes, to see a lock right away. AI generation needs internet in the emulator and a key.

**Students' phones:** the PIN stops settings changes. To stop the app from being removed or the accessibility service from being turned off, manage the phone with Google Family Link.

## iPhone (`ios/`)

Native SwiftUI with Apple's Screen Time frameworks. Each app has three extensions: a monitor (relocks apps), the "Study time" shield, and the shield buttons ("Study now" sends a notification that opens the app).

**Needs:** a Mac with Xcode 15+ and an Apple Developer account ($99/year). To share through TestFlight or the App Store, request **Family Controls (Distribution)** from Apple for each app *and* each of its 3 extensions (8 requests for both apps). Expect weeks.

**Build:** `brew install xcodegen`, then `cd ios && xcodegen`. Open `StudySuite.xcodeproj` and set your Team on the 8 targets. If Xcode complains, change the bundle ids and app groups (`group.com.mrt.ftcestudy`, `group.com.mrt.studylock` in `project.yml` and `Shared/Shared.swift`) to your own. The **Build iOS** workflow compiles both apps for the Simulator on every push.

**Simulator:** real app locking only works on an iPhone. The Today/Doomscroll tab has a **Simulator demo** fake feed that runs the same rules. Study Time, assignments, AI generation, credits, the PIN and deck import all work in the Simulator.

**Real iPhone:** Settings/Parent tab → choose **My child (Family Sharing)** or **Me** → **Allow Screen Time access** → **Choose apps** → set rules and a PIN → **Save and start**. On a child's iPhone, the app can't be deleted without parent approval.

## Chrome extension (`extension/`)

`chrome://extensions` → Developer mode → **Load unpacked** → pick `extension`. Settings set the mode, timing, sites and PIN, and import the deck (Study Time → Library → **Copy deck**). It covers practice breaks; screen time credits and AI assignments are in the phone apps.

## iPhone shortcut (no Mac needed, soft)

Shortcuts → Automation → App → pick the feed apps → Is Opened → Run Immediately → **Open URLs** with your Study Time link + `#quick`. It opens 3 quick questions. It can be swiped away.

## Web version (GitHub Pages)

`.github/workflows/pages.yml` (FTCE Study repo only) publishes https://purpleninjaradish.github.io/Ftcestudy/ :
`/` is `site/index.html`, a page linking to every version (it sends old `#quick`, `#import`, `#help` and `#report` links,
and the installed Home Screen app, on to `/app/`), and `/app/` is `web/`. The web app is the same app as the phone apps'
study screen, plus:

- **Home Screen app:** `manifest.webmanifest`, icons and `sw.js` (offline copy; the page is fetched fresh when online).
- **FTCE helper bookmark:** browsers can't download FTCE pages from another site, so the student runs a bookmark on the official
  FTCE preparation page. It collects that test's official pages in the student's own browser and either sends them to the app
  (`postMessage`, accepted only from fl.nesinc.com) or saves an `ftce-official-*.json` file to load with **Load a saved FTCE file**.
  An iPhone Home Screen app keeps storage separate from Safari, so there the app tells students to use the file.
- **AI:** the student's own key (Gemini, Claude or OpenAI), saved only in that browser, called directly from the device. Still marked AI.
- **Read aloud:** the device's built-in voice.
- **Practice breaks on iPhone:** a Shortcuts automation that opens `…/Ftcestudy/#quick` when a social app opens.

## Beta problem reports → GitHub Issues

Both apps have **Report a problem** (FTCE Study: on every question, after answering, per Library source, on
competency pages, Me, and when an error happens; StudyLock and Doomscroll mode: the settings screen).
The report shows exactly what will be posted, then:

- **Send report** (no GitHub account): goes to the relay in `tools/report-relay` (Google Apps Script), which files
  the issue with a token only it holds. Turned on by putting its URL in `report-config.json`; the apps read that file
  at send time, so no rebuild is needed. FTCE Study reports go to Ftcestudy, StudyLock reports to Doomscroll.
- **Post it on GitHub instead**: opens `.github/ISSUE_TEMPLATE/beta-report.yml` filled in (needs a GitHub account).
  This is the only option until the relay is set up.

Attached automatically (can be turned off): app, version and build, device and OS, exam and how much material is
loaded, current screen, settings, recent errors, and the question or source being reported. Android also saves
crashes and offers to report them on the next launch. Never attached: names, AI keys, progress, assignments.
A follow-up email is optional, goes only to the relay and is emailed privately to the developer.
Labels: `beta` + type (`bug`, `wrong answer`, `content`, `crash`, `enhancement`) + platform (`web`, `android`, `ios`).

## Help pages and wiki

One source, `docs/wiki/*.md` (order and groups from `_Sidebar.md`), becomes:

- the **GitHub wiki**: `.github/workflows/wiki.yml` copies it on every change (the wiki must have one page created by hand first);
- the app's **Help** (the **?** button, also `#help/Page-Name` links) and `web/help.html`, a stand-alone help page that
  the web site serves and both phone apps bundle (StudyLock and Doomscroll mode open it from their settings).
  `tools/build-help.py` builds both; the build and Pages workflows run it, so editing `docs/wiki` on GitHub updates
  every version. Run it locally after editing: `python3 tools/build-help.py`.

Links between pages use the wiki style, `[text](Page-Name)`. Supported formatting: headings, lists (one level of
nesting), numbered lists, `>` tips, tables, bold, italics, `code` and links.

The Chrome extension is published as `Doom-Scroll-Study-Chrome.zip` on the FTCE Study release "latest".

## Loading the official material on the web

Browsers can't fetch FTCE pages for another site, so the web app's Library card has two steps:

1. **Download the official pages:** a direct link to each official page the test needs (competencies and skills
   worksheet, the one-page sample questions for each subtest, essay pages). The links come from
   `web/ftce-links.json`, written by `tools/ftce-links.py` from the FTCE site's page naming (the FTCE site turns away
   automated visitors, so the names were checked by hand). Each card also links the test's preparation page.
2. **Point the app to the files:** Chrome and Edge on a computer pick a folder (remembered, with one-tap reload);
   iPhone picks the saved files in Files; other browsers pick files or a folder. Only FTCE pages are read; the rest
   of the folder is skipped. Saved pages can be HTML (Ctrl+S), Safari Web Archives (iPhone: Share → Options →
   Web Archive, which keeps the sample-question answers), Chrome `.mhtml`, or PDF (sample-question PDFs lose the answers,
   and the app says so).

The FTCE helper bookmark is still there under "Other ways to load it".

## Tracks: FTCE and RBT in one app

The app has two tracks, chosen on the first screen ("What are you studying for?") and switchable in **Me**:

- **FTCE:** only FTCE exams; several at once with the multiple-exams setting.
- **RBT:** only the RBT exam (selected by itself), with the Autism Partnership Foundation 40-hour course tools.

Each track keeps its own exams (`S.focusBy`). The track is stored on the device (`localStorage.track`); existing installs are put on the track of the exams they already study. `?app=rbt` / `?app=ftce` in the address fixes the track (handy for links on the web version).

- **RBT content:** `content/RBT.md`, the 6 domains (A–F) of the RBT Test Content Outline (3rd ed.) with their weights, every task in our own words, study guides and AI-written practice. Nothing copied from BACB documents or the course. Lessons use each exam's own terms (`VOC`): domains and tasks for RBT, competencies and skills for FTCE.
- **40-hour course (Android):** the RBT card opens the **course browser** (`CourseActivity`): the student signs in with their own APF account; pages stay on APF's site. Phone fit or desktop layout, pop-out (picture-in-picture) through the player's own full screen, auto pop-out, ad and pop-up blocking, auto-play and next lesson after a quiz, quiz auto-start, lock-screen audio, remembered mute, a page check report for fixing, and **Save handouts** (downloads the course's handout files with the student's sign-in into app storage; the study app adds them to the RBT Library on that phone). Only `autismpartnershipfoundation.org` pages can be opened from the study app.
- **Listen & learn:** one exam part at a time with a short spoken overview, "Go deeper" by task, cleaned and de-duplicated passages from the student's files, a review list, and a reading-speed button.
- The `rbt` Gradle flavor (app id `com.mrt.rbtstudy`, track fixed to RBT) still builds locally with `gradle assembleRbtDebug`, but CI no longer publishes it.

## Built-in content (content/*.md)

One file per exam: `825`–`828` (General Knowledge), `083` (Professional Education), `061` (ESE K–12). Each has the
official competency titles and percentages, skills summarized in our words, a study guide per skill, and original
AI-written practice questions in the style of the official FTCE samples (with explanations, tricks for the tricky ones,
reading passages and essay prompts). The format is documented at the top of `parse_content` in `tools/build-help.py`,
which embeds it into `web/index.html`; correct answers are spread evenly across A–D at build time.
The app applies a pack when an exam is first opened and again whenever the content changes; it never overwrites
official pages the student loaded (official skill wording replaces the summarized skills). Everything from the pack is
marked AI. Only these six exams are offered for now (`ON_EXAMS` in the app).

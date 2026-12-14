# FTCE Study

A study app for the Florida Teacher Certification Examinations, organized **exam by exam**.

- **Pick your exam** from the full FTCE list: General Knowledge subtests, Professional Education, all 39 Subject Area Exams, and FELE. You study one exam at a time by default, or turn on multiple exams.
- **Load the official FTCE material.** In the phone app, one tap downloads that exam's official FTCE preparation pages onto your device: the competencies and skills, their weights, and the official sample questions. On the web, you save those pages and load them. Your own PDFs, Word files, saved web pages and notes are added too, and everything is indexed into the exam's competencies.
- **Learn:** for each competency, review the skills and passages, then answer questions at the end. **Practice:** pure Q&A with classic quiz, flashcards, listen & learn, match game, fill the blank, speed round, strategy drill, essay sprint, exam simulation and mistake review.
- **Test strategy practice (on/off):** question-type hints, keyword highlights, cross-outs, and a coach for "How would I figure this out?", "I'm blanking" and "Torn between two".
- **Read aloud** on every question, review passage and coach tip.
- **Your most-missed question types** come from your own answers. **AI help** is always marked AI: plain-language overviews, common traps on an exam or competency with the strategies that fit, a per-question AI coach, and AI practice questions.
- **Doomscroll mode** (optional) puts practice breaks inside Instagram, X, YouTube Shorts and TikTok.

The app ships with no FTCE content of its own. Official material is downloaded or loaded by each user, for their own study, from [fl.nesinc.com](https://fl.nesinc.com/tests.asp).

| Folder | What it is |
| --- | --- |
| `web/index.html` | Study Time. The same file is the web app and the app's Study Time tab |
| `android/` | Android app (this repo builds the `ftce` flavor) |
| `ios/` | iPhone app (scheme **FTCEStudy**) |
| `extension/` | Chrome extension for Doomscroll mode on a computer |

**Beta exams, ready to study:** General Knowledge (Essay, English Language Skills, Reading, Mathematics), Professional Education (083) and Exceptional Student Education K–12 (061). Each comes with a built-in pack in [`content/`](content): official competency titles and percentages, skills in our words, a study guide for every skill, and AI-written FTCE-style practice (marked AI). Students can still add the official FTCE pages and their own files. GK Mathematics also has a **math coach**: hints, a step-by-step solution for every question, a toolkit of 34 problem types (when you see it, what to use, why it works) and a Math coach practice mode. See the [Math coach help page](docs/wiki/Math-Coach.md).

**Get it:** **[purpleninjaradish.github.io/Ftcestudy](https://purpleninjaradish.github.io/Ftcestudy/)** links to every version: the web app (any browser; on iPhone, Safari → Share → **Add to Home Screen**), the Android app, StudyLock for parents, and the Chrome extension.

**How to use it:** the **?** button in the app, the [help pages](https://purpleninjaradish.github.io/Ftcestudy/app/help.html), or the [wiki](https://github.com/PurpleNinjaRadish/Ftcestudy/wiki). All three come from [`docs/wiki`](docs/wiki); edit them there.

**Beta testers: report problems from inside the app.** Tap **⚑ Report** on any question, **Answer looks wrong?** after answering, **Read wrong? Report** in the Library, or **Me → Report a problem**. Reports become [issues here](https://github.com/PurpleNinjaRadish/Ftcestudy/issues?q=label%3Abeta), with the app version, device and the question attached (nothing personal). To let testers send without a GitHub account, set up the [report relay](tools/report-relay/README.md).

**Install on Android:** on your phone, tap **[Download FTCE-Study.apk](https://github.com/PurpleNinjaRadish/Ftcestudy/releases/latest/download/FTCE-Study.apk)** and open it. Every push to `main` updates this link.

This repo shares its code with **[Doomscroll](https://github.com/PurpleNinjaRadish/Doomscroll)**, which builds the parental-control app StudyLock. Pushes here are copied there automatically (only this README differs). Setup, testing and the sync token are explained in **[SUITE.md](SUITE.md)**.

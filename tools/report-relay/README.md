# Beta relay: free beta AI and problem reports

One small Google Apps Script, running in your Google account, does two jobs for the beta. Set up either one or both.

- **Free beta AI:** FTCE Study's AI features work for testers who don't have an AI key. The relay asks Google Gemini
  with **your** free key, with a daily amount per device and a daily total for everyone. Testers set up nothing.
- **Problem reports:** testers tap **Send report** and a GitHub issue is filed for them, no GitHub account needed.
  Follow-up emails that testers add are emailed to you and never posted.

Keys stay in the script's properties, never in the apps or in this repo. Setup takes about 10 minutes. A computer is easiest.

## 1. Get a free Gemini API key (for the free beta AI)

1. Open https://aistudio.google.com and sign in with your Google account.
2. Click **Get API key** → **Create API key** (let it create a new project). Copy the key.
3. **Don't turn on billing** for this project. Without billing it stays on the free tier, so it can never cost you money;
   if testers use up the free amount, the AI just says to try again later.

This is separate from a Gemini app subscription (like Gemini Pro), which doesn't include API access.

## 2. Make a GitHub token that can only file issues (for reports; skip if you only want AI)

1. Open https://github.com/settings/personal-access-tokens/new
2. **Token name:** `Beta report relay`. **Expiration:** pick the end of your beta (you can renew it).
3. **Repository access:** Only select repositories → **Ftcestudy** and **Doomscroll**.
4. **Permissions → Repository permissions → Issues:** Read and write. Leave everything else as No access.
5. **Generate token** and copy it.

## 3. Create the script

1. Open https://script.google.com and click **New project**. Name it `FTCE Study beta relay`.
2. Delete what's in `Code.gs` and paste in everything from [`Code.gs`](Code.gs) in this folder.
3. Click the gear (**Project Settings**), scroll to **Script properties**, and add:
   - `GEMINI_KEY`: the key from step 1 (turns on the free beta AI).
   - `GITHUB_TOKEN`: the token from step 2 (turns on reports).
4. Back in the editor, pick `checkSetup` in the function menu and click **Run**. Allow the permissions it asks for.
   The log should say `Free beta AI (…): 200 OK` and, if you added the token, `200 OK` for both repos.

## 4. Publish it as a web app

1. **Deploy → New deployment → Select type: Web app.**
2. **Execute as:** Me. **Who has access:** Anyone. Click **Deploy**.
3. Copy the **Web app URL** (it starts with `https://script.google.com/macros/s/` and ends with `/exec`).

Already deployed it for reports before? After pasting the new `Code.gs`: **Deploy → Manage deployments → edit (pencil) →
Version: New version → Deploy**. The URL stays the same.

## 5. Turn it on in the apps

Edit [`report-config.json`](../../report-config.json) in the **Ftcestudy** repo on GitHub and put the URL in `relay`:

```json
{ "relay": "https://script.google.com/macros/s/…/exec" }
```

Commit. The apps read this file each time, so no new build is needed.
Opening the Web app URL in a browser shows `{"ok":true,…,"tokenSet":true,"aiSet":true}` when everything is ready.

## Free beta AI: good to know

- **Who can use it:** FTCE Study only, on the web, Android and iPhone, when the tester hasn't added a key of their own.
  StudyLock never uses it: it is used by children, and the Gemini API terms don't allow apps directed toward or likely
  to be used by people under 18. (The relay refuses StudyLock requests too.)
- **Limits** (change them in Script properties): `AI_PER_DEVICE_DAY` (default 25 requests per device per day),
  `AI_PER_DAY` (default 200 for everyone), `AI_PER_MINUTE` (default 8 for everyone). Counts reset at midnight Pacific time,
  when Gemini's own daily quota resets. Your project's actual free limits are shown at https://aistudio.google.com/rate-limit;
  keep `AI_PER_DAY` and `AI_PER_MINUTE` at or below them. One AI action in the app (for example, writing 8 practice
  questions) is one request.
- **Privacy:** on the free tier, Google may use what is sent, including having people review it, to improve its products,
  and asks that no sensitive or personal information be sent. The apps tell testers not to add files with personal
  information. For more privacy and higher limits, you can turn on billing for the key's project in AI Studio (the paid
  tier isn't used to improve Google's products); set a budget so spending stays small.
- **Model:** `gemini-flash-latest` unless you set `GEMINI_MODEL`.
- **What it answers:** the relay tells Gemini it only helps with FTCE study, so it isn't a general-purpose free chatbot.
- **Turning it off:** delete `GEMINI_KEY`. The apps then ask for a key of their own.

## Reports: good to know

- **Spam limits:** at most 30 reports an hour and 150 a day across all users (change `MAX_PER_HOUR` / `MAX_PER_DAY`).
  The apps also allow each person 5 reports an hour.
- **Labels:** every report gets `beta`, a type (`bug`, `wrong answer`, `content`, `crash`, `enhancement`) and the
  platform (`web`, `android`, `ios`).
- **Turning it off:** delete `GITHUB_TOKEN`, or set `relay` back to `""` (that also turns off the free beta AI).
  The apps fall back to GitHub's form.
- **After editing the script:** Deploy → Manage deployments → edit → Version: New version, so the same URL keeps working.
- When the token expires, make a new one and replace `GITHUB_TOKEN`.

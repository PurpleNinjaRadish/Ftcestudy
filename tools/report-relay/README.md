# Beta report relay (no GitHub account needed)

Beta testers report problems from inside FTCE Study and StudyLock. Without this relay, the apps open GitHub's
issue form filled in, which needs a GitHub account. With it, testers just tap **Send report** and the issue
is filed for them. The relay is a small Google Apps Script that runs in your Google account and keeps the
GitHub token private. Follow-up emails that testers add are emailed to you and are never posted.

Setup takes about 10 minutes. A computer is easiest.

## 1. Make a GitHub token that can only file issues

1. Open https://github.com/settings/personal-access-tokens/new
2. **Token name:** `Beta report relay`. **Expiration:** pick the end of your beta (you can renew it).
3. **Repository access:** Only select repositories → **Ftcestudy** and **Doomscroll**.
4. **Permissions → Repository permissions → Issues:** Read and write. Leave everything else as No access.
5. **Generate token** and copy it.

## 2. Create the script

1. Open https://script.google.com and click **New project**. Name it `FTCE Study report relay`.
2. Delete what's in `Code.gs` and paste in everything from [`Code.gs`](Code.gs) in this folder.
3. Click the gear (**Project Settings**), scroll to **Script properties**, click **Add script property**:
   name `GITHUB_TOKEN`, value: the token from step 1. Save.
4. Back in the editor, pick `checkSetup` in the function menu and click **Run**. Allow the permissions it asks for
   (it needs to reach GitHub and to email you follow-up contacts). The log should say `200 OK` for both repos.

## 3. Publish it as a web app

1. **Deploy → New deployment → Select type: Web app.**
2. **Execute as:** Me. **Who has access:** Anyone. Click **Deploy**.
3. Copy the **Web app URL** (it starts with `https://script.google.com/macros/s/` and ends with `/exec`).

## 4. Turn it on in the apps

Edit [`report-config.json`](../../report-config.json) in the **Ftcestudy** repo on GitHub and put the URL in `relay`:

```json
{ "relay": "https://script.google.com/macros/s/…/exec" }
```

Commit. The apps read this file each time someone sends a report, so no new build is needed.
Opening the Web app URL in a browser shows `{"ok":true,…,"tokenSet":true}` when everything is ready.

## Good to know

- **Spam limits:** at most 30 reports an hour and 150 a day across all users (change `MAX_PER_HOUR` / `MAX_PER_DAY`).
  The apps also allow each person 5 reports an hour.
- **Labels:** every report gets `beta`, a type (`bug`, `wrong answer`, `content`, `crash`, `enhancement`) and the
  platform (`web`, `android`, `ios`).
- **Turning it off:** set `relay` back to `""`. The apps fall back to GitHub's form.
- **After editing the script:** Deploy → Manage deployments → edit → Version: New version, so the same URL keeps working.
- When the token expires, make a new one and replace `GITHUB_TOKEN`.

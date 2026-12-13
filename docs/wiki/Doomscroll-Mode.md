# Doomscroll mode: practice breaks in social apps

Doomscroll mode turns scrolling time into study time. After a few minutes in Instagram, X, YouTube Shorts or TikTok, the app covers the feed with 1 to 3 practice questions from the exam you're studying. You answer, and the feed comes back.

## Android (FTCE Study app)

**Turn it on**

1. In FTCE Study, go to **Me → Open Doomscroll settings**.
2. Turn on **Doomscroll mode**.
3. Tap **Open Accessibility settings**, find **FTCE Study** (it may be under **Downloaded apps** or **Installed apps**) and turn it on. The app uses this only to see which app is on screen.
4. If Android says the setting is **restricted**: go back, tap **Open App info**, tap the **⋮** menu, choose **Allow restricted settings**, then try step 3 again.

The status card says **Blocker is on** when it's working. **Test a break now** shows you a break right away.

**Modes**

- **Strict:** the feed is blocked until you answer. No delays.
- **Passive:** you can delay once for 30 minutes. After that, everything you owe has to be done before you can scroll.
- **Screen time credits:** feeds stay locked until you earn screen time with correct answers. Mostly used with [StudyLock](StudyLock-for-Parents).

**Settings**

- **Timing:** how many minutes of scrolling between breaks, how many questions each break, how long a delay lasts, and the most questions you can owe at once.
- **Apps to interrupt:** Instagram, X, YouTube Shorts and TikTok by default; Facebook and Reddit are optional. On YouTube only Shorts is interrupted.
- **PIN lock:** with a PIN, nobody can change settings, switch to passive mode, or clear owed questions without it.
- **Practice now** answers questions ahead of time.

The questions come from the exam you're studying in FTCE Study and update on their own.

## iPhone: practice breaks with Shortcuts

iPhone doesn't let other apps cover Instagram or TikTok, but a Shortcuts automation can open 3 quick questions whenever you open a social app:

1. Open the **Shortcuts** app → **Automation** → **+** (New Automation).
2. Choose **App**, pick Instagram, TikTok, YouTube and/or X, choose **Is Opened**, and **Run Immediately**.
3. Add the action **Open URLs** with: `https://purpleninjaradish.github.io/Ftcestudy/app/#quick`
4. Save. Now opening one of those apps opens 3 FTCE questions first.

> The link opens in **Safari**, which keeps its own copy of FTCE Study, separate from the Home Screen app. Pick your exam and load the official material in Safari too, or study in Safari instead of from the Home Screen.

## Computer: the Chrome extension

The **Doom Scroll Study** Chrome extension does the same on a computer.

1. Download **https://github.com/PurpleNinjaRadish/Ftcestudy/releases/latest/download/Doom-Scroll-Study-Chrome.zip** and unzip it.
2. In Chrome open `chrome://extensions`, turn on **Developer mode**, click **Load unpacked**, and choose the **Doom-Scroll-Study** folder.
3. In FTCE Study, go to **Me → Copy question deck**. In the extension's **Settings**, paste it and click **Import pasted deck**.

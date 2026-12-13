# StudyLock for parents

**StudyLock** is the parent version of Doomscroll mode. Social apps stay locked until your child earns screen time by answering practice questions about what they're assigned, by the school or by you.

StudyLock is a separate Android app. (An iPhone version isn't available to download yet.)

## Install

1. On your child's Android phone, open **https://github.com/PurpleNinjaRadish/Doomscroll/releases/latest/download/StudyLock.apk**
2. Open the file and tap **Install**.
3. Open **StudyLock**, tap **Open Accessibility settings**, find **StudyLock** and turn it on. If Android says the setting is **restricted**, tap **Open App info → ⋮ → Allow restricted settings**, then try again.

## Set the rules

StudyLock starts in **Screen time credits** mode:

- **Each correct answer earns** a number of minutes.
- **Free minutes each day** before anything locks.
- **Most earned per day** caps the total.
- **Parent bonus:** tap **Give** to add minutes any time.

Under **Apps to interrupt**, choose which apps lock (Instagram, X, YouTube Shorts and TikTok by default; Facebook and Reddit are optional).

## Lock the settings

Set a **PIN** under **PIN lock**. With a PIN, settings, passive mode and clearing owed questions all need the PIN. To stop the app from being uninstalled, also use **Google Family Link**.

## Assignments

Add what the school or you assigned, and AI writes practice questions at your child's grade level:

1. Under **New assignment**, enter a title and subject, choose **From School** or **From Parent**, and pick the grade and number of questions.
2. Paste the assignment text or add a photo of the page.
3. Save. Turn assignments on or off; practice uses the ones that are on.

This needs an AI key: under **AI question writer**, pick a provider and paste a key (a free Gemini key comes from Google AI Studio). Assignment text and photos are sent only to that provider to write the questions.

If there are no assignments, StudyLock uses its **Question deck**. You can import a deck (JSON, or CSV with `question,A,B,C,D,answer,explanation,subtest`) or use the starter deck.

## Every day

Your child taps **Practice now** to earn screen time. The main screen shows banked minutes, what was earned today, and points.

## Problems

In the parent settings, tap **Report a problem**. See [Reporting a problem](Reporting-Problems).

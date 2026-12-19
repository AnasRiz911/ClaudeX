# ClaudeX for Android

Native Android app (Kotlin, Jetpack Compose, Material 3 with Material Expressive styling) to manage many Claude accounts from one place.

Created by **Anas Rizwan**. Legal contact: **anasrizz@proton.me**

> Unofficial tool. Not affiliated with or endorsed by Anthropic. Use it in line with Anthropic's terms and usage policies.

## Features

- **Unlimited accounts**, each with its own isolated sign-in (AndroidX WebKit profiles). ClaudeX never sees your password.
- **One-tap switching** from the top switcher row or the dashboard.
- **Dashboard** per account: Working, Ready, Limit reached or Sign in needed, current chat title, live reset countdown.
- **Usage bars**: session (5h) and weekly (7d) usage per account, on every account chip and on the dashboard cards, with reset countdowns. Approach credited to [Claude Counter](https://github.com/she-llac/claude-counter) (MIT), see THIRD_PARTY_NOTICES.md.
- **Notifications** when a limit resets or a task finishes. Tap one to jump to that account.
- **Auto-continue** (per account, off by default): taps Claude's "Continue" button at most once every 15 seconds.
- **Compose and upload**: write text and insert it into the chat box; attach files through Claude's own picker (native Android file chooser).
- **Background monitor** (foreground service) so notifications work with the app closed. Toggle in Settings.
- **Updates**: automatic check on launch and a manual button in Settings. Downloads the signed APK from GitHub Releases.

## Install

Download the latest `ClaudeX-android-X.Y.Z.apk` from [Releases](https://github.com/AnasRiz911/ClaudeX/releases) (tags `android-vX.Y.Z`) and allow installs from this source. Requires Android 8.0+ and a recent Android System WebView (110+ for separate sessions).

## App lock

Settings > App lock protects the app with a 6-digit PIN and, optionally, your fingerprint.

- **PIN**: never stored. Only a salted PBKDF2-SHA256 hash (120,000 rounds) is kept, together with all lock settings, in one blob encrypted with an Android Keystore key (AES-256-GCM, cannot be exported). Editing the app's files does not change anything.
- **Fingerprint**: unlocks through a separate Keystore key that only works right after a fingerprint check, and is invalidated if fingerprints are added. Your PIN always stays as the backup.
- **Wrong PINs**: five wrong tries start a waiting time (30 s, then 1, 2, 4 min and so on, up to 1 h) that survives restarts.
- **Scrambled keypad**: the digits change places every time. Springy Material keys.
- **Auto-lock**: immediately, 30 s, 1, 5 or 15 min after leaving the app. Opening a file picker or a system settings screen from ClaudeX does not lock it.
- **Hide in recent apps and block screenshots** (on by default).

What it does not do: the lock guards the screen. Your Claude sign-ins stay in Android's private app storage (protected by Android), and automation, alarms and notifications keep working while locked. Notifications can show a chat title, so use the phone's own lock-screen notification setting if that matters. The Keystore key is not backed up, so a restored backup never carries a lock with it. If you forget the PIN, clear the app's data in Android settings (this signs out all accounts).

## Memory and many accounts

Each loaded account is a full browser. To avoid out-of-memory crashes at most 3 stay loaded; the rest sleep (their last known status stays on the dashboard) and wake in turns about every 45 seconds. Sleeping accounts reopen on their last chat page.

## How status detection works

The app reads visible text and controls of each claude.ai page (stop button, limit message, Continue button). No private API is used. If Claude changes its page, detection may need an update. Reset times are only as accurate as the text Claude shows. Background detection is best effort: some phones restrict background apps, so exclude ClaudeX from battery optimisation.

Google sign-in is blocked inside any WebView by Google. Sign in to Claude with email instead.

## Build and release

Builds run on GitHub Actions (`.github/workflows/android.yml`).

```bash
git tag android-v1.0.1 && git push origin android-v1.0.1
```

That builds a signed APK and publishes it as a GitHub Release. Installed apps find it through the update check. Signing uses repository secrets `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Keep that key: updates only install over apps signed with the same key.

Local build: open `android/` in Android Studio, or run `gradle assembleRelease` with JDK 17 and Gradle 8.9.

## Layout

```
android/app/src/main/java/com/anasrizwan/claudex/
  Hub.kt          accounts, isolated WebViews, status polling, notifications, auto-continue
  Ui.kt           Compose screens and theme
  Updater.kt      GitHub Releases update check and install
  MonitorService.kt  foreground service
  MainActivity.kt, ClaudexApp.kt, Model.kt
```

## Tests

`android/tests/page-scripts.test.js` runs the scripts that read Claude's page (status, limit banner, draft check, send, usage screen) against mock pages in jsdom. It runs in CI before every build: `cd android/tests && npm install && node page-scripts.test.js`. It cannot replace testing against a real signed-in Claude page, whose markup can change.

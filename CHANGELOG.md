# Changelog

## 1.0.0
- Multi-account switcher with isolated sessions
- Dashboard with status, current chat and limit reset countdown
- Reset and task-finished notifications
- Optional auto-continue per account
- Compose and file upload into any account's chat
- Update check and auto-update from GitHub Releases

## Android 1.0.0

- First native Android release: unlimited isolated accounts, one-tap switcher, live dashboard with reset countdown, reset and finished notifications, auto-continue, compose and file upload, background monitor, GitHub auto-update.

## Android 1.0.1

- Fix: keyboard no longer covers the Claude input box; WebView now uses the Activity context for typing.
- Fix: reset time detection reworked; dashboard also reads the session timer from claude.ai/settings/usage and shows the used percentage.
- New: reset alarm per account (off, once, every time) that rings like a system alarm.
- New: after a reset, auto-fill custom text, attach a saved file and optionally press Send.
- Page is reloaded automatically once a limit time has passed.

## Android 1.1.0

- Prompt list per account (replaces the single text and file): add as many prompts as you like, each with an optional file. They stay on the device until sent. After a reset the first is entered; with auto-send on, the next follows each time Claude finishes answering.
- Dashboard: when Claude shows no reset time, a timer counts up from when the limit was hit.
- Existing single text and file are migrated into the list.

## Android 1.1.1

- UI: Automation is now a full-width bottom sheet with sectioned cards; limit timer on the dashboard is a clear highlighted block.

## Android 1.1.2

- Each account reopens the chat it was on after the app is closed, killed or updated, instead of the default Claude page.
- Accounts and prompts are saved immediately and mirrored to a second file; Android backup is enabled so a reinstall can restore them.

## Android 1.2.0

- New look: floating pill dock replaces the bottom bar, with a springy expanding selection.
- Springy, wobbly motion: tab transitions, account chips, cards, FAB and dock.
- Countdown is now an analog clock face (ring = time left, hands = reset time) with large digital digits, replacing the red block.

## Android 1.2.1

- Fix: crash right after an update (background service restart on Android 12+).
- Fix: headings and text were black on dark background after the new layout.
- Dock is now a true pill with high-contrast selected item; the add/compose button sits beside it instead of covering cards.
- Countdown is a small animated clock with a live second hand and compact timer.
- Attaching a file in Claude opens an in-app sheet (photos, files) instead of the system dialog.
- Updates download inside the app with a progress bar, then open the installer directly; no notification step.
- If the app ever crashes, the next start shows the error so it can be copied and fixed.

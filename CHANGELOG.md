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

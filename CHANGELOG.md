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

## Android 1.2.2

- Fix: crash when running 4 or more accounts. If a WebView's renderer process is killed (usually low memory) the app now survives and reloads that account.
- At most 3 accounts stay loaded at once; the others sleep and are woken in turns (about every 45 s) so they are still monitored. The account on screen is never put to sleep.
- On low-memory warnings the app frees every account except the one on screen. Chats reopen where you left off.

## Android 1.3.0

- Each workflow step can carry up to 6 files or photos (3 MB each) plus text. Files are attached one by one, then the text, then Send.
- Workflow steps can be reordered with up and down buttons.
- Run now starts the steps immediately, no reset needed; each next step is sent when Claude finishes the current one. Stop workflow cancels it.
- New switch: continue after every finished task, so the next step is sent whenever Claude finishes.
- Steps saved in 1.1.x with one file are migrated.

## Android 1.3.1

- Fix: crash (SecurityException) when a limit with a known reset time was detected. The exact-alarm permission is now declared, and the app falls back to a normal alarm instead of crashing if Android refuses it.

## Android 1.4.0

- Fix: false "limit reset" notifications. The app now keeps its own saved record of each limit and its reset time. A limit with a known reset time ends exactly then, even offline. Error pages, blank pages and pages still loading never change a limit.
- With no reset time known, a limit only ends after several clean page checks in a row, and the app ignores the old banner for a while after a reset.
- While the phone is offline nothing changes state. After a reset, saved prompts wait until the phone is online and the account page has loaded again.
- Crash reports: after a crash the next start offers Email to developer, Report on GitHub and Copy. The report has only the error, app version and phone model. Handled internal errors are also recorded instead of crashing.

## Android 1.4.1

- Tapping an account name always lands on Claude: if the account's page is anywhere else it returns to the main Claude page, and tapping the open account again goes to the main page.
- Only claude.ai opens inside the app. Links to any other site ask "Leave Claude?" with Stay on Claude (default) or Open in browser. Non-web links are blocked.

## Android 1.5.0

- Usage bars: each account chip shows a thin session (5h) bar, and each dashboard card shows Session (5h) and Weekly (7d) bars with percentages and reset countdowns. Numbers come from claude.ai's usage endpoint, read by the signed-in page (approach of Claude Counter, MIT, credited).
- The last known usage is saved and shown right after a restart.
- The session reset time from this endpoint also feeds the limit timer when the limit message shows no time.

## Android 1.5.1

- The area behind the floating dock on the Claude tab now takes Claude's own page colour, so the page seems to continue under the dock instead of a flat dark strip.
- Page styling injected into claude.ai: rounder, softer message box with an app-coloured focus border, app-coloured caret and selection, hidden scrollbars. New Settings switch "Match Claude to the app" turns it off.

## Android 1.5.2

- Fix: dashboard timers now show while offline. Saved limits are loaded onto the dashboard at start and kept up to date without internet; offline accounts show "Offline" instead of "Loading".
- Usage: the usage request falls back to the organisation list when the cookie is missing, accepts nested replies, and retries every 45 s. Settings has a Diagnostics card per account (page state, org cookie, HTTP status, fields returned). The dashboard says what it is waiting for, and the empty bar track is visible.
- Fix: the strip behind the dock no longer turns black on pages with a transparent background.

## Android 1.6.0

- New dashboard: overview card (accounts, ready, working, limited, sign-in, next reset across all accounts, average session usage, online state), filter chips, and richer account cards (avatar, chat title, status, usage bars, limit clock, queued steps, workflow state, alarm mode, when it was last checked).
- The account bar at the top is hidden on the dashboard and only shows on the Claude tab.
- Each card has a menu: Rename, Reload page, Automation, Remove account.
- Confirmation before deleting: removing an account (says what will be deleted) and deleting a workflow step.

## Android 1.6.1

- Fix: false "task finished" notifications. Claude is only treated as finished after about 15 seconds of no activity (it can briefly show no stop button between steps).
- Reloading or recreating an account's page no longer counts as finishing; finish alerts are ignored for 30 seconds afterwards.
- An account that is working is never put to sleep to save memory.
- "Stop" buttons and Claude's streaming marker are both recognised as working.
- Workflow steps wait for Claude to finish before typing into the page.

## Android 1.7.0

- Auto checker: the app verifies each account's sign-in (session active or expired), usage and exact reset times about every 45 seconds, re-checks everything the moment the phone comes back online, and has a Check all now button on the dashboard.
- Remembers across offline and restarts: last known status and chat, session check result and time, usage percentages with exact weekly and session reset times, and when each was last updated. Saved details are marked "saved" while offline.
- Exact reset details: usage rows show time left plus the exact reset time (date and time for the weekly reset), and say when a window has passed and is refreshing.

## Android 1.7.1

- Usage: the session and weekly figures are now read from every place Claude's reply may keep them (five_hour / seven_day, message_limit windows, nested), with percent or fraction values and reset times as text or epoch seconds.
- When no figure is found the account card says why, and Settings > Diagnostics shows the raw five_hour and message_limit values Claude returned.
- Usage panel restyled to match the app: a tonal rounded panel with clearer bars; the thin bar on each account chip is easier to see.

## Android 1.7.2

- Usage: Claude now returns `five_hour = null`, so the app scans the whole usage reply (objects and lists, including the newer limits and meter fields) for session and weekly windows, in any of the naming styles seen so far.
- Backup: when the reply has no figures, the app reads the numbers from Claude's own usage screen text ("Current session", weekly), one account at a time. The reader browser is destroyed right after use, so memory stays low.
- Diagnostics now lists every non-null field Claude returned and what the usage screen text showed, so a missing figure can be traced exactly.
- Fix: automation never ran in the background. The CPU is now kept awake while a limit with automation is active or a reset action is waiting; an exact-time alarm starts the reset handling even when the phone sleeps; and a network callback runs waiting actions the moment a connection returns.
- Fix: a reset noticed while offline was dropped after 30 minutes. Waiting reset actions now last 12 hours and survive app restarts.
- A banner and Diagnostics line warn when Android battery optimisation is limiting the app, with an Allow button.
- Each account card and Diagnostics show what automation is doing ("limit ended, waiting for page", "sending step ...", "waiting: Claude is still working").

## Android 1.8.0

- Background-safe engine: one catch-up routine that every wake-up path runs (app start, connection returning, reset-time alarm, 15-minute keep-alive job, reboot, app update), so nothing is missed.
- Survives process death: a WorkManager keep-alive restarts the app every 15 minutes and, whenever something is waiting, as soon as any network is available. Boot and update restart the monitor and put alarms back from saved limits.
- Saved progress: running workflows continue after a restart; a step that was already sent is never sent twice; duplicate sends are blocked; a workflow resumes when Claude is idle even if the "finished" moment was missed while offline.
- A connection only counts as online when it really reaches the internet (validated).
- Settings: Background safety card (battery, notifications, exact alarms, monitor heartbeat, waiting actions) with fix buttons, and an Automation log with Copy.

## Android 1.8.1

- Fix: queued steps did not send when the session was simply ready. "Continue after every finished task" only reacted to a task finishing and never started on its own. It is now "Send steps whenever the session is ready": when the account has been ready for about 20 seconds with nothing typed in the message box, the next step is sent, and it keeps going after each finished task.
- The account card and Diagnostics show why it is waiting ("session ready, starting in a few seconds", "there is text in the message box", "Claude is still working", "message box not found").

## Android 1.8.2

- Fix: a normal chat reply (or your own message) that mentioned "usage limit" or "limit reached" was treated as a real limit, causing false limit timers, alarms and blocked automation. Limit banners are now read only from outside the chat messages (not messages, code or the message box), and a new limit must be seen on two checks in a row.
- New: "Clear limit (mark ready)" in an account's menu for a false or stuck limit; the same banner is then ignored for 15 minutes.
- Fix: "online" no longer requires Android's connection validation, which could stay false on some networks and stall every check. Validation is only used to trigger the catch-up when a connection returns.
- Page scripts are now tested in the build against mock Claude pages (idle, working, limit banner, replies mentioning limits, login, error page, send, continue, draft check, usage screen); a failing test stops the release.
- Fix: a Claude reply (or your own message) that merely mentions "usage limit" or "limit reached" was treated as a real limit. Limit banners are now read only from outside the chat messages, code blocks and the message box, and a new limit must be seen on two checks in a row.
- New: "Clear limit (mark ready)" in the account menu for a false or stuck limit.
- Fix: "online" no longer waits for Android's connection validation, which could stall everything on some networks.
- Usage: understands the used_percentage / resets_at_epoch field names used by Claude Code's limits block, and ignores a percent field that carries a timestamp. When Claude returns no figures the card says so and notes that limit timers still work.
- The page scripts are now tested against mock Claude pages on every build (limit banners, false positives, working state, message box, send and continue buttons, usage screen).

## Android 1.9.0

- Usage meter for accounts where Claude reports no usage figures (free plans): counts the messages you send in each window, learns the limit from the times you hit it, and shows "N of ~M messages" with a bar, when the window started and an estimated reset. It replaces the "waiting for data" text on those accounts.
- Set your own message limit per account from the card menu; a false limit that you clear is not used for learning.
- A notification when about 80% of the estimated limit is used. The meter also drives the thin bar on each account chip.
- Estimate only: other devices and the Claude app are not counted, and free limits vary with demand and message length.

## Android 1.9.1

- The usage estimate now shows everywhere usage is shown: a message count on each account chip until a limit estimate exists, the Overview average (figures and estimates) plus total messages counted, and the dashboard cards.
- Accounts that are limited show "Limit reached" with a full bar, the exact reset time and how many messages it took, instead of "0 sent".
- When Claude reports no usage window, the card now explains it using Claude's own meter thresholds (its meter only shows from 70%).
- The Automation log no longer fills with repeated recovery and connection lines.

## Android 1.10.0

- App lock: 6-digit PIN with a scrambled, springy Material keypad, optional fingerprint unlock, auto-lock timeout (immediately to 15 min), brute-force waiting times, and hiding the screen in recent apps and screenshots.
- Stored safely: the PIN is never saved, only a slow salted hash, inside a blob encrypted with a non-exportable Android Keystore key. Fingerprint uses a separate hardware-backed key.
- Automation, alarms and the background monitor keep running while the app is locked.

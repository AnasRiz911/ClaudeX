# ClaudeX

Multi-account switcher and live dashboard for Claude, with a Material Expressive interface.

Created by **Anas Rizwan**. Legal contact: **anasrizz@proton.me**

> Unofficial tool. Not affiliated with or endorsed by Anthropic. You are responsible for using it in line with Anthropic's terms and usage policies.

## Platforms

- **Android** (native, Material Expressive): see [android/README.md](android/README.md). APKs are on [Releases](https://github.com/AnasRiz911/ClaudeX/releases) under tags `android-vX.Y.Z`.
- **Desktop** (Windows, macOS, Linux, Electron): this folder, tags `vX.Y.Z`.

## Features

- **Unlimited accounts.** Add as many as you want. Each gets its own isolated sign-in (separate browser session), so you sign in to Claude yourself and ClaudeX never sees or stores your password.
- **One-click switching** from the rail or the dashboard.
- **Live dashboard.** Per account: Working, Ready, Limit reached or Sign in needed, the current chat title, and a countdown to the limit reset.
- **Notifications** when a limit resets or a task finishes. Click one to jump to that account.
- **Auto-continue** (per account, off by default). Clicks Claude's "Continue" button on long-running replies, at most once every 15 seconds.
- **Compose and upload.** Write a message, attach files, and place them in the chat box of any account. You press Send.
- **Updates.** Check for updates in About, plus automatic background checks from GitHub Releases.

## How status detection works

ClaudeX reads the visible text and controls of each claude.ai page (stop button, limit message, "Continue" button). It does not use any private API. If Claude changes its page, detection may need an update. Reset times are only as accurate as the text Claude shows.

## Run from source

```bash
npm install
npm start
```

## Release and auto-update (GitHub push)

Versioning follows [Semantic Versioning](https://semver.org). See [CHANGELOG.md](CHANGELOG.md).

```bash
npm run release     # bumps patch version, commits, tags vX.Y.Z and pushes
```

Pushing a `v*` tag triggers `.github/workflows/release.yml`, which builds Windows, macOS and Linux installers and publishes them to GitHub Releases. Installed apps fetch the new release automatically via `electron-updater`.

Note: macOS builds are unsigned, so macOS auto-update needs an Apple Developer signing certificate before it will work there.

## Privacy

Account names and toggles are stored locally in your user data folder. Sign-in sessions live in Electron's local session storage. Nothing is sent to any server except claude.ai and GitHub (update checks).

## License

MIT. See [LICENSE](LICENSE).

## Developer

**Anas Rizwan** · [@AnasRiz911](https://github.com/AnasRiz911) · [anasrizz@proton.me](mailto:anasrizz@proton.me)

## Legal

ClaudeX is an unofficial tool, not affiliated with or endorsed by Anthropic. "Claude" and "Anthropic" belong to Anthropic. Provided "as is", without warranty. Legal enquiries: [anasrizz@proton.me](mailto:anasrizz@proton.me).

Copyright © 2026 Anas Rizwan.

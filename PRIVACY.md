# Privacy Policy — pocket Dev

Last updated: 2026-12-15

**pocket Dev** (`com.pocket.dev`) is a local-first Android development workspace. This policy describes what pocket Dev does with your data.

## What stays on your phone

- Projects, source files, chats, settings, credentials and backups are stored on this device.
- The embedded Linux runtime (PRoot + Ubuntu rootfs) runs entirely on-device. No account is required and no analytics or telemetry are collected.
- API keys and provider tokens you save are stored locally on the device.
- Anime Studio content — generated art, voice recordings, and exported videos stay on this device unless you share them.

## What pocket Dev sends over the network

Only when you explicitly use a feature:

- **AI provider requests** — prompts and project context are sent to the AI provider you configured (Anthropic, OpenAI-compatible, custom endpoints, etc.). No data is sent to pocket Dev servers — pocket Dev has no backend.
- **Runtime and agent downloads** — the Linux runtime, toolchains and agents you install are downloaded from their upstream release pages.
- **App updates** — the in-app updater checks the project's GitHub releases for new versions when you ask it to.

## Permissions

- **Notifications** — progress/completion notifications for background tasks (optional; never required to use the app).
- **Storage / folder access** — only folders you pick via the system folder picker, or the broader storage grant you may choose for the Storage panel. File access stays inside the app.
- **Install unknown apps** — only used when you choose to install an in-app update.

## Backups

Backups (`.mhbackup`) are created by you on this device. You can optionally encrypt them with a password you choose. pocket Dev never uploads backups.

## Your control

You can delete projects, remove stored providers, and uninstall the app at any time. Uninstalling removes all app data from the device.

## Contact

Questions about this policy: open an issue or discussion in the pocket Dev repository.

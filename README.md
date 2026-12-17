# pocket Dev

**pocket Dev** is a local-first Android development workspace that runs in your pocket. It bundles a self-contained Linux userspace (PRoot) with a Jetpack Compose UI, letting you create, edit, and build software projects directly on an ARM64 Android device — no root, no unlocked bootloader, and no external terminal app required.

## What it is

- **Project workspace**: create new projects or bring existing folders from device storage.
- **Integrated terminal**: agent-driven, read-only command stream inside each project.
- **Project preview**: live preview for web and hyperframe projects; Android apps can be built and installed from a project.
- **AI agents**: on-demand agent installation from a catalog (nothing built in — you choose what to install).
- **Custom providers**: unlimited LLM provider profiles with failover.
- **JCode teams**: multi-agent orchestration when JCode is installed.
- **Anime Studio**: animation workspace with live preview, sketch canvas, voice/SFX, and export tools (integrated with agents via MCP).
- **IDE**: edit and run Python/Node/shell/PHP/Ruby files in the sandbox.

## Requirements

- ARM64 Android device, Android 10 (API 28) or higher.
- Storage permission to access `/sdcard` for project folders.

## Getting started

1. Install the debug or release APK.
2. Open the app — first launch shows zero agents (by design).
3. Create a new project or bring an existing one via the folder picker.
4. Open Agents from the drawer and install the agent(s) you want to use.
5. Open a project to start the terminal and preview.

## Project structure

```
app/src/main/java/com/pocket/dev/   # Kotlin source (pocket Dev package)
app/src/main/jniLibs/arm64-v8a/     # Native PRoot loader libraries
dist/runtime-bundles/               # Optional offline runtime bundles
```

## License

Apache-2.0. See `LICENSE` for full text.

## Security notice

pocket Dev executes code inside a local Linux environment. Only run projects and dependencies you own or trust. PRoot is an isolation layer, not a hardened security jail.

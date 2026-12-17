# TODO — বাকি কাজ

> তৈরি: 2026-12-14
> Note: এই file repo-র অবস্থা থেকে আলাদা — commit/push করা হয়নি, শুধু local tracked list.
> Pocket Dev rebuild-এর details: `docs/POCKET_DEV_PLAN.md`

## ইতিমধ্যে শেষ
- [x] Anime Studio Task 1–5 (tools_catalog, rust engine, voice/SFX, Lightpanda+MediaCodec, MCP server)
- [x] Anime Studio Task 6 কোড ও UI integration (AnimeStudioScreen + PocketDevApp nav)
- [x] DeepSeek Harness (DSH) removal

## Anime Studio closeout (Pocket Dev শুরু করার আগে)
- [x] `AnimeStudioScreen.kt` + `PocketDevApp.kt`-এর diff review করা — Settings button (`/* TODO */`) বাদ দেওয়া হয়েছে
- [ ] Review শেষে fix দুটো commit করা
- [ ] Push দিয়ে GitHub Actions CI-তে `./gradlew testDebugUnitTest lintDebug assembleDebug` green কিনা যাচাই করা
- [x] `TODO_ANIME_STUDIO.md` update করা — Task 6 done হিসেবে চিহ্নিত, আর আলাদা `PagesScreen.kt` না বানিয়ে integration `PocketDevApp.kt`-তেই করা হয়েছে এটা নথিভুক্ত করা

## Pocket Dev Rebuild (POCKET_DEV_PLAN.md অনুযায়ী হুবহু, ১২ task)
- [x] Task 1: Rename to pocket Dev — package `com.pocket.dev`, branding, README/privacy rewrite | verify: CI green
- [x] Task 2: Strip languages, quick project, project types, whats-new | verify: CI green
- [x] Task 3: New project model + SAF folder picker | verify: CI green
- [x] Task 4: New home screen (glass, grid, agent pill) | verify: CI green (run 49457782087) — phone scroll test বাকি
- [x] Task 5: Read-only agent terminal (AntiGem style) | verify: CI green (run 49460257176)
- [x] Task 6: Real project preview (web, hyperframes) | verify: CI green (run 49462225505) — Android preview deferred
- [x] Task 7b-1: Catalog agent installer (npm/pip/tarball) with install/uninstall/progress | verify: CI green (run 49465418934)
- [x] Task 8: Unlimited custom providers | verify: CI green (run 49470505635) (save/load/migrate via ProviderProfileTest JSON round-trip)
- [x] Task 9: JCode-only teams | verify: CI green (run 49474565201) (TeamStateMachineTest + SwarmStatusParserTest + JcodeLaunchConfigTest)
- [x] Task 10: Storage / Documents / Hyperframes panels | verify: CI green (run 49478470704) (StorageFilesTest + HyperframesBundleTest)
- [x] Task 11: Slim startup, drop legacy screens, shrink APK | verify: CI green (run 49496746208, APK artifact 21.9 MB < 25 MB)
- [x] Task 12: Final verification + release | verify: CI green (run 49502438076); release v1.0.0 (run 49503609250) green, aapt2 badging OK; release এখন **draft**। APK 53.2 MB (DEX ~50 MB, isMinifyEnabled=false) + unsigned। পরে: minify চালু করে trim + keystore দিয়ে signed v1.0.1 re-release।

## Final verification (Task 12)
- [ ] Full CI green
- [ ] Release APK v1.0.0 (signing keystore সহ)
- [ ] aapt2 dump badging-এ `com.pocket.dev`
- [ ] Phone-এ install করে screenshot

## v2 (AntiGem-style design + FreeLLMAPI spine) — 2026-12-15
- [x] Task 1: R8 minify + shrink (release APK আগে 53.2MB → minify-এ 4.6MB; sandbox bundled-এর পর ~37MB) | CI green
- [x] Task 2: Agent pre-download বন্ধ — first-run শুধু core, agent on-demand | CI green (5f96b8d)
- [x] Task 3: Design v2 tokens (PocketDesign.kt, glass, unified violet light theme) | CI green (5926760)
- [x] Task 4: Back button everywhere (toolbar + system, panels/AnimeStudio fix) | CI green (4847b50)
- [x] Task 5: Bundled sandbox.tar.gz (assets) = core rootfs, first setup-এ extract; Download-folder search বাদ | CI green (f4e09b8)
- [x] Task 6: FreeLLMAPI provider + model fetch/custom + agent env routing | CI green (091e84f + fix 13b6b22)
- [x] Task 7: FreeLLMAPI server bundle (stock, CI, sha pinned) + sandbox-এ 127.0.0.1 service + 5 built-in keyless seed (kilo/ovh/aihorde/halx/aisense) | bundle run success, CI green (14122bb, d60240f)
- [x] Task 8: Native dashboard (login/keys/unified key/start-stop) | CI green (f0c7d5f)
- [x] Task 9: IDE tab (edit + run python/node/shell/php/ruby) | CI green (3330a26 + fix 47fc3da)
- [x] Task 10: Preview auto-refresh (mtime signature poll) | CI green (fd46a6a)
- [x] Task 11: v1.0.1 release (run 49594914000 green, aapt2 OK, APK 37.5MB unsigned) — release **draft** (v1.0.0-এর মতো)

## বাকি / খেয়াল রাখা
- [ ] Phone-এ v1.0.1 install করে runtime test: sandbox extract → Node/git apt install → Claude agent on-demand download → FreeLLMAPI gateway start (17MB bundle download) → chat smoke test
- [ ] Signed release: keystore দিলে MH_UPLOAD_* secrets দিয়ে signed re-release (এখন unsigned)
- [ ] পুরনো core/claude bundle download URL (runtime-2026.09.4 release-এ এখন sandbox fallback বন্ধ হলে core asset নেই) — online fallback path শুধু asset মিসিং হলেই লাগে

Rule: একটা task শেষ = commit + push + CI green, তারপর পরের task.

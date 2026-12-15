# TODO — বাকি কাজ

> তৈরি: 2026-12-14
> Note: এই file repo-র অবস্থা থেকে আলাদা — commit/push করা হয়নি, শুধু local tracked list.
> Pocket Dev rebuild-এর details: `docs/POCKET_DEV_PLAN.md`

## ইতিমধ্যে শেষ
- [x] Anime Studio Task 1–5 (tools_catalog, rust engine, voice/SFX, Lightpanda+MediaCodec, MCP server)
- [x] Anime Studio Task 6 কোড ও UI integration (AnimeStudioScreen + PocketDevApp nav)
- [x] DeepSeek Harness (DSH) removal

## Anime Studio closeout (Pocket Dev শুরু করার আগে)
- [ ] `AnimeStudioScreen.kt` + `PocketDevApp.kt`-এর uncommitted fix diff review করা
- [ ] Review শেষে fix দুটো commit করা
- [ ] Push দিয়ে GitHub Actions CI-তে `./gradlew testDebugUnitTest lintDebug assembleDebug` green কিনা যাচাই করা
- [ ] `TODO_ANIME_STUDIO.md` update করা — Task 6 done হিসেবে চিহ্নিত, আর আলাদা `PagesScreen.kt` না বানিয়ে integration `PocketDevApp.kt`-তেই করা হয়েছে এটা নথিভুক্ত করা

## Pocket Dev Rebuild (POCKET_DEV_PLAN.md অনুযায়ী হুবহু, ১২ task)
- [x] Task 1: Rename to pocket Dev — package `com.pocket.dev`, branding, README/privacy rewrite | verify: CI green
- [x] Task 2: Strip languages, quick project, project types, whats-new | verify: CI green
- [x] Task 3: New project model + SAF folder picker | verify: CI green
- [x] Task 4: New home screen (glass, grid, agent pill) | verify: CI green (run 49457782087) — phone scroll test বাকি
- [x] Task 5: Read-only agent terminal (AntiGem style) | verify: CI green (run 49460257176)
- [x] Task 6: Real project preview (web, hyperframes) | verify: CI green (run 49462225505) — Android preview deferred
- [ ] Task 7: Catalog-driven agents, nothing built-in (catalog.json + AgentInstaller) | 7a done: catalog.json + parser + Agents screen + unit test (CI green run 49463497640) · 7b বাকি: AgentInstaller/generic-cli
- [ ] Task 8: Unlimited custom providers | verify: save/load/migrate test
- [ ] Task 9: JCode-only teams | verify: team state machine unit test
- [ ] Task 10: Storage / Documents / Hyperframes panels
- [ ] Task 11: Slim startup, drop legacy screens, shrink APK | লক্ষ্য: APK < 25 MB
- [ ] Task 12: Final verification + release

## Final verification (Task 12)
- [ ] Full CI green
- [ ] Release APK v1.0.0 (signing keystore সহ)
- [ ] aapt2 dump badging-এ `com.pocket.dev`
- [ ] Phone-এ install করে screenshot

Rule: একটা task শেষ = commit + push + CI green, তারপর পরের task.

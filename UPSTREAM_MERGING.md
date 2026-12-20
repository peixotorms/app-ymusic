# Maintaining this fork

Last reviewed: 2026-12-18.

This is the preservation guide for merging changes from [ymusic-io/YMusicV4](https://github.com/ymusic-io/YMusicV4) into [peixotorms/app-ymusic](https://github.com/peixotorms/app-ymusic). [CHANGELOG.md](CHANGELOG.md) records user-facing changes; this guide records implementation boundaries, intentional removals, and regression checks. Update both when the fork changes.

## Baseline and release policy

The fork started from upstream 4.0.16 (release commit `834802d116913150c7e660361de1ab1679dcdf17`). It was last synced on 2026-12-18 with upstream **4.0.29**, upstream commit `ea69b06b4` (2026-12-13). The sync before that stopped at `80956c5c45ad09def58bb2f50c12329cdbba092d` (upstream's 2026-11-04 merge). These identify the recorded baseline, not a claim that upstream has stopped changing.

The bundles use upstream's revisions as of the last sync, engine 107 and player 156, in `buildSrc/src/main/kotlin/Dependencies.kt` (user decision, 2026-12-18: follow upstream's numbers at each sync). The bundles still contain this fork's JavaScript changes, so they are not identical to upstream's bundles with the same numbers. Build without upstream's bundle signing key (`bundle.signing.public.key` empty) so that a remotely published upstream bundle cannot replace them.

Keep `origin` pointing to this fork and `upstream` pointing to the original. Preserve fork commits by merging upstream into a temporary local branch; only `master` is ever pushed, and the temporary branch is deleted afterwards. A clean merge does not establish that the behaviors below still work.

Current user decisions:

- The app version follows the upstream release last synced with (user decision, 2026-12-18, replacing the earlier rule to stay on 4.0.17). A fork-only release between syncs raises the last number by one (user decision, 2026-12-19): the sync release was **4.0.29**, version code 39, and the library-sync release is **4.0.30**, version code **40**. The version code goes up by one with every release. At the next sync, use the upstream version if it is higher than the fork's last release, otherwise the fork's last release plus one.
- This fork is Android only (user decision, 2026-12-18). Publish exactly one Android ARM64 APK. No desktop or iOS release, extra architectures, standalone JS assets, or checksum files. GitHub's automatic source archives are separate platform-provided links.
- App updates are manual. Do not restore app update checking or installer downloads from upstream.
- Temporary checkouts, probes, caches, emulator files, and build output belong under `/tmp`; keep the working source checkout clean.
- Preserve signing identity and credentials outside the repository. Never add tokens, cookies, keystores, machine-specific configuration, or signed-in test captures to source control.

## Upstream features left out

Decided by the user on 2026-12-18. Do not bring these back in a later sync without a new request.

| Left out | How it is kept out |
| --- | --- |
| ymix live rooms, ymusic accounts, tickets, Buy me a coffee, Premium and donor badges | Upstream added all of it in the merge `cca1ec52c` (`feat/ymix-accounts`) plus the fix merges `2d601157f` and `28c6f132e`. The 4.0.29 sync reverted those three merges on top of upstream (commits `72ba5d9cb`, `f2c28df45`, `7d229ac90`) and merged that result instead of `upstream/master`. Because the reverts are in this fork's history, a later `git merge upstream/master` keeps the feature out; new upstream work on ymix will show up as conflicts or as new files (`ymix/`, `ymusic-account/`, `Ymix*.kt`, `Ymusic*.kt`, `StoreBilling.kt`, `SupporterClaim.kt`, `SupportStore.kt`) and must be removed again. The older `ymix` names in `kmpFfmpeg` (an ffmpeg proxy protocol) predate the fork and are unrelated. |
| In-app updater | `AndroidAppUpdates.kt` stays deleted, the manifest has no `REQUEST_INSTALL_PACKAGES`, and the shells pass no `updates` to `AppGraph`, which hides the shared update UI. |
| Crash reporting and usage statistics | `SentryProps.kt` stays deleted; no Sentry build fields, no telemetry start-up calls, no Privacy section in Settings. |
| Fill-screen (aspect stretch) in full-screen video | `AppGraph.videoFillScreen` and its button stay removed. |
| Upstream's random-pick shuffle | `Queue.kt` keeps the fork's visible reorder; upstream's `peekShuffled` path is not merged. |
| Writing to the YouTube account: likes, dislikes, saving or editing playlists | The app keeps likes, Kids and playlists in its own library (see "Own library" below) and only reads from YouTube. `VideoRatings.kt`, `YtPlaylistDialogs.kt` and the Kotlin wrappers `rateVideo`, `rateMusicVideo`, `extractMusicVideoRating`, `savePlaylist` and `YtPlaylistEdit.kt` stay deleted. The matching engine-js commands are still inside the bundle, because the bundle revisions follow upstream, but nothing calls them. Channel subscribe and comment actions are unchanged. |
| Feedback screen, the signed-in Account library tab, Discover's Recommended/Top tracks/Music tabs | `FeedbackScreen.kt`, `Feedback.kt`, `AccountLibrary.kt` stay deleted; the drawer has no Feedback, Donate or Telegram entry. |

The navigation shell is the fork's own since 2026-12-19 (modes, per-mode tabs, bottom bar; see "Modes and navigation" below). Upstream changes to `App.kt`, `Drawer.kt`, `Rail.kt`, the Discover tabs or `YtMusicScreen.kt` are considered one by one, never taken wholesale.

### Removed from the source: everything that is not the Android app

Removed on 2026-12-18. Android TV and Android Auto are part of the Android app and stay.

| Removed | Notes for the next sync |
| --- | --- |
| `desktopRust/` (upstream's Rust desktop app) | Upstream changes it constantly. Every sync reports these files as "deleted by us" conflicts; resolve with `git rm -r desktopRust`. |
| `desktopApp/` (the Kotlin desktop app) and `include(":desktopApp")` | Same: `git rm -r desktopApp`, and keep it out of `settings.gradle.kts`, the root `syncEngineJs` task and the workflow's test list. The logo it held is now `.github/ymusic.png`. |
| `iosApp/`, `iosAppKotlin/` and `include(":iosAppKotlin")` | Same. |
| `telemetry/` and `include(":telemetry")` | The crash-reporting module; only the desktop app still used it. |
| `spikes/`, `tools/`, `docker/`, `docker-compose.yml` | iOS/macOS experiments, desktop dev scripts and the Linux native test image. |
| `.githooks/commit-msg`, `.github/certum-sign.sh`, `.github/update-config.mjs` | The "Rust: ported" commit rule, Windows code signing, and the update-manifest generator. |
| Desktop jobs in `.github/workflows/release.yml` | The workflow builds the Android ARM64 APK, runs the JVM unit tests, and publishes the APK. |
| iOS, macOS and Linux native targets in the shared modules | The `with…Targets()` helpers in `buildSrc/.../KmpTargets.kt` and every call to them, the native source sets (`iosMain`, `appleMain`, `nativeMain`, `nonJvmMain`, `linuxMain`, `macosMain`, `posixMain`, `desktopMain` and their tests), the cinterop `.def` files, the per-target static-library tasks in `mse/build.gradle.kts` and `quickjs/build.gradle.kts`, and `kmpTargets` in `gradle.properties`. At a sync, upstream edits to those folders show up as "deleted by us": `git rm` them. If a module build file conflicts, keep the fork's side (no native targets) and take upstream's dependency or Android changes. |
| Desktop playback C code in `mse/native` and its host build | `file_av*`, `vpresent_jni.c`, `vpresent_frames.c`, the Direct3D (`*d3d11*`), VideoToolbox (`*_vt*` except `mse_vt.c`), PulseAudio/WinMM (`aq_*.c`) and Vulkan/VAAPI (`mse_hwdev*.c`, `vpipe_hw_*.c`) sources, everything after the Android block in `mse/native/CMakeLists.txt`, and the `mseCmake*` / `bundleMseJniLib` tasks in `mse/build.gradle.kts`. The CMake project now refuses a non-Android configure. The headers stay: the shared C files include them. No unit test used this library. |
| `androidApp/.../SupportApp.kt`, the `com.kdev.ymusic.support` package query, `refreshPremium()` | Upstream's "Support Development" Play Store app check, which showed a PREMIUM badge and opened its donation screen. The shared UI's `premium` flag stays at its default `false`. |
| Upstream's share domain | Share produces plain `https://www.youtube.com/...` links (`youtubeShareLink` in `SongActions.kt`), not `www.ymusicapp.com` ones, and the manifest no longer registers the app for `ymusic.io` / `ymusicapp.com` links (user decision, 2026-12-18). YouTube and `youtu.be` links still open in the app. |
| `playground/`, `playground-android/` | Upstream's engine test lab. Not part of the app. |
| `compat/` and the `compat-bundles` / `compat` workflow jobs | They check that a new JS bundle still runs on older shipped apps, which matters only when bundles are pushed remotely. This fork's builds set no remote config URL and no bundle key, so the app runs only the bundles inside the APK. Bring it back if remote bundles are ever enabled. |
| `secrets.enc`, `encrypt.sh`, `decrypt.sh` | Upstream's passphrase-sealed build secrets; the fork never had the passphrase. Signing keys come from repository Actions secrets ([BUILDING.md](BUILDING.md)). |
| `:kmpHttp:curl`, `:kmpHttp:json-benchmark`, `buildSrc/.../HostNativeLibrary.kt`, `KmpHttpCommon.gradle.kts` | Native-only HTTP engine, a macOS benchmark, and their build helpers. |

Kept on purpose:

- The **JVM target** of the shared modules (`jvmMain`, `jvmTest`, `jvmCommonMain`, `skikoMain`). It is not a desktop app. The unit tests run on it, on the build machine, and the release workflow runs them before publishing.
- The host (build-machine) build of `quickjs/native`: the engine unit tests run real JavaScript through it. Its small Windows and macOS branches stay so the tests can run on any development machine.
- `kmpHttp/test-server`, the local HTTPS server the HTTP library's unit tests talk to.

Fork-only engine error codes live in `E28xxx` so they cannot collide with codes upstream assigns later. The rating codes moved there from E20165–E20167 in the 4.0.29 sync; own-library, Shorts, shuffle and import codes are E28010–E28015, sync codes E28016–E28019.

## Changes to preserve

Paths in this table are repository-relative. They identify ownership and likely conflicts; follow calls into the module documentation before resolving a conflict.

| Area | Fork behavior / merge invariant | Main implementation |
| --- | --- | --- |
| Android identity | Launcher name **YMusic**; release ID `io.github.peixotorms.ymusic`, debug ID with `.debug`. Keep the source namespace `io.ymusic.android`. Authorities and private storage follow the application ID. This permits a separate installation alongside upstream. Preserve the signing key for updates. | `androidApp/build.gradle.kts`, `androidApp/src/main/AndroidManifest.xml`, `androidApp/src/main/res/values/strings.xml`; [identity details](androidApp/README.md#fork-identity-and-upstream-merges) |
| Distribution | Three installers only, signed Android releases, consolidated dated notes, stable release name. ARM64 selection must reach all Android native dependencies, not just APK splitting. The shared modules target Android and the JVM (unit tests) only. | `.github/workflows/release.yml`, `buildSrc/src/main/kotlin/FfmpegBuild.kt`, `quickjs/build.gradle.kts`, `mse/build.gradle.kts`, app Gradle files; [building](BUILDING.md) |
| Manual updates | The Android app does not create an app updater. No installer permission/receiver or update controls. Engine/player bundle configuration is a separate mechanism; do not accidentally replace the fork's playback changes through an incompatible bundle. | Android application wiring, deleted `AndroidAppUpdates.kt`, `SettingsScreen.kt`, `AppGraph.kt`; [Android updates](androidApp/README.md#app-updates) |
| Privacy and links | Automatic crash reporting and anonymous usage-stat sending are removed from the shells and menus. Local logs remain. The Feedback screen is removed. Source, issue and privacy links belong to this fork. Do not reconnect upstream reporting SDKs, mail, Telegram, or donation actions. Functional network services still exist. | `YMusicApplication.kt`, app dependency/ProGuard files, `SettingsScreen.kt`, `AppLinks.kt`, `OpenSourceLicenses.kt`, `TERMS.md`, build identity/Sentry configuration |
| Android Auto | Media3 discovery and the media browser existed upstream. Preserve the fork identity, early service initialization, the mode-based browse tree, own-library Like and Kids actions, and Cast session integration. The host can remember its own tab. Sideload discovery may require Android Auto's Unknown sources setting on the phone; that is not a manifest-only fix. | Android `PlaybackService.kt`, `MediaBrowseTree.kt`, manifest and automotive resources; [car docs](androidApp/README.md#android-auto-discovery-and-testing) |
| Modes and navigation | Two modes, **YT Music** and **YouTube**, picked in the drawer or rail; Jellyfin and Radio are listed greyed out until they exist. Each mode has its own tabs (YT Music: Home, Explore, New, Downloads, History, Library; YouTube: Home, Explore, Shorts, Subscriptions, Downloads, History, Library), its own search, play history and shuffle. Under the mini player sits a four-button bar: Home, Search, Shuffle, History, acting on the current mode. The drawer's App group holds the Offline library switch, Account and Settings. Local device files are reached from YT Music's Library tab. The app starts in the last mode used, YT Music by default; Back at a mode's root leaves the app. The car's browse root has the same four tabs (Jellyfin and Radio empty). | `App.kt`, `AppMode.kt`, `ModeScreen.kt`, `Drawer.kt`, `Rail.kt`, `Shorts.kt`, `MediaBrowseTree.kt`; [shared UI](commonUi/README.md) |
| Offline | The Offline library switch or airplane mode limits a mode to what is downloaded: online tabs show "You are offline" with a link to Downloads, search looks only at downloads, Shuffle and History play downloads. Without a network but with neither set, cached pages stay, a "Network not available" notice stays up, the connection is rechecked every five seconds, and a failed feed or playback continues when it returns. | `Connectivity.kt`, `AndroidNetworkStatus.kt`, `App.kt`, `ModeScreen.kt`, `PlaybackCoordinator.kt` |
| Home shelves | Prefetch one section-list continuation before ordering, with a five-second limit and first-page fallback. Favorites/fresh mixes first, then Mixed for you content; library playlists only under Playlists; requested recommendation shelves follow; Listen again last without duplicate likes/supermix. Preserve unknown dynamic shelves and continuation handling. This reorders YouTube's feed; the server still supplies its content. | `MusicHomeLayout.kt`, `YtMusicScreen.kt`, `Feed.kt`, Android browse tree; [shared UI](commonUi/README.md) |
| Own library | Likes, the one-tap Kids list and playlists live in the app's own SQLite database, one set per mode. Every entry records its source (`app`, `ytmusic`, `youtube`, `jellyfin`); an item removed in the app stays removed when its source is read again. Signed in, the importer copies Liked music, Liked videos and the account's playlists into it when the app opens or resumes (at most once an hour), on pull-down (at most every two minutes) and on request, replacing only that source's entries: it never writes to YouTube. Playlists can be hidden, which takes items found only in hidden playlists out of Home and Shuffle. The Account screen stores a sync server's address and key. Once linked, the server holds the library and the database is its offline copy: every change queues in `lib_change`, `LibrarySync` sends the queue and then reads what changed since the last revision. Nothing is queued before the first link; linking sends the whole local library, and a different account's key wipes the local copy first. Imported playlists use the id `src:<mode>:<source>:<remote id>` so every device names them alike. The server never talks to YouTube: the app reads YouTube and sends snapshots (`source_snapshot`, `source_lists`). A playlist can be shared with another account by handle, read-only or read/write; the hidden flag is stored per account on the server. The server is a separate project (Rust, SQLite), not in this repository. | `ownlibrary/OwnLibraryStore.kt`, `OwnLibrarySchema.kt`, `OwnLibraryUi.kt`, `LibraryImporter.kt`, `LibrarySync.kt`, `AccountScreen.kt`, `Feed.kt`, `NowPlaying.kt` |
| Translations | All 50 locales are kept and kept complete (user decision, 2026-12-19): a new fork string is translated into every locale in the same change, and a removed string is removed from every locale. Upstream locale changes merge as usual. | `commonUi/src/commonMain/composeResources/values*/strings.xml` |
| Car and notification actions | Like/Unlike (heart), Shuffle, Repeat (Close while paused), then Kids. Like and Kids change the own library of the mode the queue was started in; actions carry the video ID so a late tap cannot change the next item. | `PlaybackService.kt`; [car controls](androidApp/README.md#car-controls-and-navigation) |
| SponsorBlock source | The fallback to upstream's server stays (user decision, 2026-12-18); it is the one upstream host left in the APK. SponsorBlock already existed upstream. The fork changes the provider: public `https://sponsor.ajay.app/api/skipSegments/HASH_PREFIX` first, YMusic `https://api.ymix.io/v1/sponsorblock/segments?v=VIDEO_ID` fallback on failure/timeout. A valid empty result is not a failure. Do not fetch both and merge. Preserve hash matching, category preferences, caching, cancellation, and five-second lookup bounds. | `commonUi/.../sponsorblock/PublicSponsorBlockApi.kt`, `FallbackSponsorBlockApi.kt`, `SponsorBlockCoordinator.kt`, `YMusicApplication.kt` |
| Downloads | Multi-select in the download manager is upstream's since the 4.0.29 sync (the fork's own version was dropped). Keep three concurrent downloads; do not import the five-concurrent experiment from another fork. Quality selection was already available in upstream 4.0.16 and is not a new fork feature. | `DownloadsScreen.kt`; concurrency remains in `download/.../DownloadService.kt` |
| Audio buffer setting | Choices 30/60/120/180/300/600 seconds, default 120. Start normally with a short initial target; expand after five actual listening seconds. Pauses/seeks do not consume that grace. Short tracks buffer through their end. Video targets 30 seconds. Segment boundaries can exceed a target slightly. These are streaming buffers, not saved offline downloads. | `AudioBufferRow.kt`, `AppSettings.audioBufferAheadSeconds`, `PlayerImpl.kt`, `MsePlayer.kt`, `engine-js/src/logic/player/buffering.ts`, `buffer_sabr.ts`, SABR/HTTP interception |
| Prepare next | Once current coverage reaches the end and at most one minute remains, prepare about 15 seconds of the next queued item. Retain and promote it; cancel obsolete preparation on skips/seeks/queue changes. Metadata paging must not replace that prepared candidate. | `PlayerImpl.kt`, `Queue.kt`, `MsePlayer.kt`, `DynamicEnginePlayer.kt`, `engine-js/src/logic/player.ts`, `buffering.ts`, `buffer_sabr.ts` |
| Track transitions | Keep explicit play/pause intent on prepared-item promotion. A full prefetched buffer must still complete synthetic video/SABR setup. Replacing a media source clears old ended/seeking/stall state and restores native play when appropriate. Startup recovery is bounded and ends only when the playhead advances; it must not become the normal transition path. | `MsePlayer.kt`, `engine-js/src/logic/player/boot.ts`, `buffer_sabr.ts`, `engine-js/src/protocol/mse.ts`, SABR interception |
| Queue size and shuffle | Load up to 1,000 playlist metadata entries, without downloading all their audio. Shuffle visibly permutes the queue and starts at its first item; Next/Previous/automatic advance follow that order. Off restores session order while retaining the current entry; On reshuffles. Stable entry IDs distinguish duplicates. Newly paged items mix into the future tail after the current/prepared next items. Preserve edits, Play next, and resume tokens. | `Queue.kt`, `PlaybackCoordinator.kt`, `NextQueueSource.kt`, `PlayFromSearch.kt`, `DetailScreens.kt`; [player](player/README.md) |
| Cast audio | Google Cast sender plus a phone-hosted HTTP audio server, session routing, correct MIME/range/HEAD behavior, and format preparation. YouTube uses compatible AAC and the phone proxy; no external proxy server is needed. Nest groups and TVs receive **audio**. Video casting to TV is not implemented. | `androidApp/.../cast/`, dependencies/manifest/theme, shared platform seams; [Cast details](androidApp/README.md#google-cast-audio) |
| Cast output picker | Two-line Play on device rows, This device, active route, device icons, configure/hide/unhide, sorting, and saved per-device settings. Returning to phone preserves position and intent and resets a broken destination. | `CastController.kt`, `CastOutputSheet.kt`, `CastDevicePreferences.kt`, `CastRoutingEngine.kt`, `CastSessionPlayer.kt` |
| Cast volume | Foreground volume keys and Media3 remote volume both target the receiver. Default step is 5%, configurable per device, with percentage feedback, slider, and mute. Cast SDK calls stay on main; network/server work moves to IO only after reading SDK state. | `MainActivity.kt`, `PlaybackService.kt`, `CastVolumeController.kt`, Cast controller/preferences |
| Cast boundaries | Current YouTube Cast path fully prepares a track before serving it; receiver transitions can pause. Live YouTube Cast is unsupported. Receiver codecs limit local-file casting. Phone effects do not process remote audio. Preserve failure classification and return-to-phone recovery. | Cast engine/source/format/server/router classes; error ledger |
| Shutdown fixes | Do not let canceled receive cleanup use a closed QuickJS engine. Serialize audio-effects native calls with handle invalidation/destruction so late ExoPlayer flushes cannot use freed native state. | `quickjs/.../QuickJsRuntime.kt`, `player/src/androidMain/.../media3/AudioFxProcessor.kt`, `AndroidLocalPlayer.kt` |
| Shared music design | Artwork-derived upper background fades to black; fixed near-white player controls and default orange active states. Preserve minimal README/product copy and the established native dark music surfaces. Browsing/mini-player theme boundaries differ from player controls. | `ArtworkTheme.kt`, `Theme.kt`, shared surfaces, `DESIGN.md`, `.impeccable/` |
| Now Playing | Fixed viewport, square audio/video region, native-ratio video contained on black, stale-frame loading mask, fixed timeline/centered mode selector, 00:00 and unknown duration placeholders. Title and artist each cap at two lines, with fixed heart/menu and progress positions. Inline viewing actions auto-hide after three seconds of ready playback. | `NowPlaying.kt`, `AudioOnlyHole.kt`, `VideoHole.kt`, `SlimSeekBar.kt`, `PlayerIcons.kt`, `ActionIcon.kt` |
| Queue presentation | Separate neutral screen opened by chevrons/swipe up and closed by Back/swipe down. Larger grips, duration/menu columns, current-row highlight. Repeat/Shuffle/Cast use compact equal visible gaps with distinct 48dp targets, no circular press ripple, and orange active states. Preserve Cast glyph-offset handling without shifting its picker. | `NowPlaying.kt`, `ActionIcon.kt`, `CastController.kt` |
| Playlist presentation | Large art/header, overlay navigation/Cast, consistent bare action icons, repeat and active colors, compact track rows. Share/create-local-playlist header actions and filter-tag row removed; existing feature actions otherwise remain. | `DetailScreens.kt`, `FeedItems.kt`, shared bars/dialogs/theme |
| Orientation | Ordinary phones below 600dp smallest width stay portrait. Larger screens/TV retain rotation; intentional fullscreen video is the phone exception, with rotation lock and restoration on exit. Android Auto is a separate host UI. | `commonUi/src/androidMain/.../Platform.android.kt`, platform seams, `NowPlaying.kt` |
| Fullscreen controls | Keep transport, seeking, rotation, and exit. Keep CC; remove fit/fill/aspect-ratio stretching controls. Always use the natural video proportions. | `NowPlaying.kt`, removal of `AppGraph.videoFillScreen` |
| Playback captions restored | Keep fullscreen CC, overflow language selection, the renderer, style settings, and per-track caption sessions. The temporary removal was reversed after the user confirmed captions worked. Do not force `captionVisible = false` in the facade. Preserve language selection, Off, seeking, cancellation, and track ownership through preloading. | `PlayerImpl.kt`, `NowPlaying.kt`, `SettingsScreen.kt`, `CaptionOverlay.kt`, `CaptionStyleRow.kt`, caption style preference definitions |
| Personal YouTube Music uploads (known limitation) | Browsing uses WEB_REMIX on music.youtube.com, but playback currently resolves every cloud track through the regular YouTube WEB player. There is no authenticated Music-upload playback route or automatic source fallback. A private upload may be listed but fail with YouTube’s Video unavailable verdict even in audio-only mode. Supporting uploads needs a Music-aware resolver and owner-account testing; do not replace private uploads with a similarly named public video. | `PlaybackCoordinator.kt` (`toYtMedia`), `engine-js/src/logic/yt/ytmusic.ts`, `engine-js/src/logic/player/boot.ts`; [YouTube upload behavior](https://support.google.com/youtubemusic/answer/9716522?hl=en) |
| Video availability | Existing explicit `hasVideo = false` disables the selector and keeps audio artwork. Unknown source capability remains usable. A YouTube art track can still advertise a video stream; the user deferred further changes to this audio/video behavior. Do not silently claim that all static-art tracks are detected. | `Capabilities.kt`, `PlaybackStatus.kt`, `MsePlayer.kt`, player catalog in `boot.ts`, `PlayerQuality` in `NowPlaying.kt` |
| Caption/video metadata ownership | Retained protocol code scopes cached responses, pictures, and catalogs to the active video ID, including prepared-item promotion; stale events must not update the next/current track incorrectly. Caption ownership applies to active playback and prefetched responses. | `engine-js/src/logic/player/{boot,captions,push}.ts`, `MsePlayer.kt` |
| Error handling | Preserve deployed error-code identities and the error ledger. Runtime failures remain localized categories or stable codes, with technical detail in local logs. Do not silently swallow cancellation or receiver/startup failures. | `error-codes.txt`, module error classification and local logging |
| Development safeguards | `-Pymusic.strictEngineStints=false` is an explicit software-emulator debug override for slow engine tasks; ordinary debug builds retain strict checks. Keep generated output and temporary investigations ignored. Never turn the override into a general release behavior. | App Gradle files, `buildSrc/src/main/kotlin/BuildIdentity.kt`, `.gitignore`; [build details](BUILDING.md) |
| Localization and documentation | Localize new UI strings across the existing locales. Keep user-facing README concise; dated changes in CHANGELOG, implementation contracts in module docs, visual contracts in DESIGN/.impeccable, and merge decisions here. Do not restore upstream-specific links or turn README into an installation manual. | `commonUi/src/commonMain/composeResources/values*/strings.xml`, documentation and existing test fixtures |

## Resolve behavior, not just text conflicts

Read the fork's full diff against the recorded base, then compare upstream's changes in each affected area:

```sh
git diff --stat 80956c5c45ad09def58bb2f50c12329cdbba092d..master
git log --oneline 80956c5c45ad09def58bb2f50c12329cdbba092d..master
git log --oneline master..upstream/master
```

For high-risk overlaps, use `git log -p -- path` and inspect callers on both sides. In particular:

- Apply playback fixes across Kotlin, JS/SABR, and the native-host boundary together. Restoring one old reset or startup deadline can discard prepared audio even when the UI looks correct.
- Preserve the current/prepared-next identity through shuffled page arrivals and queue edits. Never restore random Next selection on top of a visibly shuffled list.
- The app must not write likes, ratings or playlist changes to YouTube. Do not reintroduce a caller of the engine's rating or playlist-edit commands when merging.
- Keep app-ID/signing/provider changes together. Preserve original source namespaces to avoid needless upstream merge conflicts.
- Keep Cast SDK main-thread calls, routing intent, HTTP compatibility, volume routing, and application theme wiring together. Replacing only the picker does not implement playback.
- Treat updater, reporting, aspect-stretching, and release-asset removals as deliberate product decisions. Upstream additions must not silently re-enable them.

If upstream now implements an equivalent fix, compare the behavior and tests before dropping the fork implementation. Record the replacement and the new upstream baseline here. Keep intentional differences rather than applying a blanket `ours`/`theirs` resolution.

## Suggested merge workflow

Create the integration checkout under `/tmp`, leaving the main source checkout clean:

```sh
git fetch upstream
git worktree add -b merge/upstream-review /tmp/ymusic-upstream-review master
git -C /tmp/ymusic-upstream-review merge --no-commit --no-ff upstream/master
```

Use a fresh branch/path if those already exist. Resolve conflicts in the integration checkout, review the preservation table, run checks there, and inspect the final diff before committing. Follow [AGENTS.md](AGENTS.md) and module docs. Keep commits logical. Publishing and version changes follow the user's explicit release instructions; a merge itself is not permission to change the release policy.

After validation, merge the temporary branch into `master` and delete it. No pull request and no pushed side branches unless the user asks. Update the recorded upstream SHA, this guide, module contracts, and CHANGELOG in the same work. Do not store machine-specific paths, credentials, generated binaries, or diagnostic account data in the commit.

## Required verification after an upstream merge

Run formatting and relevant module checks from the disposable checkout. The current release workflow is the authoritative Android build and test run. Use [BUILDING.md](BUILDING.md) for toolchain and native dependency requirements. At minimum:

```sh
./gradlew spotlessApply
./gradlew :commonUi:jvmTest :player:jvmTest :dynamic-engine:jvmTest spotlessCheck
```

For JS changes, also run the engine's strict TypeScript and Closure build and follow the [backward compatibility checklist](engine-js/README.md). Keep wire fields quoted/optional where required. Bump only the affected bundle revisions; native changes require rebuilding matching native libraries. Do not ship an emulator-only APK or reuse old native binaries after changing native code.

| Check | What must hold |
| --- | --- |
| Installation | APK label/ID/code/ABI and signing certificate match the fork; update installs over this fork and does not overwrite upstream. Inspect merged manifest providers/services. |
| Navigation | The drawer lists YT Music, YouTube, greyed Jellyfin and Radio, then Offline library, Account, Settings. Each mode shows its own tabs and the bottom bar; search, history and shuffle stay inside the mode. YT Music Explore keeps the section-list expansion, merged mixes, dynamic shelves and Show more continuation. The car root shows the same four tabs. |
| Own library | Like, Kids, add to and move between playlists work signed out and survive a restart. Hiding a playlist removes it from Home and Shuffle. Signed in, Import brings in YouTube and YT Music likes and playlists without changing anything there, and a second import does not bring back items removed in the app. With a sync server: entering address and key shows "Connected as @handle" and the server receives the existing library; a change made by another device appears after Sync now or a pull-down on Home; a change in the app reaches the server within a few seconds; sharing to an unknown handle says so; the grantee sees the playlist with the owner's handle and only Remove in its menu; switching to another key replaces the library and leaves the first account's server copy unchanged. |
| Offline | Offline library and airplane mode restrict tabs, search, Shuffle and History to downloads. Losing the network shows the notice and recovers by itself. |
| Playback transition | Play several queued tracks to completion, shuffled and ordered. Next is already partly prepared, does not stay at zero, and does not routinely reset/reinitialize. Test pause, skip, seek, queue replacement and lost-network recovery. |
| Buffering | All six settings, five listening-second grace, short-track end coverage, unchanged next-track target, cancellation, segment rounding and bounded memory. |
| Queue | 1,000 unique metadata entries, sequential visible shuffle, Off restoration preserving current, re-shuffle, duplicates, edits, paging and preserved prepared next. |
| Cast | Physical speaker/stereo group and TV audio, volume keys/slider/mute, screen-off playback, route failure, pause/seek during transfer, This device return and subsequent local progress. |
| SponsorBlock | Valid segments, empty response, service error/timeout fallback, category filtering, cancellation, and beginning/end skips without a startup stall. |
| UI | Phone portrait, compact/large text, tablet landscape, fullscreen/rotation/Back, queue gestures, natural video proportions and fixed metadata/timeline geometry. CC/language/style controls work; no stretch button. |
| Removed behavior | No automatic app updates, crash/stat sending or upstream project/contact actions. |
| Downloads | Select/bulk actions, quality/format handling, cancel/retry, and concurrency stays three. |
| Release | The Android and test jobs succeed. Exactly one APK asset exists and matches the built commit; no fixtures or diagnostics in release APK. |

Emulator UI with fake media is useful for layout and queue logic, but does not establish live YouTube, a real Cast receiver, account synchronization, or Android Auto behavior. Record the scope of each check. The user has confirmed earlier local transitions and speaker audio; new receiver/account/car changes still require device checks. The user confirmed captions work and requested restoration; the earlier controlled-test limitation was not proof that captions were broken.

## Keep a useful history

The current state is authoritative; reverted experiments are not additional requirements. In particular, the temporary 4.0.18/version-code bump was reverted, five concurrent downloads were not adopted, video-to-TV casting was discussed but not implemented, and fullscreen was subsequently changed to remove stretching. The temporary caption removal was reversed; retain captions and CC. Avoid reintroducing any of these through an old commit or an upstream default.

Use the changelog for dated additions, this preservation map for merge review, module READMEs for detailed contracts, and Git history for exact patch provenance. When dropping or replacing a fork patch, record which upstream commit supersedes it and which regression checks passed.

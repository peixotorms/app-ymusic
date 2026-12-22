# `:commonUi`

> **Fork note:** this fork is Android only. Parts of this document that describe iOS, macOS, Linux-native or desktop code refer to upstream; that code is not in this repository. The JVM target exists only to run the unit tests. See [UPSTREAM_MERGING.md](../UPSTREAM_MERGING.md).

Module detail for the one-line summary in the root [`AGENTS.md`](../AGENTS.md) — read this before working inside the module.

The shared Compose Multiplatform app UI (jvm + android; iOS later).

- **Screens** — the drawer (or rail) picks a mode, YT Music or YouTube (`AppMode`); each mode has its own tab row
  (`ModeScreen.kt`), search, play history and shuffle, and a five-button bar under the mini player (Home, Search,
  Play, Shuffle, History; `ModeBottomBar`, `BarPlayButton`). Choosing the other mode lands on its Home tab. A list
  started from its page keeps that page and shows the mini player (`PipCoordinator.miniPutAway` is its swipe-left
  dismissal); Now Playing opens from the mini player or the bar's play button. A Short picked in the Shorts tab
  opens in `ShortsViewer` instead: full-bleed pages that follow the finger, with the next Short prepared ahead. Feeds and search run over `:dynamic-engine`'s `yt` task methods; local files (LibraryScreen over
  `:media-store` flows) open from YT Music's Library tab; the persistent mini-player + full Now Playing (transport,
  sleep timer, capability selectors, queue).

- **Artwork-led player** — `ArtworkTheme` samples a small cached image off the UI thread, derives readable accent/secondary colors, and fades the backdrop to black. Player and playlist surfaces use this dark treatment in either app theme; leaving them restores Android system-bar icon appearance. Desktop rendering cuts the native video region out of the painted backdrop.

  Now Playing is a fixed viewport with one shared 16dp horizontal gutter inside safe drawing insets. The square audio cover shrinks when height or larger text needs room; inline video keeps its native renderer and only rotation and fullscreen viewing controls. Song details, seeking, and transport are rendered once. Fullscreen retains captions, transport, seeking, rotation, and exit controls, using natural video proportions without a fit/fill control. Captions remain available in overflow and fullscreen.

  Repeat and Shuffle flank Previous/Play/Next. The bottom strip contains Sleep timer, Speed, queue chevrons, Equalizer, and Cast. The chevrons or a swipe up open a separate neutral queue; Collapse, Back, or a downward pull close the queue before dismissing the player. Queue scrolling and drag reordering remain independent. Header actions keep 48dp targets while their glyphs move closer together. Download, SponsorBlock inclusion, ±10-second seeks, and existing secondary actions remain in overflow; format sits between the time labels.

  `SlimSeekBar` keeps seek-on-release, keyboard/screen-reader seeking, buffered position, and SponsorBlock marks. Its played segment moves as a wave during playback, straightens when paused, and stops animation when the window is inactive; Compose's motion scale handles disabled system animations. This is presentation only: buffering, preloading, and media caching are unchanged.

- **Playlist presentation** — YouTube and YouTube Music playlist/album pages share an artwork hero with overlay Back/Search/Cast, a bottom title gradient, metadata, and equally sized bare Save/Download/Repeat/Shuffle/Play icons when applicable. Share and Create local playlist are removed from this header; playlist pages hide the feed filter chips. Repeat and Shuffle reflect the player state. Play and Shuffle both retain their paginated queue source. Song rows use square artwork, duration, and the existing overflow actions; the row of the item in the player shows its progress (`LocalRowPlayer`); non-music feeds keep their existing layouts. The shared mini-player is inset and rounded. Dark app surfaces use quieter near-black grounds; light-theme browsing remains available.

- **Own library** — `ownlibrary/OwnLibraryStore` (its own SQLite file) holds each mode's Liked list, Kids list and playlists: `lists(mode)` returns that mode's lists only. An entry belongs to a source (`app`, `ytmusic`, `youtube`), so one playlist can mix sources and a re-import replaces only its own source's entries (`sourceListId` gives an imported playlist one id per service). The store overrules its sources: an item removed in the app is remembered and not brought back, a deleted playlist stays in `lib_deleted` so the import skips it, a renamed one keeps its name (`source_name` remembers the source's), and songs liked in YT Music are left out of YouTube's liked videos. `lib_trash` and `lib_deleted` feed History's Removed and Playlists views for 30 days (`restoreItem`, `restorePlaylist`). `OwnLibraryUi` is the one writer the screens use (item menus, Now Playing's heart and Kids toggles and its four "Add to …" entries, the playlist picker); it reports a failure with a code. `LibraryImporter` copies the signed-in account's likes and playlists in, read-only. The app never writes likes or playlists to YouTube. Imports run on app open and resume (at most hourly), on pull-down (two-minute floor) and from Account.
- **Library sync** — `LibrarySync` keeps the own library on the user's sync server (address and key in Account). The local database is the offline copy and the send queue: once linked, each change is queued in `lib_change`; a run sends the queue in numbered batches (the server ignores numbers it has already applied), then reads the lists changed since the stored revision, with the server's removed items and deleted playlists, and `applyRemote` replaces them locally. Remote changes are not applied while local ones are still queued. The first link queues the whole local library; a key of another account wipes the local copy before reading. Runs start on app open, resume, two seconds after a local change, on reconnect, every five minutes, on pull-down and from Sync now. `share`/`unshare` give another handle read-only or read/write access to a playlist. Failures surface as network, key rejected, bad address, unknown handle, or an `E280xx` code.

- **Opening screen** — a launch opens the last mode used, YT Music by default, on the tab last used there; activity recreation retains saveable navigation state. Back from Account or Settings returns to the mode; Back at a mode's root leaves the app.

- **Offline** — `OfflineState` (`Connectivity.kt`) is Online, OfflineLibrary (the drawer switch), Airplane or NoNetwork. The first two after Online are a choice: online tabs show a notice with a link to Downloads, and search, Shuffle and History use downloads only. NoNetwork keeps what is on screen, shows a notice, and on return retries failed feeds (`LocalReconnected`) and a stopped player.

- **Radio** — `RadioScreen` shows the stations of the sync server by country, as `RadioStations.kt` reads them from `/v1/radio`. Stations, order, logos and hiding are managed on the server's own page only. `LibrarySync` fetches the list again when the library run reports another radio revision, and the app keeps the last copy for offline starts.
- **Own-first search** — `OwnSearch.kt` finds the user's songs, playlists and stations for the car's search and for voice requests, before YouTube is asked. Plays from a Kids list carry `YtMedia.reported = false`, so the player page sends YouTube no play or watch-time report for them.
- **Music Home arrangement** — `MusicHomeLayout.kt` combines Fresh finds/old favorites with Mixed for you, prioritizes the named mixes, filters the existing library shelf to playlist cards, and moves Listen again to the end without the liked-music or Supermix shortcuts. The requested named recommendation shelves come next, followed by unrecognized shelves in their supplied order. Recognition uses the known English section names; renamed or localized server headings pass through rather than being dropped. Contents remain YouTube Music's personalized recommendations. `Pager` retains raw sections and arranges the aggregate after pagination so Listen again stays last and removals are not undone by another page. Fresh Home loads and reloads automatically fetch one section-list continuation before arranging the combined result. The extra request has a five-second limit; failure preserves the first page and its continuation for retry. Individual shelves retain their own collapsed/expanded state. The bottom Show more requests subsequent continuation pages. Explore leaves out the own playlists, Albums for you, From the community and artists. `musicExploreShelves` gives Android Auto the same shelves in one go.

- **Privacy and links** — crash-report and anonymous usage-stat controls and senders are removed. Project links are fixed to `peixotorms/app-ymusic`, including when a service supplies upstream defaults. No upstream email or Telegram contact is presented.

- **Download selection** — long-press a download to select it, tap others or select all in the current filter, then remove entries or delete completed files after confirming their titles. Removing entries preserves finished files; failed file deletions preserve the entries and selection. Back clears selection, and changing filters starts a fresh selection.

- **SponsorBlock** — Android and desktop use the public SponsorBlock API first, querying a four-character
  SHA-256 video-ID prefix and matching the full ID locally. It requests skip actions for sponsor,
  self-promotion, interaction, intro, outro, and music non-content categories. Network, HTTP, and parse
  failures fall back to the configured YMusic service, or `https://api.ymix.io/v1/sponsorblock/segments`
  when no service is configured. Each source has a five-second lookup limit; successful empty results
  are authoritative and do not trigger fallback. `SponsorBlockService` caches results for six minutes,
  reuses stale cache if both sources fail, and honors the global switch and per-video whitelist.
  Overlapping or adjoining ranges are united before reaching the player; source metadata stays intact.
  Playback continues if lookup fails. Source selection does not enable app updates or other YMusic services.
  Skip data is provided by [SponsorBlock](https://sponsor.ajay.app/) under
  [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/).

- **Playback buffering** — Settings → Playback → Audio buffer ahead offers 30/60/120/180/300/600 seconds,
  default 120. A target longer than the remaining song fills through the song's end. YouTube audio starts normally with a 15-second starter target, then expands after
  five seconds of actual playback. Refill resumes at target minus 15 seconds and stops at target;
  video targets 30 seconds, and live streams keep the existing policy. Queue audio preloading waits
  until the current track is buffered through its effective end and has at most 60 seconds left;
  the next track targets 15 seconds. Skips retire obsolete fetches. Cast buffers separately.

- **Playback cache** — Settings → Playback → Player cache defaults to 2 GB, with Off, 128/256/512 MB,
  and 1/2/5/10 GB choices. Streaming stores media chunks in a persistent least-recently-used cache;
  it does not automatically create offline downloads for the queue. Cache retention is unchanged.
  Cast's full-track buffering is separate; see
  [`androidApp/README.md`](../androidApp/README.md#google-cast).
- **Full-screen video (from upstream 4.0.29)** — full screen uses upstream's `VideoOnlyNowPlaying`: three rows of controls (time and picture controls, the seek bar, then quality, details, speed, equalizer, SponsorBlock, download, sleep timer and share), a rotation menu (free, landscape, portrait) and TV/keyboard focus handling (`FocusCatcher`). There is no fill-screen button. Outside full screen the fork's portrait and landscape layouts above stay in place; upstream's stacked/side-queue layouts are not used. `SyncAppOrientation` keeps phones portrait outside full screen and applies the chosen rotation inside it.

- **Navigation shell** — phones use the drawer and the bottom mini-player. Windows at least 750dp wide and 480dp tall
  use `AppRail` (`Rail.kt`) instead: a left rail carrying the same sections and the mini-player, which hosts the shared
  video surface in its art tile. The expanded rail always sits beside the content (expanding moves it over) and starts
  open on desktop windows from 1200dp; touch windows start collapsed. The user's toggle is saved
  (`AppSettings.railExpanded`) and wins over that default at every start, until the window crosses 1200dp, which
  hands it back to the width for the session; the drawer layout never touches it. A TV expands it while it holds focus. Now Playing and Search are the same screens on every size.
  Width-based layout reads `railStableWidth`, so expanding resizes cards without changing a column count.

- **Screen-owned app bar** — a section screen with a mode of its own swaps the shell's app bar through
  `ReplaceAppBar` (`AppBarSlot` in `AppBars.kt`); the shell draws the replacement in the same elevated bar and
  restores its own when the call leaves composition. First user: the Download manager's multi-select (long press
  or ⋮ → Select; X · "N selected" · Select all · Pause · Resume · Cancel · ⋮ Remove from list / Remove from disk;
  Cancel asks first and stops only the unfinished ones: queued, running or paused).

- **Multi-select** — `MultiSelection.kt` holds the shared selection state (Select all remembers what it replaced,
  Back ends it, focus returns to the item that started it once removed items have left the list, never after
  navigating away), the item gesture, the checkbox in the ⋮ slot, the bar's
  start and the batch Remove from disk dialog. The Download manager's bar replaces the app bar; the Library's Songs
  tab replaces its tab row instead (X · "N selected" · Select all · Add to playlist · Remove from disk · ⋮ Play /
  Queue next / Queue last) and holds the Library on that tab: no swipe, no tab switch until it ends. An opened user
  playlist does the same through the Library's tab-row `AppBarSlot` (X · "N selected" · Select all · Remove from
  playlist · Remove from disk · Add to playlist · ⋮ Play / Queue next / Queue last); Remove from playlist asks first ("Remove N songs from playlist?"), the rest reuse the Songs tab's dialogs.

- **SponsorBlock seam** — `ymusic.ui.sponsorblock`: `SponsorBlockApi` + `MockSponsorBlockApi` +
  SQLite cache/whitelist (`SponsorBlockStore`) + `SponsorBlockService` + `SponsorBlockCoordinator`
  (queue videoId → `Player.setSkipSegments`). The mock returns a 0–10s intro and a 60–75s mid-roll;
  swap `AppGraph`'s `sponsorBlockApi` for the real `/sponsorBlock/getSkipSegments` client when that
  lands. Enable is `AppSettings.sponsorBlockEnabled` (Settings row); per-video whitelist is the Now
  Playing toggle (hidden when there are no segments). Seek bars draw the ranges on `SlimSeekBar`.

- **AppGraph** — shells construct `AppGraph` (engines + `Player` facade + optional mediaStore/scan callback + the
  platform `playerSurface(modifier)` composable, which hosts the one shared video container the shell handed the
  engines) — nothing platform-specific in common. The `cookieSignIn` shell hook (upstream's desktop sign-in screen) is unused in this
  Android-only fork. Mobile exposes Settings → Link devices (`exportSessionCookies` + `scanQrCode`
  + `confirmDeviceOwner`) so the phone can confirm a matching code, unlock, encrypt the jar, and POST it to that
  inbox. The desktop deletes the inbox as soon as it receives the payload.

- **Outside links** — shells hand every url they are opened with to `IncomingLinks.open` (Android VIEW intents for
  youtube.com / youtu.be / `ymusic://`). `AppRoot`
  drains it and asks the engine (`resolveLink` → engine-js `yt/resolve-link`, which owns every YouTube url shape and
  the handle → channel lookup) what it opens: a video plays with its radio (or the link's playlist) in Now Playing,
  a playlist/channel/music page lands on Discover's stack, a search runs there.

- **PlaybackCoordinator** — play actions + display metadata for queue items. Play-now starts the video's
  radio through `NextQueueSource` (the engine's `yt/queue` = /next panel; a video with no radio gets its related videos and stops). Playlist pages use `PlaylistQueueSource` and the existing playlist browse continuations, including WEB_REMIX for Music. They eagerly load metadata for up to 1,000 songs, deduplicate video IDs, keep a resume token, and surface failures for retry. This avoids the shorter watch-panel queue. Shuffle reorders the visible list and starts at its first song; playback then follows that order. Turning it off restores the session's original order while retaining the current song; turning it on again generates a fresh order. New metadata is mixed into the future tail while keeping the prepared next song in place. Playback can begin before background metadata finishes. No audio is downloaded by this metadata paging. An already prepared next song survives later page arrivals.
  Watch-time ranking (Library Recent play / Top tracks, Discover Top tracks) lives in
  `PlayHistoryStore` (its own SQLite file), not `:media-store`.

- **Play again** (legacy "Rewind playlist") — every queue a `Player.setQueue` makes is a session keyed by
  `QueueState.queueId`. `PlayAgainRecorder` (one per `AppGraph`, started when `playHistory` is set)
  writes it to `PlayAgainStore` (the `play_again` table in the play-history DB, newest 50) when it starts,
  when its items or current item change, on pause, every 30s while playing, and when it is replaced.
  `PlayAgainScreen` shows each session as a card (current item, a strip of the queue around it, Resume). A tap calls `PlaybackCoordinator.playAgain`, which restores the queue
  under the same id. Like legacy, it resumes mid-item only when ≥5 min remain; otherwise the item restarts.
  A playlist queue's `QueueSource.resumeToken` (the `NextQueueSource` step: radio, playlist position or continuation) is saved with the
  session, so a resumed playlist keeps loading from where it had reached.

- **Playlist transfer** (`PlaylistTransfer.kt`) — the Playlists tab's ⋮ menu: Import from device (shell
  `DevicePlaylistSource`; Android reads MediaStore playlists and keeps only members matching a Library item, merged
  by name), Back up (`createDocument` → a `ymusic.playlists` v1 JSON of every user playlist's codes) and Restore
  (`openDocument` → Merge by name or Replace all, via `BetterMediaStore.restorePlaylists`). Smart playlists are
  never included. Each action hides when its `AppGraph` seam is null.

- **Loading more** — every Show more / Load more / more replies and its Retry goes through `LoadMoreFocus`
  (`LoadMoreFocus.kt`): activating it focuses the spinner (`LoadingMoreIndicator`, read as "Loading"), and when the
  page settles focus moves to the first new item, else to the control that is back, else to the last item. A collapsed
  section's Show more (N) focuses the first revealed item; Show less keeps focus on the (keyed) toggle.

- **Thumbnails** — render through `:image-loader` (`LocalImageLoader` provided from `AppGraph.imageLoader`; null
  keeps placeholder boxes).

- **Language** — English only. Every user-facing string lives in
  `commonMain/composeResources/values/strings.xml` (plurals + `%1$s` args); never hardcode UI text (dev-only
  CatalogueScreen exempt) and do not add `values-*` folders. `applyAppLocale` (expect/actual) makes English the
  platform's default locale so plurals, numbers and the left-to-right layout match the text; `AppGraph` calls it at
  start and the Android shell again after a system language change. `ensureAppLanguage` writes `en` to
  `AppSettings.uiLanguage`, which the engine reads as the language to ask YouTube for.

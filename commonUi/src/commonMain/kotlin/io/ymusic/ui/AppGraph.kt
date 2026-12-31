package io.ymusic.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import io.ymusic.dynamicengine.DynamicEngineManager
import io.ymusic.dynamicengine.yt.handleWebViewPlayNext
import io.ymusic.imageloader.ImageLoader
import io.ymusic.mediastore.BetterMediaStore
import io.ymusic.player.LoopMode
import io.ymusic.player.PlayableItem
import io.ymusic.player.Player
import io.ymusic.player.VideoQualityState
import io.ymusic.remoteconfig.ApiService
import io.ymusic.remoteconfig.RemoteConfigData
import io.ymusic.settings.AppSettings
import io.ymusic.settings.SettingsStore
import io.ymusic.settings.flow
import io.ymusic.settings.mapState
import io.ymusic.settings.put
import io.ymusic.ui.playhistory.PlayAgainRecorder
import io.ymusic.ui.playhistory.PlayHistoryStore
import io.ymusic.ui.sponsorblock.InMemorySponsorBlockStore
import io.ymusic.ui.sponsorblock.ServiceSponsorBlockApi
import io.ymusic.ui.sponsorblock.SponsorBlockApi
import io.ymusic.ui.sponsorblock.SponsorBlockCoordinator
import io.ymusic.ui.sponsorblock.SponsorBlockService
import io.ymusic.ui.sponsorblock.SponsorBlockStore
import kmpcommon.WorkerThread
import kmpcommon.log.Logger
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import projectcommon.error.DISK_FULL_CODE
import projectcommon.error.errorCode
import projectcommon.error.runSuspendCatching
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The player-quality settings key — public because shell settings stores (iOS NSUserDefaults
 *  seeding) enumerate the keys they persist. */
const val PlaybackQualitySettingKey = "player.preferVideoQuality"
const val PlaybackAudioOnlyKey = "player.audioOnly"
const val PlaybackVolumeKey = "player.volume"
const val PlaybackSpeedKey = "player.speed"
const val PlaybackPitchKey = "player.pitch"
const val PlaybackEqKey = "player.eq"
const val PlaybackShuffleKey = "player.shuffle"
const val PlaybackLoopModeKey = "player.loopMode"

/** How a shell scan ended; the shared UI renders it as the user-facing summary. */
sealed interface ScanResult {
    data class Done(val scanned: Int, val added: Int, val updated: Int, val removed: Int, val failed: Int) : ScanResult

    /** A rescan of every library root found none to rescan. */
    data object NoFolders : ScanResult

    /** The metadata extractor (ffmpeg) is missing from this install. */
    data object ExtractorMissing : ScanResult
}

/**
 * A shell scan/rescan action: reports the running scanned-file count through [onProgress] while it
 * works, and returns how it ended (or null when a folder pick was canceled).
 */
typealias ScanAction = suspend (onProgress: (scanned: Int) -> Unit) -> ScanResult?

/**
 * Re-scan already-indexed folders. [folderUri] null means every library root; otherwise only that
 * folder and its children. Reports the running scanned-file count through [onProgress] and returns
 * how it ended.
 */
typealias RescanAction = suspend (folderUri: String?, onProgress: (scanned: Int) -> Unit) -> ScanResult?

/**
 * Everything the shared UI needs, built once by the platform shell (the composition root): the
 * running engine manager, the player facade, and the platform video surface. [playerSurface] hosts
 * the **one** shared video container the shell handed to the engines (a Swing panel on desktop, a
 * `FrameLayout` on Android) — each engine attaches its own surface (MSE / SurfaceView / ffmpeg)
 * into it and owns that surface's visibility, so the UI never needs to know which engine is active.
 *
 * [mediaStore] backs the Library screen; a shell without one (no local library yet) leaves it null.
 * [playHistory] is watch-time ranking (Library Recent play / Top tracks, Discover Top tracks) and the
 * "Play again" saved queues; null skips recording both.
 * [scanLibraryFolder] is the shell's directory-pick + scan action (desktop's FileDialog + media
 * scanner): it returns a user-facing summary line, or null when the pick was canceled.
 */
class AppGraph(
    val engines: DynamicEngineManager,
    val player: Player,
    val mediaStore: BetterMediaStore? = null,
    val playHistory: PlayHistoryStore? = null,
    /** The user's own likes, Kids lists and playlists; null on a shell without one. */
    val ownLibrary: io.ymusic.ui.ownlibrary.OwnLibraryStore? = null,
    /** The client the own library reaches its sync server with; null means the library never syncs. */
    val syncHttp: kmphttp.KmpHttpClient? = null,
    /** The shell's view of the network; null means always connected. */
    val network: NetworkStatus? = null,
    /**
     * A throwaway guest launch: no sign-in, no account, no YouTube play history (Top tracks, Play
     * again) — nothing of it outlives the process. The local Library works as for anyone.
     */
    val guest: Boolean = false,
    val scanLibraryFolder: ScanAction? = null,
    /**
     * Opens the OS folder picker and registers the chosen folder as a Library bucket (a lightweight
     * `upsertBucket`, so it works even for an empty folder — no media scan), returning its bucket uri,
     * or null if the user canceled. Unlike [scanLibraryFolder] (which scans + reports a summary for the
     * Library pill), the caller needs the picked folder's identity — used to set a download location.
     * Null on shells without a folder picker.
     */
    val libraryFolderPicker: (suspend () -> String?)? = null,
    /** Whether the app can write into a folder [libraryFolderPicker] returned; Android checks the SAF grant,
     *  which some providers refuse (read-only). */
    val canWriteFolder: (String) -> Boolean = { true },
    /** Test-writes (creates, writes, deletes) a file in a would-be download folder; null when that works. */
    val probeDownloadFolder: suspend (String) -> FolderWriteProblem? = { null },
    /**
     * Re-scans already-added folders in place (no folder pick). [folderUri] null means every library
     * root; otherwise only that folder and its children. Null when the shell can't scan.
     */
    val rescanLibrary: RescanAction? = null,
    /**
     * Soft-deletes every Library folder whose storage grant the app no longer holds (Android SAF), so
     * its items stop showing as playable; re-adding the folder revives them. Null where grants can't be lost.
     */
    val pruneUngrantedFolders: (suspend () -> Unit)? = null,
    /**
     * Permanently deletes the item's FILE from storage (okio delete on desktop, SAF
     * DocumentsContract on Android) — the destructive half of the Library's "Remove from disk";
     * the UI removes the media-store row only after this returns. Throws on failure (surfaced in
     * the confirm dialog). Null hides the menu action entirely.
     */
    val deleteFromDisk: (suspend (io.ymusic.mediastore.model.MediaStoreItem) -> Unit)? = null,
    /** Reveal a file or folder (by its uri) in the OS file manager — desktop only; null on mobile,
     *  which hides every "Reveal in …" action. */
    val revealInFolder: (suspend (uri: String) -> Unit)? = null,
    /** That action's label in the host OS's own words ("Reveal in Finder" / "… in File Explorer"). */
    val revealInFolderLabel: org.jetbrains.compose.resources.StringResource? = null,
    /** Opens the system share sheet with a text (a link). Null = the UI copies it to the clipboard instead. */
    val shareText: ((text: String) -> Unit)? = null,
    /** Renames downloaded files in place (Downloads' "Rename"); null hides the action. */
    val fileRenaming: FileRenaming? = null,
    /** Display version for the drawer header (e.g. "4.0.1 · arm64"); null hides the line. */
    val appVersion: String? = null,
    /** Settings › Versions: the build's versionName and versionCode; null hides the app line. */
    val appVersionName: String? = null,
    val appVersionCode: Int? = null,
    /** Settings › Versions: the engine.js / player.js revisions actually running. */
    val runningBundles: io.ymusic.remoteconfig.RunningBundles? = null,
    /** Thumbnail loading; null keeps the placeholder boxes (e.g. a shell without a cache dir yet). */
    val imageLoader: ImageLoader? = null,
    /** The app's local logger; screens fork their own scope off it. */
    val logger: kmpcommon.log.Logger? = null,
    /** The process's one settings store. */
    val settings: SettingsStore,
    /**
     * True when [playerSurface] may be shown at any size (MSE blit / ffmpeg frames scale) —
     * the mini player then hosts it as its 36dp art tile. False keeps a real-size docked preview
     * instead of shrinking the surface into the mini-player art.
     */
    val surfaceScalesDown: Boolean = false,
    /**
     * The platform browser WebView for the YouTube sign-in flow, provided by the shell (like
     * [playerSurface]) so the shared UI carries no WebView dependency. Null hosts fall through to
     * [cookieSignIn] (desktop QR / paste) or a "sign-in unavailable" note. It MUST use the
     * platform's default cookie store — the same jar the engine reads — so sign-in cookies reach the
     * login gate.
     */
    val loginBrowser: LoginBrowser? = null,
    /**
     * Desktop YouTube sign-in (QR / DevTools paste), provided by the shell like [loginBrowser].
     * Null on mobile.
     */
    val cookieSignIn: CookieSignIn? = null,
    /**
     * Reads the current YouTube/Google cookies from the shell's store. Null hides Settings →
     * Link devices together with [scanQrCode].
     */
    val exportSessionCookies: (suspend () -> List<SessionCookie>)? = null,
    /**
     * Opens the camera, scans one QR, and returns its raw payload (null if the user canceled).
     * Null hides Settings → Link devices together with [exportSessionCookies].
     */
    val scanQrCode: (suspend () -> String?)? = null,
    /** Listens for one spoken query (see [SpeechEvent]); canceling the collection stops listening.
     *  Null hides the search field's mic. */
    val speechToText: (() -> kotlinx.coroutines.flow.Flow<SpeechEvent>)? = null,
    /**
     * OS PIN / biometric / passcode prompt. True if the user unlocked, false if they canceled.
     * Throws with message `no-lock` when the phone has no screen lock. Null hides Settings →
     * Link devices together with [exportSessionCookies] and [scanQrCode].
     */
    val confirmDeviceOwner: (suspend (title: String, subtitle: String) -> Boolean)? = null,
    /**
     * The offline-download queue service; null on a shell that can't download (headless test
     * graph) — the Downloads screen then shows an unavailable note. Built once per shell,
     * like [mediaStore].
     */
    val downloads: io.ymusic.download.DownloadService? = null,
    /** The OS "save as" picker: a sink into the chosen file (the caller closes it), null when canceled.
     *  Null hides playlist backup. */
    val createDocument: (suspend (suggestedName: String, mimeType: String) -> okio.Sink?)? = null,
    /** The OS file picker: a source over the chosen file (the caller closes it), null when canceled.
     *  Null hides playlist restore. */
    val openDocument: (suspend (mimeTypes: List<String>) -> okio.Source?)? = null,
    /** Playlists other apps registered with the OS; null hides "Import from device". */
    val devicePlaylists: DevicePlaylistSource? = null,
    /**
     * The shell's self-updater; null where the platform store owns updates (iOS) or the shell
     * has none — the update prompt and its setting then never appear.
     */
    val updates: AppUpdates? = null,
    /** The YMusic service's latest config (flags, links); null without a service client. */
    val remoteConfig: SharedFlow<RemoteConfigData>? = null,
    /** The YMusic service (the QR sign-in relay rides it); null when this build has no service url. */
    val api: ApiService? = null,
    /**
     * Desktop: true while the top-level window is being resized. The shell sets this from
     * `componentResized` and clears it after 300ms without another event. Unused on mobile.
     */
    val windowResizing: MutableStateFlow<Boolean> = MutableStateFlow(false),
    /** The shell honors [io.ymusic.settings.AppSettings.systemAudioEffects] (Android); false hides the setting. */
    val systemAudioEffects: Boolean = false,
    /** The shell honors [io.ymusic.settings.AppSettings.audioFocus] (Android); false hides the setting. */
    val audioFocusSetting: Boolean = false,
    /** The player cache, for its size limit and Settings' usage line; null hides the setting. */
    val playerCache: io.ymusic.ytmedia.cache.MediaCache? = null,
    /**
     * SponsorBlock skip-segment fetch. Android and desktop supply public-API-first providers and a
     * SQLite [sponsorBlockStore] for cache + per-video whitelist. Null skips network lookups.
     */
    sponsorBlockApi: SponsorBlockApi? = api?.let(::ServiceSponsorBlockApi),
    sponsorBlockStore: SponsorBlockStore = InMemorySponsorBlockStore(),
    val castButton: (@Composable (Modifier) -> Unit)? = null,
    // Kept last so shells pass it as the trailing lambda.
    val playerSurface: @Composable (modifier: Modifier) -> Unit,
) {
    val sponsorBlock = SponsorBlockService(sponsorBlockApi, sponsorBlockStore, settings, logger)

    /** The Quick download preset, [QuickDownloadPreset.default] until one is saved. Change it with [saveQuickDownload]. */
    val quickDownload: StateFlow<QuickDownloadPreset> =
        settings.flow(AppSettings.quickDownloadPreset).mapState { QuickDownloadPreset.decode(it, downloads?.ffmpegAvailable == true) }

    suspend fun saveQuickDownload(preset: QuickDownloadPreset) = settings.put(AppSettings.quickDownloadPreset, preset.encode())
    /**
     * Bumped after a locale pick landed in the engine (SettingsScreen). The content locale itself
     * LIVES in the engine — the app only hears "it changed" and throws locale-shaped caches away.
     */
    val pip = PipCoordinator(player, settings)

    /** The mode on screen and the mode each queue was started in. */
    val modes = ModeTracker(if (settings.flow(AppSettings.lastSection).value == "discover") AppMode.Video else AppMode.Music)

    /** The channel picture of each Short in the Shorts queue, by video id: the queue's items carry no picture of the channel. */
    val shortsAvatars = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Uris readable only through a temporary grant ("Open with" a file), kept out of Play again, which outlives the grant. */
    val temporaryUris = MutableStateFlow<Set<String>>(emptySet())

    /** Per process, so the notice outlives an activity recreation. */
    internal val upgradeNotice by lazy { UpgradeNotice(settings, appVersionCode) }

    /** One per process — a second instance double-captures playback failures and double-credits watch time.
     *  Lazy: its collectors start at once and must only see a fully constructed graph. */
    val playback by lazy {
        val onFailure = CoroutineExceptionHandler { _, e -> logger?.fork("playback")?.captureError(e, "playback coordinator failed") }
        PlaybackCoordinator(this, CoroutineScope(SupervisorJob() + Dispatchers.Default + onFailure))
    }

    /** Work that must outlive any screen or activity: the process also runs without the UI. */
    internal val processScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, e -> logger?.fork("app")?.captureError(e, "process-scope job failed") },
    )

    /** Whether the app is online, offline by the user's choice, or waiting for the network. */
    val offline: StateFlow<OfflineState> = run {
        val toggle = settings.flow(AppSettings.offlineLibrary)
        val status = network
        if (status == null) {
            toggle.mapState { if (it) OfflineState.OfflineLibrary else OfflineState.Online }
        } else {
            combine(toggle, status.connected, status.airplaneMode, ::offlineStateOf)
                .stateIn(processScope, SharingStarted.Eagerly, offlineStateOf(toggle.value, status.connected.value, status.airplaneMode.value))
        }
    }

    /** Sign-in state, one per process; probes the login on first use. */
    internal val account by lazy { AccountController(this, processScope) }

    /** Whether a YouTube account is signed in. */
    val signedIn: StateFlow<Boolean> get() = account.signedIn

    /** Library scans, one per process so a scan outlives the screen and the activity that started it. */
    internal val scans by lazy { ScanController(processScope, logger?.fork("library-scan")) }

    /**
     * Applies a folder pick whose caller is gone: Android killed the process (or the screen) while the picker
     * covered it, then delivered the picked [uri] to a fresh one. [asDownloadLocation] makes it the download
     * location (the shell has registered its bucket already); either way the folder is then scanned.
     */
    fun adoptPickedFolder(uri: String, asDownloadLocation: Boolean) {
        processScope.launch {
            if (asDownloadLocation && !assignDownloadFolder(this@AppGraph, uri, scans::notify)) return@launch
            val rescan = rescanLibrary ?: return@launch
            scans.start { onProgress -> rescan(uri, onProgress) }
        }
    }

    /** Puts English back as the platform locale after the system reset it (an Android system language change). */
    fun reapplyAppLocale() = applyAppLocale()

    val modeTabRequests = ModeTabRequests()

    /** The radio stations the sync server last sent, by country. */
    val radio: StateFlow<List<RadioCountry>> = run {
        val saved = settings.flow(AppSettings.radioStations)
        val server = settings.flow(AppSettings.syncServerUrl)
        fun stations(json: String, address: String): List<RadioCountry> = try {
            parseRadio(json, address)
        } catch (e: IllegalArgumentException) {
            logger?.fork("radio")?.captureError(e, "saved radio stations are unreadable")
            emptyList()
        }
        combine(saved, server, ::stations).stateIn(processScope, SharingStarted.Eagerly, stations(saved.value, server.value))
    }

    /** Set for [NOTICE_SHOWN] when the connection goes and when it is back. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val networkNotice: StateFlow<NetworkNotice?> = run {
        var told = false
        offline.transformLatest { state ->
            if (state == OfflineState.NoNetwork) delay(LOSS_SETTLES)
            val notice = when (state) {
                OfflineState.NoNetwork -> NetworkNotice.Lost.takeUnless { told }
                OfflineState.Online -> NetworkNotice.Back.takeIf { told }
                else -> null
            }
            if (notice != null) {
                told = notice == NetworkNotice.Lost
                emit(notice)
                delay(NOTICE_SHOWN)
            }
            emit(null)
        }.stateIn(processScope, SharingStarted.Eagerly, null)
    }

    /** Emits when a connection the user did not switch off comes back. */
    val reconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        // Settings reach the player, cache and locale here, not in App: the process also runs without the UI
        // (Android Auto, media buttons, the playback service).
        val bindings = processScope
        applyAppLocale()
        bindings.launch { AppSettings.retiredKeys.forEach { settings.remove(it) } }
        ownLibrary?.let { library ->
            bindings.launch {
                runSuspendCatching { library.load() }
                    .onFailure { logger?.fork("own-library")?.captureError(it, "own library failed to load") }
            }
        }
        bindings.launch {
            player.queue.map { it.queueId }.filterNotNull().distinctUntilChanged().collect { modes.onQueueStarted(it) }
        }
        bindings.launch {
            var lost = false
            offline.collect { state ->
                if (state == OfflineState.NoNetwork) {
                    lost = true
                } else if (state == OfflineState.Online && lost) {
                    lost = false
                    reconnected.tryEmit(Unit)
                    val stopped = (player.status.value.state as? io.ymusic.player.PlaybackState.Error)?.error
                    if (stopped != null && stopped.canRetry && player.status.value.playWhenReady) player.reload()
                }
            }
        }
        bindPlayerConfig(bindings)
        bindings.launch { pip.pictureHidden.collect { player.setVideoHidden(it) } }
        bindings.launch { settings.flow(AppSettings.stableVolume).collect { player.setStableVolume(it) } }
        bindPlayerCacheLimit(bindings)
        SponsorBlockCoordinator(this, bindings)
        bindings.launch {
            player.watchNextSeen.filter { seen ->
                player.queue.value.items.none { it is PlayableItem.YtMedia && it.videoId == seen.videoId && !it.reported }
            }.collect { seen ->
                // The Recommended feed's raw material; a failed hand-off must never disturb playback.
                runSuspendCatching { engines.handleWebViewPlayNext(seen.videoId, seen.contentsJson) }
                    .onFailure { logger?.fork("watch-next-harvest")?.log(Logger.Level.WARN, "harvest hand-off failed", it) }
            }
        }
        // Process-lifetime like the graph itself: every queue is recorded, whatever screen is up.
        playHistory?.takeUnless { guest }?.let {
            PlayAgainRecorder(player, it.playAgain, logger?.fork("play-again")) { item ->
                item is PlayableItem.LocalMedia && item.uri in temporaryUris.value
            }
                .start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        }
        bindings.launch {
            val savedLoop = settings.string(PlaybackLoopModeKey, "").value
            player.setLoopMode(LoopMode.entries.firstOrNull { it.name == savedLoop } ?: LoopMode.None)
            player.setShuffle(settings.string(PlaybackShuffleKey, "0").value == "1")
            // Shorts repeat each Short for as long as their screen is up: that is theirs, not the user's setting.
            player.queue.filter { !modes.isUntracked(it.queueId) }.map { it.shuffle to it.loopMode }.distinctUntilChanged().collect { (shuffle, loop) ->
                settings.putString(PlaybackShuffleKey, if (shuffle) "1" else "0")
                settings.putString(PlaybackLoopModeKey, loop.name)
            }
        }
    }

    /**
     * Restores the saved quality, audio-only, volume, speed, pitch and EQ, and saves every later change but the
     * quality's, which [PlaybackCoordinator.pickVideoQuality] saves.
     */
    private fun bindPlayerConfig(scope: CoroutineScope) {
        scope.launch {
            settings.flow(AppSettings.audioBufferAheadSeconds).collect { player.setAudioBufferAheadSeconds(it) }
        }
        scope.launch {
            val quality = settings.string(PlaybackQualitySettingKey, VideoQualityState.AUTO).value
            if (quality != VideoQualityState.AUDIO_ONLY) player.selectVideoQuality(quality)
            player.setAudioOnly(settings.string(PlaybackAudioOnlyKey, "1").value != "0")
            player.volume = settings.string(PlaybackVolumeKey, "1").value.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f
            player.speed = settings.string(PlaybackSpeedKey, "1").value.toFloatOrNull()?.coerceIn(0.25f, 4f) ?: 1f
            player.setPitch(settings.string(PlaybackPitchKey, "1").value.toFloatOrNull()?.coerceIn(0.5f, 2f) ?: 1f)
            settings.string(PlaybackEqKey, "").value.split(',').mapNotNull { it.toFloatOrNull() }.let { eq ->
                if (eq.size >= 12) {
                    player.setBassBoost(eq[0])
                    player.setVirtualizer(eq[1])
                    player.setEqBands(eq.drop(2).take(10))
                    eq.getOrNull(12)?.let { player.setPreamp(it) }
                }
            }
            launch {
                combine(player.config.map { it.audioOnly }, pip.demotedToAudioOnly) { audioOnly, demoted ->
                    audioOnly.takeUnless { demoted }
                }.filterNotNull().distinctUntilChanged()
                    .collect { settings.putString(PlaybackAudioOnlyKey, if (it) "1" else "0") }
            }
            launch {
                player.config.map { listOf(it.volume, it.speed, it.pitchFactor) to Triple(it.bassBoostDb, it.virtualizer, it.eqBands to it.preampDb) }
                    .distinctUntilChanged()
                    .collect { (levels, eq) ->
                        settings.putString(PlaybackVolumeKey, levels[0].toString())
                        settings.putString(PlaybackSpeedKey, levels[1].toString())
                        settings.putString(PlaybackPitchKey, levels[2].toString())
                        // bass, virtualizer, 10 bands, preamp — preamp last so 12-value saves still load.
                        settings.putString(PlaybackEqKey, "${eq.first},${eq.second},${eq.third.first.joinToString(",")},${eq.third.second}")
                    }
            }
        }
    }

    private fun bindPlayerCacheLimit(scope: CoroutineScope) {
        val cache = playerCache ?: return
        scope.launch {
            settings.flow(AppSettings.playerCacheMaxMb).collect { mb ->
                runSuspendCatching { withContext(Dispatchers.IO) { cache.blobs.setMaxSize(mb * 1024L * 1024L) } }
                    .onFailure { error ->
                        val log = logger?.fork("player-cache")
                        if (error.errorCode() == DISK_FULL_CODE) {
                            log?.log(Logger.Level.WARN, "player cache cap: storage is full", error)
                        } else {
                            log?.captureError(error, "player cache cap failed")
                        }
                    }
            }
        }
    }

    /** Landscape Now Playing shows the queue beside the video, in full screen too; kept while the app runs. */
    val nowPlayingQueueShown = mutableStateOf(true)

    /** Fullscreen only: how the video follows the phone's rotation, regardless of the system lock. */
    val videoRotation = mutableStateOf(VideoRotation.Free)

    val localeEpoch = MutableStateFlow(0)

    /** Null without an own library to import into. */
    val libraryImport: LibraryImporter? by lazy { ownLibrary?.let { LibraryImporter(this, it, processScope) } }

    /** Null without an own library or a client to reach a server with. */
    val librarySync: LibrarySync? by lazy {
        ownLibrary?.let { library -> syncHttp?.let { LibrarySync(this, library, it, processScope) } }
    }

    /** App-wide reload signal (desktop F5/Cmd+R): the visible feed surface refetches. */
    val refreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun requestRefresh() {
        refreshRequests.tryEmit(Unit)
    }

    /** Re-reads what can change behind the app's back: the YouTube lists and the sync server's copy. */
    fun refreshLibrary() {
        libraryImport?.start(minAgeMs = LibraryImporter.PULL_DOWN_MIN_AGE_MS)
        librarySync?.request()
    }

    init {
        val sync = librarySync
        val library = ownLibrary
        if (sync != null && library != null) {
            processScope.launch {
                library.revision.drop(1).collectLatest {
                    delay(SYNC_AFTER_CHANGE)
                    sync.request()
                }
            }
            processScope.launch {
                combine(settings.flow(AppSettings.syncServerUrl), settings.flow(AppSettings.syncApiKey)) { url, key -> url to key }
                    .collectLatest {
                        delay(SYNC_AFTER_TYPING)
                        sync.request()
                    }
            }
            processScope.launch { reconnected.collect { sync.request() } }
            processScope.launch {
                while (true) {
                    delay(SYNC_EVERY)
                    sync.request()
                }
            }
        }
    }

    private companion object {
        val SYNC_AFTER_CHANGE = 2.seconds
        val SYNC_AFTER_TYPING = 1500.milliseconds
        val SYNC_EVERY = 5.minutes

        /** Moving between networks leaves a gap about this long, not worth a notice. */
        val LOSS_SETTLES = 2.seconds
        val NOTICE_SHOWN = 3.seconds
    }
}

/** Renaming a media file in its own folder. */
@WorkerThread
interface FileRenaming {
    /** The file's current name, extension included; null when it is gone. */
    fun nameOf(uri: String): String?

    /** Renames the file to [newName] (extension included) and returns its new uri. Throws on failure. */
    fun rename(uri: String, newName: String): String
}

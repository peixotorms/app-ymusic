package io.ymusic.ui

import io.ymusic.settings.AppSettings
import io.ymusic.settings.flow
import io.ymusic.settings.put
import io.ymusic.ui.ownlibrary.DeletedList
import io.ymusic.ui.ownlibrary.OwnItem
import io.ymusic.ui.ownlibrary.OwnLibraryStore
import io.ymusic.ui.ownlibrary.OwnShare
import io.ymusic.ui.ownlibrary.RemoteEntry
import io.ymusic.ui.ownlibrary.RemoteList
import io.ymusic.ui.ownlibrary.RemoteTrash
import kmpcommon.log.Logger
import kmphttp.HttpStatusException
import kmphttp.HttpUrl
import kmphttp.KmpHttpClient
import kmphttp.MediaTypeX.toMediaType
import kmphttp.Request
import kmphttp.RequestBodyX.toRequestBody
import kmphttp.RequestBuilder
import kmphttp.deleteWithoutBody
import kmphttp.isTransportFailure
import kmphttp.toHttpUrlOrNull
import kmphttp.utf8String
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okio.use
import projectcommon.error.errorCode
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Why the library is not in step with the sync server. */
sealed interface SyncFailure {
    data object Network : SyncFailure

    data object KeyRejected : SyncFailure

    data object BadAddress : SyncFailure

    /** No account has the handle a playlist was to be shared with. */
    data object UnknownHandle : SyncFailure

    data class Coded(val code: String) : SyncFailure
}

class SyncException(val failure: SyncFailure, cause: Throwable? = null) : Exception(failure.toString(), cause)

/**
 * Keeps the own library in step with the sync server named on the Account screen. The server holds the
 * library; the local copy is what the app shows offline and where a change waits until it is sent.
 * A run sends every queued change, then takes each list the server changed since the last run, and the radio
 * stations when they changed.
 */
@OptIn(ExperimentalTime::class, ExperimentalUuidApi::class)
class LibrarySync(
    private val graph: AppGraph,
    private val store: OwnLibraryStore,
    private val client: KmpHttpClient,
    private val scope: CoroutineScope,
) {
    private val log = graph.logger?.fork("library-sync")
    private val settings get() = graph.settings
    private val wanted = Channel<Unit>(Channel.CONFLATED)
    private val running = Mutex()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Why the last run stopped short; null when it finished or there is no server. */
    private val _failure = MutableStateFlow<SyncFailure?>(null)
    val failure: StateFlow<SyncFailure?> = _failure.asStateFlow()

    /** The address and key the handle was last confirmed with in this process. */
    private var confirmed: String? = null

    init {
        store.linked = settings.flow(AppSettings.syncAccount).value.isNotEmpty()
        scope.launch { for (ignored in wanted) runOnce() }
    }

    private val account = settings.flow(AppSettings.syncAccount)

    /** The handle of the account the library is synced with, null when it is not. */
    val handle: StateFlow<String?> =
        account.map { it.substringAfter('|', "").ifEmpty { null } }.stateIn(scope, SharingStarted.Eagerly, null)

    val linked: StateFlow<Boolean> = handle.map { it != null }.stateIn(scope, SharingStarted.Eagerly, account.value.isNotEmpty())

    /** Asks for a run; requests made while one runs fold into the next. */
    fun request() {
        wanted.trySend(Unit)
    }

    /** Shares the user's playlist with [handle], or changes that share. Throws [SyncException]. */
    suspend fun share(listId: String, handle: String, canEdit: Boolean) {
        val server = server() ?: throw SyncException(SyncFailure.BadAddress)
        guarded {
            running.withLock {
                push(server)
                val body = buildJsonObject { put("access", JsonPrimitive(if (canEdit) "rw" else "ro")) }.toString()
                val url = server.url("v1", "lists", listId, "shares", handle.trim().removePrefix("@"))
                send(server.request(url).put(body.toRequestBody(JSON)).build(), notFound = SyncFailure.UnknownHandle)
            }
        }
        request()
    }

    /** Stops sharing the user's playlist with [handle]. Throws [SyncException]. */
    suspend fun unshare(listId: String, handle: String) {
        val server = server() ?: throw SyncException(SyncFailure.BadAddress)
        guarded {
            running.withLock {
                push(server)
                send(server.request(server.url("v1", "lists", listId, "shares", handle)).deleteWithoutBody().build())
            }
        }
        request()
    }

    private class Server(val base: HttpUrl, val key: String) {
        fun url(vararg segments: String): HttpUrl = base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.build()

        fun request(url: HttpUrl): RequestBuilder = RequestBuilder().url(url).header("Authorization", "Bearer $key")
    }

    private fun server(): Server? {
        val address = settings.flow(AppSettings.syncServerUrl).value.trim().trimEnd('/')
        val key = settings.flow(AppSettings.syncApiKey).value.trim()
        if (address.isEmpty() || key.isEmpty()) return null
        val base = address.toHttpUrlOrNull() ?: throw SyncException(SyncFailure.BadAddress)
        return Server(base, key)
    }

    private suspend fun runOnce() {
        if (graph.offline.value != OfflineState.Online) return
        _busy.value = true
        try {
            guarded { running.withLock { sync() } }
            _failure.value = null
        } catch (e: SyncException) {
            log?.log(Logger.Level.WARN, "sync stopped: ${e.failure}", e.cause)
            _failure.value = e.failure
        } finally {
            _busy.value = false
        }
    }

    /** Turns whatever [block] throws into a [SyncException] the UI can word. */
    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (c: CancellationException) {
        throw c
    } catch (e: SyncException) {
        throw e
    } catch (e: Exception) {
        val failure = when {
            e.isTransportFailure() -> SyncFailure.Network
            e is HttpStatusException && e.code == 401 -> SyncFailure.KeyRejected
            else -> SyncFailure.Coded(e.errorCode() ?: "E28016")
        }
        throw SyncException(failure, e)
    }

    private suspend fun sync() {
        // Without an address or key nothing is sent, but the link is remembered: the same account later
        // carries on from the queue, and another account replaces the library instead of merging into it.
        val server = server() ?: run {
            confirmed = null
            return
        }
        val identity = server.base.toString() + "\n" + server.key
        if (confirmed != identity) {
            val handle = read(server.request(server.url("v1", "me")).get().build()).text("handle")
                ?: throw SyncException(SyncFailure.Coded("E28017"))
            link(server.base.toString() + "|" + handle)
            confirmed = identity
        }
        repeat(MAX_ROUNDS) {
            push(server)
            val whole = settings.flow(AppSettings.syncItemOrder).value != "1"
            val since = if (whole) 0L else settings.flow(AppSettings.syncRevision).value.toLongOrNull() ?: 0L
            val url = server.url("v1", "library").newBuilder().addQueryParameter("since", since.toString()).build()
            val library = read(server.request(url).get().build())
            val revision = library.long("rev") ?: 0L
            if (revision < since) {
                // The server's history restarted; link again so nothing local is lost.
                settings.put(AppSettings.syncAccount, "")
                confirmed = null
                throw SyncException(SyncFailure.Coded("E28018"))
            }
            val lists = library.array("lists").map { parseList(it.jsonObject) }
            val gone = library.array("gone").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            val trash = library.array("trash").map { it.jsonObject }.mapNotNull { entry ->
                val item = (entry["item"] as? JsonObject)?.let(::parseItem) ?: return@mapNotNull null
                RemoteTrash(entry.text("list").orEmpty(), item, entry.long("at") ?: 0L)
            }
            val deleted = library.array("deleted").map { it.jsonObject }.map { list ->
                DeletedList(
                    id = list.text("id").orEmpty(),
                    mode = list.text("mode").orEmpty(),
                    name = list.text("name").orEmpty(),
                    source = list.text("source").orEmpty(),
                    remoteId = list.text("remote_id"),
                    deletedAt = list.long("at") ?: 0L,
                    itemCount = (list.long("count") ?: 0L).toInt(),
                )
            }
            if (store.applyRemote(lists, gone, trash, deleted)) {
                settings.put(AppSettings.syncRevision, revision.toString())
                settings.put(AppSettings.syncItemOrder, "1")
                settings.put(AppSettings.lastSyncAt, Clock.System.now().toEpochMilliseconds().toString())
                library.long("radio")?.let { takeRadio(server, it.toString()) }
                return
            }
        }
    }

    /** Takes the radio stations again when the server's are at another [revision] than the saved ones. */
    private suspend fun takeRadio(server: Server, revision: String) {
        if (settings.flow(AppSettings.radioRevision).value == revision) return
        settings.put(AppSettings.radioStations, send(server.request(server.url("v1", "radio")).get().build()))
        settings.put(AppSettings.radioRevision, revision)
    }

    /** Points the local library at [account]: the first link sends it up, another account replaces it. */
    private suspend fun link(account: String) {
        val current = settings.flow(AppSettings.syncAccount).value
        if (current == account) {
            store.linked = true
            return
        }
        if (settings.flow(AppSettings.syncDeviceId).value.isEmpty()) {
            settings.put(AppSettings.syncDeviceId, Uuid.random().toString())
        }
        if (current.isEmpty()) {
            store.linkAndQueueEverything()
        } else {
            store.wipe()
            store.linked = true
        }
        settings.put(AppSettings.syncRevision, "")
        settings.put(AppSettings.radioRevision, "")
        settings.put(AppSettings.syncAccount, account)
    }

    private suspend fun push(server: Server) {
        val device = settings.flow(AppSettings.syncDeviceId).value
        while (true) {
            val batch = store.pendingBatch(MAX_BATCH_BYTES)
            if (batch.isEmpty()) return
            val body = buildJsonObject {
                put("device", JsonPrimitive(device))
                put(
                    "ops",
                    buildJsonArray {
                        batch.forEach { change ->
                            val fields = Json.parseToJsonElement(change.payload).jsonObject
                            add(JsonObject(fields + ("seq" to JsonPrimitive(change.seq))))
                        }
                    },
                )
            }.toString()
            val answer = read(server.request(server.url("v1", "ops")).post(body.toRequestBody(JSON)).build(), UPLOAD_TIMEOUT)
            answer.array("rejected").forEach { log?.log(Logger.Level.WARN, "the server refused a change: $it") }
            val applied = answer.long("applied") ?: 0L
            if (applied < batch.last().seq) throw SyncException(SyncFailure.Coded("E28019"))
            store.acknowledge(applied)
        }
    }

    private suspend fun read(request: Request, timeout: kotlin.time.Duration = REQUEST_TIMEOUT): JsonObject =
        Json.parseToJsonElement(send(request, timeout)).jsonObject

    private suspend fun send(request: Request, timeout: kotlin.time.Duration = REQUEST_TIMEOUT, notFound: SyncFailure? = null): String =
        withContext(Dispatchers.IO) {
            client.execute(request, timeout = timeout).use { response ->
                if (response.code == 404 && notFound != null) throw SyncException(notFound)
                if (!response.isSuccessful) throw HttpStatusException(response.code)
                response.body.utf8String()
            }
        }

    private fun parseItem(item: JsonObject) = OwnItem(
        videoId = item.text("id").orEmpty().removePrefix("yt:"),
        title = item.text("title").orEmpty(),
        artist = item.text("artist"),
        channelUrl = item.text("channel_url"),
        thumbnailUrl = item.text("thumbnail_url"),
        duration = item.text("duration"),
        durationMs = item.long("duration_ms"),
        unavailable = item.flag("unavailable"),
    )

    private fun parseList(list: JsonObject): RemoteList = RemoteList(
        id = list.text("id").orEmpty(),
        mode = list.text("mode").orEmpty(),
        kind = list.text("kind").orEmpty(),
        name = list.text("name").orEmpty(),
        source = list.text("source").orEmpty(),
        remoteId = list.text("remote_id"),
        hidden = list.flag("hidden"),
        sortKey = list.long("sort_key") ?: 0L,
        createdAt = list.long("created_at") ?: 0L,
        owner = list.text("owner"),
        canEdit = list.text("access") != "ro",
        shares = list.array("shares").map { it.jsonObject }.map { OwnShare(it.text("handle").orEmpty(), it.text("access") == "rw") },
        items = list.array("items").map { parseItem(it.jsonObject) },
        entries = list.array("entries").map { it.jsonObject }.map { entry ->
            RemoteEntry(entry.text("item").orEmpty(), entry.text("source").orEmpty(), entry.long("pos") ?: 0L, entry.long("at") ?: 0L)
        },
        removed = list.array("removed").map { it.jsonObject }.map { it.text("item").orEmpty() to (it.long("at") ?: 0L) },
    )

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    private fun JsonObject.array(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()

    private companion object {
        val JSON = "application/json".toMediaType()
        val REQUEST_TIMEOUT = 20.seconds
        val UPLOAD_TIMEOUT = 60.seconds
        const val MAX_BATCH_BYTES = 1_000_000
        const val MAX_ROUNDS = 4
    }
}

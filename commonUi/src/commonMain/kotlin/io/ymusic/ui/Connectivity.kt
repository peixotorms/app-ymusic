package io.ymusic.ui

import androidx.compose.runtime.compositionLocalOf
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.network_back
import io.ymusic.ui.resources.network_lost
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.StringResource

/** What the shell knows about the network. [recheck] re-reads it now (the app polls with it while disconnected). */
class NetworkStatus(
    val connected: StateFlow<Boolean>,
    val airplaneMode: StateFlow<Boolean>,
    val recheck: () -> Unit = {},
)

enum class OfflineState {
    Online,

    /** The drawer's Offline library switch is on. */
    OfflineLibrary,

    /** Airplane mode with no connection. */
    Airplane,

    /** No connection, and the user asked for none of the above: the app waits for it to return. */
    NoNetwork,
    ;

    /** The user chose to be offline: only downloaded content is shown, and nothing is retried. */
    val chosen: Boolean get() = this == OfflineLibrary || this == Airplane
}

/** A change of the connection the user is told about. */
enum class NetworkNotice(val text: StringResource) {
    Lost(Res.string.network_lost),
    Back(Res.string.network_back),
}

internal fun offlineStateOf(offlineLibrary: Boolean, connected: Boolean, airplaneMode: Boolean): OfflineState = when {
    offlineLibrary -> OfflineState.OfflineLibrary
    connected -> OfflineState.Online
    airplaneMode -> OfflineState.Airplane
    else -> OfflineState.NoNetwork
}

internal val LocalOfflineState = compositionLocalOf { OfflineState.Online }

/** Emits when a lost connection returns: a feed that failed meanwhile loads again. Null outside the app shell. */
internal val LocalReconnected = compositionLocalOf<kotlinx.coroutines.flow.Flow<Unit>?> { null }

/** Re-reads the connection now, for a pull-to-refresh. No-op outside the app shell. */
internal val LocalNetworkRecheck = compositionLocalOf<() -> Unit> { {} }

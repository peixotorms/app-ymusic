package io.ymusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.dynamicengine.yt.YtAccountInfo
import io.ymusic.settings.AppSettings
import io.ymusic.settings.StringSetting
import io.ymusic.settings.flow
import io.ymusic.settings.put
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.account_connection
import io.ymusic.ui.resources.account_import_failed
import io.ymusic.ui.resources.account_import_hint
import io.ymusic.ui.resources.account_import_last
import io.ymusic.ui.resources.account_import_never
import io.ymusic.ui.resources.account_import_now
import io.ymusic.ui.resources.account_import_running
import io.ymusic.ui.resources.account_import_title
import io.ymusic.ui.resources.account_not_connected
import io.ymusic.ui.resources.account_sign_out
import io.ymusic.ui.resources.account_switch
import io.ymusic.ui.resources.account_sync_connected
import io.ymusic.ui.resources.account_sync_hint
import io.ymusic.ui.resources.account_sync_key
import io.ymusic.ui.resources.account_sync_last
import io.ymusic.ui.resources.account_sync_now
import io.ymusic.ui.resources.account_sync_running
import io.ymusic.ui.resources.account_sync_title
import io.ymusic.ui.resources.account_sync_url
import io.ymusic.ui.resources.account_sync_waiting
import io.ymusic.ui.resources.signin_button
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The drawer's Account: the Google sign-in the app reads YouTube and YT Music with, the import of
 * that account's likes and playlists, and the sync server's address and key.
 */
@Composable
internal fun AccountScreen(
    graph: AppGraph,
    signedIn: Boolean,
    profileReady: Boolean,
    account: YtAccountInfo?,
    onLogin: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    val scroll = rememberScrollState()
    TrackScroll { scroll.canScrollBackward }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = DesignSpacing.SettingsSectionGap + LocalMiniPlayerInset.current)) {
        SettingsSection(Res.string.account_connection) {
            when {
                !profileReady -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = DesignColors.Accent, strokeWidth = 2.dp)
                }
                signedIn && account != null -> AccountCard(account, onSignOut, onSwitchAccount)
                signedIn -> AccountActionRow(stringResource(Res.string.account_sign_out), null, onSignOut)
                else -> AccountActionRow(stringResource(Res.string.signin_button), stringResource(Res.string.account_not_connected), onLogin)
            }
        }
        val importer = graph.libraryImport
        if (importer != null) {
            SettingsSection(Res.string.account_import_title) { ImportRow(graph, importer, signedIn) }
        }
        SettingsSection(Res.string.account_sync_title) {
            Text(
                stringResource(Res.string.account_sync_hint),
                style = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary),
                modifier = Modifier.padding(horizontal = DesignSpacing.SettingsRowHorizontal, vertical = DesignSpacing.SettingsRowVertical),
            )
            SyncField(graph, AppSettings.syncServerUrl, Res.string.account_sync_url, KeyboardType.Uri, secret = false)
            SyncField(graph, AppSettings.syncApiKey, Res.string.account_sync_key, KeyboardType.Password, secret = true)
            graph.librarySync?.let { SyncStatus(graph, it) }
        }
    }
}

@Composable
private fun SyncStatus(graph: AppGraph, sync: LibrarySync) {
    val handle by sync.handle.collectAsStateWithLifecycle()
    val busy by sync.busy.collectAsStateWithLifecycle()
    val failure by sync.failure.collectAsStateWithLifecycle()
    val last by remember(graph) { graph.settings.flow(AppSettings.lastSyncAt) }.collectAsStateWithLifecycle()
    val address by remember(graph) { graph.settings.flow(AppSettings.syncServerUrl) }.collectAsStateWithLifecycle()
    val key by remember(graph) { graph.settings.flow(AppSettings.syncApiKey) }.collectAsStateWithLifecycle()
    val configured = address.isNotBlank() && key.isNotBlank()
    if (!configured) return
    val store = graph.ownLibrary
    val revision = store?.revision?.collectAsStateWithLifecycle()?.value
    val pending by produceState(0L, store, revision) { value = store?.pendingChanges() ?: 0L }
    val lastAt = last.toLongOrNull()
    val secondary = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary)
    Column(Modifier.fillMaxWidth().padding(horizontal = DesignSpacing.SettingsRowHorizontal, vertical = DesignSpacing.SettingsRowVertical)) {
        handle?.let {
            Text(
                stringResource(Res.string.account_sync_connected, "@$it"),
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Ink),
            )
        }
        val current = failure
        when {
            busy -> Text(stringResource(Res.string.account_sync_running), style = secondary)
            current != null -> Text(syncFailureText(current), style = secondary)
            lastAt != null -> Text(stringResource(Res.string.account_sync_last, formatShortDate(lastAt) + " " + formatTimeOfDay(lastAt)), style = secondary)
        }
        if (pending > 0) Text(stringResource(Res.string.account_sync_waiting, pending), style = secondary, modifier = Modifier.padding(top = 2.dp))
    }
    if (!busy) AccountActionRow(stringResource(Res.string.account_sync_now), null) { sync.request() }
}

@Composable
private fun ImportRow(graph: AppGraph, importer: LibraryImporter, signedIn: Boolean) {
    val running by importer.running.collectAsStateWithLifecycle()
    val error by importer.lastError.collectAsStateWithLifecycle()
    val last by remember(graph) { graph.settings.flow(AppSettings.lastImportAt) }.collectAsStateWithLifecycle()
    val lastAt = last.toLongOrNull()
    val status = when {
        running -> stringResource(Res.string.account_import_running)
        lastAt == null -> stringResource(Res.string.account_import_never)
        else -> stringResource(Res.string.account_import_last, formatShortDate(lastAt) + " " + formatTimeOfDay(lastAt))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = DesignSpacing.SettingsRowHorizontal, vertical = DesignSpacing.SettingsRowVertical)) {
        Text(stringResource(Res.string.account_import_hint), style = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary))
        Text(status, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Ink), modifier = Modifier.padding(top = 8.dp))
        error?.takeIf { !running }?.let { code ->
            Text(stringResource(Res.string.account_import_failed, code), style = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary), modifier = Modifier.padding(top = 2.dp))
        }
    }
    if (signedIn && !running) {
        AccountActionRow(stringResource(Res.string.account_import_now), null) { importer.start(minAgeMs = 0) }
    }
}

@Composable
private fun AccountActionRow(label: String, hint: String?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = DesignSpacing.SettingsRowHorizontal, vertical = DesignSpacing.SettingsRowVertical),
    ) {
        Text(label, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Accent))
        if (hint != null) {
            Text(hint, style = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary), modifier = Modifier.padding(top = DesignSpacing.Space2))
        }
    }
}

@Composable
private fun SyncField(graph: AppGraph, setting: StringSetting, label: StringResource, keyboard: KeyboardType, secret: Boolean) {
    val stored by remember(graph, setting) { graph.settings.flow(setting) }.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf(stored) }
    // What this field last saved: a stored value that differs came from elsewhere and replaces the text.
    var saved by remember { mutableStateOf(stored) }
    LaunchedEffect(stored) {
        if (stored != saved) {
            saved = stored
            text = stored
        }
    }
    // One writer, latest text only: a write per keystroke could land out of order.
    LaunchedEffect(graph, setting) {
        snapshotFlow { text.trim() }.drop(1).collectLatest { value ->
            delay(SYNC_FIELD_SAVE_DELAY_MS)
            saved = value
            graph.settings.put(setting, value)
        }
    }
    AppTextField(
        value = text,
        onValueChange = { text = it },
        label = stringResource(label),
        modifier = Modifier.fillMaxWidth().padding(horizontal = DesignSpacing.SettingsRowHorizontal, vertical = 6.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}

private const val SYNC_FIELD_SAVE_DELAY_MS = 300L

@Composable
private fun BoxScope.AccountAvatarFallback(name: String?) {
    Box(
        Modifier.matchParentSize().background(DesignColors.Ink, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val initial = name?.firstOrNull()?.uppercaseChar()
        if (initial != null) {
            Text(
                initial.toString(),
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = DesignColors.OnInk),
            )
        } else {
            Icon(Icons.Filled.Person, null, tint = DesignColors.OnInk)
        }
    }
}

@Composable
private fun AccountCard(account: YtAccountInfo, onSignOut: () -> Unit, onSwitchAccount: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 15.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(Modifier.size(46.dp).a11ySilent()) {
            // The disc only backs the fallback: under the photo its AA edge bleeds through as a dark ring.
            val fallback: @Composable BoxScope.() -> Unit = { AccountAvatarFallback(account.name) }
            if (account.thumbs.isNotEmpty()) ThumbImage(account.thumbs, CircleShape, fallback) else fallback()
        }
        Column(Modifier.weight(1f)) {
            Text(
                account.name.orEmpty(),
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DesignColors.Ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            (account.email ?: account.handle)?.let { line ->
                Text(
                    line,
                    style = TextStyle(fontSize = 13.sp, color = DesignColors.InkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MoreMenu(
            ItemActions(
                buildList {
                    if (platformUsesTouch) {
                        add(stringResource(Res.string.account_switch) to onSwitchAccount)
                    }
                    add(stringResource(Res.string.account_sign_out) to onSignOut)
                },
            ),
            inFocusableItem = false,
        )
    }
}

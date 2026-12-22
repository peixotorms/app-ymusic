package io.ymusic.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.player.PlayableItem
import io.ymusic.settings.AppSettings
import io.ymusic.settings.flow
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.radio_empty
import io.ymusic.ui.resources.radio_no_server
import io.ymusic.ui.resources.radio_open_account
import io.ymusic.ui.resources.section_radio
import org.jetbrains.compose.resources.stringResource

/** The radio stations of the sync server, by country. A tap plays; what is listed, and in which order, is up to the server. */
@Composable
internal fun RadioScreen(graph: AppGraph, coordinator: PlaybackCoordinator, onOpenAccount: () -> Unit, onOpenDownloads: () -> Unit) {
    LaunchedEffect(graph) { graph.librarySync?.request() }
    if (LocalOfflineState.current.chosen) {
        OfflineNotice(stringResource(Res.string.section_radio), onOpenDownloads)
        return
    }
    val countries by graph.radio.collectAsStateWithLifecycle()
    if (countries.isEmpty()) {
        val server by remember(graph) { graph.settings.flow(AppSettings.syncServerUrl) }.collectAsStateWithLifecycle()
        NoStations(onOpenAccount.takeIf { server.isBlank() })
        return
    }
    val queue by coordinator.player.queue.collectAsStateWithLifecycle()
    val playing = (queue.currentItem as? PlayableItem.LocalMedia)?.stationId
    LazyVerticalGrid(
        GridCells.Adaptive(StationMinWidth),
        Modifier.fillMaxSize().listKeyboardNavigation(),
        state = rememberLazyGridState(),
        contentPadding = PaddingValues(
            start = DesignSpacing.Space16,
            end = DesignSpacing.Space16,
            bottom = DesignSpacing.Space16 + LocalMiniPlayerInset.current,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        countries.forEach { country ->
            item(key = "country:" + country.code, span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    listOf(country.flag, country.name).filter { it.isNotEmpty() }.joinToString("  "),
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DesignColors.InkStrong),
                    modifier = Modifier.padding(top = DesignSpacing.Space16).semantics { heading() },
                )
            }
            items(country.stations, key = { it.id }) { station ->
                StationTile(station, playing == station.id) { coordinator.playStation(station) }
            }
        }
    }
}

@Composable
private fun StationTile(station: RadioStation, current: Boolean, onPlay: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.clip(shape).clickable(role = Role.Button, onClick = onPlay).semantics { selected = current },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            // Several logos are black to their edge: the line is what shows them on a dark screen.
            Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
                .border(if (current) 2.dp else 1.dp, if (current) DesignColors.Accent else DesignColors.Outline, shape),
        ) {
            ArtImage(station.logo, shape) { ThumbPlaceholder(Icons.Outlined.Radio, 28.dp) }
        }
        Text(
            station.name,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = if (current) DesignColors.Accent else DesignColors.Ink,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
        )
    }
}

@Composable
private fun NoStations(onOpenAccount: (() -> Unit)?) {
    EmptyState(
        stringResource(if (onOpenAccount != null) Res.string.radio_no_server else Res.string.radio_empty),
        actionLabel = stringResource(Res.string.radio_open_account),
        onReload = onOpenAccount,
    )
}

private val StationMinWidth = 96.dp

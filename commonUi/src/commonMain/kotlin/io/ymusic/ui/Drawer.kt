package io.ymusic.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.app_name
import io.ymusic.ui.resources.badge_premium
import io.ymusic.ui.resources.drawer_group_app
import io.ymusic.ui.resources.drawer_group_modes
import io.ymusic.ui.resources.drawer_later
import io.ymusic.ui.resources.drawer_offline_library
import io.ymusic.ui.resources.update_check
import io.ymusic.ui.resources.ymusic_logo_square
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The premium badge's green chip (mockup values; dark counterparts keep the same relationships). */
private val BrandGreenInk: Color @Composable get() = if (DesignColors.isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
private val BrandGreenBg: Color @Composable get() = if (DesignColors.isDark) Color(0xFF11301C) else Color(0xFFEAFAF0)
private val BrandGreenBorder: Color @Composable get() = if (DesignColors.isDark) Color(0xFF1D4A2C) else Color(0xFFCDEED9)

/** The logo, clipped to its disc here: clipped layer by layer, the rim's antialiasing compounds into a hard step. */
@Composable
internal fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painterResource(Res.drawable.ymusic_logo_square),
        contentDescription = null,
        modifier = modifier.size(size).clip(CircleShape),
    )
}

/** The sections the app's navigation lists, on both the drawer and the rail. */
internal fun listedSections(showCatalogue: Boolean): List<AppSection> =
    AppSection.entries.filter { it.group >= 0 && (it != AppSection.Catalogue || showCatalogue) }

/** The drawer's group titles, by [AppSection.group]. */
internal val DrawerGroupTitles = listOf(Res.string.drawer_group_modes, Res.string.drawer_group_app)

/** The "Offline library" switch: on, the app shows and plays downloads only. */
class OfflineLibraryToggle(val on: Boolean, val set: (Boolean) -> Unit)

/** The navigation drawer (design/final/drawer.html): brand header + three nav sections. */
@Composable
fun AppDrawer(
    section: AppSection,
    appVersion: String?,
    onSelect: (AppSection) -> Unit,
    showCatalogue: Boolean = false,
    offlineLibrary: OfflineLibraryToggle? = null,
    /** The updater: "Check for update" is highlighted while it has an update waiting. */
    updates: AppUpdates? = null,
    /** "Check for update", or null where the app cannot update itself (iOS). */
    onCheckUpdate: (() -> Unit)? = null,
    /** Shows the PREMIUM badge. */
    premium: Boolean = false,
    websiteUrl: String = AppLinks(null).website,
    /** Whether the drawer is open: each opening lands keyboard focus on the current section's item. */
    open: Boolean = false,
    /** The window inset the drawer's parent pads at its start: the sheet reaches under it, or a closed drawer leaves only the parent, not the window. */
    startInset: Dp = 0.dp,
) {
    ModalDrawerSheet(
        modifier = Modifier.offset(x = -startInset).width(DrawerSheetWidth + startInset),
        drawerContainerColor = DesignColors.Surface,
        drawerShape = RoundedCornerShape(0.dp),
        windowInsets = WindowInsets(0),
    ) {
        Column(Modifier.fillMaxHeight().padding(start = startInset)) {
            val updateStatus = updates?.status?.collectAsStateWithLifecycle()?.value
            val updateWaiting = updateStatus is AppUpdateStatus.Offered
            DrawerHeader(appVersion, premium, onCheckUpdate, updateWaiting, websiteUrl)
            HorizontalDivider(color = DesignColors.Divider)
            val listed = listedSections(showCatalogue)
            // Keyed on open: Material3's drawer keeps its content composed while closed.
            val activeItemFocus = remember { FocusRequester() }
            LaunchedEffect(open) {
                if (open && section in listed) activeItemFocus.requestFocus()
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).listKeyboardNavigation().padding(vertical = 8.dp)) {
                listed
                    .groupBy { it.group }
                    .entries
                    .forEachIndexed { index, (group, sections) ->
                        if (index > 0) {
                            HorizontalDivider(color = DesignColors.Divider, modifier = Modifier.padding(vertical = 4.dp))
                        }
                        DrawerGroupTitles.getOrNull(group)?.let { DrawerGroupTitle(stringResource(it)) }
                        if (group == 1 && offlineLibrary != null) DrawerOfflineToggle(offlineLibrary)
                        sections.forEach { s ->
                            val active = s == section
                            DrawerItem(s, active = active, focusRequester = if (active) activeItemFocus else null) { onSelect(s) }
                        }
                    }
            }
        }
    }
}

@Composable
internal fun DrawerGroupTitle(text: String, start: Dp = DrawerIconStart) {
    Text(
        text.uppercase(),
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = DesignColors.InkFaint),
        modifier = Modifier.fillMaxWidth().padding(start = start, end = DrawerIconStart, top = 10.dp, bottom = 6.dp),
    )
}

@Composable
internal fun DrawerOfflineToggle(toggle: OfflineLibraryToggle, iconStart: Dp = DrawerIconStart) {
    val label = stringResource(Res.string.drawer_offline_library)
    Row(
        Modifier.fillMaxWidth()
            .toggleable(toggle.on, role = Role.Switch, onValueChange = toggle.set)
            .padding(start = iconStart, end = DrawerIconStart, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.CloudOff, null, Modifier.size(DrawerIconSize), tint = if (toggle.on) DesignColors.Accent else DesignColors.Ink)
        Text(label, style = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.InkStrong), modifier = Modifier.weight(1f))
        Switch(checked = toggle.on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = DesignColors.Accent))
    }
}

@Composable
private fun DrawerHeader(appVersion: String?, premium: Boolean, onCheckUpdate: (() -> Unit)?, updateWaiting: Boolean, websiteUrl: String) {
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 13.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            AppLogo(46.dp)
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(Res.string.app_name),
                        style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = DesignColors.InkStrong),
                    )
                    if (premium) {
                        PremiumBadge()
                    }
                }
                appVersion?.let {
                    Text(
                        it,
                        style = TextStyle(fontSize = 11.sp, color = DesignColors.InkFaint),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        DrawerLinks(onCheckUpdate, updateWaiting, websiteUrl)
    }
}

@Composable
internal fun PremiumBadge() {
    Text(
        stringResource(Res.string.badge_premium),
        style = TextStyle(
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.54.sp,
            color = BrandGreenInk,
        ),
        modifier = Modifier
            .background(BrandGreenBg, RoundedCornerShape(5.dp))
            .border(1.dp, BrandGreenBorder, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Text links under the logo, as in YMusicLegacy's drawer header; accent and a trailing dot while an update is waiting. */
@Composable
internal fun DrawerLinks(onCheckUpdate: (() -> Unit)?, updateWaiting: Boolean, websiteUrl: String) {
    val uriHandler = LocalUriHandler.current
    Column(Modifier.padding(top = DesignSpacing.Space8)) {
        if (onCheckUpdate != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeaderLink(stringResource(Res.string.update_check), highlighted = updateWaiting, onClick = onCheckUpdate)
                if (updateWaiting) {
                    Box(Modifier.size(DesignSpacing.Space8).background(DesignColors.Accent, CircleShape))
                }
            }
        }
        HeaderLink("GitHub") { uriHandler.openUri(websiteUrl) }
    }
}

@Composable
private fun HeaderLink(text: String, highlighted: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        style = TextStyle(
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (highlighted) DesignColors.Accent else DesignColors.InkSecondary,
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(DesignSpacing.Space4))
            .clickable(onClick = onClick)
            .padding(DesignSpacing.Space4),
    )
}

@Composable
internal fun DrawerItem(
    section: AppSection,
    active: Boolean,
    focusRequester: FocusRequester? = null,
    iconStart: Dp = DrawerIconStart,
    onClick: () -> Unit,
) = DrawerRow(section.icon, stringResource(section.label), active, focusRequester, iconStart, enabled = section.available, onClick = onClick)

@Composable
private fun DrawerRow(
    icon: ImageVector,
    label: String,
    active: Boolean,
    focusRequester: FocusRequester?,
    iconStart: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    Box(
        Modifier.fillMaxWidth().then(focusMod)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else DisabledSectionAlpha)
            .semantics { selected = active }
            .background(if (active) scheme.primaryContainer else Color.Transparent),
    ) {
        if (active) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .size(width = 3.dp, height = 33.dp)
                    .background(DesignColors.Accent, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = iconStart, end = DrawerIconStart, top = 11.dp, bottom = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                null,
                Modifier.size(DrawerIconSize),
                tint = if (active) scheme.onPrimaryContainer else DesignColors.Ink,
            )
            val labelStyle = when {
                active -> TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = scheme.onPrimaryContainer)
                else -> TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.InkStrong)
            }
            Text(label, style = labelStyle, modifier = Modifier.weight(1f))
            if (!enabled) {
                Text(stringResource(Res.string.drawer_later), style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = DesignColors.InkSecondary))
            }
        }
    }
}

internal const val DisabledSectionAlpha = 0.4f

private val DrawerSheetWidth = 300.dp
internal val DrawerIconSize = DesignSpacing.Space24
private val DrawerIconStart = 20.dp

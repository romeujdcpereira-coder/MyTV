package com.romeu.mytv.ui

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.background
import com.romeu.mytv.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.GROUP_ALL
import com.romeu.mytv.GROUP_FAVORITES
import com.romeu.mytv.Screen
import com.romeu.mytv.data.Channel
import com.romeu.mytv.data.EpgEntry
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val hourFmt = SimpleDateFormat("HH:mm", Locale.FRANCE)

@Composable
fun LiveScreen(vm: AppViewModel) {
    val groups = remember(vm.content, vm.hiddenGroups, vm.showHidden, vm.groupSort, vm.groupOrder) { vm.visibleGroups() }
    val counts = remember(groups, vm.favorites, vm.hiddenChannels, vm.channelSort) {
        groups.associateWith { vm.groupCount(it) }
    }
    var searching by remember { mutableStateOf(false) }
    // The category column folds away once a category is chosen, so the channel names have room.
    var groupsOpen by remember { mutableStateOf(vm.currentChannel == null) }
    val channels = remember(
        vm.selectedGroup, vm.content, vm.favoriteOrder, vm.hiddenChannels, vm.hiddenGroups, vm.showHidden, vm.channelSort,
        vm.search, searching,
    ) { if (searching && vm.search.isNotBlank()) vm.searchChannels(vm.search) else vm.channelsFor(vm.selectedGroup) }

    val groupState = rememberLazyListState()
    val chState = rememberLazyListState()
    val groupFocus = remember { FocusRequester() }
    val currentFocus = remember { FocusRequester() }
    val firstChFocus = remember { FocusRequester() }
    var groupMenu by remember { mutableStateOf<String?>(null) }
    var channelMenu by remember { mutableStateOf<Channel?>(null) }
    var focusChannelsAfterGroupClick by remember { mutableStateOf(false) }
    var refocusChannels by remember { mutableStateOf(0) }
    val vpnBlocked = vpnGuard(vm)

    // Entering the screen: resume the preview and put the remote on the current channel.
    LaunchedEffect(Unit) {
        if (vm.liveLayout != "list") vm.replayCurrent()
        val gi = groups.indexOf(vm.selectedGroup).coerceAtLeast(0)
        groupState.scrollToItem(gi)
        val ci = channels.indexOfFirst { it.key == vm.currentChannel?.key }
        if (ci >= 0) {
            chState.scrollToItem(ci)
            delay(120)
            if (runCatching { currentFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        delay(120)
        runCatching { groupFocus.requestFocus() }
    }
    // Opening the category list puts the remote on the current category.
    LaunchedEffect(groupsOpen) {
        if (!groupsOpen) return@LaunchedEffect
        groupState.scrollToItem(groups.indexOf(vm.selectedGroup).coerceAtLeast(0))
        delay(100)
        runCatching { groupFocus.requestFocus() }
    }
    // After choosing a category, jump to its first channel.
    LaunchedEffect(vm.selectedGroup, refocusChannels) {
        if (!focusChannelsAfterGroupClick) return@LaunchedEffect
        focusChannelsAfterGroupClick = false
        chState.scrollToItem(0)
        delay(120)
        runCatching { firstChFocus.requestFocus() }.onFailure { runCatching { currentFocus.requestFocus() } }
    }

    // Time of the last "left" press on the remote: the folded category rail only opens right after one,
    // not when focus falls on it by itself (e.g. while the list folds away after choosing a category).
    var lastLeft by remember { mutableStateOf(0L) }
    Row(
        Modifier.fillMaxSize().background(C.bg).padding(20.dp)
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft) lastLeft = System.currentTimeMillis()
                false
            },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // ---- categories (folded) ----
        if (!groupsOpen) {
            FocusBox(
                modifier = Modifier.width(58.dp).fillMaxHeight()
                    .onFocusChanged { if (it.isFocused && System.currentTimeMillis() - lastLeft < 400) groupsOpen = true },
                onClick = { groupsOpen = true },
            ) { f ->
                Column(
                    Modifier.fillMaxSize().padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("☰", color = if (f) C.accentDark else C.accent, fontSize = 26.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("▶", color = if (f) C.accentDark else C.muted, fontSize = 14.sp)
                }
            }
        }
        // ---- categories ----
        if (groupsOpen) Column(Modifier.weight(0.27f).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Header(tr("Catégories"), Modifier.weight(1f))
                PillButton("⚙ " + tr("Gérer"), small = true) { vm.push(Screen.ManageGroups("live")) }
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(state = groupState, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                itemsIndexed(groups, key = { _, g -> g }) { _, g ->
                    val isHidden = g in vm.hiddenGroups
                    FocusBox(
                        modifier = Modifier.fillMaxWidth(),
                        selected = g == vm.selectedGroup,
                        dimmed = isHidden,
                        focusRequester = if (g == vm.selectedGroup) groupFocus else null,
                        onLongClick = if (g != GROUP_ALL && g != GROUP_FAVORITES) ({ groupMenu = g }) else null,
                        onClick = {
                            focusChannelsAfterGroupClick = true
                            groupsOpen = false
                            if (vm.selectedGroup == g) refocusChannels++
                            vm.selectedGroup = g
                        },
                    ) { f ->
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            val icon = when (g) { GROUP_FAVORITES -> "♥ "; GROUP_ALL -> "☰ "; else -> "" }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    icon + vm.groupLabel(g), color = if (f) C.accentDark else C.text, fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 17.sp, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    (if (isHidden) tr("Masquée · ") else "") + tr("%d chaînes", counts[g] ?: 0),
                                    color = if (f) C.accentDark else C.muted, fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
                item(key = "toggle-hidden") {
                    FocusBox(modifier = Modifier.fillMaxWidth(), onClick = { vm.showHidden = !vm.showHidden }) { f ->
                        Text(
                            if (vm.showHidden) tr("Cacher les éléments masqués") else tr("Voir les éléments masqués"),
                            color = if (f) C.accentDark else C.muted, fontSize = 15.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }

        // ---- channels ----
        val withPreview = vm.liveLayout != "list"
        Column(Modifier.weight(if (!withPreview) 1f else if (groupsOpen) 0.35f else 0.55f).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Header(
                    if (searching && vm.search.isNotBlank()) tr("Recherche") + " · ${channels.size}"
                    else "${vm.groupLabel(vm.selectedGroup)} · ${channels.size}",
                    Modifier.weight(1f),
                )
                PillButton("🔍", small = true, selected = searching) {
                    searching = !searching
                    if (!searching) vm.search = ""
                }
                val sortShort = when (vm.channelSort) {
                    com.romeu.mytv.data.SortMode.ALPHA -> "⇅ A-Z"
                    com.romeu.mytv.data.SortMode.NUMBER -> "⇅ N°"
                    else -> "⇅"
                }
                PillButton(sortShort, small = true) { vm.cycleChannelSort() }
            }
            if (searching) {
                androidx.compose.material3.OutlinedTextField(
                    value = vm.search,
                    onValueChange = { vm.search = it },
                    placeholder = { Text(tr("Nom de la chaîne…")) },
                    singleLine = true,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = C.text, unfocusedTextColor = C.text,
                        focusedBorderColor = C.accent, unfocusedBorderColor = C.panel2, cursorColor = C.accent,
                        focusedPlaceholderColor = C.muted, unfocusedPlaceholderColor = C.muted,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            if (channels.isEmpty()) {
                Text(
                    if (vm.selectedGroup == GROUP_FAVORITES) tr("Aucun favori.\nAppui long sur une chaîne pour l'ajouter.")
                    else tr("Aucune chaîne ici."),
                    color = C.muted, fontSize = 17.sp, modifier = Modifier.padding(12.dp),
                )
            }
            LazyColumn(state = chState, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                itemsIndexed(channels, key = { _, c -> c.key }) { i, ch ->
                    val isCurrent = ch.key == vm.currentChannel?.key
                    FocusBox(
                        modifier = Modifier.fillMaxWidth(),
                        selected = isCurrent,
                        dimmed = ch.key in vm.hiddenChannels,
                        focusRequester = when {
                            isCurrent -> currentFocus
                            i == 0 -> firstChFocus
                            else -> null
                        },
                        onLongClick = { channelMenu = ch },
                        onClick = { if (isCurrent || vm.liveLayout == "list") vm.watchFullscreen(ch) else vm.play(ch) },
                    ) { f -> ChannelRow(ch, f, ch.key in vm.favorites, onMore = { channelMenu = ch }) }
                }
            }
        }

        // ---- preview ----
        if (withPreview) Column(Modifier.weight(if (groupsOpen) 0.38f else 0.45f).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Header(vm.current?.name ?: "", Modifier.weight(1f))
                PillButton("📅 " + tr("Guide TV"), small = true) { vm.push(Screen.Guide) }
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black),
            ) {
                if (vm.currentChannel != null) {
                    PlayerSurface(Modifier.fillMaxSize())
                    PlayerOverlays(vpnBlocked, big = false)
                } else {
                    Text(tr("Choisis une chaîne"), color = C.muted, fontSize = 18.sp, modifier = Modifier.align(Alignment.Center))
                }
            }
            Spacer(Modifier.height(12.dp))
            vm.currentChannel?.let { ch ->
                Text("${ch.number}  ${ch.name}", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, lineHeight = 21.sp, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                EpgList(vm.epg)
            }
        }
    }

    groupMenu?.let { g ->
        val hidden = g in vm.hiddenGroups
        MenuDialog(
            title = g,
            items = listOf(MenuItem(if (hidden) tr("Afficher la catégorie") else tr("Masquer la catégorie")) { vm.toggleHiddenGroup(g) }),
            onDismiss = { groupMenu = null },
        )
    }
    channelMenu?.let { ch ->
        val fav = ch.key in vm.favorites
        val hidden = ch.key in vm.hiddenChannels
        MenuDialog(
            title = ch.name,
            items = listOf(
                MenuItem(if (fav) tr("Retirer des favoris") else tr("Ajouter aux favoris")) { vm.toggleFavorite(ch) },
                MenuItem(if (hidden) tr("Afficher la chaîne") else tr("Masquer la chaîne")) { vm.toggleHiddenChannel(ch) },
                MenuItem(tr("Regarder en plein écran")) { vm.watchFullscreen(ch) },
            ) + if (fav && vm.selectedGroup == GROUP_FAVORITES && !searching) listOf(
                MenuItem("▲ " + tr("Monter dans les favoris")) { vm.moveFavorite(ch, -1) },
                MenuItem("▼ " + tr("Descendre dans les favoris")) { vm.moveFavorite(ch, 1) },
            ) else emptyList(),
            onDismiss = { channelMenu = null },
        )
    }
}

@Composable
private fun Header(text: String, modifier: Modifier = Modifier) {
    Text(text, color = C.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 4.dp))
}

@Composable
fun ChannelRow(ch: Channel, focused: Boolean, fav: Boolean, onMore: (() -> Unit)? = null) {
    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            ch.number.toString(), color = if (focused) C.accentDark else C.muted, fontSize = 11.sp,
            modifier = Modifier.width(34.dp),
        )
        Box(
            Modifier.size(width = 42.dp, height = 28.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x22FFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            if (ch.logo != null) {
                AsyncImage(model = ch.logo, contentDescription = null, modifier = Modifier.fillMaxSize().padding(2.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            ch.name, color = if (focused) C.accentDark else C.text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            maxLines = 2, lineHeight = 16.sp, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (fav) Text("♥", color = if (focused) C.accentDark else C.accent, fontSize = 16.sp)
        if (onMore != null) {
            // Touch shortcut to the options (the remote uses a long press on OK).
            Text(
                "⋮", color = if (focused) C.accentDark else C.muted, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .pointerInput(Unit) { detectTapGestures(onTap = { onMore() }) }
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
fun EpgList(epg: List<EpgEntry>) {
    if (epg.isEmpty()) {
        Text(tr("Pas de programme disponible"), color = C.muted, fontSize = 15.sp)
        return
    }
    val now = System.currentTimeMillis()
    epg.take(3).forEachIndexed { i, e ->
        val live = now in e.start until e.end
        Column(
            Modifier.fillMaxWidth().padding(bottom = 8.dp)
                .background(if (live) C.panel2 else C.panel, RoundedCornerShape(10.dp)).padding(12.dp),
        ) {
            Text(
                "${hourFmt.format(Date(e.start))} – ${hourFmt.format(Date(e.end))}" + if (live) "  ·  " + tr("En cours") else "",
                color = if (live) C.accent else C.muted, fontSize = 12.sp,
            )
            Text(e.title, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (live) {
                val p = ((now - e.start).toFloat() / (e.end - e.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { p }, color = C.accent, trackColor = C.panel, modifier = Modifier.fillMaxWidth())
                if (i == 0 && e.description.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(e.description, color = C.muted, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

package com.romeu.mytv.ui

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.Screen
import com.romeu.mytv.data.Episode
import com.romeu.mytv.data.SeriesDetails
import com.romeu.mytv.data.SeriesItem
import com.romeu.mytv.data.VodDetails
import com.romeu.mytv.data.VodItem
import com.romeu.mytv.tr

private const val ALL = "\u0000all"
private const val FAV = "\u0000fav"

/** A poster in the grid, either a film or a series. */
private data class Card(val key: String, val name: String, val poster: String?, val group: String, val badge: String?, val added: Long)

/** What the Films / Séries screens looked like when left, so coming back from a detail page lands in the same place. */
private class VodBrowseMemory {
    var group: String = ALL
    var query: String = ""
    var sort: Int = 0
    var index: Int = 0
    var offset: Int = 0
    var lastKey: String? = null
}
private val vodMemory = mutableMapOf<String, VodBrowseMemory>()

private enum class VodSort(val label: String) { PROVIDER("Ordre du fournisseur"), RECENT("Récents"), ALPHA("De A à Z") }

@Composable
fun VodBrowseScreen(vm: AppViewModel, series: Boolean) {
    LaunchedEffect(Unit) { vm.loadVod(force = false) }
    val v = vm.vod
    val mem = remember(series) { vodMemory.getOrPut(if (series) "s" else "m") { VodBrowseMemory() } }
    var group by remember { mutableStateOf(mem.group) }
    var query by remember { mutableStateOf(mem.query) }
    var sort by remember { mutableStateOf(VodSort.values()[mem.sort]) }
    SideEffect { mem.group = group; mem.query = query; mem.sort = sort.ordinal }
    var menuFor by remember { mutableStateOf<Card?>(null) }
    val firstFocus = remember { FocusRequester() }
    val lastFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState(mem.index, mem.offset)
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        onDispose { mem.index = gridState.firstVisibleItemIndex; mem.offset = gridState.firstVisibleItemScrollOffset }
    }

    val cards: List<Card> = remember(v, series) {
        if (v == null) emptyList()
        else if (series) v.series.map { Card(it.key, it.name, it.poster, it.group, it.rating?.let { r -> "★ $r" } ?: it.year, 0) }
        else v.movies.map { Card(it.key, it.name, it.poster, it.group, it.rating?.let { r -> "★ $r" }, it.added) }
    }
    val kind = if (series) "s" else "m"
    val hidden = vm.vodHidden(kind)
    val groups: List<String> = remember(v, series, hidden, vm.vodSort(kind), vm.vodOrderM, vm.vodOrderS) {
        if (v == null) emptyList() else listOf(FAV, ALL) + vm.vodGroupsAll(kind).filter { it !in hidden }
    }
    val shown = remember(cards, group, query, sort, vm.vodFavorites, hidden) {
        val q = query.trim().lowercase()
        var list = when {
            q.isNotEmpty() -> cards.filter { it.name.lowercase().contains(q) }
            group == FAV -> cards.filter { it.key in vm.vodFavorites }
            group == ALL -> cards.filter { it.group !in hidden }
            else -> cards.filter { it.group == group }
        }
        list = when (sort) {
            VodSort.ALPHA -> list.sortedBy { it.name.lowercase() }
            VodSort.RECENT -> list.sortedByDescending { it.added }
            VodSort.PROVIDER -> list
        }
        list
    }

    fun open(c: Card) {
        val vv = vm.vod ?: return
        mem.lastKey = c.key
        if (series) vv.series.firstOrNull { it.key == c.key }?.let { vm.push(Screen.SeriesDetail(it)) }
        else vv.movies.firstOrNull { it.key == c.key }?.let { vm.push(Screen.MovieDetail(it)) }
    }

    Row(Modifier.fillMaxSize().background(C.bg).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // ---- categories ----
        Column(Modifier.weight(0.26f).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Text(if (series) tr("Séries") else tr("Films"), color = C.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(start = 4.dp))
                PillButton("⚙ " + tr("Gérer"), small = true) { vm.push(Screen.ManageGroups(kind)) }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                items(groups, key = { it }) { g ->
                    FocusBox(
                        modifier = Modifier.fillMaxWidth(),
                        selected = g == group && query.isBlank(),
                        focusRequester = if (g == ALL) firstFocus else null,
                        onClick = { group = g; query = ""; mem.lastKey = null; scope.launch { gridState.scrollToItem(0) } },
                    ) { f ->
                        val label = when (g) { FAV -> "♥ " + tr("Favoris"); ALL -> "☰ " + tr("Tout"); else -> g }
                        val count = when (g) {
                            FAV -> cards.count { it.key in vm.vodFavorites }
                            ALL -> cards.count { it.group !in hidden }
                            else -> cards.count { it.group == g }
                        }
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(label, color = if (f) C.accentDark else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(count.toString(), color = if (f) C.accentDark else C.muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // ---- grid ----
        Column(Modifier.weight(0.74f).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("🔍 " + tr("Rechercher")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = C.text, unfocusedTextColor = C.text,
                        focusedBorderColor = C.accent, unfocusedBorderColor = C.panel2,
                        focusedPlaceholderColor = C.muted, unfocusedPlaceholderColor = C.muted, cursorColor = C.accent,
                    ),
                    modifier = Modifier.weight(1f),
                )
                PillButton("⇅ " + tr(sort.label), small = true) {
                    sort = VodSort.values()[(sort.ordinal + 1) % VodSort.values().size]
                }
                PillButton("⟳", small = true) { vm.loadVod(force = true) }
            }
            Spacer(Modifier.height(10.dp))
            when {
                vm.vodLoading && v == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = C.accent)
                        Spacer(Modifier.height(10.dp))
                        Text(tr("Chargement du catalogue…"), color = C.muted, fontSize = 16.sp)
                    }
                }
                vm.vodError != null && v == null -> Text(tr("Impossible de charger le catalogue : %s", vm.vodError), color = C.danger, fontSize = 16.sp)
                shown.isEmpty() -> Text(
                    if (group == FAV && query.isBlank()) tr("Aucun favori. Appui long sur une affiche pour l'ajouter.") else tr("Rien à afficher ici."),
                    color = C.muted, fontSize = 16.sp,
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (vm.bigPosters) 170.dp else 120.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(shown, key = { it.key }) { c ->
                        PosterCard(c.name, c.poster, c.badge, fav = c.key in vm.vodFavorites,
                            progress = if (series) 0f else progressOf(vm, c.key),
                            focusRequester = if (c.key == mem.lastKey) lastFocus else null,
                            onLongClick = { menuFor = c }, onClick = { open(c) })
                    }
                }
            }
        }
    }
    // Back from a detail page: the remote goes back to the poster that was opened; otherwise to the categories.
    LaunchedEffect(v != null) {
        delay(120)
        val back = mem.lastKey != null && runCatching { lastFocus.requestFocus() }.isSuccess
        if (!back) runCatching { firstFocus.requestFocus() }
    }

    menuFor?.let { c ->
        val fav = c.key in vm.vodFavorites
        MenuDialog(
            title = c.name,
            items = listOf(
                MenuItem(tr("Ouvrir")) { open(c) },
                MenuItem(if (fav) tr("Retirer des favoris") else tr("Ajouter aux favoris")) { vm.toggleVodFavorite(c.key) },
            ),
            onDismiss = { menuFor = null },
        )
    }
}

private fun progressOf(vm: AppViewModel, key: String): Float {
    val d = vm.duration(key)
    val p = vm.position(key)
    return if (d > 0 && p > 0) (p.toFloat() / d).coerceIn(0f, 1f) else 0f
}

@Composable
private fun PosterCard(
    name: String,
    poster: String?,
    badge: String?,
    fav: Boolean,
    progress: Float,
    focusRequester: FocusRequester? = null,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    FocusBox(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), focusRequester = focusRequester,
        onLongClick = onLongClick, onClick = onClick) { f ->
        Column(Modifier.padding(6.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(C.panel2)) {
                if (poster != null) {
                    AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(name.take(1).uppercase(), color = C.muted, fontSize = 40.sp, modifier = Modifier.align(Alignment.Center))
                }
                if (fav) Text("♥", color = C.accent, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                if (badge != null) {
                    Text(badge, color = C.text, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomStart).padding(5.dp)
                        .background(Color(0xAA000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
                }
                if (progress > 0f) {
                    LinearProgressIndicator(progress = { progress }, color = C.accent, trackColor = Color(0x66000000),
                        modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(name, color = if (f) C.accentDark else C.text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium, modifier = Modifier.height(36.dp))
        }
    }
}

// ---------------------------------------------------------------- film

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MovieDetailScreen(vm: AppViewModel, item: VodItem) {
    var details by remember { mutableStateOf<VodDetails?>(null) }
    LaunchedEffect(item.key) { details = vm.movieDetails(item) ?: VodDetails() }
    val playFocus = remember { FocusRequester() }
    val saved = vm.position(item.key)
    val d = details

    DetailLayout(
        backdrop = d?.backdrop ?: item.poster,
        poster = item.poster,
        title = item.name,
        meta = listOfNotNull(d?.year, d?.genre, d?.duration, (d?.rating ?: item.rating)?.let { "★ $it" }).joinToString("  ·  "),
        plot = d?.plot ?: if (d == null) tr("Chargement…") else null,
        extra = listOfNotNull(
            d?.director?.let { tr("Réalisation : %s", it) },
            d?.cast?.let { tr("Avec : %s", it) },
        ),
    ) {
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (saved > 15_000) {
                PillButton("▶ " + tr("Reprendre à %s", formatTime(saved)), focusRequester = playFocus) {
                    vm.playVod(item.name, item.url, item.key, startAt = saved)
                }
                PillButton(tr("Depuis le début")) { vm.playVod(item.name, item.url, item.key, startAt = 0) }
            } else {
                PillButton("▶ " + tr("Lecture"), focusRequester = playFocus) { vm.playVod(item.name, item.url, item.key, startAt = 0) }
            }
            PillButton(if (item.key in vm.vodFavorites) "♥ " + tr("Retirer des favoris") else "♡ " + tr("Ajouter aux favoris")) {
                vm.toggleVodFavorite(item.key)
            }
        }
    }
    AutoFocus(playFocus)
}

// ---------------------------------------------------------------- série

@Composable
fun SeriesDetailScreen(vm: AppViewModel, item: SeriesItem) {
    var details by remember { mutableStateOf<SeriesDetails?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(item.key) {
        try {
            details = vm.seriesDetails(item)
        } catch (e: Exception) {
            error = e.message
        }
    }
    val d = details
    val seasons = remember(d) { d?.episodes?.map { it.season }?.distinct()?.sorted() ?: emptyList() }
    var season by remember { mutableStateOf<Int?>(null) }
    val currentSeason = season ?: seasons.firstOrNull()
    val episodes = remember(d, currentSeason) { d?.episodes?.filter { it.season == currentSeason } ?: emptyList() }
    val firstFocus = remember { FocusRequester() }

    fun play(e: Episode, from: Long) {
        val all = d?.episodes ?: return
        val idx = all.indexOf(e)
        vm.playVod(
            "${item.name} · S${e.season}E${e.number} · ${e.title}", e.url, e.key,
            next = all.drop(idx + 1), startAt = from, seriesName = item.name,
        )
    }

    LazyColumn(Modifier.fillMaxSize().background(C.bg)) {
        item {
            DetailLayout(
                backdrop = d?.info?.backdrop ?: item.poster,
                poster = item.poster,
                title = item.name,
                meta = listOfNotNull(d?.info?.year ?: item.year, d?.info?.genre, (d?.info?.rating ?: item.rating)?.let { "★ $it" }).joinToString("  ·  "),
                plot = d?.info?.plot ?: item.plot ?: if (d == null && error == null) tr("Chargement…") else null,
                extra = listOfNotNull(d?.info?.cast?.let { tr("Avec : %s", it) }),
                fillHeight = false,
            ) {
                if (error != null) Text(tr("Impossible de charger la série : %s", error), color = C.danger, fontSize = 15.sp)
                if (d != null && d.episodes.isEmpty()) Text(tr("Aucun épisode disponible"), color = C.muted, fontSize = 15.sp)
                if (seasons.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(seasons) { sn ->
                            FocusBox(
                                selected = sn == currentSeason,
                                focusRequester = if (sn == seasons.first()) firstFocus else null,
                                onClick = { season = sn },
                            ) { f ->
                                Text(tr("Saison %d", sn), color = if (f) C.accentDark else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                            }
                        }
                    }
                }
            }
        }
        items(episodes, key = { it.key }) { e ->
            val pos = vm.position(e.key)
            val dur = vm.duration(e.key)
            FocusBox(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp),
                onClick = { play(e, if (pos > 15_000) -1 else 0) },
            ) { f ->
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 128.dp, height = 72.dp).clip(RoundedCornerShape(6.dp)).background(C.panel2)) {
                        if (e.image != null) {
                            AsyncImage(model = e.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        if (dur > 0 && pos > 0) {
                            LinearProgressIndicator(progress = { (pos.toFloat() / dur).coerceIn(0f, 1f) }, color = C.accent,
                                trackColor = Color(0x66000000), modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${e.number}. ${e.title}", color = if (f) C.accentDark else C.text, fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(e.duration, if (pos > 15_000) tr("Reprendre à %s", formatTime(pos)) else null).joinToString("  ·  ")
                        if (sub.isNotEmpty()) Text(sub, color = if (f) C.accentDark else C.accent, fontSize = 13.sp)
                        e.plot?.let { Text(it, color = if (f) C.accentDark else C.muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(30.dp)) }
    }
    AutoFocus(firstFocus, key = seasons.isNotEmpty())
}

// ---------------------------------------------------------------- shared layout

@Composable
private fun DetailLayout(
    backdrop: String?,
    poster: String?,
    title: String,
    meta: String,
    plot: String?,
    extra: List<String>,
    fillHeight: Boolean = true,
    actions: @Composable () -> Unit,
) {
    Box(if (fillHeight) Modifier.fillMaxSize().background(C.bg) else Modifier.fillMaxWidth().background(C.bg)) {
        if (backdrop != null) {
            AsyncImage(model = backdrop, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(), alpha = 0.25f)
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(C.bg, Color.Transparent))))
        }
        // Buttons come right after the title so they are visible even on a short phone screen;
        // the page also scrolls (except inside the series list, which scrolls on its own).
        val scroll = rememberScrollState()
        Row(
            (if (fillHeight) Modifier.fillMaxSize().verticalScroll(scroll) else Modifier)
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            Box(Modifier.width(140.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(C.panel2)) {
                if (poster != null) AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (meta.isNotBlank()) Text(meta, color = C.accent, fontSize = 14.sp)
                actions()
                plot?.let { Text(it, color = C.text, fontSize = 15.sp, textAlign = TextAlign.Start) }
                extra.forEach { Text(it, color = C.muted, fontSize = 13.sp) }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

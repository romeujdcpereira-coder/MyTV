package com.romeu.mytv

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.romeu.mytv.data.Channel
import com.romeu.mytv.data.EpgEntry
import com.romeu.mytv.data.LiveContent
import com.romeu.mytv.data.Playlist
import com.romeu.mytv.data.PtGuide
import com.romeu.mytv.data.Repository
import com.romeu.mytv.data.SortMode
import com.romeu.mytv.player.CastManager
import com.romeu.mytv.player.PlayerHolder
import com.romeu.mytv.player.Updater
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface Screen {
    data object Playlists : Screen
    data class EditPlaylist(val existing: Playlist?) : Screen
    data object Home : Screen
    data object Live : Screen
    data object Fullscreen : Screen
    data object Settings : Screen
    /** kind: "live", "m" (films) or "s" (séries). */
    data class ManageGroups(val kind: String = "live") : Screen
    data object Guide : Screen
    data object ExtraEpg : Screen
    data class VodBrowse(val series: Boolean) : Screen
    data class MovieDetail(val item: com.romeu.mytv.data.VodItem) : Screen
    data class SeriesDetail(val item: com.romeu.mytv.data.SeriesItem) : Screen
    /** startAt: -1 = ask whether to resume, otherwise start at that position (ms). */
    data class VodPlayer(
        val title: String,
        val url: String,
        val key: String,
        val next: List<com.romeu.mytv.data.Episode> = emptyList(),
        val startAt: Long = -1,
        val seriesName: String? = null,
    ) : Screen
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val code: Long) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Failed(val message: String) : UpdateState
}

const val GROUP_FAVORITES = "\u0000fav"
const val GROUP_ALL = "\u0000all"
const val STARTER_URL = "https://iptv-org.github.io/iptv/countries/fr.m3u"
const val STARTER_PT_URL = "https://raw.githubusercontent.com/romeujdcpereira-coder/MyTV/main/lists/portugal.m3u"

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val repo = Repository(app)
    private val store get() = repo.store

    val backStack = mutableStateListOf<Screen>()
    val screen: Screen get() = backStack.lastOrNull() ?: Screen.Playlists

    var playlists by mutableStateOf(store.playlists)
        private set
    var current by mutableStateOf<Playlist?>(null)
        private set
    var content by mutableStateOf<LiveContent?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set

    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set
    var favoriteOrder by mutableStateOf<List<String>>(emptyList())
        private set
    var groupOrder by mutableStateOf<List<String>>(emptyList())
        private set
    var search by mutableStateOf("")

    // films & series
    var vod by mutableStateOf<com.romeu.mytv.data.VodContent?>(null)
        private set
    var vodLoading by mutableStateOf(false)
        private set
    var vodError by mutableStateOf<String?>(null)
        private set
    var vodFavorites by mutableStateOf<Set<String>>(emptySet())
        private set
    var vodHiddenM by mutableStateOf<Set<String>>(emptySet())
        private set
    var vodHiddenS by mutableStateOf<Set<String>>(emptySet())
        private set
    var vodOrderM by mutableStateOf<List<String>>(emptyList())
        private set
    var vodOrderS by mutableStateOf<List<String>>(emptyList())
        private set
    var vodSortM by mutableStateOf(store.vodSort("m"))
        private set
    var vodSortS by mutableStateOf(store.vodSort("s"))
        private set

    // full TV guide
    var guide by mutableStateOf<com.romeu.mytv.data.GuideData?>(null)
        private set
    var guideLoading by mutableStateOf(false)
        private set
    var guideError by mutableStateOf<String?>(null)
        private set
    var hiddenChannels by mutableStateOf<Set<String>>(emptySet())
        private set
    var hiddenGroups by mutableStateOf<Set<String>>(emptySet())
        private set
    var showHidden by mutableStateOf(false)

    var selectedGroup by mutableStateOf(GROUP_ALL)
    var currentChannel by mutableStateOf<Channel?>(null)
        private set
    var epg by mutableStateOf<List<EpgEntry>>(emptyList())
        private set

    // settings mirrored as state so the UI refreshes
    var autoplayLast by mutableStateOf(store.autoplayLast)
        private set
    var pauseWithoutVpn by mutableStateOf(store.pauseWithoutVpn)
        private set
    var refreshMode by mutableStateOf(store.refreshMode)
        private set
    var groupSort by mutableStateOf(store.groupSort)
        private set
    var channelSort by mutableStateOf(store.channelSort)
        private set

    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    var liveLayout by mutableStateOf(store.liveLayout)
        private set
    var bigPosters by mutableStateOf(store.bigPosters)
        private set
    var engine by mutableStateOf(store.engine)
        private set
    var matchFrameRate by mutableStateOf(store.matchFrameRate)
        private set
    var tunneling by mutableStateOf(store.tunneling)
        private set
    var themeId by mutableStateOf(store.theme)
        private set
    /** Shown briefly when an external player can't be opened. */
    var notice by mutableStateOf<String?>(null)

    private var byGroup: Map<String, List<Channel>> = emptyMap()
    private var epgJob: Job? = null
    private var startedOnce = false

    init {
        PlayerHolder.init(repo.http)
        com.romeu.mytv.player.TimeShift.cleanUp(app)
        repo.onPlaylistFixed = { fixed ->
            viewModelScope.launch {
                playlists = playlists.map { if (it.id == fixed.id) fixed else it }
                if (current?.id == fixed.id) current = fixed
            }
        }
        I18n.lang = store.language ?: java.util.Locale.getDefault().language
            .takeIf { code -> I18n.languages.any { it.first == code } } ?: "fr"
        CastManager.init(app)
        com.romeu.mytv.ui.C.select(store.theme)
        PlayerHolder.tunnelingWanted = store.tunneling
        PlayerHolder.engine = store.engine
        checkUpdate(silent = true)
        addPresetListIfNeeded()
        addStarterListIfNeeded()
        val pl = playlists
        val cur = pl.firstOrNull { it.id == store.currentPlaylistId } ?: pl.firstOrNull()
        if (cur == null) {
            backStack += Screen.Playlists
            backStack += Screen.EditPlaylist(null)
        } else {
            backStack += Screen.Home
            openPlaylist(cur, navigate = false)
        }
    }

    /**
     * Personal build: adds the built-in Xtream account once (it can be deleted afterwards).
     * When a later build carries a different server or login, the existing entry is updated in place.
     */
    private fun addPresetListIfNeeded() {
        val b = com.romeu.mytv.BuildConfig.PRESET_SERVER
        if (b.isEmpty()) return
        addPortugalListIfNeeded()
        val u = com.romeu.mytv.BuildConfig.PRESET_USER
        val pw = com.romeu.mytv.BuildConfig.PRESET_PASS
        val sig = "$b|$u|$pw".hashCode().toString()
        if (store.presetSig == sig) return
        val existing = playlists.firstOrNull { it.id == "preset-xtream" }
            ?: playlists.firstOrNull { it.type == com.romeu.mytv.data.SourceType.XTREAM && it.username == u }
        if (existing == null && store.presetAdded) { store.presetSig = sig; return }   // the user deleted it: don't bring it back
        val p = (existing ?: Playlist(id = "preset-xtream", name = "Ma liste", type = com.romeu.mytv.data.SourceType.XTREAM, server = b, username = u, password = pw))
            .copy(server = b, username = u, password = pw)
        playlists = if (existing != null) playlists.map { if (it.id == existing.id) p else it } else listOf(p) + playlists
        if (existing != null) repo.deleteCache(existing.id)   // channel list cached with the old server
        store.playlists = playlists
        store.currentPlaylistId = p.id
        store.presetAdded = true
        store.presetSig = sig
        store.starterAdded = true
    }

    /** Personal build: free Portuguese channels from their official sources, added once. */
    private fun addPortugalListIfNeeded() {
        if (store.portugalAdded) return
        if (playlists.none { it.id == "starter-pt" }) {
            playlists = playlists + Playlist(id = "starter-pt", name = "Chaînes gratuites (Portugal)", type = com.romeu.mytv.data.SourceType.M3U, url = STARTER_PT_URL)
            store.playlists = playlists
        }
        store.portugalAdded = true
    }

    /**
     * First launch: add a free, legal list (public free-to-air French channels collected by the
     * open-source iptv-org project) so the app opens straight on the home screen.
     */
    private fun addStarterListIfNeeded() {
        if (store.starterAdded || playlists.isNotEmpty()) return
        val starter = Playlist(
            id = "starter-fr",
            name = "Chaînes gratuites (France)",
            type = com.romeu.mytv.data.SourceType.M3U,
            url = STARTER_URL,
        )
        playlists = listOf(starter)
        store.playlists = playlists
        store.currentPlaylistId = starter.id
        store.starterAdded = true
    }

    // ---------- navigation ----------
    fun push(s: Screen) {
        backStack += s
    }

    /** Returns false when there is nothing to go back to (the app should close). */
    fun back(): Boolean {
        if (backStack.size <= 1) return false
        val leaving = backStack.removeAt(backStack.lastIndex)
        if (leaving == Screen.Live || leaving is Screen.VodPlayer) PlayerHolder.stop()
        // Leaving full screen towards something other than the live list (e.g. the guide): stop the sound.
        if (leaving == Screen.Fullscreen && screen != Screen.Live) PlayerHolder.stop()
        return true
    }

    fun goHome() {
        backStack.clear()
        backStack += Screen.Home
    }

    val onPlayerScreen: Boolean get() = screen == Screen.Live || screen == Screen.Fullscreen

    // ---------- playlists ----------
    fun savePlaylist(existing: Playlist?, edited: Playlist) {
        val p = if (existing == null) edited.copy(id = UUID.randomUUID().toString()) else edited.copy(id = existing.id)
        val list = playlists.toMutableList()
        val idx = list.indexOfFirst { it.id == p.id }
        if (idx >= 0) list[idx] = p else list += p
        playlists = list
        store.playlists = list
        if (existing != null) repo.deleteCache(p.id)
        openPlaylist(p, navigate = true)
    }

    fun deletePlaylist(p: Playlist) {
        val list = playlists.filterNot { it.id == p.id }
        playlists = list
        store.playlists = list
        store.clearPlaylistData(p.id)
        repo.deleteCache(p.id)
        if (current?.id == p.id) {
            current = null
            content = null
            list.firstOrNull()?.let { openPlaylist(it, navigate = false) }
        }
        if (list.isEmpty()) {
            backStack.clear()
            backStack += Screen.Playlists
            backStack += Screen.EditPlaylist(null)
        }
    }

    fun openPlaylist(p: Playlist, navigate: Boolean) {
        if (current?.id != p.id) {
            PlayerHolder.stop()
            currentChannel = null
            content = null
            vod = null
            vodError = null
            guide = null
            guideError = null
            selectedGroup = GROUP_ALL
        }
        current = p
        store.currentPlaylistId = p.id
        favoriteOrder = store.favoriteOrder(p.id)
        favorites = favoriteOrder.toSet()
        groupOrder = store.groupOrder(p.id)
        vodFavorites = store.vodFavorites(p.id)
        vodHiddenM = store.vodHidden("m", p.id)
        vodHiddenS = store.vodHidden("s", p.id)
        vodOrderM = store.vodOrder("m", p.id)
        vodOrderS = store.vodOrder("s", p.id)
        search = ""
        hiddenChannels = store.hiddenChannels(p.id)
        hiddenGroups = store.hiddenGroups(p.id)
        if (navigate) goHome()
        refresh(force = false)
    }

    fun refresh(force: Boolean) {
        val p = current ?: return
        if (loading) return
        loading = true
        loadError = null
        viewModelScope.launch {
            try {
                val c = repo.load(p, force)
                applyContent(c)
                prepareGuide()
                maybeAutoplay()
            } catch (e: Exception) {
                loadError = e.message ?: "Impossible de charger la liste"
            } finally {
                loading = false
            }
        }
    }

    private fun applyContent(c: LiveContent) {
        content = c
        val m = LinkedHashMap<String, MutableList<Channel>>()
        c.channels.forEach { ch -> m.getOrPut(ch.group) { ArrayList() }.add(ch) }
        byGroup = m
        val p = current ?: return
        val last = store.lastChannel(p.id)
        if (currentChannel == null && last != null) currentChannel = c.channels.firstOrNull { it.key == last }
    }

    private fun maybeAutoplay() {
        if (startedOnce) return
        startedOnce = true
        val ch = currentChannel ?: return
        if (autoplayLast && screen == Screen.Home) {
            push(Screen.Live)
            play(ch)
            push(Screen.Fullscreen)
        }
    }

    // ---------- lists ----------
    /** All categories in the chosen order, hidden ones included (for the management screen). */
    fun orderedGroups(): List<String> {
        val c = content ?: return emptyList()
        return when (groupSort) {
            SortMode.ALPHA -> c.groups.sortedBy { it.lowercase() }
            SortMode.CUSTOM -> {
                val pos = groupOrder.withIndex().associate { it.value to it.index }
                c.groups.sortedBy { pos[it] ?: (10_000 + c.groups.indexOf(it)) }
            }
            else -> c.groups
        }
    }

    fun visibleGroups(): List<String> =
        listOf(GROUP_FAVORITES, GROUP_ALL) + orderedGroups().filter { showHidden || it !in hiddenGroups }

    fun moveGroup(g: String, delta: Int) {
        val p = current ?: return
        val list = orderedGroups().toMutableList()
        val i = list.indexOf(g)
        val j = i + delta
        if (i < 0 || j < 0 || j >= list.size) return
        list.removeAt(i)
        list.add(j, g)
        groupOrder = list
        store.setGroupOrder(p.id, list)
        groupSort = SortMode.CUSTOM
        store.groupSort = SortMode.CUSTOM
    }

    fun chooseGroupSort(m: SortMode) {
        groupSort = m
        store.groupSort = m
    }

    fun chooseChannelSort(m: SortMode) {
        channelSort = m
        store.channelSort = m
    }

    fun setAllGroupsHidden(hidden: Boolean) {
        val p = current ?: return
        hiddenGroups = if (hidden) (content?.groups?.toSet() ?: emptySet()) else emptySet()
        store.setHiddenGroups(p.id, hiddenGroups)
        if (hidden) selectedGroup = GROUP_FAVORITES
    }

    /** Channels whose name contains the search text, across the whole list. */
    fun searchChannels(q: String): List<Channel> {
        val c = content ?: return emptyList()
        val needle = q.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return c.channels.filter { it.name.lowercase().contains(needle) }.take(300)
    }

    fun groupLabel(g: String): String = when (g) {
        GROUP_FAVORITES -> tr("Favoris")
        GROUP_ALL -> tr("Toutes les chaînes")
        else -> g
    }

    fun groupCount(g: String): Int = channelsFor(g).size

    fun channelsFor(g: String): List<Channel> {
        val c = content ?: return emptyList()
        var list = when (g) {
            GROUP_FAVORITES -> {
                val byKey = c.channels.associateBy { it.key }
                favoriteOrder.mapNotNull { byKey[it] }
            }
            GROUP_ALL -> c.channels.filter { showHidden || it.group !in hiddenGroups }
            else -> byGroup[g] ?: emptyList()
        }
        if (!showHidden) list = list.filter { it.key !in hiddenChannels }
        if (g != GROUP_FAVORITES) {
            when (channelSort) {
                SortMode.ALPHA -> list = list.sortedBy { it.name.lowercase() }
                SortMode.NUMBER -> list = list.sortedBy { it.number }
                else -> Unit
            }
        }
        return list
    }

    fun toggleFavorite(ch: Channel) {
        val p = current ?: return
        favoriteOrder = if (ch.key in favorites) favoriteOrder - ch.key else favoriteOrder + ch.key
        favorites = favoriteOrder.toSet()
        store.setFavoriteOrder(p.id, favoriteOrder)
    }

    /** Moves a channel inside the Favourites list (-1 up, +1 down). */
    fun moveFavorite(ch: Channel, delta: Int) {
        val p = current ?: return
        val list = favoriteOrder.toMutableList()
        val i = list.indexOf(ch.key)
        val j = i + delta
        if (i < 0 || j < 0 || j >= list.size) return
        list.removeAt(i)
        list.add(j, ch.key)
        favoriteOrder = list
        store.setFavoriteOrder(p.id, list)
    }

    // ---------- films & series ----------
    fun loadVod(force: Boolean) {
        val p = current ?: return
        if (vodLoading) return
        if (vod != null && !force) return
        vodLoading = true
        vodError = null
        viewModelScope.launch {
            try {
                vod = repo.loadVod(p, force)
            } catch (e: Exception) {
                vodError = e.message ?: "?"
            } finally {
                vodLoading = false
            }
        }
    }

    // ----- films / séries categories -----
    fun vodGroupsAll(kind: String): List<String> {
        val v = vod ?: return emptyList()
        val base = if (kind == "s") v.seriesGroups else v.movieGroups
        val order = if (kind == "s") vodOrderS else vodOrderM
        return when (if (kind == "s") vodSortS else vodSortM) {
            SortMode.ALPHA -> base.sortedBy { it.lowercase() }
            SortMode.CUSTOM -> {
                val pos = order.withIndex().associate { it.value to it.index }
                base.sortedBy { pos[it] ?: (10_000 + base.indexOf(it)) }
            }
            else -> base
        }
    }
    fun vodHidden(kind: String): Set<String> = if (kind == "s") vodHiddenS else vodHiddenM
    fun vodSort(kind: String): SortMode = if (kind == "s") vodSortS else vodSortM

    fun toggleVodGroup(kind: String, g: String) {
        val p = current ?: return
        val h = vodHidden(kind).let { if (g in it) it - g else it + g }
        if (kind == "s") vodHiddenS = h else vodHiddenM = h
        store.setVodHidden(kind, p.id, h)
    }
    fun setAllVodGroupsHidden(kind: String, hidden: Boolean) {
        val p = current ?: return
        val h = if (hidden) vodGroupsAll(kind).toSet() else emptySet()
        if (kind == "s") vodHiddenS = h else vodHiddenM = h
        store.setVodHidden(kind, p.id, h)
    }
    fun chooseVodSort(kind: String, m: SortMode) {
        if (kind == "s") vodSortS = m else vodSortM = m
        store.setVodSort(kind, m)
    }
    fun moveVodGroup(kind: String, g: String, delta: Int) {
        val p = current ?: return
        val list = vodGroupsAll(kind).toMutableList()
        val i = list.indexOf(g)
        val j = i + delta
        if (i < 0 || j < 0 || j >= list.size) return
        list.removeAt(i)
        list.add(j, g)
        if (kind == "s") vodOrderS = list else vodOrderM = list
        store.setVodOrder(kind, p.id, list)
        chooseVodSort(kind, SortMode.CUSTOM)
    }

    // ----- full TV guide -----
    private var guideAgain = false

    fun loadGuide(force: Boolean) {
        val p = current ?: return
        val c = content ?: return
        if (guideLoading) return
        val g = guide
        if (g != null && !force && System.currentTimeMillis() - g.fetchedAt < 12 * 3600 * 1000L) return
        guideLoading = true
        guideError = null
        viewModelScope.launch {
            try {
                val loaded = repo.loadGuide(p, c, force)
                if (current?.id != p.id) return@launch
                guide = loaded
                // The channel being watched may have been waiting for this guide.
                if (epg.isEmpty() && epgJob?.isActive != true) currentChannel?.let { epg = nextProgrammes(it) }
            } catch (e: Exception) {
                guideError = e.message ?: "?"
            } finally {
                guideLoading = false
                if (guideAgain) {
                    guideAgain = false
                    guide = null
                    loadGuide(force = true)
                }
            }
        }
    }

    fun programmesFor(ch: Channel): List<EpgEntry> {
        val g = guide?.programmes ?: return emptyList()
        val lists = ArrayList<List<EpgEntry>>()
        ch.epgId?.trim()?.lowercase()?.let { id -> g[id]?.let { lists += it } }
        if (PtGuide.isPt(ch)) PtGuide.keys(ch).forEach { k -> g[PtGuide.PREFIX + k]?.let { lists += it } }
        g["n:" + com.romeu.mytv.data.XmltvParser.norm(ch.name)]?.let { lists += it }
        val now = System.currentTimeMillis()
        return lists.firstOrNull { l -> l.any { it.end > now } } ?: lists.firstOrNull() ?: emptyList()
    }

    private fun nextProgrammes(ch: Channel) = programmesFor(ch).filter { it.end > System.currentTimeMillis() }.take(4)

    // ----- built-in Portuguese guide -----
    fun hasPtChannels(): Boolean = content?.channels?.any { PtGuide.isPt(it) } == true
    fun ptGuideOn(): Boolean = current?.let { store.ptGuide(it.id) } == true
    /** Portuguese channels that have programmes right now. */
    fun ptGuideCount(): Int =
        if (guide == null) 0 else content?.channels?.count { PtGuide.isPt(it) && programmesFor(it).isNotEmpty() } ?: 0
    fun togglePtGuide() {
        val p = current ?: return
        guideAgain = guideLoading // a download in progress still follows the old setting
        store.setPtGuide(p.id, !store.ptGuide(p.id))
        guide = null
        repo.dropGuide(p.id)
        loadGuide(force = true)
    }

    /** Prepares the added guides in the background, so the programme shows without opening the guide first. */
    private fun prepareGuide() {
        val p = current ?: return
        viewModelScope.launch {
            delay(6000)
            val c = content ?: return@launch
            if (current?.id == p.id && (store.extraEpg(p.id) != null || repo.ptGuideOn(p, c))) loadGuide(force = false)
        }
    }

    fun toggleVodFavorite(key: String) {
        val p = current ?: return
        vodFavorites = if (key in vodFavorites) vodFavorites - key else vodFavorites + key
        store.setVodFavorites(p.id, vodFavorites)
    }

    suspend fun movieDetails(item: com.romeu.mytv.data.VodItem) = current?.let { repo.movieDetails(it, item) }
    suspend fun seriesDetails(item: com.romeu.mytv.data.SeriesItem) = current?.let { repo.seriesDetails(it, item) }

    fun position(key: String) = store.position(key)
    fun duration(key: String) = store.duration(key)
    fun savePosition(key: String, pos: Long, dur: Long) {
        // Nearly finished counts as watched: start from the beginning next time.
        val p = if (dur > 0 && pos > dur - 60_000) 0L else pos
        store.setPosition(key, p, dur)
    }

    fun playVod(
        title: String,
        url: String,
        key: String,
        next: List<com.romeu.mytv.data.Episode> = emptyList(),
        startAt: Long = -1,
        seriesName: String? = null,
    ) {
        PlayerHolder.stop()
        push(Screen.VodPlayer(title, url, key, next, startAt, seriesName))
    }

    fun toggleHiddenChannel(ch: Channel) {
        val p = current ?: return
        hiddenChannels = if (ch.key in hiddenChannels) hiddenChannels - ch.key else hiddenChannels + ch.key
        store.setHiddenChannels(p.id, hiddenChannels)
    }

    fun toggleHiddenGroup(g: String) {
        val p = current ?: return
        if (g == GROUP_FAVORITES || g == GROUP_ALL) return
        hiddenGroups = if (g in hiddenGroups) hiddenGroups - g else hiddenGroups + g
        store.setHiddenGroups(p.id, hiddenGroups)
        if (g == selectedGroup && !showHidden) selectedGroup = GROUP_ALL
    }

    /** Hides or shows every list of a country at once. */
    fun setCountryHidden(country: String, hidden: Boolean) {
        val p = current ?: return
        val all = content?.groups?.filter { com.romeu.mytv.ui.countryOf(it) == country }?.toSet() ?: return
        hiddenGroups = if (hidden) hiddenGroups + all else hiddenGroups - all
        store.setHiddenGroups(p.id, hiddenGroups)
        if (hidden && selectedGroup in all && !showHidden) selectedGroup = GROUP_ALL
    }

    /** True when every list of the country is hidden. */
    fun isCountryHidden(country: String): Boolean {
        val all = content?.groups?.filter { com.romeu.mytv.ui.countryOf(it) == country } ?: return false
        return all.isNotEmpty() && all.all { it in hiddenGroups }
    }

    fun unhideAll() {
        val p = current ?: return
        hiddenChannels = emptySet()
        hiddenGroups = emptySet()
        store.setHiddenChannels(p.id, emptySet())
        store.setHiddenGroups(p.id, emptySet())
    }

    // ---------- playback ----------
    fun play(ch: Channel) {
        val p = current ?: return
        currentChannel = ch
        store.setLastChannel(p.id, ch.key)
        if (CastManager.device != null) {
            CastManager.follow(ch.name, castUrl(ch))
        } else {
            PlayerHolder.playLive(getApplication<Application>(), ch.url)
        }
        loadEpg(ch)
    }

    fun replayCurrent() {
        currentChannel?.let { PlayerHolder.playLive(getApplication<Application>(), it.url) }
    }

    /** Moves to the previous (-1) or next (+1) channel of the selected category. */
    fun zap(delta: Int) {
        val list = channelsFor(selectedGroup).ifEmpty { content?.channels ?: emptyList() }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.key == currentChannel?.key }
        val next = if (idx < 0) 0 else (idx + delta + list.size) % list.size
        play(list[next])
    }

    private fun loadEpg(ch: Channel) {
        epgJob?.cancel()
        epg = emptyList()
        val p = current ?: return
        epgJob = viewModelScope.launch {
            delay(400) // don't hammer the server while zapping fast
            val short = repo.epg(p, ch)
            epg = short.ifEmpty { nextProgrammes(ch) }
        }
    }

    // ---------- language ----------
    fun setLanguage(code: String) {
        I18n.lang = code
        store.language = code
    }

    // ---------- updates ----------
    fun checkUpdate(silent: Boolean) {
        if (update is UpdateState.Checking || update is UpdateState.Downloading) return
        if (!silent) update = UpdateState.Checking
        viewModelScope.launch {
            val latest = Updater.latestCode(repo.http)
            val installed = Updater.installedCode(getApplication<Application>())
            update = when {
                latest == null -> if (silent) UpdateState.Idle else UpdateState.Failed("GitHub")
                latest > installed -> UpdateState.Available(latest)
                else -> if (silent) UpdateState.Idle else UpdateState.UpToDate
            }
        }
    }

    fun installUpdate() {
        if (update is UpdateState.Downloading) return
        val ctx = getApplication<Application>()
        update = UpdateState.Downloading(0)
        viewModelScope.launch {
            try {
                val file = Updater.download(ctx, repo.http) { update = UpdateState.Downloading(it) }
                update = UpdateState.Idle
                Updater.install(ctx, file)
            } catch (e: Exception) {
                update = UpdateState.Failed(e.message ?: "?")
            }
        }
    }

    // ---------- casting ----------
    /** Chromecast plays HLS but not raw MPEG-TS: Xtream servers usually offer the same channel as .m3u8. */
    fun castUrl(ch: Channel): String =
        if (ch.streamId != null && ch.url.endsWith(".ts")) ch.url.removeSuffix(".ts") + ".m3u8" else ch.url

    fun castCurrent(route: androidx.mediarouter.media.MediaRouter.RouteInfo) {
        val ch = currentChannel ?: return
        CastManager.castTo(route, ch.name, castUrl(ch))
    }

    // ---------- appearance & player ----------
    fun setTheme(id: String) { themeId = id; store.theme = id; com.romeu.mytv.ui.C.select(id) }
    fun changeLiveLayout(v: String) { liveLayout = v; store.liveLayout = v }
    fun changeBigPosters(v: Boolean) { bigPosters = v; store.bigPosters = v }
    fun changeEngine(v: String) {
        engine = v
        store.engine = v
        PlayerHolder.switchEngine(v)
    }
    fun changeMatchFrameRate(v: Boolean) { matchFrameRate = v; store.matchFrameRate = v }
    fun changeTunneling(v: Boolean) {
        tunneling = v
        store.tunneling = v
        PlayerHolder.tunnelingWanted = v
        PlayerHolder.setTunneling(v)
    }

    fun extraEpg(): String? = current?.let { store.extraEpg(it.id) }
    fun setExtraEpg(url: String?) {
        val p = current ?: return
        store.setExtraEpg(p.id, url?.trim())
        guide = null
        repo.dropGuide(p.id)
        loadGuide(force = true)
    }

    /** Full screen for a live channel. */
    fun watchFullscreen(ch: Channel) {
        if (currentChannel?.key != ch.key) play(ch) else PlayerHolder.playLive(getApplication<Application>(), ch.url)
        push(Screen.Fullscreen)
    }

    // ---------- settings ----------
    fun setAutoplay(v: Boolean) { autoplayLast = v; store.autoplayLast = v }
    fun setPauseNoVpn(v: Boolean) { pauseWithoutVpn = v; store.pauseWithoutVpn = v }
    fun cycleRefreshMode() {
        val all = com.romeu.mytv.data.RefreshMode.values()
        refreshMode = all[(refreshMode.ordinal + 1) % all.size]
        store.refreshMode = refreshMode
    }
    fun cycleGroupSort() {
        val order = listOf(SortMode.PROVIDER, SortMode.ALPHA, SortMode.CUSTOM)
        chooseGroupSort(order[(order.indexOf(groupSort) + 1) % order.size])
    }
    fun cycleChannelSort() {
        val order = listOf(SortMode.PROVIDER, SortMode.NUMBER, SortMode.ALPHA)
        chooseChannelSort(order[(order.indexOf(channelSort).coerceAtLeast(0) + 1) % order.size])
    }
}

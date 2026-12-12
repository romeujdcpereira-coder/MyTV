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

    private var byGroup: Map<String, List<Channel>> = emptyMap()
    private var epgJob: Job? = null
    private var startedOnce = false

    init {
        PlayerHolder.init(repo.http)
        repo.onPlaylistFixed = { fixed ->
            viewModelScope.launch {
                playlists = playlists.map { if (it.id == fixed.id) fixed else it }
                if (current?.id == fixed.id) current = fixed
            }
        }
        I18n.lang = store.language ?: java.util.Locale.getDefault().language
            .takeIf { code -> I18n.languages.any { it.first == code } } ?: "fr"
        CastManager.init(app)
        checkUpdate(silent = true)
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
        if (leaving == Screen.Live) PlayerHolder.stop()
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
            selectedGroup = GROUP_ALL
        }
        current = p
        store.currentPlaylistId = p.id
        favorites = store.favorites(p.id)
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
    fun visibleGroups(): List<String> {
        val c = content ?: return emptyList()
        var g = c.groups.filter { showHidden || it !in hiddenGroups }
        if (groupSort == SortMode.ALPHA) g = g.sortedBy { it.lowercase() }
        return listOf(GROUP_FAVORITES, GROUP_ALL) + g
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
            GROUP_FAVORITES -> c.channels.filter { it.key in favorites }
            GROUP_ALL -> c.channels.filter { showHidden || it.group !in hiddenGroups }
            else -> byGroup[g] ?: emptyList()
        }
        if (!showHidden) list = list.filter { it.key !in hiddenChannels }
        if (channelSort == SortMode.ALPHA) list = list.sortedBy { it.name.lowercase() }
        return list
    }

    fun toggleFavorite(ch: Channel) {
        val p = current ?: return
        favorites = if (ch.key in favorites) favorites - ch.key else favorites + ch.key
        store.setFavorites(p.id, favorites)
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
            PlayerHolder.play(getApplication<Application>(), ch.url)
        }
        loadEpg(ch)
    }

    fun replayCurrent() {
        currentChannel?.let { PlayerHolder.play(getApplication<Application>(), it.url) }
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
            epg = repo.epg(p, ch)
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

    // ---------- settings ----------
    fun setAutoplay(v: Boolean) { autoplayLast = v; store.autoplayLast = v }
    fun setPauseNoVpn(v: Boolean) { pauseWithoutVpn = v; store.pauseWithoutVpn = v }
    fun cycleRefreshMode() {
        val all = com.romeu.mytv.data.RefreshMode.values()
        refreshMode = all[(refreshMode.ordinal + 1) % all.size]
        store.refreshMode = refreshMode
    }
    fun cycleGroupSort() {
        groupSort = if (groupSort == SortMode.PROVIDER) SortMode.ALPHA else SortMode.PROVIDER
        store.groupSort = groupSort
    }
    fun cycleChannelSort() {
        channelSort = if (channelSort == SortMode.PROVIDER) SortMode.ALPHA else SortMode.PROVIDER
        store.channelSort = channelSort
    }
}

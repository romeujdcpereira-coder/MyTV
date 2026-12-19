package com.romeu.mytv.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class RefreshMode(val label: String) {
    ON_START("À chaque démarrage"),
    DAILY("Tous les jours"),
    MANUAL("Manuelle"),
}

enum class SortMode(val label: String) {
    PROVIDER("Ordre du fournisseur"),
    ALPHA("De A à Z"),
    NUMBER("Par numéro"),
    CUSTOM("Mon ordre"),
}

/** Small key-value storage for playlists, favourites, hidden items and settings. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("mytv", Context.MODE_PRIVATE)
    private val gson = Gson()

    var playlists: List<Playlist>
        get() {
            val json = prefs.getString("playlists", null) ?: return emptyList()
            val type = object : TypeToken<List<Playlist>>() {}.type
            return try { gson.fromJson<List<Playlist>>(json, type) ?: emptyList() } catch (e: Exception) { emptyList() }
        }
        set(value) = prefs.edit().putString("playlists", gson.toJson(value)).apply()

    var currentPlaylistId: String?
        get() = prefs.getString("current", null)
        set(value) = prefs.edit().putString("current", value).apply()

    fun favorites(pid: String): Set<String> = set("fav_$pid")
    fun hiddenChannels(pid: String): Set<String> = set("hidech_$pid")
    fun hiddenGroups(pid: String): Set<String> = set("hidegr_$pid")

    fun setFavorites(pid: String, v: Set<String>) = putSet("fav_$pid", v)
    fun setHiddenChannels(pid: String, v: Set<String>) = putSet("hidech_$pid", v)
    fun setHiddenGroups(pid: String, v: Set<String>) = putSet("hidegr_$pid", v)

    /** Favourites in the user's own order. */
    fun favoriteOrder(pid: String): List<String> {
        prefs.getString("favorder_$pid", null)?.let { json ->
            val type = object : TypeToken<List<String>>() {}.type
            return try { gson.fromJson<List<String>>(json, type) ?: emptyList() } catch (e: Exception) { emptyList() }
        }
        return favorites(pid).toList() // older versions stored an unordered set
    }
    fun setFavoriteOrder(pid: String, v: List<String>) {
        prefs.edit().putString("favorder_$pid", gson.toJson(v)).apply()
        setFavorites(pid, v.toSet())
    }

    /** Categories in the user's own order (empty = provider order). */
    fun groupOrder(pid: String): List<String> {
        val json = prefs.getString("grouporder_$pid", null) ?: return emptyList()
        val type = object : TypeToken<List<String>>() {}.type
        return try { gson.fromJson<List<String>>(json, type) ?: emptyList() } catch (e: Exception) { emptyList() }
    }
    fun setGroupOrder(pid: String, v: List<String>) = prefs.edit().putString("grouporder_$pid", gson.toJson(v)).apply()

    // Films / séries categories: hidden ones, own order and sort, per kind ("m" or "s").
    fun vodHidden(kind: String, pid: String): Set<String> = set("hidevod_${kind}_$pid")
    fun setVodHidden(kind: String, pid: String, v: Set<String>) = putSet("hidevod_${kind}_$pid", v)
    fun vodOrder(kind: String, pid: String): List<String> {
        val json = prefs.getString("ordvod_${kind}_$pid", null) ?: return emptyList()
        val type = object : TypeToken<List<String>>() {}.type
        return try { gson.fromJson<List<String>>(json, type) ?: emptyList() } catch (e: Exception) { emptyList() }
    }
    fun setVodOrder(kind: String, pid: String, v: List<String>) = prefs.edit().putString("ordvod_${kind}_$pid", gson.toJson(v)).apply()
    fun vodSort(kind: String): SortMode = enumOr(prefs.getString("sortvod_$kind", null), SortMode.PROVIDER)
    fun setVodSort(kind: String, v: SortMode) = prefs.edit().putString("sortvod_$kind", v.name).apply()

    fun vodFavorites(pid: String): Set<String> = set("favvod_$pid")
    fun setVodFavorites(pid: String, v: Set<String>) = putSet("favvod_$pid", v)

    /** Where a film or episode was stopped, to resume it. */
    fun position(key: String): Long = prefs.getLong("pos_$key", 0L)
    fun duration(key: String): Long = prefs.getLong("dur_$key", 0L)
    fun setPosition(key: String, pos: Long, dur: Long) {
        prefs.edit().putLong("pos_$key", pos).putLong("dur_$key", dur).apply()
    }

    fun lastChannel(pid: String): String? = prefs.getString("last_$pid", null)
    fun setLastChannel(pid: String, key: String) = prefs.edit().putString("last_$pid", key).apply()

    fun clearPlaylistData(pid: String) {
        prefs.edit()
            .remove("fav_$pid").remove("hidech_$pid").remove("hidegr_$pid").remove("last_$pid")
            .apply()
    }

    /** True once the free starter list has been added, so deleting it doesn't bring it back. */
    var presetAdded: Boolean
        get() = prefs.getBoolean("preset_added", false)
        set(v) = prefs.edit().putBoolean("preset_added", v).apply()

    /** Built-in account last applied (server|user|pass), so a new server in a later build replaces the old one. */
    var presetSig: String
        get() = prefs.getString("preset_sig", "") ?: ""
        set(v) = prefs.edit().putString("preset_sig", v).apply()

    var portugalAdded: Boolean
        get() = prefs.getBoolean("portugal_added", false)
        set(v) = prefs.edit().putBoolean("portugal_added", v).apply()

    var starterAdded: Boolean
        get() = prefs.getBoolean("starter_added", false)
        set(v) = prefs.edit().putBoolean("starter_added", v).apply()

    var language: String?
        get() = prefs.getString("lang", null)
        set(v) = prefs.edit().putString("lang", v).apply()

    var theme: String
        get() = prefs.getString("theme", "night") ?: "night"
        set(v) = prefs.edit().putString("theme", v).apply()

    /** "preview" = 3 columns with a preview, "list" = wide list, OK goes straight to full screen. */
    var liveLayout: String
        get() = prefs.getString("live_layout", "preview") ?: "preview"
        set(v) = prefs.edit().putString("live_layout", v).apply()

    var bigPosters: Boolean
        get() = prefs.getBoolean("big_posters", false)
        set(v) = prefs.edit().putBoolean("big_posters", v).apply()

    /** "exo" = MyTV's player, "vlc" = embedded VLC. */
    var engine: String
        get() = prefs.getString("engine", "exo") ?: "exo"
        set(v) = prefs.edit().putString("engine", v).apply()

    var matchFrameRate: Boolean
        get() = prefs.getBoolean("afr", true)
        set(v) = prefs.edit().putBoolean("afr", v).apply()

    var tunneling: Boolean
        get() = prefs.getBoolean("tunnel", false)
        set(v) = prefs.edit().putBoolean("tunnel", v).apply()

    fun extraEpg(pid: String): String? = prefs.getString("extraepg_$pid", null)?.ifBlank { null }
    fun setExtraEpg(pid: String, url: String?) = prefs.edit().putString("extraepg_$pid", url ?: "").apply()

    fun ptGuide(pid: String): Boolean = prefs.getBoolean("ptguide_$pid", true)
    fun setPtGuide(pid: String, v: Boolean) = prefs.edit().putBoolean("ptguide_$pid", v).apply()

    var autoplayLast: Boolean
        get() = prefs.getBoolean("autoplay_last", false)
        set(v) = prefs.edit().putBoolean("autoplay_last", v).apply()

    var pauseWithoutVpn: Boolean
        get() = prefs.getBoolean("pause_no_vpn", false)
        set(v) = prefs.edit().putBoolean("pause_no_vpn", v).apply()

    var refreshMode: RefreshMode
        get() = enumOr(prefs.getString("refresh", null), RefreshMode.DAILY)
        set(v) = prefs.edit().putString("refresh", v.name).apply()

    var groupSort: SortMode
        get() = enumOr(prefs.getString("sort_groups", null), SortMode.PROVIDER)
        set(v) = prefs.edit().putString("sort_groups", v.name).apply()

    var channelSort: SortMode
        get() = enumOr(prefs.getString("sort_channels", null), SortMode.PROVIDER)
        set(v) = prefs.edit().putString("sort_channels", v.name).apply()

    private fun set(key: String): Set<String> = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
    private fun putSet(key: String, v: Set<String>) = prefs.edit().putStringSet(key, HashSet(v)).apply()

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}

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

    fun lastChannel(pid: String): String? = prefs.getString("last_$pid", null)
    fun setLastChannel(pid: String, key: String) = prefs.edit().putString("last_$pid", key).apply()

    fun clearPlaylistData(pid: String) {
        prefs.edit()
            .remove("fav_$pid").remove("hidech_$pid").remove("hidegr_$pid").remove("last_$pid")
            .apply()
    }

    /** True once the free starter list has been added, so deleting it doesn't bring it back. */
    var starterAdded: Boolean
        get() = prefs.getBoolean("starter_added", false)
        set(v) = prefs.edit().putBoolean("starter_added", v).apply()

    var language: String?
        get() = prefs.getString("lang", null)
        set(v) = prefs.edit().putString("lang", v).apply()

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

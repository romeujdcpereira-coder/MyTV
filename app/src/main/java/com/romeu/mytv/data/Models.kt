package com.romeu.mytv.data

enum class SourceType { M3U, XTREAM }

data class Playlist(
    val id: String,
    val name: String,
    val type: SourceType,
    val url: String = "",
    val server: String = "",
    val username: String = "",
    val password: String = "",
)

data class Channel(
    val key: String,
    val name: String,
    val logo: String?,
    val group: String,
    val url: String,
    val number: Int,
    val streamId: Int? = null,
    /** Id used to match the channel with the TV guide (tvg-id / epg_channel_id). */
    val epgId: String? = null,
)

data class AccountInfo(
    val active: Boolean,
    val status: String,
    val expiresAt: Long?,
)

/** Everything loaded for one playlist. Saved as-is in the offline cache. */
data class LiveContent(
    val channels: List<Channel>,
    val groups: List<String>,
    val account: AccountInfo?,
    val fetchedAt: Long,
    val offline: Boolean = false,
    /** TV guide address announced by an M3U list (url-tvg). */
    val epgUrl: String? = null,
)

data class EpgEntry(
    val title: String,
    val description: String,
    val start: Long,
    val end: Long,
)

// ---------- Films & séries ----------

data class VodItem(
    val key: String,
    val name: String,
    val poster: String?,
    val group: String,
    val url: String,
    val streamId: Int? = null,
    val rating: String? = null,
    val added: Long = 0,
)

data class SeriesItem(
    val key: String,
    val name: String,
    val poster: String?,
    val group: String,
    val seriesId: Int? = null,
    val plot: String? = null,
    val rating: String? = null,
    val year: String? = null,
)

data class Episode(
    val key: String,
    val title: String,
    val season: Int,
    val number: Int,
    val url: String,
    val plot: String? = null,
    val image: String? = null,
    val duration: String? = null,
)

data class VodContent(
    val movies: List<VodItem>,
    val movieGroups: List<String>,
    val series: List<SeriesItem>,
    val seriesGroups: List<String>,
    /** M3U lists carry their episodes directly; Xtream episodes are fetched per series. */
    val m3uEpisodes: Map<String, List<Episode>> = emptyMap(),
    val fetchedAt: Long = System.currentTimeMillis(),
)

data class VodDetails(
    val plot: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val duration: String? = null,
    val rating: String? = null,
    val year: String? = null,
    val backdrop: String? = null,
)

data class SeriesDetails(
    val info: VodDetails,
    val episodes: List<Episode>,
)

/** Full TV guide: programmes per guide id (lower-case), for roughly yesterday evening to tomorrow. */
data class GuideData(
    val fetchedAt: Long,
    val programmes: Map<String, List<EpgEntry>>,
    /** Built with the Portuguese guide included. */
    val pt: Boolean = false,
)

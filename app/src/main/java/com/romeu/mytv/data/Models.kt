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
)

data class EpgEntry(
    val title: String,
    val description: String,
    val start: Long,
    val end: Long,
)

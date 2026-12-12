package com.romeu.mytv.data

import java.io.Reader

object M3uParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")
    const val NO_GROUP = "Sans catégorie"

    /** Parses an M3U playlist. VOD entries (Xtream-style /movie/ and /series/ URLs) are skipped. */
    fun parse(reader: Reader): List<Channel> {
        val out = ArrayList<Channel>()
        var name: String? = null
        var logo: String? = null
        var group = NO_GROUP
        var number = 0
        val seen = HashSet<String>()
        reader.buffered().useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                when {
                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        val attrs = attrRegex.findAll(line)
                            .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                        logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                        group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: NO_GROUP
                        val afterComma = line.substringAfterLast(",", "").trim()
                        name = afterComma.ifBlank { attrs["tvg-name"] ?: "" }.ifBlank { null }
                    }
                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        val g = line.substringAfter(":").trim()
                        if (g.isNotEmpty()) group = g
                    }
                    line.isEmpty() || line.startsWith("#") -> Unit
                    else -> {
                        val lower = line.lowercase()
                        val isVod = lower.contains("/movie/") || lower.contains("/series/")
                        if (!isVod) {
                            number++
                            val n = name ?: line.substringAfterLast('/').substringBefore('?')
                            var key = "u:" + line.hashCode().toUInt().toString(16)
                            if (!seen.add(key)) {
                                key += "#$number"
                                seen.add(key)
                            }
                            out += Channel(
                                key = key,
                                name = n,
                                logo = logo,
                                group = group,
                                url = line,
                                number = number,
                            )
                        }
                        name = null
                        logo = null
                        group = NO_GROUP
                    }
                }
            }
        }
        return out
    }
}

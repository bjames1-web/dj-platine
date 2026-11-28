package com.bjames.djplatine

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Finds an HD upload of a song whose playlist video is SD, just before it is
 * cued. Searching costs 100 of the user's 10,000 daily YouTube quota units,
 * so it runs only for SD videos, at most [cap] times a day, and every answer
 * (found or not) is remembered so a song is searched once.
 *
 * A candidate must be the same song: same title, artist in the channel name
 * (or an artist "- Topic" channel), HD, playable here, and within 10 s of
 * the original's length so tempo and mix timing still hold.
 */
class HdUpgrade(context: Context) {
    private val swaps = context.getSharedPreferences("hdSwap", Context.MODE_PRIVATE)
    private val definition = context.getSharedPreferences("definition", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("dj", Context.MODE_PRIVATE)

    var cap: Int
        get() = prefs.getInt("hdCap", DEFAULT_CAP)
        set(v) = prefs.edit().putInt("hdCap", v).apply()

    fun usedToday(): Int = if (prefs.getString("hdDay", "") == today()) prefs.getInt("hdUsed", 0) else 0

    /** The replacement already found for [id]: (video id, length), or null. */
    fun known(id: String): Pair<String, Int>? {
        val v = swaps.getString(id, null) ?: return null
        if (v == NONE) return null
        val (vid, dur) = v.split('|').let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        return vid to dur
    }

    fun clear() {
        swaps.edit().clear().apply()
        definition.edit().clear().apply()
    }

    /** Network work; call off the main thread. Null when nothing better was found or allowed. */
    fun find(apiKey: String, track: Track): Pair<String, Int>? {
        if (swaps.contains(track.id)) return known(track.id)
        if (isHd(apiKey, track) != false) return null
        if (cap <= 0 || usedToday() >= cap) return null

        val (artist, title) = BpmLookup.splitArtistTitle(track)
        if (title.isEmpty()) return null
        spend()
        val candidates = runCatching { YouTubeApi.searchHd(apiKey, "$artist $title".trim()) }.getOrElse {
            if (it is YouTubeApiException && it.message.orEmpty().contains("quota", ignoreCase = true)) {
                prefs.edit().putInt("hdUsed", Int.MAX_VALUE / 2).apply()   // done for today
            }
            return null
        }.filter { it.id != track.id }
        // Full details (length, HD, playable here) for the candidates: 1 unit.
        val checked = if (candidates.isEmpty()) emptyList() else
            runCatching { YouTubeApi.checkPlayable(apiKey, candidates).playable }.getOrDefault(emptyList())
        val pick = checked
            .filter { it.hd == true && BpmLookup.sameName(title, cleanTitle(it.title)) }
            .filter { track.durationSec <= 0 || abs(it.durationSec - track.durationSec) <= 10 }
            .filter { artist.isEmpty() || BpmLookup.sameName(artist, it.channel.removeSuffix(" - Topic")) || BpmLookup.sameName(artist, it.title) }
            .sortedBy { if (it.channel.endsWith(" - Topic")) 0 else if (artist.isNotEmpty() && BpmLookup.sameName(artist, it.channel)) 1 else 2 }
            .firstOrNull()
        swaps.edit().putString(track.id, pick?.let { "${it.id}|${it.durationSec}" } ?: NONE).apply()
        return pick?.let { it.id to it.durationSec }
    }

    // HD or not: from the playlist data, else one cheap lookup (remembered).
    private fun isHd(apiKey: String, track: Track): Boolean? {
        track.hd?.let { return it }
        if (definition.contains(track.id)) return definition.getBoolean(track.id, true)
        val hd = runCatching { YouTubeApi.checkPlayable(apiKey, listOf(track)).playable.firstOrNull()?.hd }.getOrNull()
        if (hd != null) definition.edit().putBoolean(track.id, hd).apply()
        return hd
    }

    private fun spend() {
        val used = usedToday()
        prefs.edit().putString("hdDay", today()).putInt("hdUsed", used + 1).apply()
    }

    private fun cleanTitle(t: String) = BpmLookup.splitArtistTitle(Track("", t)).second

    // YouTube's quota resets at midnight Pacific time.
    private fun today() = LocalDate.now(ZoneId.of("America/Los_Angeles")).toString()

    companion object {
        const val DEFAULT_CAP = 30
        private const val NONE = "-"
    }
}

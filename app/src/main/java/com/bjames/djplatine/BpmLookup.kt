package com.bjames.djplatine

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Track tempo and genre from Deezer's public API (no key). Search by artist
 * and title, take the match whose length is closest to the YouTube video,
 * then read the track's bpm and its album's genre (one album lookup serves
 * every song on it). Deezer has no tempo for many tracks (about half of this
 * library when measured in August), so a miss is normal and is cached too.
 *
 * Results live in SharedPreferences: bpm > 0 found, 0 looked up and none;
 * genre one of [GenreLookup.GENRES], "" looked up and none.
 */
class BpmLookup(context: Context) {
    private val prefs = context.getSharedPreferences("bpm", Context.MODE_PRIVATE)
    private val genres = context.getSharedPreferences(GENRE_PREFS, Context.MODE_PRIVATE)
    private val albums = context.getSharedPreferences("deezerAlbum", Context.MODE_PRIVATE)
    // Deezer is asked about a few tracks at once, each pausing between calls,
    // to stay inside its rate limit (exact limit unverified, so kept modest).
    private val permits = Semaphore(PARALLEL)

    fun clear() {
        prefs.edit().clear().apply()
        genres.edit().clear().apply()
        albums.edit().clear().apply()
    }

    fun cached(videoId: String): Float? =
        if (prefs.contains(videoId)) prefs.getFloat(videoId, 0f) else null

    /** Both tempo and genre looked up (tracks scanned before genres came from Deezer have only a tempo). */
    fun done(videoId: String) = prefs.contains(videoId) && genres.contains(videoId)

    /** Network work; call off the main thread. Never throws. */
    suspend fun lookup(track: Track): Float {
        if (done(track.id)) return cached(track.id) ?: 0f
        return permits.withPermit {
            if (done(track.id)) return@withPermit cached(track.id) ?: 0f
            val found = runCatching { fetch(track) }.getOrNull()
            // A network failure is not cached, so it is retried next time.
            if (found != null) {
                prefs.edit().putFloat(track.id, found.first).apply()
                genres.edit().putString(track.id, found.second).apply()
            }
            delay(150)
            found?.first ?: cached(track.id) ?: 0f
        }
    }

    /** Looks up every track not yet done, [PARALLEL] at a time, reporting progress. */
    suspend fun lookupAll(tracks: List<Track>, onProgress: suspend (done: Int, total: Int) -> Unit) {
        val todo = tracks.filter { !done(it.id) }
        var done = 0
        coroutineScope {
            todo.chunked(PARALLEL * 5).forEach { chunk ->
                chunk.map { t -> async { lookup(t) } }.awaitAll()
                done += chunk.size
                onProgress(done, todo.size)
            }
        }
    }

    /** Tempo (0 none) and genre ("" none); throws on network trouble. */
    private fun fetch(track: Track): Pair<Float, String> {
        val (artist, title) = splitArtistTitle(track)
        val queries = buildList {
            if (artist.isNotEmpty()) add("artist:\"$artist\" track:\"$title\"")
            add(if (artist.isNotEmpty()) "$artist $title" else title)
        }
        for (q in queries) {
            val res = get("https://api.deezer.com/search?limit=10&q=" + URLEncoder.encode(q, "UTF-8"))
            val data = res.optJSONArray("data") ?: continue
            if (data.length() == 0) continue
            var bestId = -1L
            var bestAlbum = -1L
            var bestDiff = Int.MAX_VALUE
            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                // Same title is not enough: many songs share one ("Un Beso",
                // "Sola"). The artist has to match too, and the title.
                val itemArtist = item.optJSONObject("artist")?.optString("name").orEmpty()
                if (artist.isNotEmpty() && !sameName(artist, itemArtist)) continue
                if (!sameName(title, item.optString("title"))) continue
                val diff = if (track.durationSec > 0) abs(item.optInt("duration") - track.durationSec) else i
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestId = item.optLong("id")
                    bestAlbum = item.optJSONObject("album")?.optLong("id", -1L) ?: -1L
                }
            }
            // A match more than 20 s off in length is probably a different
            // version; with no artist to check, demand a closer length.
            val maxDiff = if (artist.isEmpty()) 8 else 20
            if (bestId < 0 || (track.durationSec > 0 && bestDiff > maxDiff)) continue
            val info = get("https://api.deezer.com/track/$bestId")
            val bpm = info.optDouble("bpm", 0.0)
            if (bestAlbum <= 0) bestAlbum = info.optJSONObject("album")?.optLong("id", -1L) ?: -1L
            val genre = if (bestAlbum > 0) GenreLookup.fromDeezer(albumGenres(bestAlbum), track) else ""
            return (if (bpm in 40.0..250.0) bpm.toFloat() else 0f) to genre
        }
        return 0f to ""
    }

    /** The album's Deezer genre names, cached by album. */
    private fun albumGenres(albumId: Long): List<String> {
        val key = albumId.toString()
        albums.getString(key, null)?.let { return if (it.isEmpty()) emptyList() else it.split('|') }
        val data = get("https://api.deezer.com/album/$albumId").optJSONObject("genres")?.optJSONArray("data")
        val names = (0 until (data?.length() ?: 0)).mapNotNull { data?.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
        albums.edit().putString(key, names.joinToString("|")).apply()
        return names
    }

    private fun get(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            if (conn.responseCode !in 200..299) throw IllegalStateException("Deezer HTTP ${conn.responseCode}")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            // Deezer reports quota and other errors inside a 200 response.
            if (json.has("error")) throw IllegalStateException("Deezer: ${json.optJSONObject("error")?.optString("message")}")
            return json
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val PARALLEL = 4
        const val GENRE_PREFS = "deezerGenre"

        private val noise = Regex(
            """\s*[(\[][^)\]]*(official|video|audio|lyric|visuali[sz]er|hd|4k|remaster|music video|mv|live)[^)\]]*[)\]]""",
            RegexOption.IGNORE_CASE,
        )
        private val feat = Regex("""\s+(feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)

        private fun words(s: String): Set<String> =
            java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{M}"), "")
                .split(Regex("[^a-z0-9]+")).filter { it.length >= 2 && it !in setOf("the", "el", "la", "los", "las", "de", "and", "feat", "ft") }.toSet()

        /** Loose name match: one name's words all appear in the other's. */
        internal fun sameName(a: String, b: String): Boolean {
            val wa = words(a)
            val wb = words(b)
            if (wa.isEmpty() || wb.isEmpty()) return false
            return wb.containsAll(wa) || wa.containsAll(wb)
        }

        /** "Artist - Title (Official Video)" or a YouTube Music "Artist - Topic" upload. */
        fun splitArtistTitle(track: Track): Pair<String, String> {
            val title = track.title.replace(noise, "").trim()
            val dash = title.indexOf(" - ")
            val (artist, song) = when {
                dash > 0 -> title.substring(0, dash) to title.substring(dash + 3)
                track.channel.endsWith(" - Topic") -> track.channel.removeSuffix(" - Topic") to title
                else -> "" to title
            }
            return artist.replace(feat, "").trim() to song.replace(feat, "").trim().trim('"')
        }
    }
}

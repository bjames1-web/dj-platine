package com.bjames.djplatine

import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * [channel] is the uploader; for YouTube Music tracks it is "Artist - Topic".
 * [durationSec] is 0 until the video has been checked.
 */
data class Track(
    val id: String,
    val title: String,
    val channel: String = "",
    val durationSec: Int = 0,
    /** Uploaded in HD; null when not known (playlists saved by earlier builds). */
    val hd: Boolean? = null,
)

/** [excluded] maps each left-out video id to why: one of the REASON_ constants. */
data class PlayableResult(val playable: List<Track>, val excluded: Map<String, String>)

const val REASON_EMBED = "embedding off"
const val REASON_GONE = "private/deleted"
const val REASON_REGION = "blocked in your country"
const val REASON_AGE = "age-restricted"

class YouTubeApiException(message: String) : Exception(message)

/**
 * YouTube Data API v3 over plain HTTPS. Two calls only:
 * playlistItems.list to read the playlist, videos.list to check each video
 * before it ever reaches a deck. Both take up to 50 ids per page.
 */
object YouTubeApi {
    private const val BASE = "https://www.googleapis.com/youtube/v3"

    /** Accepts a youtube.com / music.youtube.com link with list=, or a bare playlist id. */
    fun playlistIdFrom(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (text.contains("://") || text.contains("youtube.com") || text.contains("youtu.be")) {
            val uri = Uri.parse(if (text.contains("://")) text else "https://$text")
            return uri.getQueryParameter("list")?.takeIf { it.isNotBlank() }
        }
        return text.takeIf { Regex("^[A-Za-z0-9_-]{10,}$").matches(it) }
    }

    fun fetchPlaylist(apiKey: String, playlistId: String, maxTracks: Int = 2500): List<Track> {
        val out = ArrayList<Track>()
        var pageToken: String? = null
        do {
            val url = "$BASE/playlistItems?part=snippet,contentDetails&maxResults=50" +
                "&playlistId=${enc(playlistId)}&key=${enc(apiKey)}" +
                (pageToken?.let { "&pageToken=${enc(it)}" } ?: "")
            val json = get(url)
            val items = json.optJSONArray("items")
            if (items != null) {
                for (i in 0 until items.length()) {
                    val item = items.getJSONObject(i)
                    val id = item.optJSONObject("contentDetails")?.optString("videoId").orEmpty()
                    val snippet = item.optJSONObject("snippet")
                    val title = snippet?.optString("title").orEmpty()
                    val channel = snippet?.optString("videoOwnerChannelTitle").orEmpty()
                    if (id.isNotEmpty()) out.add(Track(id, title, channel))
                }
            }
            pageToken = json.optString("nextPageToken").takeIf { it.isNotEmpty() }
        } while (pageToken != null && out.size < maxTracks)
        return out.distinctBy { it.id }
    }

    /** Keeps only videos the embedded player should accept. */
    fun checkPlayable(apiKey: String, tracks: List<Track>): PlayableResult {
        val country = Locale.getDefault().country.uppercase(Locale.ROOT)
        val playable = ArrayList<Track>()
        val excluded = HashMap<String, String>()

        for (chunk in tracks.chunked(50)) {
            val ids = chunk.joinToString(",") { it.id }
            val json = get("$BASE/videos?part=status,contentDetails,snippet&maxResults=50&id=${enc(ids)}&key=${enc(apiKey)}")
            val found = HashMap<String, JSONObject>()
            val items = json.optJSONArray("items")
            if (items != null) {
                for (i in 0 until items.length()) {
                    val v = items.getJSONObject(i)
                    found[v.optString("id")] = v
                }
            }
            for (t in chunk) {
                // Deleted and private videos are simply missing from the response.
                val v = found[t.id]
                if (v == null) { excluded[t.id] = REASON_GONE; continue }
                val status = v.optJSONObject("status")
                val details = v.optJSONObject("contentDetails")
                val privacy = status?.optString("privacyStatus").orEmpty()
                if (privacy != "public" && privacy != "unlisted") { excluded[t.id] = REASON_GONE; continue }
                if (status?.optString("uploadStatus") != "processed") { excluded[t.id] = REASON_GONE; continue }
                if (status?.optBoolean("embeddable", false) != true) { excluded[t.id] = REASON_EMBED; continue }
                if (details?.optJSONObject("contentRating")?.optString("ytRating") == "ytAgeRestricted") {
                    excluded[t.id] = REASON_AGE; continue
                }
                val region = details?.optJSONObject("regionRestriction")
                if (region != null && country.isNotEmpty()) {
                    val allowed = region.optJSONArray("allowed")
                    val blocked = region.optJSONArray("blocked")
                    val inAllowed = allowed == null || (0 until allowed.length()).any { allowed.optString(it) == country }
                    val inBlocked = blocked != null && (0 until blocked.length()).any { blocked.optString(it) == country }
                    if (!inAllowed || inBlocked) { excluded[t.id] = REASON_REGION; continue }
                }
                val snippet = v.optJSONObject("snippet")
                val title = snippet?.optString("title")?.takeIf { it.isNotEmpty() } ?: t.title
                val channel = snippet?.optString("channelTitle")?.takeIf { it.isNotEmpty() } ?: t.channel
                playable.add(
                    Track(
                        t.id, title, channel, isoSeconds(details?.optString("duration").orEmpty()),
                        hd = details?.optString("definition")?.takeIf { it.isNotEmpty() }?.let { it == "hd" },
                    ),
                )
            }
        }
        return PlayableResult(playable, excluded)
    }

    /** "PT3M42S" -> 222. */
    internal fun isoSeconds(iso: String): Int {
        val m = Regex("^P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?$").find(iso) ?: return 0
        val (d, h, min, sec) = m.destructured
        return (d.toIntOrNull() ?: 0) * 86400 + (h.toIntOrNull() ?: 0) * 3600 +
            (min.toIntOrNull() ?: 0) * 60 + (sec.toIntOrNull() ?: 0)
    }

    /** The playlist's title (1 quota unit), or null if it can't be read. */
    fun playlistTitle(apiKey: String, playlistId: String): String? {
        val json = get("$BASE/playlists?part=snippet&id=${enc(playlistId)}&key=${enc(apiKey)}")
        return json.optJSONArray("items")?.optJSONObject(0)?.optJSONObject("snippet")?.optString("title")?.takeIf { it.isNotEmpty() }
    }

    /**
     * Candidate HD, embeddable uploads for a search phrase. Costs 100 quota
     * units per call (videos.list costs 1), so callers ration it.
     */
    fun searchHd(apiKey: String, phrase: String): List<Track> {
        val json = get(
            "$BASE/search?part=snippet&type=video&videoDefinition=high&videoEmbeddable=true&maxResults=10" +
                "&q=${enc(phrase)}&key=${enc(apiKey)}",
        )
        val items = json.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val item = items.getJSONObject(i)
            val id = item.optJSONObject("id")?.optString("videoId").orEmpty()
            val snippet = item.optJSONObject("snippet")
            if (id.isEmpty()) null else Track(id, snippet?.optString("title").orEmpty(), snippet?.optString("channelTitle").orEmpty())
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw YouTubeApiException(describeError(code, body))
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    // Turns Google's error JSON into one plain sentence.
    private fun describeError(code: Int, body: String): String {
        val err = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
        val reason = err?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
        val message = err?.optString("message").orEmpty()
        return when (reason) {
            "quotaExceeded" -> "YouTube quota is used up for today. It resets at midnight Pacific time."
            "keyInvalid" -> "YouTube rejected the API key. Check it in Settings."
            "playlistNotFound" -> "Playlist not found. It may be private: only public or unlisted playlists can be read with an API key."
            else -> when {
                message.contains("referer", ignoreCase = true) ->
                    "The API key is restricted to websites, so the app can't use it. Remove the website restriction or make a new key. ($message)"
                message.isNotEmpty() -> "YouTube API error $code: $message"
                else -> "YouTube API error $code"
            }
        }
    }
}

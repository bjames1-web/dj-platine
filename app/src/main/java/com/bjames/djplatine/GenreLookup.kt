package com.bjames.djplatine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Each track's genre: Deezer's album genre (looked up by BpmLookup, no key),
 * or Gemini's when the user has added a Gemini key. Gemini, asked 100 titles
 * at a time, is finer (Bachata apart from Latin, say) and also estimates a
 * BPM from what it knows of the song, not a measurement: it fills in where
 * Deezer has none. Genres come from a fixed list so tracks group into runs.
 */
class GenreLookup(context: Context) {
    private val prefs = context.getSharedPreferences("genre", Context.MODE_PRIVATE)
    private val estimates = context.getSharedPreferences("bpmEstimate", Context.MODE_PRIVATE)
    private val deezer = context.getSharedPreferences(BpmLookup.GENRE_PREFS, Context.MODE_PRIVATE)

    /** Gemini's genre if it has one, else Deezer's; null if neither knows yet. */
    fun cached(videoId: String): String? =
        prefs.getString(videoId, null) ?: deezer.getString(videoId, null)?.takeIf { it.isNotEmpty() }

    /** Gemini has given this track a genre and an estimate. */
    fun geminiDone(videoId: String) = prefs.contains(videoId) && estimates.contains(videoId)

    fun clear() {
        prefs.edit().clear().putBoolean(MIGRATED_BACHATA, true).apply()
        estimates.edit().clear().apply()
    }

    init {
        // Bachata joined the genre list after tracks were first filed; ask
        // again about everything filed as plain "Latin", once.
        if (!prefs.getBoolean(MIGRATED_BACHATA, false)) {
            val edit = prefs.edit()
            prefs.all.filter { it.value == "Latin" }.keys.forEach { edit.remove(it) }
            edit.putBoolean(MIGRATED_BACHATA, true).apply()
        }
    }

    /** Gemini's BPM estimate: > 0 an estimate, 0 asked and none, null not asked yet. */
    fun estimate(videoId: String): Float? =
        if (estimates.contains(videoId)) estimates.getFloat(videoId, 0f) else null

    /**
     * Classifies every track not yet cached. [onBatch] receives each batch's
     * results as they land. Throws GeminiException with a plain message.
     */
    /**
     * A batch that still fails after retries (Gemini busy) is skipped and the
     * rest carry on; then a transient GeminiException reports how many songs
     * are left, so the caller can run again later. A bad key stops at once.
     */
    fun classify(apiKey: String, tracks: List<Track>, onWait: (String) -> Unit = {}, onBatch: (Map<String, String>) -> Unit) {
        val todo = tracks.filter { !geminiDone(it.id) }
        var skipped = 0
        for (batch in todo.chunked(100)) {
            val found = try {
                ask(apiKey, batch, onWait)
            } catch (e: GeminiException) {
                if (!e.transient) throw e
                skipped += batch.size
                continue
            }
            val edit = prefs.edit()
            val est = estimates.edit()
            found.forEach { (id, answer) ->
                edit.putString(id, answer.first)
                est.putFloat(id, answer.second)
            }
            edit.apply()
            est.apply()
            onBatch(found.mapValues { it.value.first })
        }
        if (skipped > 0) throw GeminiException("Gemini is busy: $skipped songs still need a genre. Retrying later.", transient = true)
    }

    private fun ask(apiKey: String, batch: List<Track>, onWait: (String) -> Unit): Map<String, Pair<String, Float>> {
        val songs = StringBuilder()
        batch.forEachIndexed { i, t ->
            songs.append(i).append(". ").append(t.title)
            if (t.channel.isNotEmpty()) songs.append("  [channel: ").append(t.channel).append("]")
            songs.append('\n')
        }
        val prompt = """
            Classify each song into exactly one genre from this list:
            ${GENRES.joinToString(", ")}.
            Songs are YouTube video titles, with the uploading channel. Use what you know
            about the artist and song; pick the genre a DJ would file it under.
            Also give each song's tempo in BPM as you best know it (a whole number; 0 if you have no idea).
            Reply with only a JSON array, one object per song: {"i": <number>, "g": "<genre from the list>", "b": <bpm>}.
        """.trimIndent() + "\n\n" + songs

        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0))

        // Busy or rate-limited (503, 429, 5xx): wait and retry the same model,
        // then fall back to the next one. A missing model goes straight to the next.
        var lastError = "no model answered"
        var busy = false
        for (model in MODELS) {
            for ((attempt, wait) in RETRY_WAITS_S.withIndex()) {
                if (wait > 0) {
                    onWait("Gemini busy, retrying in ${wait}s…")
                    Thread.sleep(wait * 1000L)
                }
                val (code, text) = runCatching {
                    post(
                        "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${URLEncoder.encode(apiKey, "UTF-8")}",
                        body.toString(),
                    )
                }.getOrElse { 0 to (it.message ?: "network error") }   // network trouble: also worth a retry
                if (code in 200..299) return parse(JSONObject(text), batch)
                if (code == 404) { lastError = "model $model not available"; break }
                if (code == 0 || code == 429 || code >= 500) {
                    busy = true
                    lastError = describe(code, text)
                    if (attempt == RETRY_WAITS_S.lastIndex) break
                    continue
                }
                throw GeminiException(describe(code, text))
            }
        }
        throw GeminiException("Gemini: $lastError", transient = busy)
    }

    private fun parse(response: JSONObject, batch: List<Track>): Map<String, Pair<String, Float>> {
        val text = response.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyMap()
        val arr = runCatching { JSONArray(text.substring(start, end + 1)) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Pair<String, Float>>()
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            val i = o.optInt("i", -1)
            val g = canonical(o.optString("g"))
            val b = o.optDouble("b", 0.0).takeIf { it in 40.0..250.0 }?.toFloat() ?: 0f
            if (i in batch.indices) out[batch[i].id] = g to b
        }
        return out
    }

    private fun post(url: String, json: String): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(json.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun describe(code: Int, body: String): String {
        val message = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
        return when {
            code == 400 && message.contains("API key", ignoreCase = true) -> "Gemini rejected the API key. Check it in Settings."
            code == 429 -> "Gemini rate limit or quota reached. Genres will fill in on a later load."
            message.isNotEmpty() -> "Gemini error $code: $message"
            else -> "Gemini error $code"
        }
    }

    companion object {
        private const val MIGRATED_BACHATA = "_migrated_bachata"
        private val MODELS = listOf("gemini-3.1-flash-lite", "gemini-2.5-flash-lite")
        private val RETRY_WAITS_S = listOf(0, 5, 20, 60)

        val GENRES = listOf(
            "Pop", "Dance Pop", "House", "Techno", "Trance", "EDM", "Drum & Bass", "Dubstep",
            "Disco", "Funk", "Soul", "R&B", "Hip-Hop", "Trap", "Reggaeton", "Bachata", "Latin",
            "Afrobeats", "Reggae & Dancehall", "Rock", "Indie & Alternative", "Metal",
            "Country", "Jazz", "Bollywood", "K-Pop", "Chill & Ambient", "Classical", "Other",
        )

        /** Deezer's (broader) genre names onto [GENRES], first that maps; "Other" if none do. */
        fun fromDeezer(names: List<String>, track: Track): String {
            if (names.isEmpty()) return ""
            val song = "${track.title} ${track.channel}".lowercase()
            for (n in names.map { it.lowercase() }) {
                val g = DEEZER_MAP.firstOrNull { (keys, _) -> keys.any { it in n } }?.second ?: continue
                // Deezer files bachata under its Latin genre; the title often says so.
                if (g == "Latin" && "bachata" in song) return "Bachata"
                if (g == "Latin" && "reggaeton" in song) return "Reggaeton"
                return g
            }
            return "Other"
        }

        // Deezer genre names (Pop, Rap/Hip Hop, Latin Music, Dance, Electro…;
        // matched by keyword, since the full list could not be checked).
        // Order matters: the more specific words come first.
        private val DEEZER_MAP = listOf(
            listOf("bachata") to "Bachata",
            listOf("reggaeton") to "Reggaeton",
            listOf("k-pop", "kpop") to "K-Pop",
            listOf("bollywood", "indian") to "Bollywood",
            listOf("afro", "african") to "Afrobeats",
            listOf("dancehall", "reggae") to "Reggae & Dancehall",
            listOf("metal") to "Metal",
            listOf("drum") to "Drum & Bass",
            listOf("dubstep") to "Dubstep",
            listOf("techno") to "Techno",
            listOf("trance") to "Trance",
            listOf("house") to "House",
            listOf("disco") to "Disco",
            listOf("soul") to "Soul",
            listOf("funk") to "Funk",
            listOf("r&b", "rnb") to "R&B",
            listOf("trap") to "Trap",
            listOf("rap", "hip hop", "hip-hop") to "Hip-Hop",
            listOf("latin", "salsa", "brazil", "mexic", "cumbia") to "Latin",
            listOf("electro", "edm") to "EDM",
            listOf("dance") to "Dance Pop",
            listOf("alternative", "indie") to "Indie & Alternative",
            listOf("rock") to "Rock",
            listOf("country") to "Country",
            listOf("jazz", "blues") to "Jazz",
            listOf("classical", "opera") to "Classical",
            listOf("chill", "ambient", "relax", "lounge") to "Chill & Ambient",
            listOf("pop") to "Pop",
        )

        private fun canonical(g: String): String =
            GENRES.firstOrNull { it.equals(g.trim(), ignoreCase = true) } ?: "Other"
    }
}

/** [transient]: Gemini was busy or unreachable, so trying again later may work. */
class GeminiException(message: String, val transient: Boolean = false) : Exception(message)

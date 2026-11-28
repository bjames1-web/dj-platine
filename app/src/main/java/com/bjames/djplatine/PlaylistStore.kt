package com.bjames.djplatine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A loaded playlist: what plays, and what was left out and why. */
data class SavedPlaylist(
    val playlistId: String,
    val playable: List<Track>,
    val excluded: Map<String, String>,
    /** When it was last read from YouTube (ms since epoch); 0 if unknown. */
    val savedAt: Long = 0,
    /** The playlist's title on YouTube, and the link it was loaded from. */
    val name: String = "",
    val link: String = "",
) {
    val total get() = playable.size + excluded.size

    fun summary(): String {
        val reasons = excluded.values.groupingBy { it }.eachCount()
            .entries.joinToString(", ") { "${it.value} ${it.key}" }
        return "${playable.size} of $total tracks playable" + if (reasons.isEmpty()) "." else ". Left out: $reasons."
    }
}

/**
 * Keeps any number of loaded playlists on the phone, so the app opens ready to
 * play without spending YouTube quota, and which of them make up the set.
 * Genres and BPMs are cached separately, per video, by GenreLookup and
 * BpmLookup, so a song in two playlists is looked up once.
 */
class PlaylistStore(private val context: Context) {
    private val dir = File(context.filesDir, "playlists").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)

    init {
        // Builds before multi-playlist kept one playlist in playlist.json.
        val old = File(context.filesDir, "playlist.json")
        if (old.exists()) {
            val link = context.getSharedPreferences("dj", Context.MODE_PRIVATE).getString("playlist", "").orEmpty()
            read(old)?.let { save(it.copy(link = it.link.ifEmpty { link })) }
            old.delete()
        }
    }

    /** All saved playlists, in the order they were added. */
    fun loadAll(): List<SavedPlaylist> = order().mapNotNull { read(fileFor(it)) }

    /** Ids of the playlists in the set; all of them until the user chooses. */
    fun selected(): Set<String> {
        val all = order()
        val raw = prefs.getString("selected", null) ?: return all.toSet()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return all.toSet()
        return (0 until arr.length()).map { arr.getString(it) }.filter { it in all }.toSet()
    }

    fun setSelected(ids: Set<String>) {
        prefs.edit().putString("selected", JSONArray(ids.toList()).toString()).apply()
    }

    fun save(p: SavedPlaylist) {
        val tracks = JSONArray()
        p.playable.forEach {
            val o = JSONObject().put("id", it.id).put("title", it.title).put("channel", it.channel).put("dur", it.durationSec)
            it.hd?.let { hd -> o.put("hd", hd) }
            tracks.put(o)
        }
        val o = JSONObject()
            .put("playlistId", p.playlistId)
            .put("name", p.name)
            .put("link", p.link)
            .put("playable", tracks)
            .put("excluded", JSONObject(p.excluded as Map<*, *>))
            .put("savedAt", p.savedAt)
        val file = fileFor(p.playlistId)
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
        val ids = order()
        if (p.playlistId !in ids) {
            setOrder(ids + p.playlistId)
            // A newly added playlist joins the set.
            setSelected(selected() + p.playlistId)
        }
    }

    fun remove(id: String) {
        fileFor(id).delete()
        setOrder(order() - id)
        setSelected(selected() - id)
    }

    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
        prefs.edit().clear().apply()
    }

    private fun order(): List<String> {
        val arr = runCatching { JSONArray(prefs.getString("order", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.getString(it) }
    }

    private fun setOrder(ids: List<String>) {
        prefs.edit().putString("order", JSONArray(ids).toString()).apply()
    }

    // Playlist ids are [A-Za-z0-9_-], safe as file names.
    private fun fileFor(id: String) = File(dir, "${id.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json")

    private fun read(file: File): SavedPlaylist? = runCatching {
        val o = JSONObject(file.readText())
        val tracks = o.getJSONArray("playable")
        val playable = (0 until tracks.length()).map {
            val t = tracks.getJSONObject(it)
            Track(
                t.getString("id"), t.optString("title"), t.optString("channel"), t.optInt("dur"),
                hd = if (t.has("hd")) t.getBoolean("hd") else null,
            )
        }
        val ex = o.getJSONObject("excluded")
        SavedPlaylist(
            o.getString("playlistId"), playable, ex.keys().asSequence().associateWith { ex.getString(it) },
            o.optLong("savedAt", 0), o.optString("name"), o.optString("link"),
        )
    }.getOrNull()

    companion object {
        /**
         * Reads the playlist and checks only videos not seen in [previous] (when
         * it is the same playlist). Removed videos drop out; everything already
         * known is reused. Network work; call off the main thread.
         */
        fun refresh(
            apiKey: String, playlistId: String, link: String, previous: SavedPlaylist?, onProgress: (String) -> Unit,
        ): Pair<SavedPlaylist, Int> {
            val name = runCatching { YouTubeApi.playlistTitle(apiKey, playlistId) }.getOrNull()
                ?: previous?.name.orEmpty()
            val all = YouTubeApi.fetchPlaylist(apiKey, playlistId)
            val prev = previous?.takeIf { it.playlistId == playlistId }
            val known = prev?.playable?.associateBy { it.id }.orEmpty()
            val knownExcluded = prev?.excluded.orEmpty()
            val fresh = all.filter { it.id !in known && it.id !in knownExcluded }
            if (fresh.isNotEmpty()) onProgress("Checking ${fresh.size} new videos can play…")
            val checked = if (fresh.isEmpty()) PlayableResult(emptyList(), emptyMap()) else YouTubeApi.checkPlayable(apiKey, fresh)
            val checkedById = checked.playable.associateBy { it.id }

            val playable = all.mapNotNull { known[it.id] ?: checkedById[it.id] }
            val excluded = HashMap<String, String>()
            all.forEach { t -> (knownExcluded[t.id] ?: checked.excluded[t.id])?.let { excluded[t.id] = it } }
            return SavedPlaylist(playlistId, playable, excluded, System.currentTimeMillis(), name, link) to fresh.size
        }
    }
}

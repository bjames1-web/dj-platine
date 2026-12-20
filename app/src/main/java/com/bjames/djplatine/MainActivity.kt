package com.bjames.djplatine

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class DeckInfo {
    var title by mutableStateOf("")
    /** The title split into song and artist (from "Artist - Song" or a "- Topic" channel); "" when it doesn't split. */
    var song by mutableStateOf("")
    var artist by mutableStateOf("")
    var id by mutableStateOf("")
    var bpm by mutableStateOf(0f)
    /** The BPM is Gemini's estimate, not a measurement. */
    var est by mutableStateOf(false)
    /** The sources disagree or the tempo doesn't fit the genre. */
    var unsure by mutableStateOf(false)
    var genre by mutableStateOf("")
    var runCount by mutableStateOf(0)
    var runOf by mutableStateOf(0)
    /** Length in seconds from the playlist data, until the player reports its own. */
    var durSec by mutableStateOf(0.0)
    /** Playing a better-quality upload found for this song. */
    var hd by mutableStateOf(false)
    /** Where this video's beat falls has been saved (tapped or nudged). */
    var beatSet by mutableStateOf(false)
}

/** A saved playlist as Settings and the picker show it. */
data class PlaylistInfo(val id: String, val name: String, val songs: Int, val selected: Boolean)

/** Everything the screen shows, fed by events from the deck page. */
class DjState {
    var ready by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var mixing by mutableStateOf(false)
    var active by mutableStateOf("")
    val a = DeckInfo()
    val b = DeckInfo()
    var curSec by mutableStateOf(0.0)
    var durSec by mutableStateOf(0.0)
    var planStyle by mutableStateOf("")
    var planAt by mutableStateOf(0.0)
    var queueSize by mutableStateOf(0)
    var status by mutableStateOf("")
    var loading by mutableStateOf(false)
    var scan by mutableStateOf("")
    /** The background scan is working right now. */
    var scanning by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var showHelp by mutableStateOf(false)
    /** First launch: the privacy policy and terms must be accepted before use. */
    var showConsent by mutableStateOf(false)
    /** Refresh the saved playlist from YouTube when it is 25+ days old. */
    var autoRefresh by mutableStateOf(true)
    /** Start every song 5 s in (Settings). */
    var skipIntro by mutableStateOf(true)
    /** Seconds into a song where auto-mix starts (at the next phrase). */
    var mixStart by mutableStateOf(135)
    var fadeSec by mutableStateOf(8)
    /** HD searches allowed per day, and used today. */
    var hdCap by mutableStateOf(HdUpgrade.DEFAULT_CAP)
    var hdUsed by mutableStateOf(0)
    /** Bumped when all data is deleted, so Settings forgets what it showed. */
    var resetCount by mutableStateOf(0)
    var hasSaved by mutableStateOf(false)
    /** Saved playlists, and how many songs the ticked ones make. */
    var playlists by mutableStateOf(listOf<PlaylistInfo>())
    var setSize by mutableStateOf(0)
    /** Genres in the set: (genre, songs, songs that fit the mood), largest first. */
    var genres by mutableStateOf(listOf<Triple<String, Int, Int>>())
    /** The mood's tempo range; 0..0 for any mood. */
    var moodLo by mutableStateOf(0)
    var moodHi by mutableStateOf(0)
    /** "" auto (rotate), "*" all genres, else the genre picked to start in. */
    var genrePick by mutableStateOf("")
    /** Label of the mood picked, "" for any. */
    var mood by mutableStateOf("")
    val errors = mutableStateListOf<String>()
    /** A short message that fades (not an error); count bumps to show it again. */
    var notice by mutableStateOf("")
    var noticeCount by mutableStateOf(0)
    /** The Crate screen is open. */
    var showCrate by mutableStateOf(false)
    /** Start markers (seconds) and blocked songs, by song id. */
    var markers by mutableStateOf(mapOf<String, Float>())
    var blocked by mutableStateOf(setOf<String>())
    /** The Crate preview player: position, length, playing. */
    var pvTime by mutableStateOf(0.0)
    var pvDur by mutableStateOf(0.0)
    var pvPlaying by mutableStateOf(false)
    /** There's a skipped next song to go back to. */
    var canGoBack by mutableStateOf(false)
    /** Taps so far while tapping along; 0 when not tapping. */
    var tapCount by mutableStateOf(0)
    /** A tempo tapped that disagrees with the known one: (song id, BPM). */
    var bpmSuggest by mutableStateOf<Pair<String, Int>?>(null)

    fun notify(message: String) {
        notice = message
        noticeCount++
    }

    fun deck(name: String) = if (name == "A") a else b

    fun addError(line: String) {
        if (errors.firstOrNull() == line) return   // the same message twice reads as noise
        errors.remove(line)
        errors.add(0, line)
        while (errors.size > 3) errors.removeAt(errors.size - 1)
    }
}

private const val STALE_MS = 25L * 24 * 60 * 60 * 1000

class MainActivity : ComponentActivity() {

    private val state = DjState()
    private var web: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private lateinit var bpm: BpmLookup
    private lateinit var genres: GenreLookup
    private lateinit var store: PlaylistStore
    private lateinit var vault: KeyVault
    private lateinit var hd: HdUpgrade
    private val tracksById = HashMap<String, Track>()
    private var tracks: List<Track> = emptyList()
    private var lists: List<SavedPlaylist> = emptyList()
    private var queueSent = false
    private var lastPush = 0L

    // The scan's progress notification needs this on Android 13+; the scan
    // runs either way.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("dj", Context.MODE_PRIVATE)
        bpm = BpmLookup(this)
        genres = GenreLookup(this)
        store = PlaylistStore(this)
        vault = KeyVault(this)
        hd = HdUpgrade(this)
        state.mixStart = prefs.getInt("mixStart", 135)
        state.fadeSec = prefs.getInt("fadeSec", 8)
        state.hdCap = hd.cap
        state.hdUsed = hd.usedToday()
        lists = store.loadAll()
        state.showConsent = !prefs.getBoolean("consented", false)
        state.autoRefresh = prefs.getBoolean("autoRefresh", true)
        state.skipIntro = prefs.getBoolean("skipIntro", true)
        state.markers = startMarkers.all.mapNotNull { (id, v) -> (v as? Float)?.let { id to it } }.toMap()
        state.blocked = blockedSongs.all.keys.toSet()
        state.showSettings = vault.get(KeyVault.YOUTUBE).isBlank() || lists.isEmpty()
        showPlaylists()
        val deckView = buildDeckView()
        web = deckView
        watchScan()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Amber, onPrimary = Ground, background = Ground, surface = Panel, onSurface = Cream)) {
                DjScreen(
                    state = state,
                    deckView = deckView,
                    initialKey = { vault.get(KeyVault.YOUTUBE) },
                    initialGeminiKey = { vault.get(KeyVault.GEMINI) },
                    onSaveKeys = { key, geminiKey ->
                        vault.put(KeyVault.YOUTUBE, key.trim())
                        vault.put(KeyVault.GEMINI, geminiKey.trim())
                    },
                    onAddPlaylist = { link -> loadPlaylist(link.trim(), null) },
                    onReloadPlaylist = { id -> lists.find { it.playlistId == id }?.let { loadPlaylist(it.link, it) } },
                    onRemovePlaylist = { id ->
                        store.remove(id)
                        lists = store.loadAll()
                        useSelection(restartScan = false)
                    },
                    onUpdateAll = ::updateAll,
                    onRecheck = ::recheckDeezer,
                    onTappedBpm = ::answerTappedBpm,
                    crate = CrateActions(
                        songs = ::crateSongs,
                        setMarker = ::setMarker,
                        setBlocked = ::setBlocked,
                        previewView = ::previewView,
                        preview = ::pvJs,
                    ),
                    onTogglePlaylist = ::togglePlaylist,
                    onMood = ::setMood,
                    onConsent = {
                        prefs.edit().putBoolean("consented", true).apply()
                        state.showConsent = false
                    },
                    onAutoRefresh = { on ->
                        prefs.edit().putBoolean("autoRefresh", on).apply()
                        state.autoRefresh = on
                    },
                    onDeleteAll = ::deleteAll,
                    onMixStart = { sec ->
                        prefs.edit().putInt("mixStart", sec).apply()
                        state.mixStart = sec
                        js("dj.setMixStart($sec)")
                    },
                    onFade = { sec ->
                        prefs.edit().putInt("fadeSec", sec).apply()
                        state.fadeSec = sec
                        js("dj.setFade($sec)")
                    },
                    onHdCap = { n -> hd.cap = n; state.hdCap = n },
                    onSkipIntro = { on ->
                        prefs.edit().putBoolean("skipIntro", on).apply()
                        state.skipIntro = on
                        js("dj.setIntroSkip(${if (on) INTRO_SKIP_S else 0})")
                    },
                    js = ::js,
                    whenUnlocked = ::whenUnlocked,
                )
            }
        }
    }

    // Base URL and origin must be a real-looking https origin naming this app:
    // YouTube refuses embeds that arrive with no identity (error 153).
    @SuppressLint("SetJavaScriptEnabled")
    private fun buildDeckView(): WebView = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        // Lets the incoming deck start on cue without a tap.
        settings.mediaPlaybackRequiresUserGesture = false
        webChromeClient = WebChromeClient()
        setBackgroundColor(0xFF0E0F12.toInt())
        addJavascriptInterface(Bridge(), "Android")
        val html = assets.open("decks.html").bufferedReader().use { it.readText() }
        loadDataWithBaseURL("https://$packageName", html, "text/html", "utf-8", null)
    }

    private fun js(code: String) {
        web?.evaluateJavascript(code, null)
    }

    // ---- Crate: start markers, blocked songs, preview ----------------------

    private val startMarkers by lazy { getSharedPreferences("startMarker", Context.MODE_PRIVATE) }
    private val blockedSongs by lazy { getSharedPreferences("blocked", Context.MODE_PRIVATE) }

    /** A song as the deck page takes it: id, title, length, name prefix, HD upload, start marker. */
    private fun trackJson(t: Track): JSONObject {
        val o = JSONObject().put("id", t.id).put("title", t.title).put("dur", t.durationSec).put("pre", songPrefix(t))
        hd.known(t.id)?.let { (vid, dur) -> o.put("vid", vid); if (dur > 0) o.put("dur", dur) }
        state.markers[t.id]?.let { o.put("start", it.toDouble()) }
        return o
    }

    /** Every song in the saved playlists, once, for the Crate list. */
    private fun crateSongs(): List<CrateSong> =
        lists.flatMap { it.playable }.distinctBy { it.id }.map { t ->
            val (artist, song) = BpmLookup.splitArtistTitle(t)
            val g = genres.cached(t.id)
            val tempo = TempoRules.resolve(measured(t.id), genres.estimate(t.id) ?: 0f, g)
            CrateSong(
                id = t.id,
                vid = hd.known(t.id)?.first ?: t.id,
                song = if (artist.isNotEmpty() && song.isNotEmpty()) song else t.title,
                artist = artist,
                genre = g.orEmpty(),
                bpm = tempo?.let { (if (it.estimated) "~" else "") + Math.round(it.bpm) + " BPM" }.orEmpty(),
            )
        }

    /** Sets (or with null clears) where a song starts; the decks follow at once. */
    private fun setMarker(id: String, sec: Float?) {
        if (sec == null) startMarkers.edit().remove(id).apply()
        else startMarkers.edit().putFloat(id, sec).apply()
        state.markers = if (sec == null) state.markers - id else state.markers + (id to sec)
        js("dj.setStart(${JSONObject.quote(id)}, ${sec ?: -1f})")
    }

    /** Blocks a song from ever playing, or lets it back in. */
    private fun setBlocked(id: String, block: Boolean) {
        if (block) blockedSongs.edit().putBoolean(id, true).apply() else blockedSongs.edit().remove(id).apply()
        state.blocked = if (block) state.blocked + id else state.blocked - id
        val sel = store.selected()
        tracks = lists.filter { it.playlistId in sel }.flatMap { it.playable }.distinctBy { it.id }.filter { it.id !in state.blocked }
        state.setSize = tracks.size
        if (block) js("dj.block(${JSONObject.quote(id)})")
        else tracks.find { it.id == id }?.let { js("dj.unblock(${trackJson(it)})") }
        countGenres()
    }

    private var preview: WebView? = null

    /** The Crate's own player, made the first time it is shown. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun previewView(): WebView = preview ?: WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        webChromeClient = WebChromeClient()
        setBackgroundColor(0xFF000000.toInt())
        addJavascriptInterface(PreviewBridge(), "Preview")
        val html = assets.open("preview.html").bufferedReader().use { it.readText() }
        loadDataWithBaseURL("https://$packageName", html, "text/html", "utf-8", null)
        preview = this
    }

    // The preview page takes a moment to load: a song asked for before then is
    // held and loaded when it reports ready.
    private var pvReady = false
    private var pvPending: String? = null

    private fun pvJs(code: String) {
        if (!pvReady) {
            if (code.startsWith("pv.load")) pvPending = code
            return
        }
        preview?.evaluateJavascript(code, null)
    }

    /** Receives the preview player's position and state. */
    inner class PreviewBridge {
        @JavascriptInterface
        fun onEvent(json: String) {
            main.post {
                val e = JSONObject(json)
                when (e.optString("type")) {
                    "time" -> { state.pvTime = e.optDouble("t"); state.pvDur = e.optDouble("dur") }
                    "state" -> state.pvPlaying = e.optInt("state") == 1
                    "ready" -> {
                        pvReady = true
                        pvPending?.let { preview?.evaluateJavascript(it, null) }
                        pvPending = null
                    }
                }
            }
        }
    }

    // While music plays the screen stays on and the app shows over the lock
    // screen, so the controls work without unlocking and the players stay
    // visible. Stopping hands the screen back to the normal lock screen.
    // The screen locking mid-set stopped and stuttered the music, though the
    // window flag was set on Play; why it got dropped is not known. So it is
    // held three ways (window flag, root view, player view) and re-applied
    // on every position tick while playing and whenever the app returns.
    @Suppress("DEPRECATION")
    private fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.keepScreenOn = on
        web?.keepScreenOn = on
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(on)
        } else {
            if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    /** Runs [then] at once when unlocked; over the lock screen, asks to unlock first. */
    private fun whenUnlocked(then: () -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) { then(); return }
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = then()
        })
    }

    // Leaving the app (another app, Home, Back) stops the set properly, so the
    // button shows Play and Play resumes where it left off. The screen merely
    // turning off is left alone: the app shows over the lock screen.
    override fun onStop() {
        super.onStop()
        val screenOn = getSystemService(PowerManager::class.java)?.isInteractive != false
        pvJs("pv.pause()")
        if (state.playing && screenOn) {
            js("dj.stop()")
            state.playing = false
            state.mixing = false
            keepScreenOn(false)
        }
    }

    override fun onResume() {
        super.onResume()
        if (state.playing) keepScreenOn(true)
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        preview?.destroy()
        preview = null
        super.onDestroy()
    }

    /** Receives events from decks.html. Called on a WebView thread. */
    inner class Bridge {
        @JavascriptInterface
        fun onEvent(json: String) {
            main.post { handle(JSONObject(json)) }
        }
    }

    private fun handle(e: JSONObject) {
        when (e.optString("type")) {
            "ready" -> {
                state.ready = true
                js("dj.setIntroSkip(${if (state.skipIntro) INTRO_SKIP_S else 0})")
                js("dj.setMixStart(${state.mixStart})")
                js("dj.setFade(${state.fadeSec})")
                // Beats saved by tapping along or nudging, per video.
                val saved = JSONObject()
                offsets.all.forEach { (vid, off) -> (off as? Float)?.let { saved.put(vid, it.toDouble()) } }
                js("dj.setOffsets($saved)")
                // Last session's playlist, ready without spending quota.
                if (!queueSent && lists.isNotEmpty()) useSelection(restartScan = false)
                refreshIfStale()
            }
            "skips" -> state.canGoBack = e.optInt("back") > 0
            "newset" -> state.notify("New set: starting with ${e.optString("title")}")
            "tapping" -> state.tapCount = e.optInt("n")
            "tapped" -> {
                state.tapCount = 0
                val id = e.optString("id")
                offsets.edit().putFloat(e.optString("vid"), e.optDouble("off").toFloat()).apply()
                listOf(state.a, state.b).filter { it.id == id }.forEach { it.beatSet = true }
                state.notify("Beat saved for this song (${e.optInt("n")} taps). Mixes into and out of it will line up.")
                val suggest = e.optInt("suggest")
                state.bpmSuggest = if (suggest > 0) id to suggest else null
            }
            "offset" -> {
                val id = e.optString("id")
                offsets.edit().putFloat(e.optString("vid"), e.optDouble("off").toFloat()).apply()
                listOf(state.a, state.b).filter { it.id == id }.forEach { it.beatSet = true }
                state.notify("Beat lined up and saved for this song.")
            }
            "picked" -> {
                state.genrePick = e.optString("genre")
                state.status = if (e.optBoolean("cued")) NEXT_UP + e.optString("title") else ""
            }
            "queue" -> state.queueSize = e.optInt("size")
            "deck" -> {
                val deck = state.deck(e.optString("deck"))
                deck.title = e.optString("title")
                deck.id = e.optString("id")
                val (artist, song) = tracksById[deck.id]?.let { BpmLookup.splitArtistTitle(it) } ?: ("" to "")
                deck.artist = artist
                deck.song = if (artist.isNotEmpty()) song else ""
                deck.bpm = e.optDouble("bpm", 0.0).toFloat()
                deck.est = e.optBoolean("est")
                deck.unsure = e.optBoolean("unsure")
                deck.genre = e.optString("genre")
                deck.runCount = e.optInt("run")
                deck.runOf = e.optInt("of")
                deck.durSec = e.optDouble("dur", 0.0)
                deck.hd = e.optBoolean("hd")
                deck.beatSet = e.optBoolean("beat")
                // "Next up" follows whatever is cued on the idle deck, so after a
                // mix it never names the song now playing. Other messages stay.
                if (state.playing && e.optString("deck") != state.active && deck.title.isNotEmpty() &&
                    (state.status.isEmpty() || state.status.startsWith(NEXT_UP))
                ) state.status = NEXT_UP + deck.title
                // The cued deck (not the one playing): look for an HD upload
                // now, well before it is mixed in.
                if (!deck.hd && (e.optString("deck") != state.active || !state.playing)) tracksById[deck.id]?.let { upgrade(it) }
                // No tempo yet, or only an estimate: try to measure this one now.
                if (deck.bpm <= 0f || deck.est) tracksById[deck.id]?.let { findBpm(it, deck) }
            }
            "playing" -> {
                state.playing = e.optBoolean("playing")
                state.active = e.optString("active")
                state.mixing = false
                if (!state.playing) state.planStyle = ""
                if (!state.playing && state.status.startsWith(NEXT_UP)) state.status = ""
                // At the start of a set the cued deck is filled before playing is
                // reported, so name it here too.
                val idle = state.deck(if (state.active == "A") "B" else "A")
                if (state.playing && idle.title.isNotEmpty() && (state.status.isEmpty() || state.status.startsWith(NEXT_UP))) {
                    state.status = NEXT_UP + idle.title
                }
                keepScreenOn(state.playing)
            }
            "plan" -> {
                state.planStyle = e.optString("style")
                state.planAt = e.optDouble("at")
            }
            "mixing" -> {
                state.mixing = true
                state.planStyle = e.optString("style")
            }
            "mixed" -> {
                state.mixing = false
                state.active = e.optString("active")
                state.planStyle = ""
            }
            "tick" -> {
                state.curSec = e.optDouble("cur")
                state.durSec = e.optDouble("dur")
                if (state.playing && (window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) == 0) {
                    keepScreenOn(true)
                }
            }
            "error" -> {
                val title = e.optString("title").ifEmpty { "a track" }
                state.addError("Skipped “$title” on deck ${e.optString("deck")}: ${e.optString("reason")}")
            }
            "fatal" -> {
                state.status = e.optString("message")
                state.addError(e.optString("message"))
            }
        }
    }

    /**
     * Reads a playlist from YouTube and saves it. One loaded before
     * ([previous]) is updated by delta: only new videos are checked, removed
     * ones drop out.
     */
    private fun loadPlaylist(link: String, previous: SavedPlaylist?) {
        val apiKey = vault.get(KeyVault.YOUTUBE)
        val id = YouTubeApi.playlistIdFrom(link)
        state.errors.clear()
        state.status = ""
        when {
            apiKey.isBlank() -> { state.status = "Enter your YouTube API key first."; return }
            id == null -> { state.status = "That doesn't look like a playlist link (it needs list=...)."; return }
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        state.loading = true
        state.status = "Reading playlist…"
        lifecycleScope.launch {
            try {
                val before = previous ?: lists.find { it.playlistId == id }
                val (updated, checkedNew) = fetchAndSave(apiKey, id!!, link, before)
                useSelection(restartScan = true)
                state.status = "${updated.name.ifEmpty { "Playlist" }}: " + updated.summary() + when {
                    before == null -> ""
                    checkedNew == 0 && before.total == updated.total -> " No changes since last load."
                    else -> " $checkedNew new, ${maxOf(0, before.total + checkedNew - updated.total)} removed."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.status = e.message ?: "Couldn't load the playlist."
            } finally {
                state.loading = false
            }
        }
    }

    private suspend fun fetchAndSave(apiKey: String, id: String, link: String, before: SavedPlaylist?): Pair<SavedPlaylist, Int> {
        val result = withContext(Dispatchers.IO) {
            PlaylistStore.refresh(apiKey, id, link, before) { msg -> main.post { state.status = msg } }
        }
        withContext(Dispatchers.IO) { store.save(result.first) }
        lists = store.loadAll()
        return result
    }

    /**
     * Settings › Update all playlists: re-reads each saved playlist (changes
     * only), then starts the scan, which looks up genres and tempos for new or
     * unfinished songs: Deezer, then Gemini when a Gemini key is saved.
     */
    /**
     * Settings › Re-check all tempos from Deezer: forgets every saved Deezer
     * tempo, genre and album, then the scan looks each song up again.
     */
    private fun recheckDeezer() {
        if (state.loading) return
        state.errors.clear()
        bpm.clear()
        val songs = lists.flatMap { it.playable }.distinctBy { it.id }.size
        state.status = "Re-checking $songs songs on Deezer." + LOOKUP_RUNNING
        ScanWorker.start(this, restart = true)
    }

    private fun updateAll() {
        val apiKey = vault.get(KeyVault.YOUTUBE)
        if (apiKey.isBlank()) { state.status = "Enter your YouTube API key first."; return }
        if (state.loading || lists.isEmpty()) return
        state.errors.clear()
        state.loading = true
        lifecycleScope.launch {
            val todo = lists.toList()
            var added = 0
            var removed = 0
            var failed = 0
            try {
                todo.forEachIndexed { i, p ->
                    state.status = "Updating ${i + 1} of ${todo.size}: ${p.name.ifEmpty { "playlist" }}…"
                    try {
                        val (updated, checkedNew) = fetchAndSave(apiKey, p.playlistId, p.link, p)
                        added += checkedNew
                        removed += maxOf(0, p.total + checkedNew - updated.total)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed++
                        state.addError("${p.name.ifEmpty { "A playlist" }}: ${e.message ?: "couldn't be read"}")
                    }
                }
                useSelection(restartScan = true)
                val lookup = if (vault.get(KeyVault.GEMINI).isBlank()) " No Gemini key: genres and tempos from Deezer only."
                else LOOKUP_RUNNING
                state.status = "${todo.size - failed} of ${todo.size} playlists updated: $added new songs, $removed removed." + lookup
            } finally {
                state.loading = false
            }
        }
    }

    /**
     * YouTube's developer policies require stored API data to be refreshed or
     * deleted after 30 days. With auto-refresh on (the default), playlists
     * 25+ days old are re-read by delta, one after another; it costs little quota.
     */
    private fun refreshIfStale() {
        if (!state.autoRefresh || state.loading) return
        val key = vault.get(KeyVault.YOUTUBE)
        val now = System.currentTimeMillis()
        val stale = lists.filter { (it.savedAt == 0L || now - it.savedAt > STALE_MS) && it.link.isNotBlank() }
        if (key.isBlank() || stale.isEmpty()) return
        lifecycleScope.launch {
            for (p in stale) runCatching { fetchAndSave(key, p.playlistId, p.link, p) }
            useSelection(restartScan = false)
        }
    }

    /** Settings › Delete all my data: keys, playlists, genres, tempos, choices. */
    private fun deleteAll() {
        js("dj.stop(); dj.setQueue([])")
        WorkManager.getInstance(this).cancelUniqueWork(ScanWorker.NAME)
        vault.clear()
        store.deleteAll()
        bpm.clear()
        genres.clear()
        hd.clear()
        offsets.edit().clear().apply()
        manualBpm.edit().clear().apply()
        startMarkers.edit().clear().apply()
        blockedSongs.edit().clear().apply()
        state.markers = emptyMap()
        state.blocked = emptySet()
        getSharedPreferences("dj", Context.MODE_PRIVATE).edit().clear().apply()
        lists = emptyList()
        tracks = emptyList()
        tracksById.clear()
        queueSent = false
        state.hasSaved = false
        state.playlists = emptyList()
        state.setSize = 0
        state.genres = emptyList()
        state.genrePick = ""
        state.mood = ""
        state.scan = ""
        state.errors.clear()
        state.status = "All data deleted."
        state.autoRefresh = true
        state.skipIntro = true
        state.resetCount++
        state.showConsent = true
    }

    private fun togglePlaylist(id: String) {
        val sel = store.selected()
        val next = if (id in sel) sel - id else sel + id
        if (next.isEmpty()) { state.status = "Keep at least one playlist in the set."; return }
        store.setSelected(next)
        useSelection(restartScan = false)
    }

    private fun showPlaylists() {
        val sel = store.selected()
        state.playlists = lists.map { PlaylistInfo(it.playlistId, it.name.ifEmpty { it.playlistId }, it.playable.size, it.playlistId in sel) }
        state.hasSaved = lists.isNotEmpty()
    }

    /**
     * Hands the ticked playlists, combined (a song in two counts once), to the
     * decks, and starts (or resumes) the background scan. While playing, the
     * queue is swapped without touching the song that is on.
     */
    private fun useSelection(restartScan: Boolean) {
        val sel = store.selected()
        tracks = lists.filter { it.playlistId in sel }.flatMap { it.playable }.distinctBy { it.id }.filter { it.id !in state.blocked }
        tracksById.clear()
        lists.flatMap { it.playable }.forEach { tracksById[it.id] = it }
        val arr = JSONArray()
        tracks.forEach { t -> arr.put(trackJson(t)) }
        js(if (state.playing) "dj.updateQueue($arr)" else "dj.setQueue($arr)")
        queueSent = true
        state.setSize = tracks.size
        showPlaylists()
        pushInfo(tracks.map { it.id })
        countGenres()
        if (lists.isNotEmpty()) ScanWorker.start(this, restartScan)
    }

    /** Follows the background scan: progress text, and new results to the decks. */
    private fun watchScan() {
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData(ScanWorker.NAME).observe(this) { infos ->
            val info = infos?.firstOrNull() ?: return@observe
            when (info.state) {
                WorkInfo.State.RUNNING -> {
                    state.scanning = true
                    info.progress.getString(ScanWorker.KEY_TEXT)?.let { state.scan = it }
                    // Hand new results over every few seconds, not on every tick.
                    val now = SystemClock.elapsedRealtime()
                    if (queueSent && now - lastPush > 4000) {
                        lastPush = now
                        pushInfo(tracks.map { it.id })
                        countGenres()
                    }
                }
                WorkInfo.State.SUCCEEDED -> {
                    if (queueSent) {
                        pushInfo(tracks.map { it.id })
                        countGenres()
                    }
                    info.outputData.getString(ScanWorker.KEY_ERROR)?.let { state.addError(it) }
                    if (tracks.isNotEmpty()) state.scan = scanSummary()
                    state.scanning = false
                    finishUpdateStatus(LOOKUP_DONE)
                }
                WorkInfo.State.ENQUEUED -> {
                    state.scanning = false
                    if (tracks.isNotEmpty()) {
                        val retry = info.runAttemptCount > 0
                        state.scan = if (retry) "${scanSummary()} · Gemini busy, the scan will retry shortly"
                        else "Scan waiting for a connection…"
                        if (retry) finishUpdateStatus(LOOKUP_BUSY)
                    }
                }
                else -> { state.scanning = false }
            }
        }
    }

    // The Update all summary ends with where the lookup stands; follow the scan.
    private fun finishUpdateStatus(ending: String) {
        val s = state.status
        listOf(LOOKUP_RUNNING, LOOKUP_BUSY).firstOrNull { s.endsWith(it) }?.let { state.status = s.removeSuffix(it) + ending }
    }

    // Beat offsets per video (seconds), and tempos set by tapping along.
    private val offsets by lazy { getSharedPreferences("beatOffset", Context.MODE_PRIVATE) }
    private val manualBpm by lazy { getSharedPreferences("bpmManual", Context.MODE_PRIVATE) }

    /** A tapped tempo the user chose, else Deezer's measurement; 0 if neither. */
    private fun measured(id: String): Float =
        manualBpm.getFloat(id, 0f).takeIf { it > 0f } ?: bpm.cached(id) ?: 0f

    /** The tempo suggestion from tapping along: use it, or not. */
    private fun answerTappedBpm(use: Boolean) {
        val (id, b) = state.bpmSuggest ?: return
        state.bpmSuggest = null
        if (!use) return
        manualBpm.edit().putFloat(id, b.toFloat()).apply()
        pushInfo(listOf(id))
        listOf(state.a, state.b).filter { it.id == id }.forEach { it.bpm = b.toFloat(); it.est = false; it.unsure = false }
        countGenres()
        state.notify("Tempo set to $b BPM for this song.")
    }

    private fun scanSummary(): String {
        val measured = tracks.count { (bpm.cached(it.id) ?: 0f) > 0f }
        val withTempo = tracks.count { (bpm.cached(it.id) ?: 0f) > 0f || (genres.estimate(it.id) ?: 0f) > 0f }
        val withGenre = tracks.count { genres.cached(it.id) != null }
        return "Genres $withGenre · tempo $withTempo ($measured measured) of ${tracks.size}"
    }

    /** Songs per genre in the set, and how many of them fit the current mood. */
    private fun countGenres() {
        val lo = state.moodLo
        val hi = state.moodHi
        val total = HashMap<String, Int>()
        val fit = HashMap<String, Int>()
        for (t in tracks) {
            val g = genres.cached(t.id) ?: continue
            total[g] = (total[g] ?: 0) + 1
            if (lo > 0) {
                val tempo = TempoRules.resolve(measured(t.id), genres.estimate(t.id) ?: 0f, g)
                if (tempo != null && !tempo.unsure && tempo.bpm >= lo && tempo.bpm <= hi) fit[g] = (fit[g] ?: 0) + 1
            }
        }
        state.genres = total.entries.sortedByDescending { it.value }.map { Triple(it.key, it.value, fit[it.key] ?: 0) }
    }

    private fun setMood(label: String, lo: Int, hi: Int) {
        state.mood = label
        state.moodLo = lo
        state.moodHi = hi
        js("dj.setMood($lo, $hi)")
        countGenres()
    }

    /**
     * Hands genre and one settled BPM per id to the deck page: Deezer's
     * measurement and Gemini's estimate, cross-checked by [TempoRules].
     */
    private fun pushInfo(ids: List<String>) {
        val arr = JSONArray()
        for (id in ids) {
            val g = genres.cached(id)
            val t = TempoRules.resolve(measured(id), genres.estimate(id) ?: 0f, g)
            if (t == null && g == null) continue
            arr.put(
                JSONObject().put("id", id).put("genre", g.orEmpty())
                    .put("bpm", (t?.bpm ?: 0f).toDouble()).put("est", t?.estimated ?: false).put("unsure", t?.unsure ?: false),
            )
        }
        if (arr.length() > 0) js("dj.setInfo($arr)")
    }

    private val upgrading = HashSet<String>()

    /** Swaps an SD song's upload for an HD one, if one is found within today's cap. */
    private fun upgrade(track: Track) {
        val key = vault.get(KeyVault.YOUTUBE)
        if (key.isBlank() || !upgrading.add(track.id)) return
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { hd.find(key, track) }
            upgrading.remove(track.id)
            state.hdUsed = hd.usedToday()
            if (found != null) js("dj.swap('${track.id}', '${found.first}', ${found.second})")
        }
    }

    // Measures the cued or playing track straight away, ahead of the scan.
    private fun findBpm(track: Track, deck: DeckInfo) {
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { bpm.lookup(track) }
            if (found > 0f) {
                // Through the same cross-check as everything else.
                pushInfo(listOf(track.id))
                val t = TempoRules.resolve(found, genres.estimate(track.id) ?: 0f, genres.cached(track.id))
                if (t != null && deck.id == track.id) { deck.bpm = t.bpm; deck.est = t.estimated; deck.unsure = t.unsure }
            }
        }
    }
}

private const val NEXT_UP = "Next up: "
private const val INTRO_SKIP_S = 5
private const val LOOKUP_RUNNING = " Finding genres and tempos…"
private const val LOOKUP_BUSY = " Gemini busy; it will retry by itself."
private const val LOOKUP_DONE = " Genres and tempos up to date."

/**
 * The first 10 letters of the song name (artist left out; no spaces, accents
 * or case), or all of it if shorter. Two songs that share it are treated as
 * the same song for the decks: never both loaded at once.
 */
private fun songPrefix(t: Track): String {
    val name = BpmLookup.splitArtistTitle(t).second.substringBefore(" | ").replace(VERSION_TAG, "")
    return java.text.Normalizer.normalize(name.lowercase(), java.text.Normalizer.Form.NFD)
        .filter { it.isLetter() }
        .take(10)
}

// Version tags that don't make a different song, in brackets or after " - ".
private val VERSION_TAG = Regex(
    """\s*(?:[(\[][^)\]]*\b(?:explicit|clean|radio edit)\b[^)\]]*[)\]]|-\s*(?:explicit|clean|radio edit)\b.*$)""",
    RegexOption.IGNORE_CASE,
)

package com.bjames.djplatine

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

// Stacked players: the view gets 412 dp after the top gap, so each deck is
// 202 dp (decks.html: 50vh less half the 8 px gap), over YouTube's 200 minimum.
private val PLAYERS_HEIGHT = 420.dp

const val PRIVACY_URL = "https://bjames1-web.github.io/dj-platine/privacy.html"
const val TERMS_URL = "https://bjames1-web.github.io/dj-platine/terms.html"
const val YOUTUBE_TERMS_URL = "https://www.youtube.com/t/terms"
const val GOOGLE_PRIVACY_URL = "https://policies.google.com/privacy"

// "Midnight" palette. Amber is the accent (now coral); the names stay so the
// help and consent screens pick the palette up too.
val Ground = Color(0xFF0E0F12)
val Panel = Color(0xFF17191E)
val Edge = Color(0xFF2A2D35)
val Cream = Color(0xFFF4F4F5)
val Muted = Color(0xFFA1A4AD)
val Amber = Color(0xFFFF7A59)
private val Raised = Color(0xFF1E2026)
private val Line = Color(0xFF23262D)
private val Soft = Color(0xFFC9CBD2)
private val AccentSoft = Color(0xFFFF9B80)
private val AccentDim = Color(0xFF2A1C18)
private val Warn = Color(0xFFFF8A80)

/** A song as the Crate lists it. vid: the video the set would play (an HD upload if found). */
data class CrateSong(val id: String, val vid: String, val song: String, val artist: String, val genre: String, val bpm: String)

/** What the Crate screen needs from the app. */
class CrateActions(
    val songs: () -> List<CrateSong>,
    val setMarker: (String, Float?) -> Unit,
    val setBlocked: (String, Boolean) -> Unit,
    val previewView: () -> WebView,
    val preview: (String) -> Unit,
)

@Composable
fun DjScreen(
    state: DjState,
    deckView: WebView,
    initialKey: () -> String,
    initialGeminiKey: () -> String,
    onSaveKeys: (String, String) -> Unit,
    onAddPlaylist: (String) -> Unit,
    onReloadPlaylist: (String) -> Unit,
    onRemovePlaylist: (String) -> Unit,
    onUpdateAll: () -> Unit,
    onRecheck: () -> Unit,
    onTappedBpm: (Boolean) -> Unit,
    crate: CrateActions,
    onTogglePlaylist: (String) -> Unit,
    onMood: (String, Int, Int) -> Unit,
    onConsent: () -> Unit,
    onAutoRefresh: (Boolean) -> Unit,
    onDeleteAll: () -> Unit,
    onMixStart: (Int) -> Unit,
    onFade: (Int) -> Unit,
    onHdCap: (Int) -> Unit,
    onSkipIntro: (Boolean) -> Unit,
    js: (String) -> Unit,
    whenUnlocked: (() -> Unit) -> Unit,
) {
    var auto by remember { mutableStateOf(true) }
    val onAuto = { auto = !auto; js("dj.setAuto($auto)") }
    var showSet by remember { mutableStateOf(false) }
    val openSettings = { whenUnlocked { state.showSettings = true } }

    // Errors show as a short message that fades, not as lines on the screen.
    val snackbar = remember { SnackbarHostState() }
    val latestError = state.errors.firstOrNull()
    LaunchedEffect(latestError, state.errors.size) {
        if (latestError != null) {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(latestError)
        }
    }
    LaunchedEffect(state.noticeCount) {
        if (state.noticeCount > 0) {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(state.notice)
        }
    }

    // The players need about 420 dp stacked: two of them, each over YouTube's
    // 200x200 minimum and always visible. Unfolded or wide, they sit side by
    // side under the controls (decks.html switches its layout by shape).
    BoxWithConstraints(Modifier.fillMaxSize().background(Ground).systemBarsPadding()) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight * 0.8f
        // Side by side, each player stays over 200 dp tall.
        val widePlayers = (maxHeight * 0.42f).coerceIn(210.dp, 320.dp)
        // Folding or unfolding moves the one player view between layouts: let
        // go of the old parent first, or adding it to the new one throws.
        val players: @Composable (Modifier) -> Unit = { mod ->
            AndroidView(
                factory = { (deckView.parent as? ViewGroup)?.removeView(deckView); deckView },
                modifier = mod.clip(RoundedCornerShape(14.dp)),
            )
        }
        if (wide) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Header(state, big = true, onSet = { showSet = true }, onHelp = { state.showHelp = true }, onSettings = openSettings)
                if (state.playlists.isEmpty()) {
                    EmptyState(openSettings)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                        NowPlaying(state, auto, big = true, js = js, onTappedBpm = onTappedBpm, onMark = crate.setMarker, modifier = Modifier.weight(1.3f))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            NextUp(state, big = true, js = js, modifier = Modifier.fillMaxWidth())
                            Transport(state, auto, onAuto, js, Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                players(Modifier.fillMaxWidth().height(widePlayers))
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                Column(
                    Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Header(state, big = false, onSet = { showSet = true }, onHelp = { state.showHelp = true }, onSettings = openSettings)
                    if (state.playlists.isEmpty()) {
                        EmptyState(openSettings)
                    } else {
                        NowPlaying(state, auto, big = false, js = js, onTappedBpm = onTappedBpm, onMark = crate.setMarker, modifier = Modifier.fillMaxWidth())
                        NextUp(state, big = false, js = js, modifier = Modifier.fillMaxWidth())
                        Transport(state, auto, onAuto, js, Modifier.fillMaxWidth())
                    }
                }
                players(Modifier.fillMaxWidth().height(PLAYERS_HEIGHT).padding(top = 8.dp))
            }
        }

        // Over the controls, never over the players.
        SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).padding(top = 60.dp, start = 16.dp, end = 16.dp)) { data ->
            Snackbar(data, containerColor = Raised, contentColor = Cream, shape = RoundedCornerShape(14.dp))
        }

        if (showSet) {
            BackHandler { showSet = false }
            SetPanel(state, js, onTogglePlaylist, onMood, onClose = { showSet = false }, onCrate = { showSet = false; state.showCrate = true })
        }
        if (state.showCrate) {
            BackHandler { crate.preview("pv.pause()"); state.showCrate = false }
            Crate(state, crate, js, onClose = { crate.preview("pv.pause()"); state.showCrate = false })
        }
        if (state.showSettings) {
            BackHandler { state.showSettings = false }
            androidx.compose.runtime.key(state.resetCount) {
                Settings(
                    state, initialKey(), initialGeminiKey(), onSaveKeys, onAddPlaylist, onReloadPlaylist,
                    onRemovePlaylist, onUpdateAll, onRecheck, onSkipIntro, onAutoRefresh, onDeleteAll, onMixStart, onFade, onHdCap,
                )
            }
        }
        if (state.showHelp) {
            BackHandler { state.showHelp = false }
            HelpScreen(onClose = { state.showHelp = false })
        }
        // Over everything until accepted: YouTube's policies require users to
        // accept the privacy policy before using the app.
        if (state.showConsent) ConsentScreen(onAccept = onConsent)
    }
}

// ---- Main screen -------------------------------------------------------------

/** Title, the Set button (genre and mood at a glance), help and settings. */
@Composable
private fun Header(state: DjState, big: Boolean, onSet: () -> Unit, onHelp: () -> Unit, onSettings: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp),
    ) {
        Text("DJ Platine", color = Cream, fontSize = if (big) 24.sp else 22.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp, maxLines = 1, modifier = Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .widthIn(max = 190.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Panel)
                .border(1.dp, Edge, RoundedCornerShape(20.dp))
                .clickable(role = Role.Button, onClickLabel = "Choose genre, mood and playlists") { onSet() }
                .padding(horizontal = 14.dp),
        ) {
            Canvas(Modifier.size(14.dp)) { drawFilter(Amber) }
            Text("${genreLabel(state)} · ${state.mood.ifEmpty { "Any" }}", color = Cream, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleButton("How it works", onHelp) { Text("?", color = Soft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        CircleButton("Settings", onSettings) { Canvas(Modifier.size(18.dp)) { drawSliders(Soft) } }
    }
}

private fun genreLabel(state: DjState): String {
    val live = state.deck(state.active.ifEmpty { "A" })
    return when {
        state.genrePick == "*" -> "All genres"
        state.playing && live.genre.isNotEmpty() && live.runOf > 0 -> live.genre
        state.genrePick.isNotEmpty() -> state.genrePick
        else -> "Auto"
    }
}

/** No playlist yet: point to Settings. */
@Composable
private fun EmptyState(onSettings: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp),
    ) {
        Text("Add a playlist to start", color = Cream, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text("Paste a YouTube or YouTube Music playlist link and your YouTube API key in Settings. The setup guide is there too.",
            color = Muted, fontSize = 14.sp)
        PillButton("Open Settings", filled = true, onClick = onSettings)
    }
}

private fun bpmText(d: DeckInfo): String =
    if (d.bpm > 0f) (if (d.est) "~" else "") + Math.round(d.bpm) + (if (d.unsure) "?" else "") + " BPM" else ""

/** The song name: the title without the artist and video tags, when it splits. */
private fun songOf(d: DeckInfo): String = d.song.ifEmpty { d.title }

@Composable
private fun NowPlaying(
    state: DjState, auto: Boolean, big: Boolean, js: (String) -> Unit, onTappedBpm: (Boolean) -> Unit,
    onMark: (String, Float?) -> Unit, modifier: Modifier,
) {
    val name = state.active.ifEmpty { "A" }
    val d = state.deck(name)
    val on = state.playing
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.clip(RoundedCornerShape(20.dp)).background(Panel).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Label(
                when {
                    on -> "NOW PLAYING · DECK $name"
                    d.title.isNotEmpty() -> "STOPPED · DECK $name"
                    else -> "READY"
                },
                Modifier.weight(1f),
            )
            if (d.hd) Tag("HD", Line, Soft)
            if (d.bpm > 0f) Tag(bpmText(d), AccentDim, AccentSoft)
        }
        Column {
            Text(
                songOf(d).ifEmpty { "Press play to start the set" }, color = Cream,
                fontSize = if (big) 28.sp else 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = if (big) 32.sp else 28.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (d.artist.isNotEmpty()) {
                Text(d.artist, color = Muted, fontSize = if (big) 15.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
        // The player's own length, else the one from the playlist.
        val dur = if (on && state.durSec > 0) state.durSec else d.durSec
        val progress = if (on && dur > 0) (state.curSec / dur).toFloat().coerceIn(0f, 1f) else 0f
        val mark = if (auto && on && dur > 0 && state.planAt > 0) (state.planAt / dur).toFloat().coerceIn(0f, 1f) else -1f
        Canvas(Modifier.fillMaxWidth().height(14.dp).semantics { contentDescription = "${Math.round(progress * 100)} percent played" }) {
            val y = size.height / 2
            val h = 6.dp.toPx()
            val r = CornerRadius(h / 2)
            drawRoundRect(Edge, Offset(0f, y - h / 2), Size(size.width, h), r)
            if (progress > 0f) drawRoundRect(Amber, Offset(0f, y - h / 2), Size(size.width * progress, h), r)
            // Where the next blend starts.
            if (mark >= 0f) drawLine(Cream, Offset(size.width * mark, 0f), Offset(size.width * mark, size.height), 2.dp.toPx(), StrokeCap.Round)
        }
        val due = state.planAt - state.curSec
        Row {
            Text(if (on) clock(state.curSec) else if (dur > 0) clock(dur) else "", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(
                when {
                    state.mixing -> "${state.planStyle.ifEmpty { "Mixing" }}…"
                    on && !auto -> "Auto-mix off"
                    on && state.planStyle.isNotEmpty() && due > 0 -> "${state.planStyle} in ${clock(due)}"
                    else -> ""
                },
                color = Cream, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(2.2f),
            )
            Text(if (on && dur > 0) "−${clock(maxOf(0.0, dur - state.curSec))}" else "", color = Muted, fontSize = 12.sp,
                textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        if (on && d.genre.isNotEmpty() && d.runOf > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${d.genre} · song ${d.runCount} of ${d.runOf}", color = Soft, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in 1..d.runOf) {
                        Box(Modifier.width(18.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= d.runCount) Amber else Edge))
                    }
                }
            }
        }
        // Beat alignment: tap along while a song plays; nudge during a mix.
        if (on && state.mixing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Beats off? Nudge the new song", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                RepeatPill("◀ Earlier") { js("dj.nudge(-1)") }
                RepeatPill("Later ▶") { js("dj.nudge(1)") }
            }
        } else if (on) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val start = state.markers[d.id]
                Text(
                    listOfNotNull(
                        start?.let { "Starts at ${clock(it.toDouble())}" },
                        if (d.beatSet) "beat saved" else "tap along to line up mixes",
                    ).joinToString(" · ").replaceFirstChar { it.uppercase() },
                    color = Muted, fontSize = 12.sp, maxLines = 2, modifier = Modifier.weight(1f),
                )
                // Where the music really starts, after any talking: mixes into this song start here.
                PillButton("Mark start", filled = false, height = 36.dp, onClick = { onMark(d.id, state.curSec.toFloat()) })
                PillButton(
                    if (state.tapCount > 0) "Tap ${state.tapCount}/8" else "Tap beat", filled = state.tapCount > 0, height = 36.dp,
                    onClick = { js("dj.tap()") },
                )
            }
        }
        state.bpmSuggest?.takeIf { it.first == d.id }?.let { (_, b) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You tapped about $b BPM. Use it for this song?", color = Cream, fontSize = 12.sp, modifier = Modifier.weight(1f))
                PillButton("Use", filled = true, height = 36.dp, onClick = { onTappedBpm(true) })
                PillButton("No", filled = false, height = 36.dp, onClick = { onTappedBpm(false) })
            }
        }
    }
}

@Composable
private fun NextUp(state: DjState, big: Boolean, js: (String) -> Unit, modifier: Modifier) {
    val name = if (state.active == "B") "A" else "B"
    val d = state.deck(name)
    // Choosing the next song: while playing and not mid-mix.
    val canChoose = state.playing && !state.mixing && d.title.isNotEmpty()
    val canBack = canChoose && state.canGoBack
    val swipeAt = with(LocalDensity.current) { 56.dp.toPx() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            // Swipe left for a different song, right to go back.
            .pointerInput(canChoose, canBack) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = {
                        if (dx < -swipeAt && canChoose) js("dj.skip()")
                        else if (dx > swipeAt && canBack) js("dj.back()")
                    },
                ) { _, amount -> dx += amount }
            }
            .padding(start = 14.dp, end = 8.dp, top = if (big) 12.dp else 8.dp, bottom = if (big) 12.dp else 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Label("NEXT · DECK $name")
            Text(
                when {
                    d.title.isEmpty() -> "Cued when the set starts"
                    d.artist.isNotEmpty() -> "${songOf(d)} — ${d.artist}"
                    else -> songOf(d)
                },
                color = Cream, fontSize = if (big) 16.sp else 14.sp, fontWeight = FontWeight.Medium,
                maxLines = if (big) 2 else 1, overflow = TextOverflow.Ellipsis,
            )
            val details = listOf(d.genre, bpmText(d)).filter { it.isNotEmpty() }.joinToString(" · ")
            if (details.isNotEmpty()) Text(details, color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        StepButton("Back to the song before", "‹", canBack) { js("dj.back()") }
        StepButton("A different next song", "›", canChoose) { js("dj.skip()") }
    }
}

@Composable
private fun StepButton(label: String, glyph: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .clip(CircleShape)
            .background(Panel)
            .border(1.dp, Edge, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label) { onClick() }
            .semantics { contentDescription = label },
    ) { Text(glyph, color = Cream, fontSize = 22.sp, fontWeight = FontWeight.SemiBold) }
}

/** Auto · Play/Stop · Mix now. */
@Composable
private fun Transport(state: DjState, auto: Boolean, onAuto: () -> Unit, js: (String) -> Unit, modifier: Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        PillButton(if (auto) "Auto on" else "Auto off", filled = false, width = 108.dp, onClick = onAuto,
            border = if (auto) Soft else Edge, color = if (auto) Cream else Muted)
        val playing = state.playing
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Amber)
                .clickable(role = Role.Button, onClickLabel = if (playing) "Stop" else "Play") { js(if (playing) "dj.stop()" else "dj.play()") }
                .semantics { contentDescription = if (playing) "Stop" else "Play" },
        ) {
            Canvas(Modifier.size(22.dp)) { if (playing) drawStop(Ground) else drawPlay(Ground) }
        }
        PillButton("Mix now", filled = false, width = 108.dp, enabled = state.playing && !state.mixing,
            border = Amber, color = AccentSoft, onClick = { js("dj.mix()") })
    }
}

// ---- Set panel ---------------------------------------------------------------

/** Moods are tempo ranges: rules of thumb, tuned by ear. */
private data class Mood(val label: String, val lo: Int, val hi: Int)

private val MOODS = listOf(
    Mood("Any", 0, 0),
    Mood("Romantic", 60, 95),
    Mood("Chill", 70, 100),
    Mood("Focus", 80, 110),
    Mood("Happy", 100, 125),
    Mood("Party", 118, 135),
    Mood("Energetic", 128, 160),
)

/**
 * Slides up from the Set button: playlists, mood, genre and New set. A pick
 * applies straight away (the cued song changes to match); New set starts over.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetPanel(
    state: DjState,
    js: (String) -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onMood: (String, Int, Int) -> Unit,
    onClose: () -> Unit,
    onCrate: () -> Unit,
) {
    var allLists by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Panel)
                // Taps inside the panel stay inside it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Edge))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your set", color = Cream, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                PillButton("Crate", filled = false, height = 40.dp, border = Amber, color = AccentSoft, onClick = onCrate)
                Spacer(Modifier.width(8.dp))
                CircleButton("Close", onClose) { Text("×", color = Soft, fontSize = 18.sp) }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Label("PLAYLISTS", Modifier.weight(1f))
                    Label("${state.playlists.count { it.selected }} of ${state.playlists.size}")
                }
                val shown = if (allLists) state.playlists else state.playlists.take(4)
                shown.forEach { p ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Raised)
                            .clickable(role = Role.Checkbox) { onTogglePlaylist(p.id) }
                            .padding(end = 12.dp),
                    ) {
                        Checkbox(
                            checked = p.selected, onCheckedChange = { onTogglePlaylist(p.id) },
                            colors = CheckboxDefaults.colors(checkedColor = Amber, checkmarkColor = Ground, uncheckedColor = Muted),
                        )
                        Text(p.name, color = Cream, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${p.songs}", color = Muted, fontSize = 12.sp)
                    }
                }
                if (state.playlists.size > 4) {
                    Text(
                        if (allLists) "Show fewer" else "Show all ${state.playlists.size} playlists",
                        color = AccentSoft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { allLists = !allLists }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("MOOD")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MOODS.forEach { m ->
                        val picked = if (m.lo == 0) state.mood.isEmpty() else state.mood == m.label
                        ChoiceChip(if (m.lo > 0) "${m.label} ${m.lo}–${m.hi}" else m.label, picked) {
                            onMood(if (m.lo > 0) m.label else "", m.lo, m.hi)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("GENRE")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Auto (rotate)", state.genrePick.isEmpty()) { js("dj.pickGenre('')") }
                    ChoiceChip("All genres", state.genrePick == "*") { js("dj.pickGenre('*')") }
                    // With a mood on, how many of each genre fit it.
                    state.genres.forEach { (g, n, fit) ->
                        ChoiceChip(g, state.genrePick == g, count = if (state.moodLo > 0) "$fit" else "$n") {
                            js("dj.pickGenre(${JSONObject.quote(g)})")
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Done", filled = false, height = 52.dp, modifier = Modifier.weight(1f), onClick = onClose)
                PillButton("Start new set", filled = true, height = 52.dp, modifier = Modifier.weight(1f),
                    enabled = state.queueSize > 0, onClick = { js("dj.newSet()"); onClose() })
            }
        }
    }
}

// ---- Crate -------------------------------------------------------------------

/**
 * Every song in your playlists: search, set where a song starts (past any
 * talking), preview it while the set is stopped, and block or unblock it.
 */
@Composable
private fun Crate(state: DjState, crate: CrateActions, js: (String) -> Unit, onClose: () -> Unit) {
    val all = remember { crate.songs() }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(0) }   // 0 all, 1 with a start marker, 2 blocked
    var open by remember { mutableStateOf<CrateSong?>(null) }
    val shown = remember(all, query, filter, state.markers, state.blocked) {
        val q = query.trim().lowercase()
        all.filter { s ->
            (q.isEmpty() || s.song.lowercase().contains(q) || s.artist.lowercase().contains(q)) &&
                when (filter) {
                    1 -> s.id in state.markers
                    2 -> s.id in state.blocked
                    else -> true
                }
        }
    }
    Column(Modifier.fillMaxSize().background(Ground).padding(horizontal = 16.dp)) {
        val song = open
        if (song == null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Crate", color = Cream, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                PillButton("Done", filled = true, height = 40.dp, onClick = onClose)
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Search songs or artists") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                ChoiceChip("All", filter == 0, count = "${all.size}") { filter = 0 }
                ChoiceChip("Start marker", filter == 1, count = "${all.count { it.id in state.markers }}") { filter = 1 }
                ChoiceChip("Blocked", filter == 2, count = "${all.count { it.id in state.blocked }}") { filter = 2 }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(shown, key = { it.id }) { s -> CrateRow(s, state) { open = s } }
            }
        } else {
            BackHandler { crate.preview("pv.pause()"); open = null }
            androidx.compose.runtime.key(song.id) {
                CrateDetail(song, state, crate, js, onBack = { crate.preview("pv.pause()"); open = null })
            }
        }
    }
}

@Composable
private fun CrateRow(s: CrateSong, state: DjState, onOpen: () -> Unit) {
    val start = state.markers[s.id]
    val blocked = s.id in state.blocked
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open ${s.song}") { onOpen() }.padding(vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.song, color = if (blocked) Muted else Cream, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(s.artist, s.genre, s.bpm).filter { it.isNotEmpty() }.joinToString(" · "), color = Muted, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (start != null) Tag("Starts ${clock(start.toDouble())}", AccentDim, AccentSoft)
        if (blocked) Tag("Blocked", Line, Warn)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
}

/** "0:32", "1:05" or "32" as seconds; null if it isn't a time. */
private fun parseClock(text: String): Float? {
    val t = text.trim()
    val parts = t.split(":")
    return when {
        t.isEmpty() -> null
        parts.size == 1 -> parts[0].toFloatOrNull()?.takeIf { it >= 0f }
        parts.size == 2 -> {
            val m = parts[0].toIntOrNull()
            val sec = parts[1].toFloatOrNull()
            if (m == null || sec == null || m < 0 || sec < 0f || sec >= 60f) null else m * 60f + sec
        }
        else -> null
    }
}

@Composable
private fun CrateDetail(s: CrateSong, state: DjState, crate: CrateActions, js: (String) -> Unit, onBack: () -> Unit) {
    val start = state.markers[s.id]
    val blocked = s.id in state.blocked
    // The preview player gets the song (from its start marker) whenever the set is stopped.
    LaunchedEffect(s.id, state.playing) {
        if (!state.playing) crate.preview("pv.load(${JSONObject.quote(s.vid)}, ${state.markers[s.id] ?: 0f})")
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(56.dp)) {
            CircleButton("Back to the crate", onBack) { Text("‹", color = Cream, fontSize = 22.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.width(10.dp))
            Text("Crate", color = Muted, fontSize = 15.sp)
        }
        Column {
            Text(s.song, color = Cream, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            if (s.artist.isNotEmpty()) Text(s.artist, color = Muted, fontSize = 14.sp)
            val details = listOf(s.genre, s.bpm).filter { it.isNotEmpty() }.joinToString(" · ")
            if (details.isNotEmpty()) Text(details, color = Soft, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }

        if (state.playing) {
            Card {
                Text("Preview plays while the set is stopped, so the two don't play over each other.", color = Cream, fontSize = 13.sp)
                PillButton("Stop the set", filled = false, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), onClick = { js("dj.stop()") })
            }
        } else {
            // The Crate's own YouTube player: always visible while it plays, as YouTube requires.
            AndroidView(
                factory = { crate.previewView().also { v -> (v.parent as? ViewGroup)?.removeView(v) } },
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(14.dp)),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("−5 s", filled = false, height = 40.dp, onClick = { crate.preview("pv.seekBy(-5)") })
                PillButton(if (state.pvPlaying) "Pause" else "Play", filled = true, height = 40.dp,
                    onClick = { crate.preview(if (state.pvPlaying) "pv.pause()" else "pv.play()") })
                PillButton("+5 s", filled = false, height = 40.dp, onClick = { crate.preview("pv.seekBy(5)") })
                Spacer(Modifier.weight(1f))
                Text("${clock(state.pvTime)} / ${clock(state.pvDur)}", color = Soft, fontSize = 13.sp)
            }
            PillButton("Set start here (${clock(state.pvTime)})", filled = true, modifier = Modifier.fillMaxWidth(),
                onClick = { crate.setMarker(s.id, state.pvTime.toFloat()) })
        }

        Card {
            Text(if (start != null) "Starts at ${clock(start.toDouble())}" else "Starts at the beginning",
                color = Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Mixes into this song start here, past any talking or prelude. The first song of a set starts here too.",
                color = Muted, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                RepeatPill("− 1 s") { crate.setMarker(s.id, maxOf(0f, (state.markers[s.id] ?: 0f) - 1f)) }
                RepeatPill("+ 1 s") { crate.setMarker(s.id, (state.markers[s.id] ?: 0f) + 1f) }
                if (start != null) PillButton("Clear", filled = false, height = 36.dp, onClick = { crate.setMarker(s.id, null) })
            }
            var typed by remember { mutableStateOf("") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedTextField(
                    value = typed, onValueChange = { typed = it },
                    label = { Text("Or type a time, e.g. 0:32") },
                    singleLine = true, modifier = Modifier.weight(1f),
                )
                PillButton("Set", filled = false, enabled = parseClock(typed) != null,
                    onClick = { parseClock(typed)?.let { crate.setMarker(s.id, it) }; typed = "" })
            }
        }

        Card {
            Text(if (blocked) "Blocked" else "Not blocked", color = Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (blocked) "This song never plays, from any playlist."
                else "Block it and it never plays again, from any playlist. If it's cued right now, another song takes its place.",
                color = Muted, fontSize = 12.sp,
            )
            PillButton(
                if (blocked) "Unblock" else "Block this song", filled = false,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                border = if (blocked) Edge else Warn, color = if (blocked) Cream else Warn,
                onClick = { crate.setBlocked(s.id, !blocked) },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---- Settings ----------------------------------------------------------------

@Composable
private fun Settings(
    state: DjState,
    initialKey: String,
    initialGeminiKey: String,
    onSaveKeys: (String, String) -> Unit,
    onAddPlaylist: (String) -> Unit,
    onReloadPlaylist: (String) -> Unit,
    onRemovePlaylist: (String) -> Unit,
    onUpdateAll: () -> Unit,
    onRecheck: () -> Unit,
    onSkipIntro: (Boolean) -> Unit,
    onAutoRefresh: (Boolean) -> Unit,
    onDeleteAll: () -> Unit,
    onMixStart: (Int) -> Unit,
    onFade: (Int) -> Unit,
    onHdCap: (Int) -> Unit,
) {
    val links = LocalUriHandler.current
    var confirmDelete by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf(initialKey) }
    var playlist by remember { mutableStateOf("") }
    var geminiKey by remember { mutableStateOf(initialGeminiKey) }
    // The link field opens from + (straight away when there's none yet).
    var adding by remember { mutableStateOf(false) }
    var confirmRecheck by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(initialKey.isBlank()) }
    val sliderColors = SliderDefaults.colors(thumbColor = Amber, activeTrackColor = Amber, inactiveTrackColor = Edge,
        activeTickColor = Ground, inactiveTickColor = Muted)
    val switchColors = SwitchDefaults.colors(checkedThumbColor = Ground, checkedTrackColor = Amber,
        uncheckedThumbColor = Muted, uncheckedTrackColor = Raised, uncheckedBorderColor = Edge)
    Column(
        modifier = Modifier.fillMaxSize().background(Ground).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(48.dp)) {
            Text("Settings", color = Cream, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            PillButton("Done", filled = true, height = 40.dp, onClick = { state.showSettings = false })
        }

        Label("PLAYLISTS · ${state.playlists.size}")
        Card {
            state.playlists.forEachIndexed { i, p ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                var menu by remember(p.id) { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Cream, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.songs} songs" + if (p.selected) " · in the set" else "", color = Muted, fontSize = 12.sp)
                    }
                    Box {
                        CircleButton("More for ${p.name}", { menu = true }, background = Color.Transparent, border = Color.Transparent) {
                            Text("⋯", color = Soft, fontSize = 18.sp)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Reload") }, enabled = !state.loading,
                                onClick = { menu = false; onReloadPlaylist(p.id) })
                            DropdownMenuItem(text = { Text("Remove", color = Warn) }, enabled = !state.loading,
                                onClick = { menu = false; onRemovePlaylist(p.id) })
                        }
                    }
                }
            }
            if (state.playlists.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    // Re-reads every playlist (changes only), then looks up the new songs.
                    PillButton(if (state.loading) "Updating…" else "Update all", filled = false, modifier = Modifier.weight(1f),
                        enabled = !state.loading, onClick = onUpdateAll)
                    PillButton("+ Add playlist", filled = false, modifier = Modifier.weight(1f), enabled = !state.loading,
                        border = Amber, color = AccentSoft, onClick = { adding = true })
                }
                // Forgets every saved Deezer tempo and genre and looks each song up again.
                if (!confirmRecheck) {
                    PillButton("Re-check all tempos from Deezer", filled = false, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        enabled = !state.loading, onClick = { confirmRecheck = true })
                } else {
                    Text("Looks up every song on Deezer again. It can take a while (roughly 30–45 minutes for a few thousand songs), " +
                        "with a progress notification; tempos and genres fill back in as it goes.",
                        color = Cream, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        PillButton("Cancel", filled = false, modifier = Modifier.weight(1f), onClick = { confirmRecheck = false })
                        PillButton("Re-check", filled = true, modifier = Modifier.weight(1f),
                            onClick = { confirmRecheck = false; onRecheck() })
                    }
                }
            }
            if (adding || state.playlists.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedTextField(
                        value = playlist, onValueChange = { playlist = it },
                        label = { Text("YouTube or YouTube Music playlist link") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    PillButton(if (state.loading) "Loading…" else "Load playlist", filled = true, modifier = Modifier.fillMaxWidth(),
                        enabled = !state.loading && playlist.isNotBlank(), onClick = { onAddPlaylist(playlist); playlist = ""; adding = false })
                }
            }
            if (state.status.isNotEmpty()) Text(state.status, color = Cream, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            // Live progress of the background lookup.
            if (state.scan.isNotEmpty()) Text(state.scan, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            if (state.playlists.isNotEmpty()) {
                PillButton("Crate: start markers and blocked songs", filled = false, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    border = Amber, color = AccentSoft, onClick = { state.showSettings = false; state.showCrate = true })
            }
            Text("Reload checks only what changed since the last load. Tick which playlists play from the Set button.",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }

        Label("MIXING")
        Card {
            Row {
                Text("Auto-mix starts at", color = Cream, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(clock(state.mixStart.toDouble()), color = AccentSoft, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Slider(
                value = state.mixStart.toFloat(),
                onValueChange = { onMixStart((Math.round(it / 15f) * 15).coerceIn(60, 240)) },
                valueRange = 60f..240f, steps = 11, colors = sliderColors,
            )
            Text("At the first musical phrase from this point (up to 8 s later). Shorter songs mix just before they end.",
                color = Muted, fontSize = 12.sp)
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Line))
            Row {
                Text("Crossfade length", color = Cream, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${state.fadeSec} s", color = AccentSoft, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Slider(
                value = state.fadeSec.toFloat(),
                onValueChange = { onFade(Math.round(it).coerceIn(2, 20)) },
                valueRange = 2f..20f, steps = 17, colors = sliderColors,
            )
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Line))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Skip the first 5 seconds", color = Cream, fontSize = 14.sp)
                    Text("Songs that blend in start at 0:05, past most silent or spoken intros. The first song of a set starts from the beginning.",
                        color = Muted, fontSize = 12.sp)
                }
                Switch(checked = state.skipIntro, onCheckedChange = onSkipIntro, colors = switchColors)
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Line))
            Row {
                Text("HD upgrades per day", color = Cream, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${state.hdCap}", color = AccentSoft, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Slider(
                value = state.hdCap.toFloat(),
                onValueChange = { onHdCap((Math.round(it / 10f) * 10).coerceIn(0, 60)) },
                valueRange = 0f..60f, steps = 5, colors = sliderColors,
            )
            Text("When a song's video is SD, look for an HD upload of the same song before it plays. " +
                "Each search uses 100 of your 10,000 daily YouTube units. Used today: ${minOf(state.hdUsed, state.hdCap)}.",
                color = Muted, fontSize = 12.sp)
        }

        Label("KEYS")
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = apiKey, onValueChange = { apiKey = it; onSaveKeys(it, geminiKey) },
                    label = { Text("YouTube Data API key") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                OutlinedTextField(
                    value = geminiKey, onValueChange = { geminiKey = it; onSaveKeys(apiKey, it) },
                    label = { Text("Gemini API key (optional)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Text(
                    if (showGuide) "Hide setup guide" else "Show setup guide", color = AccentSoft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { showGuide = !showGuide }.padding(vertical = 8.dp),
                )
                if (showGuide) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Step("1", "YouTube API key",
                            "On a computer, open console.cloud.google.com and create a project. In APIs & Services → Library, enable “YouTube Data API v3”. " +
                                "Then Credentials → Create credentials → API key. Edit the key: under API restrictions choose YouTube Data API v3 only, and leave " +
                                "Application restrictions on None. Copy the key into the field above.")
                        Step("2", "Gemini API key (optional)",
                            "Genres and tempos come from Deezer without a key. A Gemini key adds finer genres (Bachata apart from Latin, say) " +
                                "and a tempo estimate for songs Deezer has none for. Open aistudio.google.com, sign in, and choose " +
                                "Get API key → Create API key. Copy it into the Gemini field.")
                        Step("3", "Playlist link",
                            "In YouTube or YouTube Music, open the playlist, tap Share → Copy link, and paste it under Playlists. " +
                                "The playlist must be public or unlisted; a private one can't be read with an API key.")
                        Step("4", "Load",
                            "Tap Load playlist; add more with + Add playlist. The first time, genres and tempos are looked up in the background, with a progress notification; " +
                                "you can play meanwhile. After that the playlist opens instantly, and Reload only picks up songs added or removed.")
                    }
                }
            }
        }

        Label("YOUR DATA")
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Refresh playlists monthly", color = Cream, fontSize = 14.sp)
                    Text("Re-reads them from YouTube when 25+ days old, as YouTube's API policies ask of stored data.",
                        color = Muted, fontSize = 12.sp)
                }
                Switch(checked = state.autoRefresh, onCheckedChange = onAutoRefresh, colors = switchColors)
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Line))
            if (!confirmDelete) {
                PillButton("Delete all my data", filled = false, modifier = Modifier.fillMaxWidth(), color = Warn, onClick = { confirmDelete = true })
            } else {
                Text("This removes your keys, saved playlists, genres, tempos and choices from this phone.", color = Cream, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    PillButton("Cancel", filled = false, modifier = Modifier.weight(1f), onClick = { confirmDelete = false })
                    PillButton("Delete", filled = false, modifier = Modifier.weight(1f), border = Warn, color = Warn,
                        onClick = { confirmDelete = false; onDeleteAll() })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                LinkText("Privacy policy") { links.openUri(PRIVACY_URL) }
                LinkText("Terms of use") { links.openUri(TERMS_URL) }
            }
        }
        Text("Uses YouTube API Services. Not affiliated with YouTube, Google or Deezer.", color = Muted, fontSize = 11.sp)
        val screen = LocalConfiguration.current
        Text("Build ${BuildConfig.VERSION_NAME} · ${BuildConfig.GIT_SHA} · screen ${screen.screenWidthDp} × ${screen.screenHeightDp} dp",
            color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun Step(n: String, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(24.dp).clip(CircleShape).background(AccentDim)) {
            Text(n, color = AccentSoft, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Cream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(body, color = Muted, fontSize = 13.sp)
        }
    }
}

// ---- Building blocks ---------------------------------------------------------

/** Small capitals over a section or card. */
@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.9.sp, maxLines = 1,
        overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun Tag(text: String, background: Color, color: Color) {
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(background).padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(14.dp)) { content() }
}

@Composable
private fun CircleButton(
    label: String, onClick: () -> Unit, background: Color = Panel, border: Color = Edge, content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, border, CircleShape)
            .clickable(role = Role.Button, onClickLabel = label) { onClick() }
            .semantics { contentDescription = label },
    ) { content() }
}

@Composable
private fun PillButton(
    text: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp = 48.dp,
    enabled: Boolean = true,
    border: Color = Edge,
    color: Color = Cream,
) {
    val shape = RoundedCornerShape(height / 2)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .height(height)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(if (filled) Amber else Panel)
            .then(if (filled) Modifier else Modifier.border(1.dp, border, shape))
            .clickable(enabled = enabled, role = Role.Button) { onClick() }
            .padding(horizontal = 16.dp),
    ) {
        Text(text, color = if (filled) Ground else color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A small pill that repeats while held: one step on press, then every 120 ms after a pause. */
@Composable
private fun RepeatPill(text: String, onStep: () -> Unit) {
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(18.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(36.dp)
            .clip(shape)
            .background(Panel)
            .border(1.dp, Amber, shape)
            .semantics { contentDescription = text; role = Role.Button }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    onStep()
                    val repeat = scope.launch {
                        delay(400)
                        while (true) { onStep(); delay(120) }
                    }
                    waitForUpOrCancellation()
                    repeat.cancel()
                }
            }
            .padding(horizontal = 12.dp),
    ) {
        Text(text, color = AccentSoft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun ChoiceChip(text: String, picked: Boolean, count: String = "", onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .height(36.dp)
            .clip(shape)
            .background(if (picked) Amber else Color.Transparent)
            .then(if (picked) Modifier else Modifier.border(1.dp, Edge, shape))
            .clickable(role = Role.RadioButton) { onClick() }
            .padding(horizontal = 14.dp),
    ) {
        Text(text, color = if (picked) Ground else Cream, fontSize = 13.sp, fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Medium)
        if (count.isNotEmpty()) Text(count, color = if (picked) Ground else Muted, fontSize = 11.sp)
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Text(text, color = AccentSoft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onClick() }.padding(vertical = 10.dp))
}

private fun DrawScope.drawPlay(c: Color) {
    val p = Path().apply {
        moveTo(size.width * 0.22f, size.height * 0.1f)
        lineTo(size.width * 0.92f, size.height * 0.5f)
        lineTo(size.width * 0.22f, size.height * 0.9f)
        close()
    }
    drawPath(p, c)
}

private fun DrawScope.drawStop(c: Color) {
    drawRoundRect(c, topLeft = Offset(size.width * 0.12f, size.height * 0.12f), size = Size(size.width * 0.76f, size.height * 0.76f),
        cornerRadius = CornerRadius(3.dp.toPx()))
}

// Three lines, longest first: a filter.
private fun DrawScope.drawFilter(c: Color) {
    val sw = 2.dp.toPx()
    for ((y, inset) in listOf(0.2f to 0f, 0.5f to 0.18f, 0.8f to 0.34f)) {
        drawLine(c, Offset(size.width * inset, size.height * y), Offset(size.width * (1 - inset), size.height * y), sw, StrokeCap.Round)
    }
}

private fun DrawScope.drawSliders(c: Color) {
    val w = size.width
    val sw = 2.dp.toPx()
    for ((y, x) in listOf(0.2f to 0.65f, 0.5f to 0.35f, 0.8f to 0.75f)) {
        drawLine(c, Offset(0f, size.height * y), Offset(w, size.height * y), sw, StrokeCap.Round)
        drawCircle(Panel, 3.5.dp.toPx(), Offset(w * x, size.height * y))
        drawCircle(c, 3.5.dp.toPx(), Offset(w * x, size.height * y), style = Stroke(sw))
    }
}

fun clock(sec: Double): String {
    if (sec.isNaN() || sec <= 0) return "0:00"
    val s = sec.toInt()
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

package com.bjames.djplatine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The "?" page: how DJ Platine works, section by section. */
@Composable
fun HelpScreen(onClose: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(Ground).systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("How it works", color = Cream, fontSize = 28.sp, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done", color = Amber) }
        }
        Text("DJ Platine plays your YouTube playlist on two decks and mixes from one song into the next, " +
            "picking each song to keep the tempo flowing.", color = Muted, fontSize = 14.sp)

        Section("The screen") {
            Item(record(live = true), "Now playing", "The song on the live deck, its tempo, and a bar that fills as it plays. " +
                "The white mark on the bar is where the next blend starts; under it, time played, the countdown to the blend, and time left.")
            Item(label("118"), "Tempo", "BPM. “~118” is an estimate; “118?” means the sources disagree.")
            Item(record(live = false), "Next", "The song cued on the other deck for the next mix, with its genre and tempo. " +
                "Don't fancy it? Swipe it left (or tap ›) for a different one under the same rules; swipe right (or tap ‹) to go back.")
            Item(label("▶"), "Play / Stop · Mix now", "The big button starts or stops the set. Mix now blends into the next song straight away.")
            Item(label("A"), "Auto", "On: mixes happen by themselves. Off: only when you press Mix now.")
            Item(label("▾"), "Set", "The button at the top: playlists, mood, genre and New set (below). The dots on the Now playing card show your place in a genre run.")
        }

        Section("How songs are chosen") {
            Para("Each song is picked at random from those near the one before in tempo: within 4% if there are any, else within 8%. " +
                "So every set comes out different and still flows.")
            Para("Songs come in genre runs of at most 5. Then the app moves to another genre, starting with one of its songs near in tempo. " +
                "If no other genre has one within 8%, it moves anyway, to the closest.")
            Para("Set › Genre — Auto rotates genres. All genres drops the genre rule: tempo only. Picking a genre starts a run there, then rotates as usual.")
            Para("Changing genre or mood while playing swaps the cued song straight away; the next mix goes into it.")
            Para("Two songs whose names start with the same 10 letters (artist aside) are never on both decks at once, " +
                "so two uploads of one song can't play back to back.")
            Para("Set › Start new set starts over: pick a genre and a mood, tap Start new set, and the app mixes straight into " +
                "a song from the middle of that mood's tempo range, with a quick transition, as song 1 of a fresh run. " +
                "Songs already played can come round again.")
        }

        Section("Moods") {
            Para("A mood is a tempo range. It works with any genre choice: Romantic + All genres is any song at 60–95 BPM.")
            Para("Romantic 60–95 · Chill 70–100 · Focus 80–110 · Happy 100–125 · Party 118–135 · Energetic 128–160 BPM.")
            Para("While a mood is on, songs with no known tempo, or an uncertain one, are left out.")
        }

        Section("When and how it mixes") {
            Para("Auto-mix starts 2:15 into a song (change it in Settings), on the first musical phrase from there, " +
                "at most 8 seconds later, when the tempo is known. Shorter songs mix just before they end.")
            Para("The app picks a mix style each time, never the same twice in a row. The overlaps keep both songs together " +
                "for about 8 seconds, starting on a beat:")
            Item(blend(false), "Classic blend", "An even crossfade.")
            Item(blend(false), "Swap", "The new song rises while the old one holds, then the old one drops out.")
            Item(blend(false), "Slam in", "The new song lands at full on the beat; the old one fades out underneath.")
            Item(blend(false), "V-dip", "Both dip together mid-blend, then the new song rises alone.")
            Item(blend(false), "Peek-a-boo", "Two short glimpses of the new song, then a blend.")
            Item(blend(false), "Call and response", "The songs trade short phrases, then the new one stays.")
            Item(blend(false), "Loop roll", "The old song repeats its last bar, then halves and quarters of it, building up into the new song. Experimental.")
            Item(blend(false), "Echo out", "The old song's last beat repeats, quieter each time, as the new one rises. Experimental.")
            Item(blend(false), "Tape stop", "The old song slows down and fades while the new one comes in.")
            Item(blend(false), "Gate", "The new song pulses with the beat, longer each time, until it takes over.")
            Item(blend(false), "Speed-up riser", "Into a faster song: the old one speeds up for its last bars.")
            Para("And short changes, 1–3 seconds:")
            Item(blend(true), "Cut", "An instant switch, on the beat.")
            Item(blend(true), "Brake", "The old song stops like a tape and the new one slams in.")
            Item(blend(true), "Drop-in", "The old song dips hard and the new one lands at full.")
            Item(blend(true), "Teaser", "Two bursts of the new song, then a cut.")
            Item(blend(true), "Radio fade", "A 2-second fade-out, then a clean start.")
            Para("Close tempos get the smooth overlaps; bigger tempo changes, or uncertain tempos, the bold ones or a short change. " +
                "The style coming up shows on the Now playing card with its countdown. Mix now and New set choose the same way.")
            Para("Songs that blend in start 5 seconds in, past most silent or spoken intros, so the blend is all music; " +
                "the first song of a set plays from the beginning. " +
                "Turn that off in Settings › Mixing if a song you love starts right away.")
            Para("Lining up beats: a tempo gives the spacing of the beats but not where the first one falls, and the app can't " +
                "hear the audio. So until you show it, it assumes each song's beat starts at 0:00, and most blends start off the beat.")
            Para("Tap beat (on the Now playing card): tap along 4–8 times on the beat. The app saves where that song's beat falls, " +
                "and checks its tempo; if your taps disagree, it offers to use your tempo instead.")
            Para("Start markers: many songs open with talking or a prelude. Mark start on the Now playing card saves where the music " +
                "really begins, or open the Crate (Set › Crate, or Settings) to find any song, preview it while the set is stopped, and " +
                "set its start to the second. Mixes into that song, and a set that opens with it, start there.")
            Para("Blocking: in the Crate, block a song and it never plays again, from any playlist; unblock it there too.")
            Para("Earlier / Later (during a mix): nudge the new song 1/16 of a beat at a time until the beats line up; hold to keep going. " +
                "The result is saved for that song.")
            Para("When both songs have a saved beat and close tempos, the new song is lined up before it becomes audible. " +
                "Tempos can still drift apart a little during a blend, since YouTube's player can't change a song's speed in fine steps.")
        }

        Section("Where tempos and genres come from") {
            Para("Deezer (no key needed) gives each song a measured tempo, where it has one, and its album's genre. " +
                "This runs in the background, with a progress notification.")
            Para("With a Gemini key (optional, Settings), Gemini then sorts songs into finer genres (Bachata apart from Latin, say) " +
                "and estimates a tempo for songs Deezer has none for. A measured tempo always wins over an estimate. " +
                "If Gemini is busy, the app carries on with Deezer's and tries Gemini again later.")
            Para("Deezer's measured tempo is always used as it is. A Gemini estimate (“~”) only fills in where Deezer has none, " +
                "and is marked “?” when it makes no sense for the song's genre. Settings › Re-check all tempos from Deezer " +
                "asks Deezer about every song again.")
            Para("Keep as many playlists as you like (Settings › + Add playlist) and tick which ones play under Set › Playlists; the set draws from all " +
                "ticked ones together, and a song in two counts once.")
            Para("Playlists are saved after the first load and open instantly. Reload picks up only songs added or removed, " +
                "and the playlist refreshes itself monthly unless you turn that off. Settings › Update all playlists reloads " +
                "every playlist at once, then finds genres and tempos for the new songs (Deezer, plus Gemini if you added a key).")
        }

        Section("Good to know") {
            Para("Music plays only while the app is on screen. While playing, the screen stays on and the app shows over the lock screen; press Stop to let the phone lock.")
            Para("Tempo matching is approximate: YouTube's player can't speed songs up or slow them down to match exactly.")
            Para("Your API keys stay on this phone, encrypted. Loading a playlist uses your YouTube daily quota (10,000 units by default); " +
                "a first load of a big playlist uses the most.")
            Para("HD upgrades: when a song's video is low quality, the app looks for an HD upload of the same song " +
                "before it plays (same title and artist, within 10 seconds in length) and marks the deck “HD”. " +
                "Each search uses YouTube quota, so it's capped per day in Settings.")
            Para("Some videos can't be played in other apps (embedding off, private, blocked in your country, age-restricted). They're left out when loading.")
        }
        Text("Version ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 11.sp)
    }
}

/** First launch: accept the privacy policy and terms before using the app. */
@Composable
fun ConsentScreen(onAccept: () -> Unit) {
    val links = LocalUriHandler.current
    Column(
        modifier = Modifier.fillMaxSize().background(Ground).systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Welcome to DJ Platine", color = Cream, fontSize = 28.sp, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
        Para("DJ Platine uses YouTube API Services to read your playlist and play it in YouTube's own players.")
        Para("By using it you agree to be bound by the YouTube Terms of Service, and to DJ Platine's terms of use and privacy policy. " +
            "Your data is handled as the Google Privacy Policy describes for YouTube, and as DJ Platine's privacy policy describes " +
            "for everything else: your keys and playlist stay on this phone; song titles are sent to Deezer (and to Gemini, if you add a Gemini key) to find genres and tempos.")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TextButton(onClick = { links.openUri(YOUTUBE_TERMS_URL) }) { Text("YouTube Terms of Service", color = Amber) }
            TextButton(onClick = { links.openUri(GOOGLE_PRIVACY_URL) }) { Text("Google Privacy Policy", color = Amber) }
            TextButton(onClick = { links.openUri(TERMS_URL) }) { Text("DJ Platine terms of use", color = Amber) }
            TextButton(onClick = { links.openUri(PRIVACY_URL) }) { Text("DJ Platine privacy policy", color = Amber) }
        }
        Para("Not affiliated with YouTube, Google or Deezer.")
        Button(
            onClick = onAccept,
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ground),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("I agree", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Section(title: String, body: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = Amber, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        body()
    }
}

@Composable
private fun Para(text: String) {
    Text(text, color = Cream, fontSize = 14.sp)
}

/** A row with a small drawn icon, a name and what it means. */
@Composable
private fun Item(icon: @Composable () -> Unit, name: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(name, color = Cream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(text, color = Muted, fontSize = 13.sp)
        }
    }
}

private fun record(live: Boolean): @Composable () -> Unit = {
    Canvas(Modifier.size(36.dp)) {
        val r = size.minDimension / 2
        drawCircle(Color(0xFF0D0907), r)
        drawCircle(Color(0xFF2E241D), r * 0.7f, style = Stroke(1.dp.toPx()))
        drawCircle(if (live) Amber else Color(0xFF8C6F57), r * 0.36f)
        if (live) drawArc(Amber, -90f, 220f, false, style = Stroke(2.5.dp.toPx()))
    }
}

private fun label(text: String): @Composable () -> Unit = {
    androidx.compose.foundation.layout.Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).background(Amber),
    ) { Text(text, color = Ground, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}

private fun blend(apart: Boolean): @Composable () -> Unit = {
    Canvas(Modifier.size(36.dp)) {
        val r = size.minDimension * 0.27f
        val dx = if (apart) r * 1.15f else r * 0.55f
        drawCircle(Muted, r, Offset(center.x - dx, center.y), style = Stroke(2.dp.toPx()))
        drawCircle(Amber, r, Offset(center.x + dx, center.y), style = Stroke(2.dp.toPx()))
    }
}

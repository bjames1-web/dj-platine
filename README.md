# DJ Platine

A free, open-source Android app that plays your YouTube or YouTube Music playlists like a DJ
set: two decks, songs picked to keep the tempo flowing, and sixteen ways to mix from one song
into the next.

*Platine* is French for turntable.

**[Download the latest APK](../../releases/latest)** · [Setup guide](SETUP.md) ·
[Privacy policy](https://bjames1-web.github.io/dj-platine/privacy.html) ·
[Terms of use](https://bjames1-web.github.io/dj-platine/terms.html)

Virus scan of the latest release (v1.2.0):
[0 of 66 security vendors flagged it](https://www.virustotal.com/gui/file/dff3d872f4f0da384f64b94ce6e1509ccf79700c668c3107f683bfca5cf5e18e).

<p>
  <img src="docs/images/1-hero.png" width="32%" alt="Now playing: song, tempo, progress and the next mix style">
  <img src="docs/images/2-styles.png" width="32%" alt="Sixteen mix styles">
  <img src="docs/images/3-sets.png" width="32%" alt="Playlists that make up the set">
</p>
<p>
  <img src="docs/images/4-tune.png" width="32%" alt="Mixing settings">
  <img src="docs/images/5-privacy.png" width="32%" alt="Your data settings">
  <img src="docs/images/6-help.png" width="32%" alt="The in-app guide">
</p>

## Why it exists

I grew up taping Casey Kasem's American Top 40 off the radio, and in college I broke a
friend's turntable needle trying to mix Snap!'s "The Power" into Soul II Soul's "Back to
Life". Years and many music subscriptions later, YouTube Music is where my music lives, and
I wanted it to play like a DJ: songs flowing into each other, no dead air.

I'd never written code. DJ Platine was built with Claude by Anthropic: I described what I
wanted, tested it on my phone, and we iterated until it did exactly that.

**No money, no data.** No ads, no subscriptions, no account, no analytics and no server. The
app collects nothing and sends nothing to me. Your keys stay on your phone, encrypted. It's
free and open source so anyone can check every line.

## What it does

- **Two decks.** Your playlist plays in YouTube's own players: one song live, the next cued.
- **Tempo flow.** Each next song is picked at random from those within 4% of the current
  tempo (within 8% if none are that close), so the energy flows and every set is different.
- **Genre runs.** Up to 5 songs of one genre, then on to another. Pick a genre to start in,
  let it rotate, or choose *All genres*.
- **Moods.** Romantic, Chill, Focus, Happy, Party, Energetic: each a tempo range, on top of
  any genre choice.
- **Sixteen mix styles.** Eleven 8-second overlaps (classic blend, swap, slam in, V-dip,
  peek-a-boo, call and response, loop roll, echo out, tape stop, gate, speed-up riser) and five
  quick changes (cut, brake, drop-in, teaser, radio fade), chosen to suit each tempo change.
- **Auto-mix** 2:15 into each song (adjustable), on a musical phrase; or press *Mix now*.
  *Start new set* starts over with a new genre and mood.
- **Line up the beats.** A tempo gives the spacing of beats but not where they fall, and the app
  can't hear the audio. Tap along with a song (*Tap beat*) to save where its beat falls, or
  nudge the incoming song *Earlier* / *Later* during a mix. When both songs have a saved beat,
  blends start on the beat.
- **Pick the next song.** The Next card shows the cued song's genre and tempo; swipe it left
  (or tap ›) for a different one, right (or ‹) to go back.
- **The Crate.** Every song in your playlists, searchable. Give a song a *start marker* to skip
  talking or a prelude (preview it in the Crate, nudge it to the second, or tap *Mark start*
  while it plays), and mixes into it start there. Block a song and it never plays again;
  unblock it any time.
- **Any number of playlists.** Tick which ones make up the set; *Update all* picks up changes.
- **Tempos and genres** from Deezer, no key needed. An optional Gemini key adds finer genres
  and tempo estimates where Deezer has none; Deezer's measured tempo always wins.
- **HD upgrades.** A low-quality video is swapped for an HD upload of the same song before it
  plays, within a daily limit you set.
- Tap **?** in the app for the full guide.

## What you need

**Required**

- **Android 8.0 or newer.** DJ Platine isn't on the Play Store; install the APK from
  [Releases](../../releases/latest) and allow installs from your browser if Android asks.
- **A free YouTube Data API key.** This is how the app reads your playlists. Everyone uses
  their own key and free daily allowance, which is why there's no server. About 10 minutes,
  once: see the [setup guide](SETUP.md).
- **A public or unlisted playlist.** An API key can't read private playlists.
- **The app on screen while it plays.** YouTube's rules don't allow background play, so the
  app keeps the screen awake while playing.

**Optional**

- **A free Gemini API key**, for finer genres (Bachata apart from Latin, say) and tempo
  estimates for songs Deezer doesn't know. Without it, genres and tempos come from Deezer alone.
- **Notifications**, to see the first scan of a big playlist fill in. The app works without them.
- **HD upgrades**, on by default and capped per day, since each search uses some of your
  YouTube allowance.

## Good to know

- Tempo matching is approximate: YouTube's player can't change a song's speed in fine steps,
  so two songs at slightly different tempos drift apart during a blend. Until you tap along or
  nudge, a song's beat is assumed to start at 0:00, so most blends start off the beat.
- Deezer doesn't have a measured tempo for every song; others use an estimate or none.
- Loading a playlist uses your YouTube daily quota (10,000 units by default); a first load of
  a large playlist uses the most. Reloads only fetch changes.

## Build it yourself

Android Studio, or `./gradlew :app:assembleRelease` with JDK 17. Release builds are signed in
CI from repository secrets; local builds use a debug key. Every release lists the APK's
SHA-256.

## Licence

MIT. See [LICENSE](LICENSE).

DJ Platine uses YouTube API Services; by using it you agree to the
[YouTube Terms of Service](https://www.youtube.com/t/terms). It is not affiliated with,
endorsed by or sponsored by YouTube, Google or Deezer.

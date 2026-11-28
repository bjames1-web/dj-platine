# Setting up DJ Platine

About 10 minutes, once. You'll need a computer for step 2 and your phone for the rest. The
same steps are in the app under Settings › Keys › Show setup guide.

## 1. Install the app

1. On your phone, open the [latest release](../../releases/latest) and download
   `dj-platine.apk`.
2. Open it. If Android asks, allow your browser to install unknown apps, then tap Install.
3. Optional: each release lists the APK's SHA-256, so you can check the file you downloaded.

## 2. Get a YouTube Data API key (required)

The app reads your playlists through YouTube's API with your own key and free daily allowance.

1. On a computer, open [console.cloud.google.com](https://console.cloud.google.com) and create
   a project.
2. In **APIs & Services → Library**, find **YouTube Data API v3** and enable it.
3. Go to **Credentials → Create credentials → API key**.
4. Edit the key: under **API restrictions**, choose **YouTube Data API v3** only, and leave
   **Application restrictions** on *None*.
5. Copy the key and get it to your phone (email it to yourself, for example). Don't post it
   anywhere public.

## 3. Get a Gemini API key (optional)

Without it, genres and tempos come from Deezer, with no key. A Gemini key adds finer genres
(Bachata apart from Latin, say) and a tempo estimate for songs Deezer has none for.

1. Open [aistudio.google.com](https://aistudio.google.com) and sign in.
2. Choose **Get API key → Create API key** and copy it.

## 4. Copy a playlist link (required)

In YouTube or YouTube Music, open the playlist, tap **Share → Copy link**. It must be public
or unlisted: an API key can't read private playlists.

## 5. Put it together

1. Open DJ Platine, accept the privacy policy and terms, and open **Settings**.
2. Paste your YouTube key (and Gemini key, if you have one) under **Keys**.
3. Under **Playlists**, paste the link and tap **Load playlist**. Add more with
   **+ Add playlist**.
4. The first time, genres and tempos are looked up in the background, with a progress
   notification. You can play straight away.
5. Back on the main screen, tap **Set** to choose playlists, a mood and a genre, then press
   **Play**.

## Troubleshooting

- **"Enter your YouTube API key first."** The key field in Settings is empty.
- **The playlist won't load.** Check it's public or unlisted, and that the link contains
  `list=`.
- **Some videos are skipped.** Videos whose owners turned off embedding, or that are private,
  blocked in your country or age-restricted, can't play in other apps; they're left out.
- **Music stopped when I left the app.** That's YouTube's rule: it plays only on screen. Press
  Play to carry on where it stopped.
- **Quota.** Your key has 10,000 units a day by default. A first load of a large playlist uses
  the most; reloads only fetch changes. HD upgrades use 100 units per search, within the daily
  cap you set.

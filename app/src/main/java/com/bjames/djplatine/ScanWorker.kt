package com.bjames.djplatine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * Fills in measured BPM and genre (Deezer, no key) for the saved playlists,
 * then, if the user added a Gemini key, Gemini's finer genre and BPM
 * estimate. Deezer goes first so a busy Gemini never holds it up. Runs as WorkManager work with a progress notification, so
 * it keeps going when the app is in the background (Android 15 blocks plain
 * background network use) and resumes if interrupted: every result is cached
 * as it lands.
 */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Every saved playlist, not just those in the set: switching playlists
        // in should find them ready. A song in two playlists is scanned once.
        val tracks = PlaylistStore(applicationContext).loadAll().flatMap { it.playable }.distinctBy { it.id }
        if (tracks.isEmpty()) return Result.success()
        val geminiKey = KeyVault(applicationContext).get(KeyVault.GEMINI)
        val genres = GenreLookup(applicationContext)
        val bpm = BpmLookup(applicationContext)

        val needGenres = geminiKey.isNotBlank() && tracks.any { !genres.geminiDone(it.id) }
        val needBpm = tracks.any { !bpm.done(it.id) }
        if (!needGenres && !needBpm) return Result.success()

        // Started from the app, so promotion to a foreground job is allowed.
        runCatching { setForeground(foregroundInfo("Scanning your playlist…", 0, 0)) }
        var problem = ""
        var busy = false
        if (needBpm) {
            bpm.lookupAll(tracks) { done, total ->
                report("Deezer tempos and genres: $done of $total", done, total)
            }
        }
        if (needGenres) {
            report("Gemini genres and tempos…", 0, 0)
            try {
                var done = 0
                val missing = tracks.count { !genres.geminiDone(it.id) }
                genres.classify(
                    geminiKey, tracks,
                    onWait = { msg -> setProgressAsync(workDataOf(KEY_TEXT to "Gemini: $done of $missing · $msg", KEY_STAGE to "genre")) },
                ) { found ->
                    done += found.size
                    setProgressAsync(workDataOf(KEY_TEXT to "Gemini genres: $done of $missing", KEY_STAGE to "genre"))
                }
            } catch (e: GeminiException) {
                if (e.transient) busy = true else problem = e.message ?: "Genre lookup failed."
            } catch (e: Exception) {
                problem = e.message ?: "Genre lookup failed."
            }
        }

        // Network trouble leaves some unmeasured: those are retried next run.
        // Gemini busy: ask WorkManager to run the scan again later (with
        // growing gaps), so the missing genres fill in without the user.
        if (busy && runAttemptCount < MAX_RETRIES) return Result.retry()
        return if (problem.isEmpty()) Result.success() else Result.success(workDataOf(KEY_ERROR to problem))
    }

    private suspend fun report(text: String, done: Int, total: Int) {
        setProgress(workDataOf(KEY_TEXT to text, KEY_STAGE to "bpm"))
        runCatching { setForeground(foregroundInfo(text, done, total)) }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Scanning your playlist…", 0, 0)

    private fun foregroundInfo(text: String, done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Playlist scan", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("DJ Platine")
            .setContentText(text)
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val NAME = "playlist-scan"
        const val KEY_TEXT = "text"
        const val KEY_STAGE = "stage"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "scan"
        private const val NOTIFICATION_ID = 7
        private const val MAX_RETRIES = 8

        /** [restart]: a reloaded playlist replaces any scan in progress. */
        fun start(context: Context, restart: Boolean) {
            val request = OneTimeWorkRequestBuilder<ScanWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                // First retry after 2 minutes, then doubling (WorkManager caps it at 5 hours).
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 2, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                NAME,
                if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}

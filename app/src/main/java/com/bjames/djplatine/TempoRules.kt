package com.bjames.djplatine

/** The tempo the decks should use for a track, and how far to trust it. */
data class Tempo(val bpm: Float, val estimated: Boolean, val unsure: Boolean)

/**
 * Settles one BPM per track. Deezer's measurement always wins, used exactly as
 * measured. Gemini's estimate only fills in where Deezer has none, marked as
 * an estimate, and is flagged unsure when it makes no sense for the genre.
 * The decks never use an unsure track to change genre.
 */
object TempoRules {
    /** Usual tempos per genre: DJ rules of thumb, not measured. Genres too varied to judge have none. */
    private val RANGES = mapOf(
        "Pop" to 70f..135f,
        "Dance Pop" to 95f..135f,
        "House" to 115f..132f,
        "Techno" to 120f..150f,
        "Trance" to 125f..145f,
        "EDM" to 100f..150f,
        "Drum & Bass" to 160f..180f,
        "Disco" to 105f..135f,
        "Funk" to 90f..125f,
        "R&B" to 60f..115f,
        "Hip-Hop" to 70f..115f,
        "Reggaeton" to 85f..105f,
        "Bachata" to 115f..145f,
        "Afrobeats" to 95f..125f,
        "Reggae & Dancehall" to 60f..110f,
    )

    fun resolve(measured: Float, estimate: Float, genre: String?): Tempo? {
        if (measured > 0f) return Tempo(measured, estimated = false, unsure = false)
        if (estimate > 0f) {
            val range = genre?.let { RANGES[it] }
            return Tempo(estimate, estimated = true, unsure = range != null && estimate !in range)
        }
        return null
    }
}

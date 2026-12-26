package io.github.sbxdev3d.cimaise.data

import kotlin.math.abs

/**
 * What a track was called when it was played or kept in a playlist. Android numbers the tracks differently
 * on every phone, and can number them again on the same one.
 */
data class PlayedTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
) {
    constructor(track: Track) : this(track.id, track.title, track.artist, track.album, track.durationMs)

    val names get() = Triple(title, artist, album)

    /** The same number and names, or the same number and length when the names were corrected since. */
    fun isStill(track: PlayedTrack) = id == track.id && (names == track.names || durationMs == track.durationMs)

    fun isStill(track: Track) = isStill(PlayedTrack(track))
}

private val Track.names get() = Triple(title, artist, album)

/** Finds tracks again among those of the phone. */
class TrackFinder(tracks: Collection<Track>) {
    private val byId = tracks.associateBy { it.id }
    private val byNames = tracks.groupBy { it.names }

    fun isSamePhone(known: List<PlayedTrack>) = known.any { track -> byId[track.id]?.let(track::isStill) == true }

    fun find(known: PlayedTrack): Track? = byId[known.id]?.takeIf(known::isStill)
        ?: byNames[known.names]?.minBy { abs(it.durationMs - known.durationMs) }
}

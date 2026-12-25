package io.github.sbxdev3d.cimaise.data

import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

/** A month or a year. */
data class Period(val start: LocalDate, val isYear: Boolean) {
    val end: LocalDate get() = if (isYear) start.plusYears(1) else start.plusMonths(1)
    val previous: Period get() = copy(start = if (isYear) start.minusYears(1) else start.minusMonths(1))
    val next: Period get() = copy(start = end)

    /** The days of a month, or the months of a year. */
    val parts: Int get() = if (isYear) 12 else start.lengthOfMonth()

    fun startMs(zone: ZoneId): Long = start.atStartOfDay(zone).toInstant().toEpochMilli()
    fun endMs(zone: ZoneId): Long = end.atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        fun month(day: LocalDate) = Period(day.withDayOfMonth(1), isYear = false)
        fun year(day: LocalDate) = Period(day.withDayOfYear(1), isYear = true)
    }
}

data class Ranked<T>(val item: T, val totalMs: Long, val listens: Int)

data class Listening(
    val period: Period,
    val totalMs: Long,
    /** One for each of [Period.parts]. */
    val parts: List<Long>,
    val albums: List<Ranked<Album>>,
    val bands: List<Ranked<Band>>,
    val tracks: List<Ranked<Track>>,
)

/** [plays] are those of [period]. Music that is no longer on the phone counts in the time, but is not listed. */
fun listening(period: Period, plays: List<Play>, library: Library, zone: ZoneId): Listening {
    val parts = LongArray(period.parts)
    for (play in plays) {
        val day = play.day(zone)
        parts[(if (period.isYear) day.monthValue else day.dayOfMonth) - 1] += play.listenedMs
    }
    val tracks = library.albums.flatMap { it.tracks }.associateBy { it.id }
    return Listening(
        period,
        plays.sumOf { it.listenedMs },
        parts.toList(),
        plays.rank({ it.albumId }, library::album).sortedByDescending { it.totalMs },
        plays.rank({ it.band }, library::band).sortedByDescending { it.totalMs },
        // By number of listens: a long track is not a better one.
        plays.rank({ it.trackId }, tracks::get).sortedWith(compareByDescending<Ranked<Track>> { it.listens }.thenByDescending { it.totalMs }),
    )
}

/** What a year of listening was like. */
data class Review(
    val listening: Listening,
    val trackCount: Int,
    val albumCount: Int,
    /** Those never listened to before that year. */
    val newAlbumCount: Int,
    val dayCount: Int,
    val longestRun: Int,
    val busiestMonth: Month,
)

/** [firstListens] holds when each album was first listened to. Null for a year without any listening. */
fun review(year: Period, plays: List<Play>, firstListens: List<AlbumFirst>, library: Library, zone: ZoneId): Review? {
    if (plays.isEmpty()) return null
    val listening = listening(year, plays, library, zone)
    val days = plays.mapTo(HashSet()) { it.day(zone).toEpochDay() }
    return Review(
        listening,
        trackCount = plays.distinctBy { it.trackId }.size,
        albumCount = plays.distinctBy { it.albumId }.size,
        newAlbumCount = firstListens.count { it.firstAt in year.startMs(zone)..<year.endMs(zone) },
        dayCount = days.size,
        longestRun = longestRun(days),
        busiestMonth = Month.of(listening.parts.indexOf(listening.parts.max()) + 1),
    )
}

/** The most days in a row. */
internal fun longestRun(days: Set<Long>): Int =
    days.filter { it - 1 !in days }.maxOfOrNull { first -> generateSequence(first) { it + 1 }.takeWhile { it in days }.count() } ?: 0

/** The year to look back on: this one in December, the last one in January. */
fun reviewYear(today: LocalDate): Period? = when (today.month) {
    Month.DECEMBER -> Period.year(today)
    Month.JANUARY -> Period.year(today).previous
    else -> null
}

private fun Play.day(zone: ZoneId): LocalDate = Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate()

private fun <K, T : Any> List<Play>.rank(key: (Play) -> K, find: (K) -> T?): List<Ranked<T>> =
    groupBy(key).mapNotNull { (key, plays) ->
        find(key)?.let { item -> Ranked(item, plays.sumOf { it.listenedMs }, plays.size) }
    }

package io.github.sbxdev3d.cimaise.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

private const val MIN_LISTEN_MS = 30_000L

/** A track counts as played after 30 seconds, or half of it when it is shorter than a minute. */
fun countsAsPlay(listenedMs: Long, durationMs: Long): Boolean =
    listenedMs >= MIN_LISTEN_MS || (durationMs > 0 && listenedMs * 2 >= durationMs)

fun weekStart(today: LocalDate, firstDay: DayOfWeek): LocalDate =
    today.with(TemporalAdjusters.previousOrSame(firstDay))

/** Listening time for each of the seven days from [start]. */
fun dailyTotals(plays: List<PlayTime>, start: LocalDate, zone: ZoneId): List<Long> {
    val totals = LongArray(7)
    for (play in plays) {
        val day = Instant.ofEpochMilli(play.startedAt).atZone(zone).toLocalDate()
        val index = ChronoUnit.DAYS.between(start, day).toInt()
        if (index in totals.indices) totals[index] += play.listenedMs
    }
    return totals.toList()
}

/** "6 h 42 min", "48 min", "< 1 min" */
fun formatListening(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes >= 60 -> "%d h %02d min".format(minutes / 60, minutes % 60)
        minutes == 0L && ms > 0 -> "< 1 min"
        else -> "$minutes min"
    }
}

/** "3:07", "1:02:07" */
fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

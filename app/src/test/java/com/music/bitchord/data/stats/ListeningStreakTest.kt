package com.music.bitchord.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/**
 * The streak: consecutive calendar days with at least three minutes of
 * listening, counted back from the history.
 */
class ListeningStreakTest {

    private val today = LocalDate.of(2026, 12, 5)

    private fun days(vararg dayMs: Pair<Int, Long>): Map<LocalDate, Long> =
        dayMs.associate { (day, ms) -> LocalDate.of(2026, 12, day) to ms }

    @Test
    fun `three qualifying days in a row is a streak of three`() {
        val status = ListeningStats.computeStreak(
            days(3 to 200_000L, 4 to 190_000L, 5 to 180_000L), today,
        )
        assertEquals(3, status.current)
        assertEquals(LocalDate.of(2026, 12, 5), status.lastQualified)
        assertEquals(3, status.longest)
    }

    @Test
    fun `today still pending keeps yesterday's run alive`() {
        val status = ListeningStats.computeStreak(
            days(3 to 200_000L, 4 to 190_000L, 5 to 60_000L), today,
        )
        assertEquals(2, status.current)
        assertEquals(LocalDate.of(2026, 12, 4), status.lastQualified)
    }

    @Test
    fun `one missed day breaks the streak`() {
        val status = ListeningStats.computeStreak(
            days(1 to 200_000L, 2 to 200_000L, 4 to 200_000L, 5 to 200_000L), today,
        )
        assertEquals(2, status.current)
        assertEquals(2, status.longest)
    }

    @Test
    fun `a day under three minutes does not qualify`() {
        val status = ListeningStats.computeStreak(
            days(4 to 179_999L, 5 to 200_000L), today,
        )
        assertEquals(1, status.current)
    }

    @Test
    fun `no qualifying day in the last two days is no streak, but the record stays`() {
        val status = ListeningStats.computeStreak(
            days(1 to 200_000L, 2 to 200_000L, 3 to 200_000L), today,
        )
        assertEquals(0, status.current)
        assertNull(status.lastQualified)
        assertEquals(3, status.longest)
    }

    @Test
    fun `a streak across a month boundary counts`() {
        val dayMs = mapOf(
            LocalDate.of(2026, 11, 30) to 200_000L,
            LocalDate.of(2026, 12, 1) to 200_000L,
            LocalDate.of(2026, 12, 2) to 200_000L,
        )
        val status = ListeningStats.computeStreak(dayMs, LocalDate.of(2026, 12, 2))
        assertEquals(3, status.current)
    }
}

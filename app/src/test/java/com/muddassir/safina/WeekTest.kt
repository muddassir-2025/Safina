package com.muddassir.safina

import com.muddassir.safina.quran.data.QuranJsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WeekTest {
    private val today = LocalDate.of(2026, 12, 20)
    private fun entry(title: String, day: LocalDate) =
        day.atTime(21, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().let { DiaryEntry(title, title, "", it, it) }

    @Test fun streakSurvivesAnEmptyToday() {
        assertEquals(2, dayStreak(10) { it in setOf(9L, 8L, 6L) })
        assertEquals(3, dayStreak(10) { it in setOf(10L, 9L, 8L) })
        assertEquals(0, dayStreak(10) { it == 7L })
    }

    @Test fun weekCountsEntriesPerDay() {
        val week = diaryWeek(listOf(entry("a", today), entry("b", today), entry("c", today.minusDays(6)), entry("d", today.minusDays(7))), today)
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 2), week.amounts)
        assertEquals(1, week.streak)
    }

    @Test fun memoryPrefersYearsOverMonths() {
        val month = entry("month", LocalDate.of(2026, 11, 20))
        val year = entry("year", LocalDate.of(2024, 12, 20))
        assertEquals("On this day 2 years ago" to year, diaryMemory(listOf(month, year), today))
        assertEquals("A month ago today" to month, diaryMemory(listOf(month), today))
        assertNull(diaryMemory(listOf(entry("now", today)), today))
    }

    @Test fun quranHas6236Verses() {
        assertEquals(6236, (1..114).sumOf { QuranJsonParser.surahVerseCount(it) })
        assertEquals(286, QuranJsonParser.surahVerseCount(2))
        assertEquals(6, QuranJsonParser.surahVerseCount(114))
    }
}

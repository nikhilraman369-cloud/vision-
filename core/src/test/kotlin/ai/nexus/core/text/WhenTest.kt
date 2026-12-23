package ai.nexus.core.text

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class WhenTest {
    private val morning = LocalDateTime.of(2026, 12, 12, 10, 0) // a Saturday
    private val evening = LocalDateTime.of(2026, 12, 12, 19, 0)

    private fun several(said: String, now: LocalDateTime = morning) =
        When.several(Words.merged(said).map { it.w }, now).joinToString(" ") { m -> "%d-%02d:%02d".format(m.at.dayOfMonth, m.at.hour, m.at.minute) + if (m.ambiguous) "?" else "" }

    @Test fun `several times are several times`() {
        val want = mapOf(
            "6 and 7 am" to "13-06:00 13-07:00",
            "6:00 and 7:00 a.m." to "13-06:00 13-07:00",
            "6 30 and 7 30 am" to "13-06:30 13-07:30",
            "6 am 6 15 am and 6 30 am" to "13-06:00 13-06:15 13-06:30",
            "6 am and 7 am" to "13-06:00 13-07:00",
            "6 and 7 pm" to "12-18:00 12-19:00",
            "8 am and 8 pm" to "13-08:00 12-20:00",
            "11 and 1 am" to "12-23:00 13-01:00",
            "10 and 2 pm" to "13-10:00 12-14:00",
            "9 and 5 pm" to "13-09:00 12-17:00",
            "one at six and one at seven" to "12-18:00? 12-19:00?",
            "at 6 am and again at 6 30" to "13-06:00 13-06:30",
            "tomorrow at 6 and 7 am" to "13-06:00 13-07:00",
            "6 and 7 am tomorrow" to "13-06:00 13-07:00",
            "6 and 7 tomorrow morning" to "13-06:00 13-07:00",
            "8 pm and tomorrow at 8 am" to "12-20:00 13-08:00",
            "today at 5 and 6 pm" to "12-17:00 12-18:00",
            "half past six and seven am" to "13-06:30 13-07:00",
            "monday at 9 am and 5 pm" to "14-09:00 14-17:00",
            "8 am 2 pm and 8 pm" to "13-08:00 12-14:00 12-20:00",
        )
        for ((said, at) in want) assertEquals(at, several(said), said)
        assertEquals("13-06:30? 13-07:30?", several("6 30 and 7 30", evening))
    }

    @Test fun `one time stays one`() {
        for (said in listOf("7 am", "6 30 am", "tomorrow at 7", "half past six", "an hour and a half", "tomorrow and friday", "twenty five to eight", "10 minutes", "in 2 hours and 10 minutes", "one", "7 and"))
            assertEquals("", several(said), said)
    }

    @Test fun `several timers`() {
        fun lengths(said: String) = When.lengths(Words.merged(said).map { it.w })
        assertEquals(listOf(300L, 600L), lengths("5 and 10 minutes"))
        assertEquals(listOf(300L, 600L), lengths("5 minutes and 10 minutes"))
        assertEquals(listOf(300L, 600L), lengths("5 minutes and another for 10 minutes"))
        assertEquals(listOf(600L, 3600L), lengths("10 minutes and 1 hour"))
        assertEquals(listOf(60L, 120L, 180L), lengths("one and two and three minutes"))
        for (said in listOf("5 minutes and 30 seconds", "an hour and a half", "one and a half hours", "2 hours and 15 minutes", "2 and a half minutes", "10 minutes", "an hour and ten minutes", "a minute and a half", "a hundred and twenty minutes"))
            assertEquals(emptyList(), lengths(said), said)
    }

    @Test fun `days that repeat`() {
        fun repeats(said: String) = When.repeats(Words.merged(said).map { it.w })?.let { (d, rest) -> d.joinToString("") + " " + rest.joinToString(" ") }
        val want = mapOf(
            "every day at 7 am" to "1234567 at 7 am",
            "7 am every day" to "1234567 7 am",
            "at 6 every morning" to "1234567 at 6 morning",
            "daily at 8" to "1234567 at 8",
            "roz subah 7 baje" to "1234567 subah 7 baje",
            "har din 8 baje" to "1234567 8 baje",
            "7 am on weekdays" to "12345 7 am",
            "at 9 on weekends" to "67 at 9",
            "every weekday at 6 30" to "12345 at 6 30",
            "every monday at 9" to "1 at 9",
            "every monday and friday at 9 am" to "15 at 9 am",
            "on mondays and fridays at 9" to "15 at 9",
            "every tuesday thursday and saturday at 6 pm" to "246 at 6 pm",
            "6 30 monday to friday" to "12345 6 30",
            "from friday to monday at 8" to "1567 at 8",
            "every night at 10" to "1234567 night at 10",
        )
        for ((said, w) in want) assertEquals(w, repeats(said), said)
        for (said in listOf("7 am", "monday at 9", "tomorrow", "next friday at 5 pm", "in 2 days", "every 2 hours", "day after tomorrow")) assertEquals(null, repeats(said), said)
    }

    @Test fun `every few hours`() {
        fun every(said: String) = When.every(Words.merged(said).map { it.w })?.let { (s, rest) -> "$s " + rest.joinToString(" ") }
        val want = mapOf("every 2 hours" to "7200 ", "every hour" to "3600 ", "every half an hour" to "1800 ", "every 90 minutes" to "5400 ", "every 3 days" to "259200 ", "every hour at 9" to "3600 at 9")
        for ((said, w) in want) assertEquals(w, every(said), said)
        for (said in listOf("every day", "every monday", "in 2 hours", "7 am")) assertEquals(null, every(said), said)
    }

    @Test fun `one after the other without an and`() {
        val now = java.time.LocalDateTime.of(2026, 12, 12, 14, 30)
        fun times(said: String) = When.several(Words.merged(said).map { it.w }, now).map { "%d:%02d".format(it.at.hour, it.at.minute) }
        assertEquals(listOf("5:30", "5:45", "6:00"), times("5 30 5 45 and 6 am"))
        assertEquals(listOf("6:00", "7:00", "8:00"), times("6 7 and 8 am"))
        assertEquals(listOf("7:30", "8:00", "9:00"), times("7 30 8 and 9 am"))
        fun lengths(said: String) = When.lengths(Words.merged(said).map { it.w })
        assertEquals(listOf(60L, 120L, 180L), lengths("one minute two minutes and three minutes"))
        assertEquals(listOf(300L, 600L, 900L), lengths("5 10 and 15 minutes"))
        assertEquals(emptyList<Long>(), lengths("one hour thirty minutes"))
        assertEquals(emptyList<Long>(), lengths("1 hour 30 minutes and 10 seconds"))
    }
}

package org.stormhub.trackdayplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.stormhub.trackdayplanner.schedule.Reminders
import java.time.Duration
import java.time.LocalDateTime

private fun at(text: String) = LocalDateTime.parse("2026-06-01T$text")

class RemindersTest {
    @Test
    fun fiveMinutesBeforeEverySessionAndFifteenBeforeTheFirstAfterLunch() {
        // Green: 9:00, 10:15, 11:30, 12:45, lunch 13:00–14:00, then 14:50 (Blue and Red go first), 16:05, 17:20.
        val times = Reminders.times(trackday().copy(selectedGroup = "Green"))
        assertEquals(
            listOf("08:55", "10:10", "11:25", "12:40", "14:35", "16:00", "17:15").map(::at),
            times,
        )
    }

    @Test
    fun noLunchMeansFiveMinutesBeforeEverySession() {
        val times = Reminders.times(trackday(hasLunch = false).copy(selectedGroup = "Blue"))
        assertEquals(at("09:20"), times.first())
        assertTrue(times.zipWithNext().all { (a, b) -> Duration.between(a, b).toMinutes() == 75L })
    }

    @Test
    fun noRemindersWithoutASelectedGroup() {
        assertEquals(emptyList<LocalDateTime>(), Reminders.times(trackday()))
        assertEquals(emptyList<LocalDateTime>(), Reminders.times(trackday().copy(selectedGroup = "Gone")))
    }

    @Test
    fun nextIsTheFirstReminderAfterTheGivenTimeOnAnyTrackday() {
        val a = trackday().copy(id = "a", selectedGroup = "Green")
        val b = trackday().copy(id = "b", selectedGroup = "Red", date = a.date.plusDays(1))
        val list = listOf(b, a)
        assertEquals(at("08:55"), Reminders.next(list, at("08:00")))
        assertEquals(at("10:10"), Reminders.next(list, at("08:55")))
        // After Green's last session, Red's first one the next day.
        assertEquals(LocalDateTime.parse("2026-06-02T09:45"), Reminders.next(list, at("17:15")))
        assertNull(Reminders.next(list, LocalDateTime.parse("2026-06-03T00:00")))
    }
}

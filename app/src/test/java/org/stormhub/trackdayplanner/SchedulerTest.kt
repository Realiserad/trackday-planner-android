package org.stormhub.trackdayplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.stormhub.trackdayplanner.model.Trackday
import org.stormhub.trackdayplanner.schedule.LunchBreak
import org.stormhub.trackdayplanner.schedule.ScheduleException
import org.stormhub.trackdayplanner.schedule.Scheduler
import org.stormhub.trackdayplanner.schedule.Session
import java.time.LocalDate
import java.time.LocalTime

fun trackday(
    groups: List<String> = listOf("Green", "Blue", "Red"),
    sessionMinutes: Int = 15,
    pauseMinutes: Int = 10,
    sessionsPerGroup: Int = 7,
    first: LocalTime = LocalTime.of(9, 0),
    hasLunch: Boolean = true,
    lunch: LocalTime = LocalTime.of(13, 0),
    lunchMinutes: Int = 60,
) = Trackday(
    id = "t", name = "Test", date = LocalDate.of(2026, 6, 1), latitude = 58.37, longitude = 15.29,
    groups = groups, sessionMinutes = sessionMinutes, pauseMinutes = pauseMinutes,
    sessionsPerGroup = sessionsPerGroup, firstSession = first, hasLunch = hasLunch,
    lunchTime = lunch, lunchMinutes = lunchMinutes,
)

private fun t(text: String) = LocalTime.parse(text)

class SchedulerTest {
    @Test
    fun groupsTakeTurnsWithPauseBetweenEverySession() {
        val green = Scheduler.forGroup(trackday(hasLunch = false), "Green")
        assertEquals(t("09:00") to t("09:15"), green[0].start to green[0].end)
        assertEquals(t("10:15") to t("10:30"), green[1].start to green[1].end)
        assertEquals(7, green.size)
    }

    @Test
    fun lunchStartsAtLunchTimeAndSessionsResumeAfterIt() {
        val green = Scheduler.forGroup(trackday(), "Green")
        val kinds = green.map { if (it is LunchBreak) "Lunch" else "S" }
        assertEquals(listOf("S", "S", "S", "S", "Lunch", "S", "S", "S"), kinds)
        assertEquals(t("12:45"), green[3].start)
        assertEquals(LunchBreak(t("13:00"), t("14:00")), green[4])
        // Blue gets the first session after lunch, so green is third.
        assertEquals(t("14:50"), green[5].start)
    }

    @Test
    fun trackStaysIdleUntilLunchIfTheNextSessionWouldRunIntoIt() {
        val day = Scheduler.fullDay(
            trackday(groups = listOf("A"), sessionMinutes = 20, pauseMinutes = 10, sessionsPerGroup = 8, lunch = t("12:00")),
        )
        val lunch = day.filterIsInstance<LunchBreak>().single()
        assertEquals(LunchBreak(t("12:00"), t("13:00")), lunch)
        val before = day[day.indexOf(lunch) - 1] as Session
        assertEquals(t("11:50"), before.end)
        assertEquals(t("13:00"), day[day.indexOf(lunch) + 1].start)
        assertEquals(8, day.count { it is Session })
    }

    @Test
    fun sessionsAreNumberedPerGroup() {
        val blue = Scheduler.forGroup(trackday(hasLunch = false), "Blue").map { (it as Session).number }
        assertEquals((1..7).toList(), blue)
    }

    @Test
    fun dayPastMidnightIsRejected() {
        val result = runCatching { Scheduler.fullDay(trackday(sessionMinutes = 60, sessionsPerGroup = 10, first = t("15:00"))) }
        assertTrue(result.exceptionOrNull() is ScheduleException)
    }
}

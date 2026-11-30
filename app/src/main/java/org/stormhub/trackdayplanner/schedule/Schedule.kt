package org.stormhub.trackdayplanner.schedule

import org.stormhub.trackdayplanner.model.Trackday
import java.time.LocalTime

sealed interface Slot {
    val start: LocalTime
    val end: LocalTime
}

data class Session(
    val group: String,
    /** 1-based session number within the group. */
    val number: Int,
    override val start: LocalTime,
    override val end: LocalTime,
) : Slot

data class LunchBreak(override val start: LocalTime, override val end: LocalTime) : Slot

class ScheduleException(val reason: Reason) : IllegalArgumentException(reason.name) {
    enum class Reason {
        NO_GROUPS, SESSION_TOO_SHORT, NEGATIVE_PAUSE, NO_SESSIONS, LUNCH_TOO_SHORT,
        LUNCH_PAST_MIDNIGHT, SESSIONS_PAST_MIDNIGHT,
    }
}

object Scheduler {
    private const val DAY_MINUTES = 24 * 60

    /**
     * Builds the whole day. Groups take turns on track in the order given, with the pause between every
     * session. A session that would run past the lunch time is moved to after lunch.
     */
    fun fullDay(td: Trackday): List<Slot> {
        val groups = td.groups
        if (groups.isEmpty()) throw ScheduleException(ScheduleException.Reason.NO_GROUPS)
        if (td.sessionMinutes <= 0) throw ScheduleException(ScheduleException.Reason.SESSION_TOO_SHORT)
        if (td.pauseMinutes < 0) throw ScheduleException(ScheduleException.Reason.NEGATIVE_PAUSE)
        if (td.sessionsPerGroup <= 0) throw ScheduleException(ScheduleException.Reason.NO_SESSIONS)
        if (td.hasLunch && td.lunchMinutes <= 0) throw ScheduleException(ScheduleException.Reason.LUNCH_TOO_SHORT)

        val slots = mutableListOf<Slot>()
        val lunchAt = td.lunchTime.minutes()
        var lunchPending = td.hasLunch
        var t = td.firstSession.minutes()
        var lastEnd = t
        var k = 0
        val total = groups.size * td.sessionsPerGroup
        while (k < total) {
            if (lunchPending && t + td.sessionMinutes > lunchAt) {
                val start = maxOf(lunchAt, lastEnd)
                val end = start + td.lunchMinutes
                if (end >= DAY_MINUTES) throw ScheduleException(ScheduleException.Reason.LUNCH_PAST_MIDNIGHT)
                slots += LunchBreak(time(start), time(end))
                t = end
                lastEnd = end
                lunchPending = false
                continue
            }
            val end = t + td.sessionMinutes
            if (end >= DAY_MINUTES) throw ScheduleException(ScheduleException.Reason.SESSIONS_PAST_MIDNIGHT)
            slots += Session(groups[k % groups.size], k / groups.size + 1, time(t), time(end))
            lastEnd = end
            t = end + td.pauseMinutes
            k++
        }
        return slots
    }

    /** The sessions for one group, with lunch in its place. */
    fun forGroup(td: Trackday, group: String): List<Slot> =
        fullDay(td).filter { it is LunchBreak || (it is Session && it.group == group) }

    private fun LocalTime.minutes() = hour * 60 + minute
    private fun time(minutes: Int) = LocalTime.of(minutes / 60, minutes % 60)
}

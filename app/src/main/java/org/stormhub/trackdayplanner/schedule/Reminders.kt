package org.stormhub.trackdayplanner.schedule

import org.stormhub.trackdayplanner.model.Trackday
import java.time.LocalDateTime

/**
 * When to remind the racer of his/her sessions: 5 minutes before each session, but 15 minutes before the first
 * session after lunch.
 */
object Reminders {
    const val MINUTES_BEFORE = 5L
    const val MINUTES_BEFORE_AFTER_LUNCH = 15L

    /** The reminders for the sessions of the selected group, in order. None if no group is selected. */
    fun times(td: Trackday): List<LocalDateTime> {
        val group = td.selectedGroup ?: return emptyList()
        val slots = try {
            Scheduler.forGroup(td, group)
        } catch (e: ScheduleException) {
            return emptyList()
        }
        return slots.mapIndexedNotNull { i, slot ->
            if (slot !is Session) return@mapIndexedNotNull null
            val afterLunch = i > 0 && slots[i - 1] is LunchBreak
            td.date.atTime(slot.start).minusMinutes(if (afterLunch) MINUTES_BEFORE_AFTER_LUNCH else MINUTES_BEFORE)
        }
    }

    /** The first reminder after [after] on any of [trackdays], or null if there is none. */
    fun next(trackdays: List<Trackday>, after: LocalDateTime): LocalDateTime? =
        trackdays.flatMap(::times).filter { it > after }.minOrNull()
}

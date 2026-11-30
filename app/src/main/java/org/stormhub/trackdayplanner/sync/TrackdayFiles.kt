package org.stormhub.trackdayplanner.sync

import org.json.JSONObject
import org.stormhub.trackdayplanner.model.Trackday
import java.time.OffsetDateTime
import java.util.UUID

/** Each trackday is a JSON document of its own, `trackdays/<id>.json`, in the patch request. */
object TrackdayFiles {
    private const val DIR = "trackdays/"
    val AUTHOR = Author("Trackday Planner", "trackday-planner@stormhub.org")

    fun path(id: String) = "$DIR$id.json"

    fun json(td: Trackday): String = td.toJson().toString(2) + "\n"

    fun trackdays(tree: Tree): List<Trackday> =
        tree.filterKeys { it.startsWith(DIR) && it.endsWith(".json") }.values
            .map { Trackday.fromJson(JSONObject(it)) }
            .sortedBy { it.date }

    fun with(tree: Tree, td: Trackday): Tree = tree + (path(td.id) to json(td))

    fun without(tree: Tree, id: String): Tree = tree - path(id)

    /** [tree], holding [current], changed to hold [wanted]; only the documents of changed trackdays are rewritten. */
    fun update(tree: Tree, current: List<Trackday>, wanted: List<Trackday>): Tree {
        var result = tree
        current.filter { old -> wanted.none { it.id == old.id } }.forEach { result = without(result, it.id) }
        wanted.filter { new -> current.find { it.id == new.id } != new }.forEach { result = with(result, it) }
        return result
    }

    /**
     * [history] with a commit on top that turns its files into [after], or [history] itself if nothing changed.
     * A unique Change-Id keeps two commits with the same change apart, as pr.pico.sh drops duplicate patches.
     */
    fun commit(history: History, subject: String, after: Tree, now: OffsetDateTime = OffsetDateTime.now()): History {
        if (after == history.head) return history
        val changeId = "I" + UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "").take(8)
        return history.commit(AUTHOR, now.withNano(0), subject, "Change-Id: $changeId", after)
    }

    fun describe(td: Trackday) = "${td.name} on ${td.date}"
}

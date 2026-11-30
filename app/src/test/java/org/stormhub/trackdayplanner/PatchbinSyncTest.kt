package org.stormhub.trackdayplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.stormhub.trackdayplanner.sync.Diff
import org.stormhub.trackdayplanner.sync.GitObjects
import org.stormhub.trackdayplanner.sync.History
import org.stormhub.trackdayplanner.sync.Mbox
import org.stormhub.trackdayplanner.sync.Patchbin
import org.stormhub.trackdayplanner.sync.PatchbinTarget
import org.stormhub.trackdayplanner.sync.TrackdayFiles
import org.stormhub.trackdayplanner.sync.applyPatch
import org.stormhub.trackdayplanner.sync.FileDiff
import java.io.File
import java.nio.file.Files
import java.time.OffsetDateTime
import java.time.ZoneOffset

class PatchbinSyncTest {
    private val time = OffsetDateTime.of(2026, 11, 30, 10, 15, 0, 0, ZoneOffset.ofHours(1))

    /** Adds two trackdays, edits one, selects a group in it and deletes the other: one commit each. */
    private fun sampleHistory(): History {
        val a = trackday().copy(id = "a", name = "Gelleråsen Arena")
        val b = trackday().copy(id = "b", name = "Mantorp Park", sessionMinutes = 20)
        var h = History()
        h = TrackdayFiles.commit(h, "Add trackday ${TrackdayFiles.describe(a)}", TrackdayFiles.with(h.head, a), time)
        h = TrackdayFiles.commit(h, "Add trackday ${TrackdayFiles.describe(b)}", TrackdayFiles.with(h.head, b), time.plusMinutes(1))
        val a2 = a.copy(pauseMinutes = 15, groups = listOf("Green", "Red"))
        h = TrackdayFiles.commit(h, "Update trackday ${TrackdayFiles.describe(a2)}", TrackdayFiles.with(h.head, a2), time.plusMinutes(2))
        val a3 = a2.copy(selectedGroup = "Red")
        h = TrackdayFiles.commit(h, "Select group Red for ${TrackdayFiles.describe(a3)}", TrackdayFiles.with(h.head, a3), time.plusMinutes(3))
        h = TrackdayFiles.commit(h, "Delete trackday ${TrackdayFiles.describe(b)}", TrackdayFiles.without(h.head, b.id), time.plusMinutes(4))
        return h
    }

    @Test
    fun hashesMatchGit() {
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", GitObjects.blobSha("hello\n"))
        assertEquals("4b825dc642cb6eb9a060e54bf8d69288fbee4904", GitObjects.treeSha(emptyMap()))
    }

    @Test
    fun everyEditIsACommit() {
        val h = sampleHistory()
        assertEquals(5, h.commits.size)
        assertEquals(listOf("a"), TrackdayFiles.trackdays(h.head).map { it.id })
        assertEquals("Red", TrackdayFiles.trackdays(h.head).single().selectedGroup)
        assertEquals(h.commits.dropLast(1).map { it.sha }, h.commits.drop(1).map { it.parent })
    }

    @Test
    fun unchangedTrackdayMakesNoCommit() {
        val h = sampleHistory()
        val same = TrackdayFiles.trackdays(h.head).single()
        assertTrue(TrackdayFiles.commit(h, "Update", TrackdayFiles.with(h.head, same), time) === h)
    }

    @Test
    fun sameChangeTwiceGetsDifferentChangeIds() {
        val h = sampleHistory()
        val td = TrackdayFiles.trackdays(h.head).single()
        val h1 = TrackdayFiles.commit(h, "Select group Green", TrackdayFiles.with(h.head, td.copy(selectedGroup = "Green")), time)
        val h2 = TrackdayFiles.commit(h1, "Select group Red", TrackdayFiles.with(h1.head, td), time)
        val h3 = TrackdayFiles.commit(h2, "Select group Green", TrackdayFiles.with(h2.head, td.copy(selectedGroup = "Green")), time)
        assertNotEquals(h1.commits.last().body, h3.commits.last().body)
    }

    @Test
    fun formattedPatchesReplayToTheSameHistory() {
        val h = sampleHistory()
        val mbox = Mbox.format(h.commits)
        val parsed = Mbox.parse(mbox)
        assertEquals(h.commits.map { it.subject }, parsed.map { it.subject })
        val replayed = History.replay(parsed)
        assertEquals(h.head, replayed.head)
        assertEquals(h.commits.map { it.sha }, replayed.commits.map { it.sha })
        assertEquals(h.commits.map { it.sha }, parsed.map { it.sha })
    }

    @Test
    fun patchesSurviveTheJoinsOfPatchbin() {
        // pr.pico.sh joins the stored patches with a newline and prints the result with one more.
        val h = sampleHistory()
        val joined = h.commits.joinToString("\n") { Mbox.format(listOf(it)) } + "\n"
        assertEquals(h.head, History.replay(Mbox.parse(joined)).head)
    }

    @Test
    fun diffAppliesToText() {
        val cases = listOf(
            "" to "a\nb\n",
            "a\nb\n" to "",
            "1\n2\n3\n4\n5\n6\n7\n8\n9\n10\n11\n12\n" to "1\n2\nx\n4\n5\n6\n7\n8\n9\n10\ny\n12\n13\n",
            "a\nb\nc" to "a\nB\nc",
            "a\nb\nc" to "a\nb\nc\n",
            "a\nb\nc\n" to "a\nb\nc",
            "same\n" to "same\n",
        )
        for ((old, new) in cases) {
            val hunks = Diff.hunks(old.ifEmpty { null }, new.ifEmpty { null })
            val before = if (old.isEmpty()) emptyMap() else mapOf("f" to old)
            val file = FileDiff(if (old.isEmpty()) null else "f", if (new.isEmpty()) null else "f", hunks)
            val after = applyPatch(before, listOf(file))
            assertEquals("$old -> $new", new.ifEmpty { null }, after["f"])
        }
    }

    @Test
    fun nonAsciiSubjectsAreEncoded() {
        val encoded = Mbox.encodeWord("Add trackday Gelleråsen Arena")
        assertTrue(encoded.all { it.code < 128 })
        assertEquals("Add trackday Gelleråsen Arena", Mbox.decodeWords(encoded))
        assertEquals("plain", Mbox.encodeWord("plain"))
    }

    @Test
    fun findsOwnRevisionsInShow() {
        val show = """
            [1m● PR trackday-planner:bastian[0m  [1mAdd trackday X[0m
              [90mRepo:[0m   trackday-planner

            [1m▸ Patchsets[0m [90m(3 total)[0m
            [90m  Rev  Target                        User      Date[0m
              v1   trackday-planner:bastian.1    ${Patchbin.USER_NAME}  2026-11-30 10:00:00
              v2   trackday-planner:bastian.2    0badc0de  2026-11-30 10:01:00
              v3   trackday-planner:bastian.3    ${Patchbin.USER_NAME}  2026-11-30 10:02:00

            [1m▸ Patches[0m [90m(latest: v3)[0m
            [90m  #  Commit    Author  Date  Title[0m
              1  abcdef12  Trackday Planner <x@y>  2026-11-30  Add trackday X
        """.trimIndent().replace("[", "\u001B[")
        assertEquals(listOf(1, 3), Patchbin.ownRevisions(show))
    }

    @Test
    fun targetsAreValidated() {
        assertEquals(PatchbinTarget("trackday-planner", "bastian"), PatchbinTarget.parse(" trackday-planner:bastian "))
        assertEquals("a:b/c", PatchbinTarget.parse("a:b/c").toString())
        assertNull(PatchbinTarget.parse("no-colon"))
        assertNull(PatchbinTarget.parse("repo:slug.2"))
        assertNull(PatchbinTarget.parse("repo:sl ug"))
        assertNull(PatchbinTarget.parse(":slug"))
    }

    @Test
    fun defaultSyncLocationIsValid() {
        assertEquals(BuildConfig.DEFAULT_SYNC_LOCATION, PatchbinTarget.parse(BuildConfig.DEFAULT_SYNC_LOCATION).toString())
    }

    /** `git am` must accept the patches and, with the same committer, give the same commits. */
    @Test
    fun gitAmAppliesThePatches() {
        assumeTrue(runCatching { ProcessBuilder("git", "--version").start().waitFor() == 0 }.getOrDefault(false))
        val h = sampleHistory()
        val dir = Files.createTempDirectory("trackdays").toFile()
        try {
            val mbox = File(dir, "patches.mbox").apply { writeText(Mbox.format(h.commits)) }
            val repo = File(dir, "repo").apply { mkdirs() }
            fun git(vararg args: String): String {
                val p = ProcessBuilder(listOf("git", "-c", "init.defaultBranch=main") + args).directory(repo).redirectErrorStream(true)
                p.environment().putAll(
                    mapOf(
                        "GIT_COMMITTER_NAME" to TrackdayFiles.AUTHOR.name,
                        "GIT_COMMITTER_EMAIL" to TrackdayFiles.AUTHOR.email,
                        "GIT_CONFIG_GLOBAL" to "/dev/null",
                        "GIT_CONFIG_NOSYSTEM" to "1",
                    ),
                )
                val process = p.start()
                val out = process.inputStream.bufferedReader().readText()
                assertEquals(out, 0, process.waitFor())
                return out.trim()
            }
            git("init", "-q")
            git("am", "-q", "--committer-date-is-author-date", mbox.absolutePath)
            assertEquals(h.commits.last().sha, git("rev-parse", "HEAD"))
            assertEquals(h.head.keys, git("ls-files").lines().toSet())
        } finally {
            dir.deleteRecursively()
        }
    }
}

package org.stormhub.trackdayplanner.sync

import java.security.MessageDigest
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

/** The files in a commit: path → content. */
typealias Tree = Map<String, String>

data class Author(val name: String, val email: String)

/** One commit, with the files before and after it so that it can be written as a patch. */
data class Commit(
    val sha: String,
    val parent: String?,
    val author: Author,
    val date: OffsetDateTime,
    val subject: String,
    val body: String,
    val before: Tree,
    val after: Tree,
)

class PatchException(message: String) : Exception(message)

/** A line of history built from the empty tree. */
class History(val commits: List<Commit> = emptyList()) {
    val head: Tree get() = commits.lastOrNull()?.after ?: emptyMap()

    /** The history with one more commit on top that turns [head] into [after]. */
    fun commit(author: Author, date: OffsetDateTime, subject: String, body: String, after: Tree): History {
        val parent = commits.lastOrNull()?.sha
        val sha = GitObjects.commitSha(after, parent, author, date, subject, body)
        return History(commits + Commit(sha, parent, author, date, subject, body, head, after))
    }

    companion object {
        /** Replays [patches] from the empty tree. */
        fun replay(patches: List<ParsedPatch>): History =
            patches.fold(History()) { history, patch ->
                history.commit(patch.author, patch.date, patch.subject, patch.body, applyPatch(history.head, patch.files))
            }
    }
}

/** Hashes of git objects, so that the patches carry the same ids `git` would give them. */
object GitObjects {
    private const val FILE_MODE = "100644"
    private const val DIR_MODE = "40000"

    fun blobSha(content: String): String = hash("blob", content.toByteArray())

    fun treeSha(tree: Tree): String {
        val files = mutableMapOf<String, String>()
        val dirs = mutableMapOf<String, MutableMap<String, String>>()
        tree.forEach { (path, content) ->
            val slash = path.indexOf('/')
            if (slash < 0) files[path] = content
            else dirs.getOrPut(path.substring(0, slash)) { mutableMapOf() }[path.substring(slash + 1)] = content
        }
        // Git sorts a directory as if its name ended with '/'.
        val entries = files.map { (name, content) -> Triple(name, FILE_MODE, blobSha(content)) } +
            dirs.map { (name, sub) -> Triple("$name/", DIR_MODE, treeSha(sub)) }
        val body = java.io.ByteArrayOutputStream()
        entries.sortedWith { a, b -> compareBytes(a.first.toByteArray(), b.first.toByteArray()) }.forEach { (name, mode, sha) ->
            body.write("$mode ${name.removeSuffix("/")}\u0000".toByteArray())
            body.write(hexToBytes(sha))
        }
        return hash("tree", body.toByteArray())
    }

    fun commitSha(tree: Tree, parent: String?, author: Author, date: OffsetDateTime, subject: String, body: String): String {
        val ident = "${author.name} <${author.email}> ${date.toEpochSecond()} ${date.format(OFFSET)}"
        val text = buildString {
            append("tree ${treeSha(tree)}\n")
            if (parent != null) append("parent $parent\n")
            append("author $ident\n")
            append("committer $ident\n")
            append("\n")
            append(message(subject, body))
        }
        return hash("commit", text.toByteArray())
    }

    fun message(subject: String, body: String): String =
        if (body.isBlank()) "$subject\n" else "$subject\n\n${body.trimEnd()}\n"

    private fun hash(type: String, content: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update("$type ${content.size}\u0000".toByteArray())
        return digest.digest(content).joinToString("") { "%02x".format(it) }
    }

    private fun hexToBytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun compareBytes(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val d = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff)
            if (d != 0) return d
        }
        return a.size - b.size
    }

    private val OFFSET = DateTimeFormatter.ofPattern("xx", Locale.US)
}

/** A file's content split into lines; the last line may lack a newline. */
private class Lines(val lines: List<String>, val newlineAtEnd: Boolean) {
    companion object {
        fun of(content: String?): Lines {
            if (content.isNullOrEmpty()) return Lines(emptyList(), true)
            val newlineAtEnd = content.endsWith("\n")
            return Lines(content.removeSuffix("\n").split("\n"), newlineAtEnd)
        }
    }

    fun text(): String = if (lines.isEmpty()) "" else lines.joinToString("\n") + if (newlineAtEnd) "\n" else ""
}

/** A line of a hunk: ' ' context, '-' removed, '+' added. [noNewline] if it is the file's last line and lacks a newline. */
data class HunkLine(val op: Char, val text: String, val noNewline: Boolean = false)

data class Hunk(val oldStart: Int, val oldCount: Int, val newStart: Int, val newCount: Int, val lines: List<HunkLine>)

/** A change to one file. [oldPath] is null for a new file, [newPath] null for a deleted one. */
data class FileDiff(val oldPath: String?, val newPath: String?, val hunks: List<Hunk>)

data class ParsedPatch(
    val sha: String,
    val author: Author,
    val date: OffsetDateTime,
    val subject: String,
    val body: String,
    val files: List<FileDiff>,
)

object Diff {
    private const val CONTEXT = 3

    /** The unified diff hunks that turn [old] into [new]. */
    fun hunks(old: String?, new: String?): List<Hunk> {
        val a = Lines.of(old)
        val b = Lines.of(new)
        // Compare the last lines including whether they end with a newline.
        val x = a.lines.mapIndexed { i, s -> if (i == a.lines.lastIndex && !a.newlineAtEnd) "$s\u0000" else s }
        val y = b.lines.mapIndexed { i, s -> if (i == b.lines.lastIndex && !b.newlineAtEnd) "$s\u0000" else s }
        val ops = editScript(x, y)
        val hunks = mutableListOf<Hunk>()
        var i = 0
        while (i < ops.size) {
            if (ops[i].op == ' ') { i++; continue }
            // A hunk runs from CONTEXT lines before the first change to CONTEXT lines after the last change
            // that is no more than 2 * CONTEXT lines from the next one.
            val start = maxOf(0, i - CONTEXT)
            var end = i
            while (true) {
                while (end < ops.size && ops[end].op != ' ') end++
                var next = end
                while (next < ops.size && ops[next].op == ' ') next++
                if (next < ops.size && next - end <= 2 * CONTEXT) end = next else break
            }
            val stop = minOf(ops.size, end + CONTEXT)
            val slice = ops.subList(start, stop)
            val oldStart = slice.first().oldIndex
            val newStart = slice.first().newIndex
            val lines = slice.map { op ->
                val noNewline = op.text.endsWith("\u0000")
                HunkLine(op.op, op.text.removeSuffix("\u0000"), noNewline)
            }
            hunks += Hunk(
                oldStart = oldStart,
                oldCount = lines.count { it.op != '+' },
                newStart = newStart,
                newCount = lines.count { it.op != '-' },
                lines = lines,
            )
            i = stop
        }
        return hunks
    }

    private data class Op(val op: Char, val text: String, val oldIndex: Int, val newIndex: Int)

    /** Longest common subsequence; the files are small. */
    private fun editScript(a: List<String>, b: List<String>): List<Op> {
        val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val ops = mutableListOf<Op>()
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            when {
                i < a.size && j < b.size && a[i] == b[j] -> { ops += Op(' ', a[i], i, j); i++; j++ }
                // Removals before additions, like git.
                j == b.size || (i < a.size && lcs[i + 1][j] >= lcs[i][j + 1]) -> { ops += Op('-', a[i], i, j); i++ }
                else -> { ops += Op('+', b[j], i, j); j++ }
            }
        }
        return ops
    }
}

/** Writes and reads patches in the mbox format of `git format-patch --stdout`. */
object Mbox {
    private val DATE = DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss xx", Locale.US)
    private const val FROM_DATE = "Mon Sep 17 00:00:00 2001"
    private val FROM_LINE = Regex("""^From ([0-9a-f]{40}) $FROM_DATE$""")
    private val HUNK_HEADER = Regex("""^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@.*$""")
    private val PATCH_PREFIX = Regex("""^\s*(\[[^]]*]\s*)+""")

    fun format(commits: List<Commit>): String = buildString {
        commits.forEachIndexed { index, commit ->
            val prefix = if (commits.size == 1) "[PATCH]" else "[PATCH ${index + 1}/${commits.size}]"
            append("From ${commit.sha} $FROM_DATE\n")
            append("From: ${encodeWord(commit.author.name)} <${commit.author.email}>\n")
            append("Date: ${commit.date.format(DATE)}\n")
            append("Subject: $prefix ${encodeWord(commit.subject)}\n")
            append("MIME-Version: 1.0\n")
            append("Content-Type: text/plain; charset=UTF-8\n")
            append("Content-Transfer-Encoding: 8bit\n")
            append("\n")
            if (commit.body.isNotBlank()) append(commit.body.trimEnd()).append("\n")
            append("---\n")
            val paths = (commit.before.keys + commit.after.keys).filter { commit.before[it] != commit.after[it] }.sorted()
            val diffs = paths.map { it to Diff.hunks(commit.before[it], commit.after[it]) }
            diffStat(diffs, commit).forEach { append(it).append("\n") }
            append("\n")
            diffs.forEach { (path, hunks) -> appendFileDiff(path, commit.before[path], commit.after[path], hunks) }
            append("-- \n")
            append("Trackday Planner\n")
            append("\n")
        }
    }

    private fun diffStat(diffs: List<Pair<String, List<Hunk>>>, commit: Commit): List<String> {
        val width = diffs.maxOfOrNull { it.first.length } ?: 0
        val lines = diffs.map { (path, hunks) ->
            val adds = hunks.sumOf { h -> h.lines.count { it.op == '+' } }
            val dels = hunks.sumOf { h -> h.lines.count { it.op == '-' } }
            " ${path.padEnd(width)} | ${adds + dels} ${"+".repeat(minOf(adds, 50))}${"-".repeat(minOf(dels, 50))}".trimEnd()
        }
        val adds = diffs.sumOf { (_, hunks) -> hunks.sumOf { h -> h.lines.count { it.op == '+' } } }
        val dels = diffs.sumOf { (_, hunks) -> hunks.sumOf { h -> h.lines.count { it.op == '-' } } }
        val summary = buildString {
            append(" ${diffs.size} file${if (diffs.size == 1) "" else "s"} changed")
            if (adds > 0 || dels == 0) append(", $adds insertion${if (adds == 1) "" else "s"}(+)")
            if (dels > 0) append(", $dels deletion${if (dels == 1) "" else "s"}(-)")
        }
        val modes = diffs.mapNotNull { (path, _) ->
            when {
                commit.before[path] == null -> " create mode 100644 $path"
                commit.after[path] == null -> " delete mode 100644 $path"
                else -> null
            }
        }
        return lines + summary + modes
    }

    private fun StringBuilder.appendFileDiff(path: String, old: String?, new: String?, hunks: List<Hunk>) {
        val oldSha = if (old == null) "0".repeat(7) else GitObjects.blobSha(old).take(7)
        val newSha = if (new == null) "0".repeat(7) else GitObjects.blobSha(new).take(7)
        append("diff --git a/$path b/$path\n")
        when {
            old == null -> append("new file mode 100644\nindex $oldSha..$newSha\n")
            new == null -> append("deleted file mode 100644\nindex $oldSha..$newSha\n")
            else -> append("index $oldSha..$newSha 100644\n")
        }
        append(if (old == null) "--- /dev/null\n" else "--- a/$path\n")
        append(if (new == null) "+++ /dev/null\n" else "+++ b/$path\n")
        hunks.forEach { h ->
            append("@@ -${range(h.oldStart, h.oldCount)} +${range(h.newStart, h.newCount)} @@\n")
            h.lines.forEach { line ->
                append(line.op).append(line.text).append("\n")
                if (line.noNewline) append("\\ No newline at end of file\n")
            }
        }
    }

    /** Git's hunk ranges are 1-based, and an empty range names the line before it. */
    private fun range(start: Int, count: Int) = when (count) {
        0 -> "$start,0"
        1 -> "${start + 1}"
        else -> "${start + 1},$count"
    }

    fun parse(text: String): List<ParsedPatch> {
        val lines = text.replace("\r\n", "\n").split("\n")
        val starts = lines.indices.filter { FROM_LINE.matches(lines[it]) }
        return starts.mapIndexed { n, start ->
            val end = starts.getOrElse(n + 1) { lines.size }
            parseOne(lines.subList(start, end))
        }
    }

    private fun parseOne(lines: List<String>): ParsedPatch {
        val sha = FROM_LINE.matchEntire(lines[0])!!.groupValues[1]
        val headers = mutableMapOf<String, String>()
        var i = 1
        var lastKey: String? = null
        while (i < lines.size && lines[i].isNotEmpty()) {
            val line = lines[i]
            if ((line.startsWith(" ") || line.startsWith("\t")) && lastKey != null) {
                headers[lastKey] = headers[lastKey] + " " + line.trim()
            } else {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    lastKey = line.substring(0, colon).lowercase()
                    headers[lastKey] = line.substring(colon + 1).trim()
                }
            }
            i++
        }
        i++
        val bodyLines = mutableListOf<String>()
        while (i < lines.size && lines[i] != "---" && !lines[i].startsWith("diff --git ")) bodyLines += lines[i++]

        val files = mutableListOf<FileDiff>()
        while (i < lines.size) {
            if (!lines[i].startsWith("diff --git ")) { i++; continue }
            var oldPath: String? = null
            var newPath: String? = null
            var isNew = false
            var isDeleted = false
            i++
            while (i < lines.size && !lines[i].startsWith("@@") && !lines[i].startsWith("diff --git ")) {
                val line = lines[i]
                when {
                    line.startsWith("new file mode") -> isNew = true
                    line.startsWith("deleted file mode") -> isDeleted = true
                    line.startsWith("--- ") -> oldPath = path(line.substring(4))
                    line.startsWith("+++ ") -> newPath = path(line.substring(4))
                }
                i++
            }
            val hunks = mutableListOf<Hunk>()
            while (i < lines.size && lines[i].startsWith("@@")) {
                val m = HUNK_HEADER.matchEntire(lines[i]) ?: throw PatchException("Bad hunk header: ${lines[i]}")
                val oldCount = m.groupValues[2].ifEmpty { "1" }.toInt()
                val newCount = m.groupValues[4].ifEmpty { "1" }.toInt()
                val oldStart = m.groupValues[1].toInt().let { if (oldCount == 0) it else it - 1 }
                val newStart = m.groupValues[3].toInt().let { if (newCount == 0) it else it - 1 }
                i++
                val hunkLines = mutableListOf<HunkLine>()
                var oldSeen = 0
                var newSeen = 0
                while (oldSeen < oldCount || newSeen < newCount) {
                    if (i >= lines.size) throw PatchException("Patch ends in the middle of a hunk")
                    val line = lines[i++]
                    if (line.startsWith("\\")) {
                        if (hunkLines.isNotEmpty()) hunkLines[hunkLines.lastIndex] = hunkLines.last().copy(noNewline = true)
                        continue
                    }
                    val op = line.firstOrNull() ?: ' '
                    if (op != ' ' && op != '-' && op != '+') throw PatchException("Bad hunk line: $line")
                    hunkLines += HunkLine(op, line.drop(1))
                    if (op != '+') oldSeen++
                    if (op != '-') newSeen++
                }
                if (i < lines.size && lines[i].startsWith("\\")) {
                    hunkLines[hunkLines.lastIndex] = hunkLines.last().copy(noNewline = true)
                    i++
                }
                hunks += Hunk(oldStart, oldCount, newStart, newCount, hunkLines)
            }
            files += FileDiff(if (isNew) null else oldPath, if (isDeleted) null else newPath, hunks)
        }

        return ParsedPatch(
            sha = sha,
            author = parseAuthor(decodeWords(headers["from"] ?: "")),
            date = OffsetDateTime.parse(headers["date"] ?: throw PatchException("Patch $sha has no date"), DATE),
            subject = decodeWords(headers["subject"] ?: "").replace(PATCH_PREFIX, "").trim(),
            body = bodyLines.joinToString("\n").trim(),
            files = files,
        )
    }

    private fun path(raw: String): String? {
        val p = raw.substringBefore('\t')
        return when {
            p == "/dev/null" -> null
            p.startsWith("a/") || p.startsWith("b/") -> p.substring(2)
            else -> p
        }
    }

    private fun parseAuthor(from: String): Author {
        val m = Regex("""^(.*?)\s*<([^>]*)>$""").matchEntire(from.trim())
        return if (m != null) Author(m.groupValues[1].trim().removeSurrounding("\""), m.groupValues[2])
        else Author(from.trim(), "")
    }

    /**
     * RFC 2047 encoding of a header value, only when it isn't plain ASCII. Spaces are written "=20" like git
     * does, as pr.pico.sh decodes subjects as plain quoted-printable, where "_" stays "_".
     */
    fun encodeWord(text: String): String {
        if (text.all { it.code in 0x20..0x7e } && !text.contains("=?")) return text
        val encoded = text.toByteArray().joinToString("") { byte ->
            val c = byte.toInt() and 0xff
            when {
                c in 0x30..0x39 || c in 0x41..0x5a || c in 0x61..0x7a || c.toChar() in "!*+-/" -> c.toChar().toString()
                else -> "=%02X".format(c)
            }
        }
        return "=?UTF-8?q?$encoded?="
    }

    private val ENCODED_WORD = Regex("""=\?([^?]+)\?([qQbB])\?([^?]*)\?=""")

    fun decodeWords(text: String): String {
        // Whitespace between two encoded words is not part of the text.
        val joined = text.replace(Regex("""\?=\s+=\?"""), "?==?")
        return ENCODED_WORD.replace(joined) { m ->
            val charset = charset(m.groupValues[1])
            val data = m.groupValues[3]
            val bytes = if (m.groupValues[2].equals("b", ignoreCase = true)) {
                Base64.getDecoder().decode(data)
            } else {
                val out = java.io.ByteArrayOutputStream()
                var k = 0
                while (k < data.length) {
                    val c = data[k]
                    when {
                        c == '_' -> { out.write(' '.code); k++ }
                        c == '=' && k + 2 <= data.lastIndex -> {
                            out.write(data.substring(k + 1, k + 3).toInt(16)); k += 3
                        }
                        else -> { out.write(c.code); k++ }
                    }
                }
                out.toByteArray()
            }
            String(bytes, charset)
        }
    }
}

/** Applies [files] to [tree]. Throws [PatchException] if a hunk doesn't fit. */
fun applyPatch(tree: Tree, files: List<FileDiff>): Tree {
    val result = tree.toMutableMap()
    for (file in files) {
        val path = file.newPath ?: file.oldPath ?: throw PatchException("A file in the patch has no name")
        if (file.oldPath == null && tree.containsKey(path)) throw PatchException("$path already exists")
        if (file.oldPath != null && !tree.containsKey(file.oldPath)) throw PatchException("${file.oldPath} doesn't exist")
        val old = Lines.of(file.oldPath?.let { tree[it] })
        val lines = old.lines.toMutableList()
        var newlineAtEnd = old.newlineAtEnd
        var offset = 0
        for (hunk in file.hunks) {
            val from = hunk.lines.filter { it.op != '+' }.map { it.text }
            val to = hunk.lines.filter { it.op != '-' }.map { it.text }
            val expected = hunk.oldStart + offset
            val at = findBlock(lines, from, expected) ?: throw PatchException("A change to $path doesn't fit")
            repeat(from.size) { lines.removeAt(at) }
            lines.addAll(at, to)
            offset += to.size - from.size
            if (at + to.size == lines.size) {
                val last = hunk.lines.lastOrNull { it.op != '-' }
                newlineAtEnd = last == null || !last.noNewline
            }
        }
        if (file.oldPath != null && file.oldPath != path) result.remove(file.oldPath)
        if (file.newPath == null) result.remove(path)
        else result[path] = Lines(lines, newlineAtEnd).text()
    }
    return result
}

private fun findBlock(lines: List<String>, block: List<String>, expected: Int): Int? {
    fun fits(at: Int) = at >= 0 && at + block.size <= lines.size && (block.indices).all { lines[at + it] == block[it] }
    if (fits(expected)) return expected
    for (distance in 1..lines.size) {
        if (fits(expected - distance)) return expected - distance
        if (fits(expected + distance)) return expected + distance
    }
    return null
}

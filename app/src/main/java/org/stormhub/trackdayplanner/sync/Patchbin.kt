package org.stormhub.trackdayplanner.sync

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** pr.pico.sh answered with an error, e.g. because of its rate limit. */
class PatchbinException(message: String) : Exception(message)

/** A patch request on pr.pico.sh, written `{repo}:{slug}`. */
data class PatchbinTarget(val repo: String, val slug: String) {
    override fun toString() = "$repo:$slug"

    companion object {
        /** No dots, as pr.pico.sh reads a slug ending in ".2" or ".patch" as a revision or a format. */
        private val PATTERN = Regex("""^([A-Za-z0-9_-]+):([A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*)$""")

        fun parse(text: String): PatchbinTarget? =
            PATTERN.matchEntire(text.trim())?.let { PatchbinTarget(it.groupValues[1], it.groupValues[2]) }
    }
}

/**
 * The SSH interface of pr.pico.sh (https://github.com/picosh/patchbin). Each push is a new patchset (revision)
 * holding the whole history, so the latest revision pushed with the app's key is the current state.
 */
class Patchbin(private val host: String = "pr.pico.sh") {

    fun <T> connect(block: (Connection) -> T): T {
        val jsch = JSch()
        jsch.addIdentity("trackday-planner", PicoKey.PRIVATE.toByteArray(), PicoKey.PUBLIC.toByteArray(), null)
        jsch.setKnownHosts(ByteArrayInputStream(PicoKey.KNOWN_HOSTS.toByteArray()))
        val session = jsch.getSession("trackday-planner", host, 22).apply {
            setConfig("StrictHostKeyChecking", "yes")
            setConfig("PreferredAuthentications", "publickey")
            setConfig("server_host_key", "ssh-ed25519")
            setConfig("kex", "curve25519-sha256,curve25519-sha256@libssh.org,ecdh-sha2-nistp256")
            timeout = TIMEOUT_MILLIS
        }
        session.connect(TIMEOUT_MILLIS)
        try {
            return block(Connection(session))
        } finally {
            session.disconnect()
        }
    }

    class Connection internal constructor(private val session: Session) {
        /** Runs [command] with [stdin] and returns what it prints. Throws [PatchbinException] if it fails. */
        fun run(command: String, stdin: ByteArray = ByteArray(0)): String {
            val channel = session.openChannel("exec") as ChannelExec
            val err = ByteArrayOutputStream()
            channel.setCommand(command)
            channel.setInputStream(ByteArrayInputStream(stdin))
            channel.setErrStream(err)
            val out = channel.inputStream
            channel.connect(TIMEOUT_MILLIS)
            try {
                val text = String(out.readBytes())
                while (!channel.isClosed) Thread.sleep(10)
                if (channel.exitStatus != 0) {
                    val message = stripAnsi(err.toString().ifBlank { text }).trim().removePrefix("err: ")
                    throw PatchbinException(message.ifEmpty { "\"$command\" failed" })
                }
                return stripAnsi(text)
            } finally {
                channel.disconnect()
            }
        }

        /** The history of [target] as last pushed with the app's key; empty if it never pushed there. */
        fun load(target: PatchbinTarget): History {
            val show = try {
                run("show $target")
            } catch (e: PatchbinException) {
                if (e.message.orEmpty().startsWith("cannot find PR")) return History()
                throw e
            }
            for (rev in ownRevisions(show).sortedDescending()) {
                val patches = Mbox.parse(run("pull $target $rev"))
                if (patches.isNotEmpty()) return History.replay(patches)
            }
            return History()
        }

        /** Pushes [history] as a new revision of [target], creating the patch request if needed. */
        fun push(target: PatchbinTarget, history: History) {
            require(history.commits.isNotEmpty())
            run(target.toString(), Mbox.format(history.commits).toByteArray())
        }
    }

    companion object {
        private const val TIMEOUT_MILLIS = 30_000

        init {
            // Android has no Ed25519 or X25519 in its JCA providers, so use Bouncy Castle's.
            JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519")
            JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
            JSch.setConfig("xdh", "com.jcraft.jsch.bc.XDH")
        }

        /** The name pr.pico.sh shows for the app's key: the first 4 bytes of the SHA-256 of the key, in hex. */
        val USER_NAME: String = MessageDigest.getInstance("SHA-256").digest(PicoKey.PUBLIC.toByteArray())
            .take(4).joinToString("") { "%02x".format(it) }

        private val ANSI = Regex("""\u001B\[[0-9;]*m""")
        private val REVISION_ROW = Regex("""^\s*v(\d+)\s+\S+\s+([0-9a-f]{8})\s""")

        fun stripAnsi(text: String) = text.replace(ANSI, "")

        /** The revisions in the output of `show` that were pushed with the app's key. */
        fun ownRevisions(show: String, userName: String = USER_NAME): List<Int> =
            stripAnsi(show).lines().mapNotNull { REVISION_ROW.find(it) }
                .filter { it.groupValues[2] == userName }
                .map { it.groupValues[1].toInt() }
    }
}

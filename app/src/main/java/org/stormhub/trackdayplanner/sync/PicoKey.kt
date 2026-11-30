package org.stormhub.trackdayplanner.sync

import org.stormhub.trackdayplanner.BuildConfig

/**
 * The SSH key the app pushes to pr.pico.sh with. It is built into the app, so every install is the same user
 * there, and only patchsets pushed with this key are read back.
 */
internal object PicoKey {
    /** Read from pico-key.txt in the project when the app is built; kept out of git. */
    val PRIVATE: String = BuildConfig.PICO_PRIVATE_KEY

    /** As pr.pico.sh stores it: type and key, no comment. */
    const val PUBLIC = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIMyiUYwOOD0BjoAYnQNyEdW/9LxRUaIW69krOnZ2ZK+M"

    /** pr.pico.sh's host key, so that the app only talks to the real server. */
    const val KNOWN_HOSTS = "pr.pico.sh ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAICs5yo7HMZY5iMuKhicjDdtH+tKdq+wsfy8b9PMGXCMZ\n"
}

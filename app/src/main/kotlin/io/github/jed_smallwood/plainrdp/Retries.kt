package io.github.jed_smallwood.plainrdp

/**
 * When a session that lost its connection tries again: at once, then with
 * growing pauses, until it has failed too often. It waits while the app is
 * out of sight, since Android may have taken the network away, and starts
 * afresh when the app is back.
 */
class Retries(
    private val pauses: List<Long> = listOf(0, 1000, 2000, 3000, 5000, 5000, 5000, 5000),
) {
    // Everything here is guarded by this, and it's what next() waits on.
    private val lock = Object()
    private var visible = true
    private var stopped = false
    private var used = 0

    /** Whether the user can see the app. */
    fun setVisible(now: Boolean) = synchronized(lock) {
        if (now && !visible) used = 0
        visible = now
        lock.notifyAll()
    }

    /** Blocks until it's time to try, and returns true; or returns false to give up. */
    fun next(first: Boolean): Boolean = synchronized(lock) {
        if (first) used = 0
        val asked = System.nanoTime()
        while (!stopped) {
            if (!visible) {
                lock.wait()
                continue
            }
            val pause = pauses.getOrNull(used) ?: return false
            val left = pause - (System.nanoTime() - asked) / 1_000_000
            if (left <= 0) {
                used++
                return true
            }
            lock.wait(left)
        }
        false
    }

    fun stop() = synchronized(lock) {
        stopped = true
        lock.notifyAll()
    }
}

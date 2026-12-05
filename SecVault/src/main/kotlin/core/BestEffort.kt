package core

/**
 * Runs [block] and ignores any exception, for work whose failure doesn't matter (focusing a field that may not be
 * on screen yet, deleting a file that may already be gone, notifying a listener). Prefer handling the error wherever
 * a failure would leave things in a wrong state.
 */
inline fun bestEffort(block: () -> Unit) {
    try {
        block()
    } catch (_: Exception) {
    }
}

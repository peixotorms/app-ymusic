package io.ymusic.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** The two sources the app browses, each with its own likes, Kids list, playlists, downloads and history. */
enum class AppMode(val key: String) {
    Music("music"),
    Video("video"),
    ;

    companion object {
        fun of(key: String?): AppMode? = entries.firstOrNull { it.key == key }
    }
}

/** The mode on screen, and the mode each queue was started in. */
class ModeTracker(initial: AppMode = AppMode.Music) {
    val current = MutableStateFlow(initial)

    private val queueModes = LinkedHashMap<String, AppMode>()

    /** A queue takes the mode on screen when it starts; [override] is a surface with its own mode (the car). */
    fun onQueueStarted(queueId: String, override: AppMode? = null) {
        if (queueId in queueModes) return
        queueModes[queueId] = override ?: pendingOverride ?: current.value
        pendingOverride = null
        if (pendingUntracked) untracked += queueId
        pendingUntracked = false
        while (queueModes.size > 16) queueModes.remove(queueModes.keys.first())
    }

    /** Set just before a queue is started from a surface that is not the app's screen. */
    var pendingOverride: AppMode? = null

    /** Set just before starting a queue whose plays stay out of History (Shorts). */
    var pendingUntracked = false

    private val untracked = HashSet<String>()

    fun isUntracked(queueId: String?): Boolean = queueId != null && queueId in untracked

    fun ofQueue(queueId: String?): AppMode = queueId?.let { queueModes[it] } ?: current.value
}

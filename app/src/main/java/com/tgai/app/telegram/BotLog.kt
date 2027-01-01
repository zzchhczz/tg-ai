package com.tgai.app.telegram

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class LogEntry(
    val time: Long,
    val level: Level,
    val text: String,
) {
    enum class Level { DEBUG, INFO, OK, WARN, ERROR }
}

/** In-app event journal shown on the Bot screen — no terminal or logcat needed. */
object BotLog {
    private const val MAX_ENTRIES = 300

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries

    fun add(level: LogEntry.Level, text: String) {
        val entry = LogEntry(System.currentTimeMillis(), level, text)
        _entries.update { current -> (listOf(entry) + current).take(MAX_ENTRIES) }
    }

    fun info(text: String) = add(LogEntry.Level.INFO, text)
    fun ok(text: String) = add(LogEntry.Level.OK, text)
    fun warn(text: String) = add(LogEntry.Level.WARN, text)
    fun error(text: String) = add(LogEntry.Level.ERROR, text)
    fun debug(text: String) = add(LogEntry.Level.DEBUG, text)

    fun clear() {
        _entries.value = emptyList()
    }
}

package com.sonora.audio.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app diagnostics log (Phase 8): a bounded in-memory ring buffer of
 * timestamped events (scan results, playback errors, source failures,
 * cache jobs). Viewable, copyable and shareable from Settings. Nothing
 * leaves the device unless the user explicitly shares it.
 */
object DiagLog {
    private const val MAX_ENTRIES = 200
    private val entries = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized
    fun log(tag: String, message: String) {
        entries.addLast("${fmt.format(Date())} [$tag] $message")
        while (entries.size > MAX_ENTRIES) entries.removeFirst()
    }

    @Synchronized
    fun text(): String =
        if (entries.isEmpty()) "No log entries yet."
        else entries.joinToString("\n")

    @Synchronized
    fun size(): Int = entries.size

    @Synchronized
    fun clear() { entries.clear() }
}

package io.github.wgquic.android.data

import android.util.Log
import io.github.wgquic.android.model.LogEntry
import io.github.wgquic.android.model.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object LogStore {
    private const val MAX_ENTRIES = 1000
    private val nextId = AtomicLong(1L)
    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>(MAX_ENTRIES)
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun d(tag: String, message: String) = append(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = append(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String) = append(LogLevel.WARN, tag, message)
    fun e(tag: String, message: String) = append(LogLevel.ERROR, tag, message)

    fun append(level: LogLevel, tag: String, message: String, mirrorToLogcat: Boolean = true) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        if (mirrorToLogcat) {
            when (level) {
                LogLevel.DEBUG -> Log.d(tag, clean)
                LogLevel.INFO -> Log.i(tag, clean)
                LogLevel.WARN -> Log.w(tag, clean)
                LogLevel.ERROR -> Log.e(tag, clean)
            }
        }
        val entry = LogEntry(
            id = nextId.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = clean,
        )
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _entries.value = buffer.toList()
        }
    }

    fun appendNativeLines(raw: String) {
        if (raw.isBlank()) return
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                val lower = line.lowercase()
                val level = when {
                    lower.contains("error:") ||
                        lower.contains("error=") ||
                        lower.contains("failed") ||
                        lower.contains("fatal") ||
                        lower.contains("panic") -> LogLevel.ERROR
                    lower.contains("warning") ||
                        lower.contains("warn") ||
                        lower.contains("fallback") ||
                        lower.contains("timeout") ||
                        lower.contains("closed") ||
                        lower.contains("drop") -> LogLevel.WARN
                    else -> LogLevel.INFO
                }
                // Go's jni_shim.c already writes to Android Logcat; only store in-app here.
                append(level, "wg-quic-go", line, mirrorToLogcat = false)
            }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    fun exportText(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return _entries.value.joinToString("\n") { entry ->
            "${fmt.format(Date(entry.timestampMillis))} [${entry.level.name.first()}/${entry.tag}] ${entry.message}"
        }
    }
}

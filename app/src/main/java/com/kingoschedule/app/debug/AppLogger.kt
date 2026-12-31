package com.kingoschedule.app.debug

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class LogEntry(
    val time: String,
    val level: String, // I / W / E
    val tag: String,
    val message: String
) {
    fun formatLine(): String = "[$time][$level][$tag] $message"
}

/**
 * 全局实时调试日志器：
 * 1. 同步写入 Android Logcat（过滤标签 KingoApp 即可查看全部日志）
 * 2. 缓存在内存环形队列（最多保留 300 条），供 App 内「调试日志」面板实时查看与一键复制。
 */
object AppLogger {

    private const val MAX_ENTRIES = 300
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>(MAX_ENTRIES)

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun i(tag: String, message: String) {
        runCatching { Log.i("KingoApp/$tag", message) }
        append("I", tag, message)
    }

    fun w(tag: String, message: String) {
        runCatching { Log.w("KingoApp/$tag", message) }
        append("W", tag, message)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        val full = if (throwable != null) "$message | ${throwable.javaClass.simpleName}: ${throwable.message}" else message
        runCatching { Log.e("KingoApp/$tag", full, throwable) }
        append("E", tag, full)
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _logs.value = emptyList()
        }
    }

    fun exportAsText(): String {
        val snapshot = _logs.value
        if (snapshot.isEmpty()) return "(暂无日志)"
        return snapshot.joinToString("\n") { it.formatLine() }
    }

    private fun append(level: String, tag: String, message: String) {
        val ts = runCatching { LocalTime.now().format(timeFmt) }.getOrDefault("--:--:--")
        val entry = LogEntry(ts, level, tag, message)
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _logs.value = buffer.toList()
        }
    }
}

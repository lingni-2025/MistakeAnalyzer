package com.mistake.analyzer.util

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 启动轨迹记录。
 *
 * 如果崩溃发生在异常处理器安装之前（类加载失败、ContentProvider 初始化、原生崩溃），
 * 堆栈就抓不到任何东西。这里在每个关键节点往文件追加一行，
 * 崩溃后仍能从"最后到达哪一步"推断出问题位置。
 */
object StartupTrace {

    private const val DIR_NAME = "crash"
    private const val FILE_NAME = "startup_trace.txt"

    /** 超过这个大小就清空重来，避免文件无限增长。 */
    private const val MAX_BYTES = 64 * 1024

    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA)

    fun beginSession(context: Context, sessionLabel: String) {
        append(context, "")
        append(context, "===== 启动 $sessionLabel =====")
    }

    fun mark(context: Context, step: String) {
        append(context, "${timeFormat.format(Date())}  $step")
    }

    private fun append(context: Context, line: String) {
        runCatching {
            val file = traceFile(context)
            file.parentFile?.mkdirs()
            if (file.isFile && file.length() > MAX_BYTES) file.delete()
            file.appendText(line + "\n")
        }
    }

    /** 读取最后若干行，供崩溃报告页展示。 */
    fun tail(context: Context, lines: Int = 80): String? {
        val file = traceFile(context)
        if (!file.isFile) return null
        return runCatching {
            file.readLines().takeLast(lines).joinToString("\n")
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clear(context: Context) {
        runCatching { traceFile(context).delete() }
    }

    private fun traceFile(context: Context): File =
        File(File(context.filesDir, DIR_NAME), FILE_NAME)
}

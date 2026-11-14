package com.mistake.analyzer.util

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃日志记录。
 *
 * 安装时机非常关键：系统会在 `Application.onCreate()` **之前**先初始化所有 ContentProvider，
 * 如果崩溃发生在那个阶段，在 onCreate 里装的捕获器就永远等不到机会。
 * 因此 [install] 必须在 `Application.attachBaseContext()` 中调用。
 *
 * 日志同时写入两个地方：
 * - logcat（`adb logcat -s MistakeCrash:V`），便于用电脑直接抓取
 * - 应用私有目录，下次启动时由 CrashActivity 显示
 */
object CrashReporter {

    const val LOG_TAG = "MistakeCrash"

    private const val DIR_NAME = "crash"
    private const val FILE_NAME = "latest_crash.txt"

    @Volatile
    private var installed = false

    /** 安装全局异常捕获与未捕获异常兜底。应当尽早在 attachBaseContext 中调用。 */
    fun install(context: Context) {
        if (installed) return
        installed = true

        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { report(appContext, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun report(context: Context, thread: Thread, throwable: Throwable) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        val stackTrace = StringWriter().also { writer ->
            PrintWriter(writer).use { throwable.printStackTrace(it) }
        }.toString()

        val text = buildString {
            appendLine("发生时间：$timestamp")
            appendLine("线程：${thread.name}")
            appendLine("异常类型：${throwable.javaClass.name}")
            appendLine("异常信息：${throwable.message}")
            appendLine()
            appendLine("设备：${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("系统：Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
            appendLine()
            appendLine("---------- 完整堆栈 ----------")
            append(stackTrace)
        }

        // 先写 logcat：即使文件写入失败，用 adb 也能抓到
        Log.e(LOG_TAG, text)

        runCatching {
            val target = crashFile(context)
            target.parentFile?.mkdirs()
            target.writeText(text)
        }
    }

    fun readLatest(context: Context): String? {
        val file = crashFile(context)
        if (!file.isFile) return null
        return runCatching { file.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clear(context: Context) {
        runCatching { crashFile(context).delete() }
    }

    private fun crashFile(context: Context): File =
        File(File(context.filesDir, DIR_NAME), FILE_NAME)
}

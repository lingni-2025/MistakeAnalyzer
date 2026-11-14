package com.mistake.analyzer

import android.app.Application
import android.content.Context
import com.mistake.analyzer.ai.AiService
import com.mistake.analyzer.data.AiSettings
import com.mistake.analyzer.data.MistakeDao
import com.mistake.analyzer.data.MistakeRepository
import com.mistake.analyzer.util.CrashReporter
import com.mistake.analyzer.util.StartupTrace

class MistakeApp : Application() {

    val repository: MistakeRepository by lazy { MistakeRepository(MistakeDao(this)) }

    val aiSettings: AiSettings by lazy { AiSettings(this) }

    val aiService: AiService by lazy { AiService(aiSettings) }

    /**
     * 在 attachBaseContext 而不是 onCreate 中安装崩溃捕获与轨迹记录。
     *
     * 系统初始化 ContentProvider 的时机早于 Application.onCreate，
     * 只有放在这里才能覆盖到那个阶段发生的崩溃。
     */
    override fun attachBaseContext(base: Context) {
        StartupTrace.beginSession(base, "Application.attachBaseContext")
        CrashReporter.install(base)
        StartupTrace.mark(base, "崩溃捕获已安装")
        super.attachBaseContext(base)
        StartupTrace.mark(base, "attachBaseContext 完成")
    }

    override fun onCreate() {
        StartupTrace.mark(this, "Application.onCreate 开始")
        super.onCreate()
        instance = this
        StartupTrace.mark(this, "Application.onCreate 完成")
    }

    companion object {
        lateinit var instance: MistakeApp
            private set
    }
}

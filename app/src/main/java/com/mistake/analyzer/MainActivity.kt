package com.mistake.analyzer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mistake.analyzer.ui.CrashActivity
import com.mistake.analyzer.ui.MistakeAppRoot
import com.mistake.analyzer.ui.theme.MistakeAnalyzerTheme
import com.mistake.analyzer.util.CrashReporter
import com.mistake.analyzer.util.StartupTrace

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StartupTrace.mark(this, "MainActivity.onCreate 开始")

        // 上一次启动崩溃过的话，先展示崩溃报告。
        // 这一步刻意放在任何 UI 初始化之前，即使崩溃点就在下面的 Compose 代码里也能拦住。
        val crash = CrashReporter.readLatest(this)
        if (crash != null) {
            StartupTrace.mark(this, "检测到上次崩溃记录，跳转崩溃报告页")
            startActivity(Intent(this, CrashActivity::class.java))
            finish()
            return
        }

        enableEdgeToEdge()
        StartupTrace.mark(this, "enableEdgeToEdge 完成")

        setContent {
            StartupTrace.mark(this, "setContent 内容块开始执行")
            MistakeAnalyzerTheme {
                MistakeAppRoot()
            }
        }
        StartupTrace.mark(this, "setContent 调用完成")
    }
}

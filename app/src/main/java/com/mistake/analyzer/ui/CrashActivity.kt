package com.mistake.analyzer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.mistake.analyzer.util.CrashReporter
import com.mistake.analyzer.util.StartupTrace

/**
 * 崩溃报告界面。
 *
 * 刻意只用最原始的 View 实现、不依赖 Compose —— 崩溃很可能就发生在 Compose 初始化阶段，
 * 这个界面必须在那样的前提下依然能正常显示。
 */
class CrashActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crash = CrashReporter.readLatest(this)
        val trace = StartupTrace.tail(this)

        val report = buildString {
            appendLine("========== 崩溃堆栈 ==========")
            appendLine(crash ?: "（没有捕获到异常堆栈，很可能是原生崩溃或类加载失败）")
            appendLine()
            appendLine("========== 启动轨迹（最后到达的步骤） ==========")
            appendLine(trace ?: "（没有轨迹记录，说明崩溃发生在 attachBaseContext 之前）")
        }

        val headline = TextView(this).apply {
            text = "应用上次启动时崩溃了\n请把下面的内容发给开发者"
            textSize = 16f
            setPadding(32, 40, 32, 16)
        }

        val body = TextView(this).apply {
            text = report
            textSize = 11f
            setTextIsSelectable(true)
            setPadding(32, 0, 32, 32)
        }

        val scroll = ScrollView(this).apply { addView(body) }

        val copyButton = Button(this).apply {
            text = "复制全部内容"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("崩溃日志", report))
                Toast.makeText(this@CrashActivity, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }
        }

        val dismissButton = Button(this).apply {
            text = "清除日志并重新打开应用"
            setOnClickListener {
                CrashReporter.clear(this@CrashActivity)
                StartupTrace.clear(this@CrashActivity)
                finish()
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(headline, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(copyButton, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(dismissButton, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        setContentView(root)
    }
}

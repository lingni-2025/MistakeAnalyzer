package com.mistake.analyzer.util

/**
 * 规范化 OCR 的原始输出。
 *
 * 识别结果常带整行空白、行首行尾零散空格、以及全角空格，
 * 直接填进输入框会很乱。这里只做保守清理：
 * **不合并跨行内容**——题目本身就是分行的，合并反而破坏结构。
 */
object OcrTextCleaner {

    /** 全角空格。中文 OCR 经常把它当普通空格输出。 */
    private const val IDEOGRAPHIC_SPACE = '\u3000'

    fun clean(raw: String): String {
        return raw.lineSequence()
            .map { normalizeLine(it) }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /** 行内连续空白压成一个半角空格，再去掉首尾空白。 */
    private fun normalizeLine(line: String): String {
        val builder = StringBuilder(line.length)
        var previousWasSpace = false

        for (ch in line) {
            val isSpace = ch == ' ' || ch == IDEOGRAPHIC_SPACE || ch == '\t'
            if (isSpace) {
                if (!previousWasSpace) builder.append(' ')
                previousWasSpace = true
            } else {
                builder.append(ch)
                previousWasSpace = false
            }
        }
        return builder.toString().trim()
    }
}

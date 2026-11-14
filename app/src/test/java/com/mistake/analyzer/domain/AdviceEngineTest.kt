package com.mistake.analyzer.domain

import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceEngineTest {

    @Test
    fun emptyRecordsProduceGuidanceHint() {
        val insights = AdviceEngine.analyze(emptyList())
        assertEquals(1, insights.size)
        assertEquals(AdviceEngine.Level.INFO, insights[0].level)
    }

    @Test
    fun dominantErrorTypeIsReportedAsHighPriority() {
        val records = List(6) { record(errorType = ErrorType.CONCEPT) } +
            List(4) { record(errorType = ErrorType.CARELESS) }

        val insights = AdviceEngine.analyze(records)
        val high = insights.filter { it.level == AdviceEngine.Level.HIGH }

        assertTrue("应把占比最高的错因标为高优先级", high.any { it.title.contains("概念不清") })
        assertTrue("建议正文不应为空", high.all { it.detail.isNotBlank() })
    }

    @Test
    fun repeatedKnowledgePointIsFlagged() {
        val records = List(3) {
            record(knowledgePoint = "一元二次方程", errorType = ErrorType.METHOD)
        }

        val insights = AdviceEngine.analyze(records)

        assertTrue(
            "同一知识点重复出错应被单独指出",
            insights.any { it.title.contains("一元二次方程") }
        )
    }

    @Test
    fun unclassifiedRecordsAreSurfaced() {
        val records = List(8) { record(errorType = ErrorType.UNKNOWN) } +
            List(2) { record(errorType = ErrorType.CALCULATION) }

        val insights = AdviceEngine.analyze(records)

        assertTrue(
            "大量未归因的错题应提示补充错因",
            insights.any { it.title.contains("没有明确错因") }
        )
        assertTrue(
            "「其他原因」不应被当作主导错因给出具体建议",
            insights.none { it.title.contains("主要错因") && it.title.contains("其他原因") }
        )
    }

    @Test
    fun subjectConcentrationIsReported() {
        val records = List(6) { record(subject = Subject.PHYSICS) } +
            List(2) { record(subject = Subject.MATH) }

        val insights = AdviceEngine.analyze(records)

        assertTrue(
            "错题集中在单一学科时应给出提示",
            insights.any { it.title.contains("物理") }
        )
    }

    @Test
    fun everyErrorTypeHasNonBlankAdvice() {
        ErrorType.entries.forEach { type ->
            assertTrue("错因「${type.label}」缺少建议文本", AdviceEngine.adviceFor(type).isNotBlank())
            assertTrue("错因「${type.label}」缺少定义", type.definition.isNotBlank())
        }
    }

    private fun record(
        subject: Subject = Subject.MATH,
        knowledgePoint: String = "",
        errorType: ErrorType = ErrorType.UNKNOWN,
        createdAt: Long = System.currentTimeMillis()
    ) = MistakeRecord(
        subject = subject,
        knowledgePoint = knowledgePoint,
        question = "示例题目",
        errorType = errorType,
        createdAt = createdAt
    )
}

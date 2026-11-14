package com.mistake.analyzer.domain

import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.MasteryLevel
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsCalculatorTest {

    @Test
    fun bySubjectCountsAndSortsByCountDescending() {
        val records = listOf(
            record(subject = Subject.MATH),
            record(subject = Subject.MATH),
            record(subject = Subject.ENGLISH)
        )

        val slices = StatsCalculator.bySubject(records)

        assertEquals(2, slices.size)
        assertEquals("数学", slices[0].label)
        assertEquals(2, slices[0].count)
        assertEquals("英语", slices[1].label)
        assertEquals(1, slices[1].count)
    }

    @Test
    fun byErrorTypeGroupsAllRecords() {
        val records = listOf(
            record(errorType = ErrorType.CONCEPT),
            record(errorType = ErrorType.CONCEPT),
            record(errorType = ErrorType.CARELESS)
        )

        val slices = StatsCalculator.byErrorType(records)

        assertEquals(2, slices.size)
        assertEquals(3, slices.sumOf { it.count })
        assertEquals("概念不清", slices[0].label)
    }

    @Test
    fun byKnowledgePointSkipsBlankEntriesAndRespectsLimit() {
        val records = listOf(
            record(knowledgePoint = "A"),
            record(knowledgePoint = "A"),
            record(knowledgePoint = "B"),
            record(knowledgePoint = "   ")
        )

        val limited = StatsCalculator.byKnowledgePoint(records, limit = 1)

        assertEquals(1, limited.size)
        assertEquals("A", limited[0].label)
        assertEquals(2, limited[0].count)

        val all = StatsCalculator.byKnowledgePoint(records, limit = 10)
        assertEquals("空白知识点不应计入统计", 2, all.size)
    }

    @Test
    fun dailyTrendHasRequestedLengthAndCountsToday() {
        val now = System.currentTimeMillis()
        val records = listOf(record(createdAt = now), record(createdAt = now))

        val trend = StatsCalculator.dailyTrend(records, days = 7)

        assertEquals(7, trend.size)
        assertEquals("今天的计数应落在最后一个点", 2, trend.last().count)
        assertEquals("历史日期应为 0", 0, trend.first().count)
    }

    @Test
    fun weeklyTrendHasRequestedLength() {
        val records = listOf(record(createdAt = System.currentTimeMillis()))

        val trend = StatsCalculator.weeklyTrend(records, weeks = 4)

        assertEquals(4, trend.size)
        assertEquals(1, trend.last().count)
    }

    @Test
    fun recentWindowsSeparateOldRecords() {
        val now = System.currentTimeMillis()
        val dayMillis = 24L * 60 * 60 * 1000
        val records = listOf(
            record(createdAt = now),
            record(createdAt = now - 10 * dayMillis),
            record(createdAt = now - 30 * dayMillis)
        )

        assertEquals(
            "最近 7 天只应统计今天这一条",
            1,
            StatsCalculator.countInLastDays(records, days = 7)
        )
        assertEquals(
            "前一个 7 天窗口应包含 10 天前那一条",
            1,
            StatsCalculator.countInPreviousDays(records, days = 7)
        )
    }

    @Test
    fun subjectCountCountsDistinctSubjects() {
        val records = listOf(
            record(subject = Subject.MATH),
            record(subject = Subject.MATH),
            record(subject = Subject.PHYSICS)
        )

        assertEquals(2, StatsCalculator.subjectCount(records))
        assertTrue(StatsCalculator.bySubject(records).isNotEmpty())
    }

    @Test
    fun masteryIsDerivedFromStreakAndAttempts() {
        assertEquals(MasteryLevel.NEW, record().masteryLevel)

        val practising = record(totalAttempts = 2, correctAttempts = 1, correctStreak = 0)
        assertEquals(MasteryLevel.LEARNING, practising.masteryLevel)

        val mastered = record(totalAttempts = 3, correctAttempts = 3, correctStreak = 2)
        assertEquals(MasteryLevel.MASTERED, mastered.masteryLevel)
    }

    @Test
    fun masteryReportAggregatesCountsAndAccuracy() {
        val records = listOf(
            record(totalAttempts = 3, correctAttempts = 3, correctStreak = 2),
            record(totalAttempts = 2, correctAttempts = 1, correctStreak = 0),
            record()
        )

        assertEquals(1, StatsCalculator.masteredCount(records))
        assertEquals(2, StatsCalculator.practicedCount(records))
        assertEquals(3, StatsCalculator.byMastery(records).size)
        assertEquals(4f / 5f, StatsCalculator.practiceAccuracy(records)!!, 0.0001f)
        assertEquals(1, StatsCalculator.masteredBySubject(records).size)
    }

    @Test
    fun accuracyIsNullWhenNothingPractised() {
        assertNull(StatsCalculator.practiceAccuracy(listOf(record(), record())))
        assertTrue(StatsCalculator.masteredBySubject(listOf(record())).isEmpty())
    }

    private fun record(
        subject: Subject = Subject.MATH,
        knowledgePoint: String = "",
        errorType: ErrorType = ErrorType.UNKNOWN,
        createdAt: Long = System.currentTimeMillis(),
        totalAttempts: Int = 0,
        correctAttempts: Int = 0,
        correctStreak: Int = 0
    ) = MistakeRecord(
        subject = subject,
        knowledgePoint = knowledgePoint,
        question = "示例题目",
        errorType = errorType,
        createdAt = createdAt,
        totalAttempts = totalAttempts,
        correctAttempts = correctAttempts,
        correctStreak = correctStreak
    )
}

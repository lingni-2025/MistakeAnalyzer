package com.mistake.analyzer.domain

import com.mistake.analyzer.data.MasteryLevel
import com.mistake.analyzer.data.MistakeRecord
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 一个分类计数项，用于柱状图与排行展示。 */
data class CountSlice(val label: String, val count: Int)

/** 时间趋势上的一个数据点。 */
data class TrendPoint(val label: String, val count: Int)

/** 错题统计计算。所有结果都只依赖内存中的记录列表。 */
object StatsCalculator {

    fun bySubject(records: List<MistakeRecord>): List<CountSlice> =
        records.groupingBy { it.subject.label }
            .eachCount()
            .map { CountSlice(it.key, it.value) }
            .sortedWith(compareByDescending<CountSlice> { it.count }.thenBy { it.label })

    fun byErrorType(records: List<MistakeRecord>): List<CountSlice> =
        records.groupingBy { it.errorType.label }
            .eachCount()
            .map { CountSlice(it.key, it.value) }
            .sortedWith(compareByDescending<CountSlice> { it.count }.thenBy { it.label })

    fun byKnowledgePoint(records: List<MistakeRecord>, limit: Int = 8): List<CountSlice> =
        records.asSequence()
            .map { it.knowledgePoint.trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .map { CountSlice(it.key, it.value) }
            .sortedWith(compareByDescending<CountSlice> { it.count }.thenBy { it.label })
            .take(limit)

    /** 最近 [days] 天（含今天）的每日新增错题数。 */
    fun dailyTrend(records: List<MistakeRecord>, days: Int = 14): List<TrendPoint> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val counts = records.groupingBy { it.createdAt.toLocalDate(zone) }.eachCount()
        return (days - 1 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            TrendPoint("${date.monthValue}/${date.dayOfMonth}", counts[date] ?: 0)
        }
    }

    /** 最近 [weeks] 周（含本周）的每周新增错题数，按周一归组。 */
    fun weeklyTrend(records: List<MistakeRecord>, weeks: Int = 8): List<TrendPoint> {
        val zone = ZoneId.systemDefault()
        val thisWeekStart = LocalDate.now(zone).with(DayOfWeek.MONDAY)
        val counts = records.groupingBy {
            it.createdAt.toLocalDate(zone).with(DayOfWeek.MONDAY)
        }.eachCount()
        return (weeks - 1 downTo 0).map { offset ->
            val start = thisWeekStart.minusWeeks(offset.toLong())
            TrendPoint("${start.monthValue}/${start.dayOfMonth}", counts[start] ?: 0)
        }
    }

    /** 最近 [days] 天（含今天）新增的错题数。 */
    fun countInLastDays(records: List<MistakeRecord>, days: Int): Int {
        val from = startOfDayMillis((days - 1).toLong())
        return records.count { it.createdAt >= from }
    }

    /** 紧邻最近 [days] 天之前那一段的错题数，用于与近期对比。 */
    fun countInPreviousDays(records: List<MistakeRecord>, days: Int): Int {
        val end = startOfDayMillis((days - 1).toLong())
        val start = startOfDayMillis((2 * days - 1).toLong())
        return records.count { it.createdAt in start until end }
    }

    /** 数据中覆盖的学科数。 */
    fun subjectCount(records: List<MistakeRecord>): Int =
        records.map { it.subject }.distinct().size

    /** 掌握度分布（未练习 / 练习中 / 已掌握）。 */
    fun byMastery(records: List<MistakeRecord>): List<CountSlice> =
        records.groupingBy { it.masteryLevel.label }
            .eachCount()
            .map { CountSlice(it.key, it.value) }
            .sortedWith(compareByDescending<CountSlice> { it.count }.thenBy { it.label })

    /** 已判定为掌握的错题数量。 */
    fun masteredCount(records: List<MistakeRecord>): Int =
        records.count { it.masteryLevel == MasteryLevel.MASTERED }

    /** 至少做过一次练习的错题数量。 */
    fun practicedCount(records: List<MistakeRecord>): Int =
        records.count { it.totalAttempts > 0 }

    /** 累计练习正确率；没有任何练习记录时返回 null。 */
    fun practiceAccuracy(records: List<MistakeRecord>): Float? {
        val attempts = records.sumOf { it.totalAttempts }
        if (attempts == 0) return null
        return records.sumOf { it.correctAttempts }.toFloat() / attempts
    }

    /** 按学科统计已掌握数量，用于掌握度报告。 */
    fun masteredBySubject(records: List<MistakeRecord>): List<CountSlice> =
        records.filter { it.masteryLevel == MasteryLevel.MASTERED }
            .groupingBy { it.subject.label }
            .eachCount()
            .map { CountSlice(it.key, it.value) }
            .sortedWith(compareByDescending<CountSlice> { it.count }.thenBy { it.label })

    private fun startOfDayMillis(daysAgo: Long): Long {
        val zone = ZoneId.systemDefault()
        return LocalDate.now(zone)
            .minusDays(daysAgo)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    }

    private fun Long.toLocalDate(zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
}

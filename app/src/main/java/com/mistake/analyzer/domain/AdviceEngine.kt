package com.mistake.analyzer.domain

import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.MistakeRecord
import kotlin.math.roundToInt

/**
 * 错因分析与建议引擎。
 *
 * 依据错题的错因分布、学科分布、知识点集中度与近期趋势，
 * 生成若干条带有优先级的学习建议。
 */
object AdviceEngine {

    enum class Level { HIGH, MEDIUM, INFO }

    data class Insight(
        val level: Level,
        val title: String,
        val detail: String
    )

    fun analyze(records: List<MistakeRecord>): List<Insight> {
        if (records.isEmpty()) {
            return listOf(
                Insight(
                    Level.INFO,
                    "还没有错题数据",
                    "先录入几道错题，这里会自动归纳你的失分模式，并给出针对性的改进建议。"
                )
            )
        }

        val insights = mutableListOf<Insight>()
        val total = records.size

        analyzeDominantErrorType(records, total)?.let { insights += it }
        analyzeSubjectFocus(records, total)?.let { insights += it }
        analyzeKnowledgePoints(records)?.let { insights += it }
        analyzeRecentTrend(records)?.let { insights += it }
        analyzeUnclassified(records, total)?.let { insights += it }

        if (insights.isEmpty()) {
            insights += Insight(
                Level.INFO,
                "错因分布比较均衡",
                "各类错因占比都不突出，继续保持记录习惯即可。随着数据积累，分析会越来越准确。"
            )
        }
        return insights
    }

    private fun analyzeDominantErrorType(records: List<MistakeRecord>, total: Int): Insight? {
        val ranked = records.groupingBy { it.errorType }.eachCount()
            .entries
            .sortedByDescending { it.value }
        val top = ranked.firstOrNull() ?: return null
        val ratio = top.value.toFloat() / total
        if (ratio < 0.3f || top.key == ErrorType.UNKNOWN) return null
        return Insight(
            Level.HIGH,
            "主要错因是「${top.key.label}」，占 ${ratio.asPercent()}",
            "${top.key.definition}。${adviceFor(top.key)}"
        )
    }

    private fun analyzeSubjectFocus(records: List<MistakeRecord>, total: Int): Insight? {
        val ranked = records.groupingBy { it.subject }.eachCount()
            .entries
            .sortedByDescending { it.value }
        val top = ranked.firstOrNull() ?: return null
        val ratio = top.value.toFloat() / total
        if (ratio < 0.4f) return null
        return Insight(
            Level.MEDIUM,
            "${top.key.label}是错题最多的学科，共 ${top.value} 题（${ratio.asPercent()}）",
            "建议优先补齐${top.key.label}的薄弱环节：先按知识点归类这几道题，找出重复出错的那一两个知识点，集中做专项练习，而不是盲目刷新题。"
        )
    }

    private fun analyzeKnowledgePoints(records: List<MistakeRecord>): Insight? {
        val top = StatsCalculator.byKnowledgePoint(records, limit = 3).firstOrNull() ?: return null
        if (top.count < 2) return null
        return Insight(
            Level.HIGH,
            "知识点「${top.label}」重复出错 ${top.count} 次",
            "同一个知识点连续出错，说明上次并没有真正弄懂。建议回到课本或笔记重新推导一遍，然后合上资料独立重做这几道题；能一次讲清思路，才算真正掌握。"
        )
    }

    private fun analyzeRecentTrend(records: List<MistakeRecord>): Insight? {
        val recent = StatsCalculator.countInLastDays(records, 7)
        val previous = StatsCalculator.countInPreviousDays(records, 7)
        if (recent == 0 && previous == 0) return null
        return when {
            recent > previous && previous > 0 -> Insight(
                Level.MEDIUM,
                "最近 7 天新增 $recent 题，比前一周多 ${recent - previous} 题",
                "错题数量在上升。先确认是练习量变大还是同一批问题反复出现：如果是后者，请放慢速度，把每道错题彻底弄懂再继续。"
            )
            recent in 1 until previous -> Insight(
                Level.INFO,
                "最近 7 天新增 $recent 题，比前一周少 ${previous - recent} 题",
                "错题数量在下降，说明近期的方法有效，继续保持这种整理节奏。"
            )
            recent > 0 -> Insight(
                Level.INFO,
                "最近 7 天新增 $recent 题",
                "保持每周回顾一次错题本，重点重做那些还没有彻底弄懂的题目。"
            )
            else -> Insight(
                Level.INFO,
                "最近 7 天没有新增错题",
                "如果这段时间在做题，可以补录几道有代表性的错题；如果没怎么做题，注意保持手感。"
            )
        }
    }

    private fun analyzeUnclassified(records: List<MistakeRecord>, total: Int): Insight? {
        val unknown = records.count { it.errorType == ErrorType.UNKNOWN }
        val ratio = unknown.toFloat() / total
        if (unknown == 0 || ratio < 0.3f) return null
        return Insight(
            Level.MEDIUM,
            "有 $unknown 题（${ratio.asPercent()}）还没有明确错因",
            "归因不清就无法针对性改进。回顾这些题时，试着回答三个问题：当时是怎么想的、卡在哪一步、正确的思路差在哪里，然后重新选择错因分类。"
        )
    }

    /** 每类错因对应的可执行改进建议。 */
    fun adviceFor(type: ErrorType): String = when (type) {
        ErrorType.CONCEPT ->
            "建议回到课本重新梳理相关定义与定理的推导过程，用自己的话讲一遍；随后连做 3~5 道同类型基础题确认理解到位，再挑战综合题。"
        ErrorType.CALCULATION ->
            "建议把计算过程完整写出来、不跳步，草稿按题号顺序书写；每算完一步回头检查符号与单位换算。"
        ErrorType.MISREAD ->
            "建议读题时用笔圈出关键词、条件与问法，读完后先复述一遍「题目要我求什么」再动笔，长题干可以先翻译成自己的话。"
        ErrorType.METHOD ->
            "建议针对该题型整理通用套路：它属于哪类问题、常用切入点是什么、第一步该做什么；做完后与标准解法逐步对照，找出分岔点。"
        ErrorType.MEMORY ->
            "建议用间隔重复记忆：当天、第 2 天、第 7 天各复习一次，并采用主动回忆（合上资料默写）而不是反复阅读。"
        ErrorType.CARELESS ->
            "建议建立交卷前的检查清单：核对题号、单位、正负号、答案是否抄错，书写保持清晰、减少涂改。"
        ErrorType.INCOMPLETE ->
            "建议按「已知—求解—步骤—结论」的结构把答案写全，最后补一句总结性结论，避免只写中间结果。"
        ErrorType.TIME ->
            "建议平时做题计时，先完成有把握的题目；单题卡壳超过设定时间就先标记跳过，为检查留出时间。"
        ErrorType.UNKNOWN ->
            "建议补充错因说明：回想当时是怎么想的、卡在哪一步，归因越具体，改进才越有针对性。"
    }

    private fun Float.asPercent(): String = "${(this * 100).roundToInt()}%"
}

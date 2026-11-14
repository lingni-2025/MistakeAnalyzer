package com.mistake.analyzer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 备份包的读写。
 *
 * 备份本身就是防数据丢失的手段，如果它自己有 bug，用户会在最需要的时候发现
 * 备份打不开。所以这里的往返一致性、图片映射、异常输入的拒绝都要覆盖。
 */
class BackupCodecTest {

    private val imageA = byteArrayOf(1, 2, 3, 4, 5)
    private val imageB = "第二张图".toByteArray(Charsets.UTF_8)

    private fun sampleRecords() = listOf(
        MistakeRecord(
            id = 7L,
            subject = Subject.MATH,
            knowledgePoint = "一元二次方程",
            title = "期中卷第 18 题",
            question = "解方程：x² - 5x + 6 = 0",
            myAnswer = "x = 2",
            correctAnswer = "x1 = 2，x2 = 3",
            errorType = ErrorType.CALCULATION,
            note = "漏了另一个根",
            imagePaths = listOf("/data/.../IMG_a.jpg", "/data/.../IMG_b.jpg"),
            tags = listOf("期中", "易错"),
            createdAt = 1_700_000_000_000L,
            aiAnalysis = "只考虑了一个根",
            aiSuggestion = "先因式分解再讨论",
            aiGeneratedAt = 1_700_000_100_000L,
            totalAttempts = 3,
            correctAttempts = 2,
            correctStreak = 1
        ),
        MistakeRecord(
            id = 8L,
            subject = Subject.PHYSICS,
            question = "求小车加速度",
            errorType = ErrorType.METHOD,
            createdAt = 1_700_000_200_000L
        )
    )

    private fun exportBytes(
        records: List<MistakeRecord>,
        entryOf: (String) -> String?,
        readImage: (String) -> ByteArray?
    ): ByteArray {
        val buffer = ByteArrayOutputStream()
        BackupCodec.write(buffer, records, entryOf, readImage)
        return buffer.toByteArray()
    }

    @Test
    fun roundTripPreservesEveryFieldAndImages() {
        val records = sampleRecords()
        val entryMap = mapOf(
            "/data/.../IMG_a.jpg" to "images/a.jpg",
            "/data/.../IMG_b.jpg" to "images/b.jpg"
        )
        val bytes = exportBytes(
            records,
            entryOf = { entryMap[it] },
            readImage = { path ->
                when (path) {
                    "/data/.../IMG_a.jpg" -> imageA
                    "/data/.../IMG_b.jpg" -> imageB
                    else -> null
                }
            }
        )

        val bundle = BackupCodec.read(ByteArrayInputStream(bytes))

        assertEquals(2, bundle.records.size)
        assertTrue("导出时间应被记录", bundle.exportedAt > 0L)

        val first = bundle.records[0]
        assertEquals(Subject.MATH, first.subject)
        assertEquals("一元二次方程", first.knowledgePoint)
        assertEquals("期中卷第 18 题", first.title)
        assertEquals("解方程：x² - 5x + 6 = 0", first.question)
        assertEquals("x = 2", first.myAnswer)
        assertEquals("x1 = 2，x2 = 3", first.correctAnswer)
        assertEquals(ErrorType.CALCULATION, first.errorType)
        assertEquals("漏了另一个根", first.note)
        assertEquals(listOf("期中", "易错"), first.tags)
        assertEquals(1_700_000_000_000L, first.createdAt)
        assertEquals("只考虑了一个根", first.aiAnalysis)
        assertEquals("先因式分解再讨论", first.aiSuggestion)
        assertEquals(3, first.totalAttempts)
        assertEquals(2, first.correctAttempts)
        assertEquals(1, first.correctStreak)

        // 导入时 id 必须重置，否则会和现有数据撞主键
        assertEquals("导入后 id 应归零", 0L, first.id)
        assertEquals("导入的记录应为未删除", 0L, first.deletedAt)

        // 图片路径被换成包内条目名，且字节完整
        assertEquals(listOf("images/a.jpg", "images/b.jpg"), first.imagePaths)
        assertArrayEquals(imageA, bundle.images["images/a.jpg"])
        assertArrayEquals(imageB, bundle.images["images/b.jpg"])
    }

    @Test
    fun missingImageFileIsSkippedInsteadOfFailingTheWholeExport() {
        val records = listOf(
            MistakeRecord(
                id = 9L,
                question = "图丢了的题",
                imagePaths = listOf("/gone/IMG_x.jpg", "/ok/IMG_y.jpg")
            )
        )
        val bytes = exportBytes(
            records,
            entryOf = { path -> if (path.startsWith("/ok/")) "images/y.jpg" else "images/x.jpg" },
            readImage = { path -> if (path.startsWith("/ok/")) imageA else null }
        )

        val bundle = BackupCodec.read(ByteArrayInputStream(bytes))

        assertEquals(1, bundle.records.size)
        assertEquals("缺失的图片应被跳过", listOf("images/y.jpg"), bundle.records[0].imagePaths)
        assertArrayEquals(imageA, bundle.images["images/y.jpg"])
    }

    @Test
    fun emptyRecordListStillProducesReadableArchive() {
        val bytes = exportBytes(emptyList(), entryOf = { null }, readImage = { null })

        val bundle = BackupCodec.read(ByteArrayInputStream(bytes))

        assertTrue(bundle.records.isEmpty())
        assertTrue(bundle.images.isEmpty())
    }

    @Test
    fun entryNamesThatEscapeTheDirectoryAreRejected() {
        assertTrue(BackupCodec.isSafeEntryName("images/a.jpg"))
        assertFalse("必须位于 images/ 下", BackupCodec.isSafeEntryName("a.jpg"))
        assertFalse("空名无效", BackupCodec.isSafeEntryName(""))
        assertFalse("只有目录也没有文件名", BackupCodec.isSafeEntryName("images/"))
        assertFalse("不允许上跳", BackupCodec.isSafeEntryName("images/../../evil.jpg"))
        assertFalse("不允许反斜杠", BackupCodec.isSafeEntryName("images\\evil.jpg"))
    }

    @Test
    fun archiveWithoutManifestIsRejected() {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry("images/a.jpg"))
            zip.write(imageA)
            zip.closeEntry()
        }

        val error = runCatching {
            BackupCodec.read(ByteArrayInputStream(buffer.toByteArray()))
        }.exceptionOrNull()

        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("manifest"))
    }

    @Test
    fun newerFormatVersionIsRejected() {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry(BackupCodec.ENTRY_MANIFEST))
            zip.write(
                """{"formatVersion":99,"exportedAt":1,"records":[]}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val error = runCatching {
            BackupCodec.read(ByteArrayInputStream(buffer.toByteArray()))
        }.exceptionOrNull()

        assertTrue("未来版本应明确拒绝而不是当成空备份", error is BackupException)
    }

    @Test
    fun figurePathsRoundTripSeparatelyFromImages() {
        val records = listOf(
            MistakeRecord(
                question = "如图，求阴影部分面积",
                imagePaths = listOf("/data/.../IMG_page.jpg"),
                figurePaths = listOf("/data/.../IMG_fig1.jpg", "/data/.../IMG_fig2.jpg")
            )
        )
        val entryOf = mapOf(
            "/data/.../IMG_page.jpg" to "images/page.jpg",
            "/data/.../IMG_fig1.jpg" to "images/fig1.jpg",
            "/data/.../IMG_fig2.jpg" to "images/fig2.jpg"
        )

        val bytes = exportBytes(
            records,
            entryOf = { entryOf[it] },
            readImage = { byteArrayOf(9, 8, 7) }
        )
        val bundle = BackupCodec.read(ByteArrayInputStream(bytes))
        val restored = bundle.records.single()

        assertEquals("原图与插图必须各自还原，不能混成一个字段", listOf("images/page.jpg"), restored.imagePaths)
        assertEquals(listOf("images/fig1.jpg", "images/fig2.jpg"), restored.figurePaths)
        assertEquals("三张图都要进包", 3, bundle.images.size)
    }

    @Test
    fun backupWithoutFiguresFieldStillReads() {
        // 旧版本导出的包没有 figures 字段，读它不能报错
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry(BackupCodec.ENTRY_MANIFEST))
            zip.write(
                """{"formatVersion":1,"exportedAt":1,"records":[{"question":"旧包的一道题","images":[]}]}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val bundle = BackupCodec.read(ByteArrayInputStream(buffer.toByteArray()))

        assertEquals(1, bundle.records.size)
        assertTrue("旧备份没有插图字段时应为空", bundle.records[0].figurePaths.isEmpty())
    }

    private fun assertArrayEquals(expected: ByteArray, actual: ByteArray?) {
        assertTrue("图片字节应当存在", actual != null)
        assertEquals(expected.size, actual!!.size)
        expected.indices.forEach { i -> assertEquals(expected[i], actual[i]) }
    }
}

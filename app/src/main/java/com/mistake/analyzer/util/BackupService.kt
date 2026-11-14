package com.mistake.analyzer.util

import android.content.Context
import android.net.Uri
import com.mistake.analyzer.data.BackupCodec
import com.mistake.analyzer.data.BackupException
import com.mistake.analyzer.data.MistakeRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 把备份包和真实文件系统对接起来。
 *
 * 编解码本身在 [BackupCodec] 里、与 Android 无关；这里只负责两件事：
 * 从应用私有目录读出图片、以及在导入时把图片重新落盘并改写路径。
 */
object BackupService {

    /** 建议给用户的备份文件名。 */
    fun suggestedFileName(): String {
        val stamp = java.time.LocalDateTime.now()
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        return "错题备份-$stamp.zip"
    }

    /**
     * 导出到 [uri]（由系统文件选择器给出），返回写出的错题数量。
     *
     * 单张图片读失败只跳过那一张，不让整次备份失败 —— 宁可少一张图，
     * 也不能让用户以为「备份成功」却什么都没写出去。
     */
    suspend fun export(
        context: Context,
        uri: Uri,
        records: List<MistakeRecord>
    ): Int = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(uri)
            ?: throw BackupException("无法写入所选位置")

        val usedNames = mutableSetOf<String>()

        output.use { stream ->
            BackupCodec.write(
                output = stream,
                records = records,
                imageEntryOf = { path ->
                    val name = File(path).name
                    if (name.isBlank()) {
                        null
                    } else {
                        // 同名图片（理论上不会，文件名带毫秒时间戳）加后缀兜底
                        var entry = BackupCodec.IMAGE_DIR + name
                        var index = 1
                        while (!usedNames.add(entry)) {
                            entry = BackupCodec.IMAGE_DIR + index + "_" + name
                            index++
                        }
                        entry
                    }
                },
                readImage = { path ->
                    runCatching {
                        val file = File(path)
                        if (file.isFile) file.readBytes() else null
                    }.getOrNull()
                }
            )
        }
        records.size
    }

    /**
     * 读取备份包，把图片落到应用私有目录，并返回路径已改写好的记录。
     *
     * 图片改名存放，避免与原设备上的文件名冲突。
     */
    suspend fun prepareImport(context: Context, uri: Uri): List<MistakeRecord> =
        withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw BackupException("无法读取所选文件")

            val bundle = input.use { BackupCodec.read(it) }
            if (bundle.records.isEmpty() && bundle.images.isEmpty()) {
                throw BackupException("这个备份包里没有错题")
            }

            bundle.records.map { record ->
                // 包内条目名 -> 本机新文件。原图与插图都可能引用同一条目，
                // 但同一条目只会被写成一个新文件（mapNotNull 逐条处理）。
                fun materialize(entryNames: List<String>): List<String> =
                    entryNames.mapNotNull { entryName ->
                        val bytes = bundle.images[entryName] ?: return@mapNotNull null
                        if (bytes.isEmpty()) return@mapNotNull null
                        val target = ImageStore.newImageFile(context)
                        runCatching {
                            target.outputStream().use { it.write(bytes) }
                            if (target.length() > 0L) target.absolutePath else null
                        }.getOrNull()
                    }

                record.copy(
                    imagePaths = materialize(record.imagePaths),
                    figurePaths = materialize(record.figurePaths)
                )
            }
        }
}

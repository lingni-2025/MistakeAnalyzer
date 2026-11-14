package com.mistake.analyzer.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 备份包（`.zip`）的编解码。
 *
 * 刻意不引用任何 Android 类型：图片以「包内条目名 → 字节」的形式进出，
 * 真正的文件读写交给调用方。这样整段逻辑能在 JVM 上直接测，
 * 而备份是最不能出错的功能之一 —— 它本身就是数据丢失前的最后一道保险。
 *
 * 包结构：
 * ```
 * manifest.json          错题内容，imagePaths 字段换成包内条目名
 * images/<name>          图片原始字节
 * ```
 */
object BackupCodec {

    const val FORMAT_VERSION = 1
    const val ENTRY_MANIFEST = "manifest.json"
    const val IMAGE_DIR = "images/"

    /** 读取备份包的结果。 */
    data class Bundle(
        /** 记录里的 imagePaths 是包内条目名，不是设备上的绝对路径。 */
        val records: List<MistakeRecord>,
        /** 包内条目名 → 图片字节。 */
        val images: Map<String, ByteArray>,
        val exportedAt: Long
    )

    /**
     * 写出备份包。
     *
     * @param imageEntryOf 把记录里的一台设备绝对路径映射成包内条目名；
     *        文件已丢失时返回 null，该图片会被跳过而不是让整次导出失败。
     * @param readImage 读取图片字节；读不到返回 null，同样跳过。
     */
    fun write(
        output: OutputStream,
        records: List<MistakeRecord>,
        imageEntryOf: (String) -> String?,
        readImage: (String) -> ByteArray?
    ) {
        val manifestRecords = JSONArray()
        val pending = LinkedHashMap<String, ByteArray>()

        records.forEach { record ->
            // 题目原图与抽出的插图都塞进同一个 images/ 目录，
            // 但 manifest 里分成两个数组，导入时才能还原成各自的字段。
            fun collectEntries(paths: List<String>): List<String> {
                val entries = mutableListOf<String>()
                paths.forEach { path ->
                    val entry = imageEntryOf(path) ?: return@forEach
                    if (!isSafeEntryName(entry)) return@forEach
                    val bytes = readImage(path)
                    if (bytes == null || bytes.isEmpty()) return@forEach
                    entries += entry
                    pending.putIfAbsent(entry, bytes)
                }
                return entries
            }

            manifestRecords.put(
                record.toJson(
                    imageEntryNames = collectEntries(record.imagePaths),
                    figureEntryNames = collectEntries(record.figurePaths)
                )
            )
        }

        val manifest = JSONObject().apply {
            put("formatVersion", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("recordCount", manifestRecords.length())
            put("records", manifestRecords)
        }

        val zip = ZipOutputStream(output)
        zip.putNextEntry(ZipEntry(ENTRY_MANIFEST))
        zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()

        pending.forEach { (entry, bytes) ->
            zip.putNextEntry(ZipEntry(entry))
            zip.write(bytes)
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
    }

    /**
     * 读取备份包。
     *
     * 只接受 `images/` 前缀且不含 `..` 的条目名，避免畸形备份包写到目录之外。
     */
    fun read(input: InputStream): Bundle {
        var manifest: String? = null
        val images = LinkedHashMap<String, ByteArray>()

        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    name == ENTRY_MANIFEST -> {
                        manifest = zip.readBytes().toString(Charsets.UTF_8)
                    }
                    isSafeEntryName(name) && name.startsWith(IMAGE_DIR) -> {
                        images[name] = zip.readBytes()
                    }
                }
                zip.closeEntry()
            }
        }

        val raw = manifest
            ?: throw BackupException("备份包缺少 $ENTRY_MANIFEST，可能不是本应用导出的文件")
        val root = try {
            JSONObject(raw)
        } catch (error: Exception) {
            throw BackupException("备份包的 $ENTRY_MANIFEST 已损坏")
        }

        val version = root.optInt("formatVersion", 0)
        if (version <= 0 || version > FORMAT_VERSION) {
            throw BackupException("不支持的备份格式版本：$version")
        }

        val array = root.optJSONArray("records")
            ?: throw BackupException("备份包里没有 records 字段")

        val records = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(item.toRecord())
            }
        }

        return Bundle(
            records = records,
            images = images,
            exportedAt = root.optLong("exportedAt", 0L)
        )
    }

    /** 条目名合法：非空、以 images/ 开头、不含上跳路径。 */
    fun isSafeEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (!name.startsWith(IMAGE_DIR)) return false
        if (name.contains("..")) return false
        if (name.contains('\\')) return false
        return name.length > IMAGE_DIR.length
    }

    private fun MistakeRecord.toJson(
        imageEntryNames: List<String>,
        figureEntryNames: List<String>
    ): JSONObject = JSONObject().apply {
        put("subject", subject.name)
        put("knowledgePoint", knowledgePoint)
        put("title", title)
        put("question", question)
        put("myAnswer", myAnswer)
        put("correctAnswer", correctAnswer)
        put("errorType", errorType.name)
        put("note", note)
        put("images", JSONArray(imageEntryNames))
        put("figures", JSONArray(figureEntryNames))
        put("tags", JSONArray(tags))
        put("createdAt", createdAt)
        put("aiAnalysis", aiAnalysis)
        put("aiSuggestion", aiSuggestion)
        put("aiGeneratedAt", aiGeneratedAt)
        put("totalAttempts", totalAttempts)
        put("correctAttempts", correctAttempts)
        put("correctStreak", correctStreak)
    }

    private fun JSONObject.toRecord(): MistakeRecord {
        val imageNames = mutableListOf<String>()
        optJSONArray("images")?.let { array ->
            for (i in 0 until array.length()) {
                val name = array.optString(i, "")
                if (name.isNotBlank()) imageNames += name
            }
        }
        // 旧版本导出的包里没有 figures 字段，缺省为空即可，不能因此报错
        val figureNames = mutableListOf<String>()
        optJSONArray("figures")?.let { array ->
            for (i in 0 until array.length()) {
                val name = array.optString(i, "")
                if (name.isNotBlank()) figureNames += name
            }
        }
        val tagList = mutableListOf<String>()
        optJSONArray("tags")?.let { array ->
            for (i in 0 until array.length()) {
                val tag = array.optString(i, "")
                if (tag.isNotBlank()) tagList += tag
            }
        }

        return MistakeRecord(
            // 导入一律当新记录：id 交给数据库自增，避免和现有数据撞主键
            id = 0L,
            subject = Subject.fromName(optString("subject")),
            knowledgePoint = optString("knowledgePoint"),
            title = optString("title"),
            question = optString("question"),
            myAnswer = optString("myAnswer"),
            correctAnswer = optString("correctAnswer"),
            errorType = ErrorType.fromName(optString("errorType")),
            note = optString("note"),
            imagePaths = imageNames,
            figurePaths = figureNames,
            tags = tagList,
            createdAt = optLong("createdAt", System.currentTimeMillis()),
            aiAnalysis = optString("aiAnalysis"),
            aiSuggestion = optString("aiSuggestion"),
            aiGeneratedAt = optLong("aiGeneratedAt", 0L),
            totalAttempts = optInt("totalAttempts", 0),
            correctAttempts = optInt("correctAttempts", 0),
            correctStreak = optInt("correctStreak", 0)
        )
    }
}

/** 备份包读写失败。message 直接用于界面提示。 */
class BackupException(message: String) : Exception(message)

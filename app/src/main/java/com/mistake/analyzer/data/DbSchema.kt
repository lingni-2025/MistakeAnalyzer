package com.mistake.analyzer.data

/**
 * 数据库结构定义：表、列与索引，以及建库/升级要执行的语句。
 *
 * 这里刻意不引用任何 Android 类型，因此可以在 JVM 单元测试里用真实的 SQLite 引擎
 * 把这些语句完整执行一遍 —— 语法错误、列名拼写错误、迁移遗漏都会立刻暴露，
 * 而不是等到应用在设备上启动时才崩。
 */
internal object DbSchema {

    const val DB_NAME = "mistake_analyzer.db"

    /** v4：错题表新增 figure_images，用来单独保存题目里的插图。 */
    const val DB_VERSION = 4

    const val TABLE_MISTAKES = "mistakes"
    const val TABLE_PRACTICE = "practice_questions"

    // ------------------------------------------------------------ 错题表列名

    const val COL_ID = "id"
    const val COL_SUBJECT = "subject"
    const val COL_KNOWLEDGE = "knowledge_point"
    const val COL_TITLE = "title"
    const val COL_QUESTION = "question"
    const val COL_MY_ANSWER = "my_answer"
    const val COL_CORRECT_ANSWER = "correct_answer"
    const val COL_ERROR_TYPE = "error_type"
    const val COL_NOTE = "note"
    const val COL_IMAGES = "image_paths"

    /**
     * 从题目照片里抽出的插图。与 [COL_IMAGES] 分开存：
     * image_paths 是"整张题目照片"，figure_images 是"从照片里抠出来的图"。
     */
    const val COL_FIGURES = "figure_images"
    const val COL_TAGS = "tags"
    const val COL_CREATED_AT = "created_at"
    const val COL_AI_ANALYSIS = "ai_analysis"
    const val COL_AI_SUGGESTION = "ai_suggestion"
    const val COL_AI_GENERATED_AT = "ai_generated_at"
    const val COL_TOTAL_ATTEMPTS = "total_attempts"
    const val COL_CORRECT_ATTEMPTS = "correct_attempts"
    const val COL_CORRECT_STREAK = "correct_streak"

    /** 删除时间戳（毫秒）。0 表示未删除，大于 0 表示已移入回收站。 */
    const val COL_DELETED_AT = "deleted_at"

    // -------------------------------------------------------- 练习题表列名

    const val COL_PRACTICE_ID = "id"
    const val COL_PRACTICE_MISTAKE_ID = "mistake_id"
    const val COL_PRACTICE_QUESTION = "question"
    const val COL_PRACTICE_ANSWER = "reference_answer"
    const val COL_PRACTICE_EXPLANATION = "explanation"
    const val COL_PRACTICE_FOCUS = "focus_point"
    const val COL_PRACTICE_BATCH = "batch_id"
    const val COL_PRACTICE_CREATED = "created_at"
    const val COL_PRACTICE_USER_ANSWER = "user_answer"
    const val COL_PRACTICE_ANSWERED = "is_answered"
    const val COL_PRACTICE_VERDICT = "verdict"
    const val COL_PRACTICE_FEEDBACK = "feedback"
    const val COL_PRACTICE_ANSWERED_AT = "answered_at"

    // ---------------------------------------------------------------- 索引名

    const val INDEX_MISTAKES_SUBJECT = "idx_mistakes_subject"
    const val INDEX_MISTAKES_CREATED = "idx_mistakes_created"
    const val INDEX_MISTAKES_DELETED = "idx_mistakes_deleted"
    const val INDEX_PRACTICE_MISTAKE = "idx_practice_mistake"

    // ------------------------------------------------------------ 建表语句

    val CREATE_MISTAKES: String = """
        CREATE TABLE $TABLE_MISTAKES (
            $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
            $COL_SUBJECT TEXT NOT NULL,
            $COL_KNOWLEDGE TEXT NOT NULL DEFAULT '',
            $COL_TITLE TEXT NOT NULL DEFAULT '',
            $COL_QUESTION TEXT NOT NULL DEFAULT '',
            $COL_MY_ANSWER TEXT NOT NULL DEFAULT '',
            $COL_CORRECT_ANSWER TEXT NOT NULL DEFAULT '',
            $COL_ERROR_TYPE TEXT NOT NULL,
            $COL_NOTE TEXT NOT NULL DEFAULT '',
            $COL_IMAGES TEXT NOT NULL DEFAULT '',
            $COL_FIGURES TEXT NOT NULL DEFAULT '',
            $COL_TAGS TEXT NOT NULL DEFAULT '',
            $COL_CREATED_AT INTEGER NOT NULL,
            $COL_AI_ANALYSIS TEXT NOT NULL DEFAULT '',
            $COL_AI_SUGGESTION TEXT NOT NULL DEFAULT '',
            $COL_AI_GENERATED_AT INTEGER NOT NULL DEFAULT 0,
            $COL_TOTAL_ATTEMPTS INTEGER NOT NULL DEFAULT 0,
            $COL_CORRECT_ATTEMPTS INTEGER NOT NULL DEFAULT 0,
            $COL_CORRECT_STREAK INTEGER NOT NULL DEFAULT 0,
            $COL_DELETED_AT INTEGER NOT NULL DEFAULT 0
        )
    """.trimIndent()

    val CREATE_PRACTICE: String = """
        CREATE TABLE $TABLE_PRACTICE (
            $COL_PRACTICE_ID INTEGER PRIMARY KEY AUTOINCREMENT,
            $COL_PRACTICE_MISTAKE_ID INTEGER NOT NULL,
            $COL_PRACTICE_QUESTION TEXT NOT NULL,
            $COL_PRACTICE_ANSWER TEXT NOT NULL DEFAULT '',
            $COL_PRACTICE_EXPLANATION TEXT NOT NULL DEFAULT '',
            $COL_PRACTICE_FOCUS TEXT NOT NULL DEFAULT '',
            $COL_PRACTICE_BATCH INTEGER NOT NULL DEFAULT 0,
            $COL_PRACTICE_CREATED INTEGER NOT NULL,
            $COL_PRACTICE_USER_ANSWER TEXT NOT NULL DEFAULT '',
            $COL_PRACTICE_ANSWERED INTEGER NOT NULL DEFAULT 0,
            $COL_PRACTICE_VERDICT TEXT NOT NULL DEFAULT '',
            $COL_PRACTICE_FEEDBACK TEXT NOT NULL DEFAULT '',
            $COL_PRACTICE_ANSWERED_AT INTEGER NOT NULL DEFAULT 0
        )
    """.trimIndent()

    // ------------------------------------------------------------ 索引语句
    // 注意：必须是完整的 CREATE INDEX 语句。这里曾经只写了索引名，
    // 导致 execSQL 执行了一个非 SQL 的字符串，应用启动即崩溃。

    const val CREATE_INDEX_MISTAKES_SUBJECT: String =
        "CREATE INDEX $INDEX_MISTAKES_SUBJECT ON $TABLE_MISTAKES($COL_SUBJECT)"

    const val CREATE_INDEX_MISTAKES_CREATED: String =
        "CREATE INDEX $INDEX_MISTAKES_CREATED ON $TABLE_MISTAKES($COL_CREATED_AT)"

    /** 列表查询几乎都带 deleted_at = 0，给它建索引能避免全表扫描。 */
    const val CREATE_INDEX_MISTAKES_DELETED: String =
        "CREATE INDEX $INDEX_MISTAKES_DELETED ON $TABLE_MISTAKES($COL_DELETED_AT)"

    const val CREATE_INDEX_PRACTICE_MISTAKE: String =
        "CREATE INDEX $INDEX_PRACTICE_MISTAKE ON $TABLE_PRACTICE($COL_PRACTICE_MISTAKE_ID)"

    // ---------------------------------------------------------------- 迁移

    /** v1 升级到 v2 时新增的列定义（不含 COLUMN 关键字，供 ALTER TABLE 拼接）。 */
    val COLUMNS_ADDED_IN_V2: List<String> = listOf(
        "$COL_AI_ANALYSIS TEXT NOT NULL DEFAULT ''",
        "$COL_AI_SUGGESTION TEXT NOT NULL DEFAULT ''",
        "$COL_AI_GENERATED_AT INTEGER NOT NULL DEFAULT 0",
        "$COL_TOTAL_ATTEMPTS INTEGER NOT NULL DEFAULT 0",
        "$COL_CORRECT_ATTEMPTS INTEGER NOT NULL DEFAULT 0",
        "$COL_CORRECT_STREAK INTEGER NOT NULL DEFAULT 0"
    )

    /** v2 升级到 v3 时新增的列定义。 */
    val COLUMNS_ADDED_IN_V3: List<String> = listOf(
        "$COL_DELETED_AT INTEGER NOT NULL DEFAULT 0"
    )

    /** v3 升级到 v4 时新增的列定义。 */
    val COLUMNS_ADDED_IN_V4: List<String> = listOf(
        "$COL_FIGURES TEXT NOT NULL DEFAULT ''"
    )

    /** 全新安装时执行的语句。 */
    fun createStatements(): List<String> = listOf(
        CREATE_MISTAKES,
        CREATE_PRACTICE,
        CREATE_INDEX_MISTAKES_SUBJECT,
        CREATE_INDEX_MISTAKES_CREATED,
        CREATE_INDEX_MISTAKES_DELETED,
        CREATE_INDEX_PRACTICE_MISTAKE
    )

    /** 从 [fromVersion] 升级到当前版本时要执行的语句。 */
    fun upgradeStatements(fromVersion: Int): List<String> = buildList {
        if (fromVersion < 2) {
            COLUMNS_ADDED_IN_V2.forEach { column ->
                add("ALTER TABLE $TABLE_MISTAKES ADD COLUMN $column")
            }
            add(CREATE_PRACTICE)
            add(CREATE_INDEX_PRACTICE_MISTAKE)
        }
        if (fromVersion < 3) {
            COLUMNS_ADDED_IN_V3.forEach { column ->
                add("ALTER TABLE $TABLE_MISTAKES ADD COLUMN $column")
            }
            add(CREATE_INDEX_MISTAKES_DELETED)
        }
        if (fromVersion < 4) {
            COLUMNS_ADDED_IN_V4.forEach { column ->
                add("ALTER TABLE $TABLE_MISTAKES ADD COLUMN $column")
            }
        }
    }

    /** 降级（例如用户装回旧版本）时用来重建数据库的语句。 */
    fun dropStatements(): List<String> = listOf(
        "DROP TABLE IF EXISTS $TABLE_PRACTICE",
        "DROP TABLE IF EXISTS $TABLE_MISTAKES"
    )
}

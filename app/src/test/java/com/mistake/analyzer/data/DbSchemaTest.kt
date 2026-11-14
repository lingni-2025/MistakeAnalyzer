package com.mistake.analyzer.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

/**
 * 用真实的 SQLite 引擎把建表与迁移语句完整执行一遍。
 *
 * 这类语句在 Android 上只有运行时才会跑，普通单元测试覆盖不到；
 * 但把 schema 抽成与框架无关的 [DbSchema] 之后就能在 JVM 上验证，
 * 语法错误、列名拼写错误、迁移遗漏都会在构建阶段暴露。
 */
class DbSchemaTest {

    private lateinit var connection: Connection

    @Before
    fun setUp() {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:")
    }

    @After
    fun tearDown() {
        connection.close()
    }

    @Test
    fun createStatementsExecuteOnFreshDatabase() {
        runAll(DbSchema.createStatements())

        val mistakeColumns = columnsOf(DbSchema.TABLE_MISTAKES)
        listOf(
            DbSchema.COL_ID,
            DbSchema.COL_SUBJECT,
            DbSchema.COL_KNOWLEDGE,
            DbSchema.COL_TITLE,
            DbSchema.COL_QUESTION,
            DbSchema.COL_MY_ANSWER,
            DbSchema.COL_CORRECT_ANSWER,
            DbSchema.COL_ERROR_TYPE,
            DbSchema.COL_NOTE,
            DbSchema.COL_IMAGES,
            DbSchema.COL_TAGS,
            DbSchema.COL_CREATED_AT,
            DbSchema.COL_AI_ANALYSIS,
            DbSchema.COL_AI_SUGGESTION,
            DbSchema.COL_AI_GENERATED_AT,
            DbSchema.COL_TOTAL_ATTEMPTS,
            DbSchema.COL_CORRECT_ATTEMPTS,
            DbSchema.COL_CORRECT_STREAK,
            DbSchema.COL_DELETED_AT,
            DbSchema.COL_FIGURES
        ).forEach { column ->
            assertTrue("错题表缺少列 $column", column in mistakeColumns)
        }

        val practiceColumns = columnsOf(DbSchema.TABLE_PRACTICE)
        listOf(
            DbSchema.COL_PRACTICE_ID,
            DbSchema.COL_PRACTICE_MISTAKE_ID,
            DbSchema.COL_PRACTICE_QUESTION,
            DbSchema.COL_PRACTICE_ANSWER,
            DbSchema.COL_PRACTICE_EXPLANATION,
            DbSchema.COL_PRACTICE_FOCUS,
            DbSchema.COL_PRACTICE_BATCH,
            DbSchema.COL_PRACTICE_CREATED,
            DbSchema.COL_PRACTICE_USER_ANSWER,
            DbSchema.COL_PRACTICE_ANSWERED,
            DbSchema.COL_PRACTICE_VERDICT,
            DbSchema.COL_PRACTICE_FEEDBACK,
            DbSchema.COL_PRACTICE_ANSWERED_AT
        ).forEach { column ->
            assertTrue("练习题表缺少列 $column", column in practiceColumns)
        }
    }

    @Test
    fun upgradeFromV1KeepsExistingDataAndAddsNewColumns() {
        // 还原 v1 的表结构：只有错题表，且没有 AI 与掌握度字段
        runAll(listOf(V1_MISTAKES_TABLE))
        connection.createStatement().use { statement ->
            statement.execute(
                "INSERT INTO ${DbSchema.TABLE_MISTAKES} " +
                    "(${DbSchema.COL_SUBJECT}, ${DbSchema.COL_ERROR_TYPE}, ${DbSchema.COL_CREATED_AT}) " +
                    "VALUES ('MATH', 'CONCEPT', 1)"
            )
        }

        runAll(DbSchema.upgradeStatements(fromVersion = 1))

        val columns = columnsOf(DbSchema.TABLE_MISTAKES)
        assertTrue(DbSchema.COL_AI_ANALYSIS in columns)
        assertTrue(DbSchema.COL_AI_SUGGESTION in columns)
        assertTrue(DbSchema.COL_AI_GENERATED_AT in columns)
        assertTrue(DbSchema.COL_TOTAL_ATTEMPTS in columns)
        assertTrue(DbSchema.COL_CORRECT_ATTEMPTS in columns)
        assertTrue(DbSchema.COL_CORRECT_STREAK in columns)

        assertTrue(
            "升级后应当存在练习题表",
            columnsOf(DbSchema.TABLE_PRACTICE).isNotEmpty()
        )

        assertEquals("升级不得丢失既有错题", 1, countOf(DbSchema.TABLE_MISTAKES))
    }

    @Test
    fun upgradeIsIdempotentOnCurrentVersion() {
        runAll(DbSchema.createStatements())
        assertTrue(
            "已经是当前版本时不应再执行任何升级语句",
            DbSchema.upgradeStatements(fromVersion = DbSchema.DB_VERSION).isEmpty()
        )
    }

    /**
     * 真实升级路径：装过 2.x 的用户，库是 v2（有 AI 与掌握度列，但没有 deleted_at）。
     *
     * 这一版把版本提到 v3，如果迁移语句写错，老用户升级后一打开数据库就会崩。
     * 所以不仅要验列被补上，还要验既有数据仍在、且默认是「未删除」。
     */
    @Test
    fun upgradeFromV2AddsSoftDeleteColumnAndKeepsData() {
        runAll(listOf(V2_MISTAKES_TABLE, V2_PRACTICE_TABLE))
        connection.createStatement().use { statement ->
            statement.execute(
                "INSERT INTO ${DbSchema.TABLE_MISTAKES} " +
                    "(${DbSchema.COL_SUBJECT}, ${DbSchema.COL_ERROR_TYPE}, " +
                    "${DbSchema.COL_CREATED_AT}, ${DbSchema.COL_AI_ANALYSIS}) " +
                    "VALUES ('MATH', 'CONCEPT', 10, '老数据')"
            )
            statement.execute(
                "INSERT INTO ${DbSchema.TABLE_PRACTICE} " +
                    "(${DbSchema.COL_PRACTICE_MISTAKE_ID}, ${DbSchema.COL_PRACTICE_QUESTION}, " +
                    "${DbSchema.COL_PRACTICE_CREATED}) VALUES (1, '老的相似题', 10)"
            )
        }

        // 上一版真实会执行的语句；这里不能再建已存在的表，否则会抛异常
        runAll(DbSchema.upgradeStatements(fromVersion = 2))

        assertTrue(
            "v3 必须补上 deleted_at 列",
            DbSchema.COL_DELETED_AT in columnsOf(DbSchema.TABLE_MISTAKES)
        )

        connection.createStatement().use { statement ->
            statement.executeQuery(
                "SELECT ${DbSchema.COL_AI_ANALYSIS}, ${DbSchema.COL_DELETED_AT} " +
                    "FROM ${DbSchema.TABLE_MISTAKES}"
            ).use { rs ->
                assertTrue("升级不得丢失既有错题", rs.next())
                assertEquals("老数据", rs.getString(1))
                assertEquals("老错题不该被当成已删除", 0L, rs.getLong(2))
            }
        }

        assertEquals("升级不得丢失练习题", 1, countOf(DbSchema.TABLE_PRACTICE))

        assertTrue(
            "v3 迁移必须建 deleted_at 索引，否则列表查询会退化成全表扫描",
            DbSchema.upgradeStatements(fromVersion = 2)
                .any { it.contains(DbSchema.INDEX_MISTAKES_DELETED) }
        )
    }

    /**
     * 真实升级路径：装过 3.0 的用户，库是 v3（已有 deleted_at，但没有 figure_images）。
     *
     * 这一版把版本提到 v4，如果迁移写错，老用户升级后一打开数据库就会崩，
     * 而他们的错题数据就在库里。所以既要验列被补上，也要验数据完好。
     */
    @Test
    fun upgradeFromV3AddsFigureColumnKeepingData() {
        runAll(listOf(V3_MISTAKES_TABLE, V2_PRACTICE_TABLE))
        connection.createStatement().use { statement ->
            statement.execute(
                "INSERT INTO ${DbSchema.TABLE_MISTAKES} " +
                    "(${DbSchema.COL_SUBJECT}, ${DbSchema.COL_ERROR_TYPE}, " +
                    "${DbSchema.COL_CREATED_AT}, ${DbSchema.COL_QUESTION}) " +
                    "VALUES ('PHYSICS', 'METHOD', 20, '小球沿斜面下滑的加速度')"
            )
            statement.execute(
                "INSERT INTO ${DbSchema.TABLE_PRACTICE} " +
                    "(${DbSchema.COL_PRACTICE_MISTAKE_ID}, ${DbSchema.COL_PRACTICE_QUESTION}, " +
                    "${DbSchema.COL_PRACTICE_CREATED}) VALUES (1, '斜面上的变式题', 20)"
            )
        }

        runAll(DbSchema.upgradeStatements(fromVersion = 3))

        assertTrue(
            "v4 必须补上 figure_images 列",
            DbSchema.COL_FIGURES in columnsOf(DbSchema.TABLE_MISTAKES)
        )

        connection.createStatement().use { statement ->
            statement.executeQuery(
                "SELECT ${DbSchema.COL_QUESTION}, ${DbSchema.COL_FIGURES} " +
                    "FROM ${DbSchema.TABLE_MISTAKES}"
            ).use { rs ->
                assertTrue("升级不得丢失既有错题", rs.next())
                assertEquals("小球沿斜面下滑的加速度", rs.getString(1))
                assertEquals("老记录没有插图，默认应为空串", "", rs.getString(2))
            }
        }

        assertEquals("升级不得丢失练习题", 1, countOf(DbSchema.TABLE_PRACTICE))
    }

    @Test
    fun dropStatementsAllowRebuilding() {
        runAll(DbSchema.createStatements())
        runAll(DbSchema.dropStatements())
        runAll(DbSchema.createStatements())

        assertTrue(columnsOf(DbSchema.TABLE_MISTAKES).isNotEmpty())
        assertTrue(columnsOf(DbSchema.TABLE_PRACTICE).isNotEmpty())
    }

    /**
     * 回归测试：曾经把索引「名字」当成语句传给了 execSQL，
     * 结果启动即抛 SQLiteException。每条语句都必须是真正的 SQL。
     */
    @Test
    fun everyStatementIsActualSql() {
        val statements = DbSchema.createStatements() +
            DbSchema.upgradeStatements(fromVersion = 1) +
            DbSchema.dropStatements()

        statements.forEach { statement ->
            val normalized = statement.trim().uppercase()
            assertTrue(
                "这不是一条 SQL 语句：$statement",
                normalized.startsWith("CREATE TABLE") ||
                    normalized.startsWith("CREATE INDEX") ||
                    normalized.startsWith("ALTER TABLE") ||
                    normalized.startsWith("DROP TABLE")
            )
        }
    }

    @Test
    fun readsAndWritesRoundTripThroughSchema() {
        runAll(DbSchema.createStatements())

        connection.createStatement().use { statement ->
            statement.execute(
                "INSERT INTO ${DbSchema.TABLE_MISTAKES} " +
                    "(${DbSchema.COL_SUBJECT}, ${DbSchema.COL_ERROR_TYPE}, ${DbSchema.COL_CREATED_AT}, " +
                    "${DbSchema.COL_AI_ANALYSIS}, ${DbSchema.COL_CORRECT_STREAK}) " +
                    "VALUES ('PHYSICS', 'METHOD', 100, '把受力分析画清楚', 2)"
            )
            statement.execute(
                "INSERT INTO ${DbSchema.TABLE_PRACTICE} " +
                    "(${DbSchema.COL_PRACTICE_MISTAKE_ID}, ${DbSchema.COL_PRACTICE_QUESTION}, " +
                    "${DbSchema.COL_PRACTICE_CREATED}) VALUES (1, '变式题', 100)"
            )
        }

        connection.createStatement().use { statement ->
            statement.executeQuery(
                "SELECT ${DbSchema.COL_AI_ANALYSIS}, ${DbSchema.COL_CORRECT_STREAK} " +
                    "FROM ${DbSchema.TABLE_MISTAKES}"
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals("把受力分析画清楚", rs.getString(1))
                assertEquals(2, rs.getInt(2))
            }
        }

        assertEquals(1, countOf(DbSchema.TABLE_PRACTICE))
    }

    // ------------------------------------------------------------------ 辅助

    private fun runAll(statements: List<String>) {
        statements.forEach { statement ->
            connection.createStatement().use { it.execute(statement) }
        }
    }

    private fun columnsOf(table: String): Set<String> {
        val columns = mutableSetOf<String>()
        connection.createStatement().use { statement ->
            statement.executeQuery("PRAGMA table_info($table)").use { rs ->
                while (rs.next()) columns += rs.getString("name")
            }
        }
        return columns
    }

    private fun countOf(table: String): Int {
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM $table").use { rs ->
                return if (rs.next()) rs.getInt(1) else 0
            }
        }
    }

    private companion object {
        /** v1 的错题表结构，用于模拟老用户升级。 */
        val V1_MISTAKES_TABLE = """
            CREATE TABLE mistakes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                subject TEXT NOT NULL,
                knowledge_point TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL DEFAULT '',
                question TEXT NOT NULL DEFAULT '',
                my_answer TEXT NOT NULL DEFAULT '',
                correct_answer TEXT NOT NULL DEFAULT '',
                error_type TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                image_paths TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
        """.trimIndent()

        /** v2 的错题表结构：有 AI 与掌握度列，但没有 deleted_at。 */
        val V2_MISTAKES_TABLE = """
            CREATE TABLE mistakes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                subject TEXT NOT NULL,
                knowledge_point TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL DEFAULT '',
                question TEXT NOT NULL DEFAULT '',
                my_answer TEXT NOT NULL DEFAULT '',
                correct_answer TEXT NOT NULL DEFAULT '',
                error_type TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                image_paths TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                ai_analysis TEXT NOT NULL DEFAULT '',
                ai_suggestion TEXT NOT NULL DEFAULT '',
                ai_generated_at INTEGER NOT NULL DEFAULT 0,
                total_attempts INTEGER NOT NULL DEFAULT 0,
                correct_attempts INTEGER NOT NULL DEFAULT 0,
                correct_streak INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()

        /** v3 的错题表结构：在 v2 基础上多了 deleted_at，但没有 figure_images。 */
        val V3_MISTAKES_TABLE = """
            CREATE TABLE mistakes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                subject TEXT NOT NULL,
                knowledge_point TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL DEFAULT '',
                question TEXT NOT NULL DEFAULT '',
                my_answer TEXT NOT NULL DEFAULT '',
                correct_answer TEXT NOT NULL DEFAULT '',
                error_type TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                image_paths TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                ai_analysis TEXT NOT NULL DEFAULT '',
                ai_suggestion TEXT NOT NULL DEFAULT '',
                ai_generated_at INTEGER NOT NULL DEFAULT 0,
                total_attempts INTEGER NOT NULL DEFAULT 0,
                correct_attempts INTEGER NOT NULL DEFAULT 0,
                correct_streak INTEGER NOT NULL DEFAULT 0,
                deleted_at INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()

        /** v2 已经有的练习题表，升级时不应被重复创建。 */
        val V2_PRACTICE_TABLE = """
            CREATE TABLE practice_questions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                mistake_id INTEGER NOT NULL,
                question TEXT NOT NULL,
                reference_answer TEXT NOT NULL DEFAULT '',
                explanation TEXT NOT NULL DEFAULT '',
                focus_point TEXT NOT NULL DEFAULT '',
                batch_id INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                user_answer TEXT NOT NULL DEFAULT '',
                is_answered INTEGER NOT NULL DEFAULT 0,
                verdict TEXT NOT NULL DEFAULT '',
                feedback TEXT NOT NULL DEFAULT '',
                answered_at INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()
    }
}

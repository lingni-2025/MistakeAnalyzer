package com.mistake.analyzer.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JsonExtractTest {

    @Test
    fun parsesPlainObject() {
        val json = JsonExtract.objectFrom("""{"a":1}""")
        assertEquals(1, json?.optInt("a"))
    }

    @Test
    fun parsesObjectWrappedInCodeFence() {
        val raw = """
            好的，结果如下：
            ```json
            {"question":"求根公式","errorType":"CONCEPT"}
            ```
            希望有帮助。
        """.trimIndent()

        val json = JsonExtract.objectFrom(raw)

        assertEquals("求根公式", json?.optString("question"))
        assertEquals("CONCEPT", json?.optString("errorType"))
    }

    @Test
    fun ignoresBracesInsideStringLiterals() {
        val raw = """{"text":"集合记作 {a, b}","count":2}"""

        val json = JsonExtract.objectFrom(raw)

        assertEquals("集合记作 {a, b}", json?.optString("text"))
        assertEquals(2, json?.optInt("count"))
    }

    @Test
    fun handlesEscapedQuotesAndBackslashes() {
        val raw = """{"text":"他说\"答案是 C:\\\\path\"","ok":true}"""

        val json = JsonExtract.objectFrom(raw)

        assertEquals(true, json?.optBoolean("ok"))
        assertEquals("他说\"答案是 C:\\\\path\"", json?.optString("text"))
    }

    @Test
    fun parsesNestedObjectsAndArrays() {
        val raw = """{"questions":[{"question":"第一题","answer":"A"},{"question":"第二题"}]}"""

        val json = JsonExtract.objectFrom(raw)
        val array = json?.optJSONArray("questions")

        assertEquals(2, array?.length())
        assertEquals("第一题", array?.optJSONObject(0)?.optString("question"))
        assertEquals("第二题", array?.optJSONObject(1)?.optString("question"))
    }

    @Test
    fun returnsNullWhenThereIsNoObject() {
        assertNull(JsonExtract.objectFrom("这里没有结构化数据"))
    }

    @Test
    fun returnsNullWhenBracesAreUnbalanced() {
        assertNull(JsonExtract.objectFrom("""{"a":1"""))
    }
}

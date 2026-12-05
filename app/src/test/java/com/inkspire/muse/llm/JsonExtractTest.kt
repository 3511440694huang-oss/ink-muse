package com.inkspire.muse.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JsonExtractTest {

    @Test
    fun extractsFencedJson() {
        val text = "好的，结果如下：\n```json\n{\"text\":\"hi\"}\n```\n以上。"
        assertEquals("{\"text\":\"hi\"}", JsonExtract.firstJsonObject(text))
    }

    @Test
    fun keepsNestedBracesAndBracesInsideStrings() {
        val text = "prefix {\"a\":{\"b\":\"}{\\\"\"}} suffix"
        assertEquals("{\"a\":{\"b\":\"}{\\\"\"}}", JsonExtract.firstJsonObject(text))
    }

    @Test
    fun supportsArrays() {
        assertEquals("[1,2,3]", JsonExtract.firstJsonObject("result: [1,2,3]"))
    }

    @Test
    fun returnsNullWhenUnclosed() {
        assertNull(JsonExtract.firstJsonObject("{\"a\": 1"))
        assertNull(JsonExtract.firstJsonObject("没有 JSON"))
        assertNull(JsonExtract.firstJsonObject(""))
    }
}

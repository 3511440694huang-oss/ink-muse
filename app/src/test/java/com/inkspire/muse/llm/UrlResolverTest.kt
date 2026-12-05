package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import org.junit.Assert.assertEquals
import org.junit.Test

class UrlResolverTest {

    @Test
    fun openAiAppendsChatCompletions() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            UrlResolver.resolve(Protocol.OPENAI, "https://api.openai.com/v1", "gpt-4o-mini", true),
        )
    }

    @Test
    fun fullEndpointIsKept() {
        assertEquals(
            "https://relay.example.com/v1/chat/completions",
            UrlResolver.resolve(Protocol.OPENAI, "https://relay.example.com/v1/chat/completions", "x", false),
        )
    }

    @Test
    fun trailingSlashAndQueryAreStripped() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            UrlResolver.resolve(Protocol.OPENAI, "https://api.deepseek.com/v1/?foo=1#bar", "deepseek-chat", true),
        )
    }

    @Test
    fun missingSchemeFallsBackToHttp() {
        assertEquals(
            "http://192.168.1.9:11434/v1/chat/completions",
            UrlResolver.resolve(Protocol.OPENAI, "192.168.1.9:11434/v1", "qwen2.5:7b", true),
        )
    }

    @Test
    fun anthropicUsesMessages() {
        assertEquals(
            "https://api.anthropic.com/v1/messages",
            UrlResolver.resolve(Protocol.ANTHROPIC, "https://api.anthropic.com", "claude-3-5-sonnet-latest", true),
        )
    }

    @Test
    fun geminiBuildsModelPathAndStreamQuery() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent",
            UrlResolver.resolve(Protocol.GEMINI, "https://generativelanguage.googleapis.com", "gemini-2.0-flash", false),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:streamGenerateContent?alt=sse",
            UrlResolver.resolve(Protocol.GEMINI, "https://generativelanguage.googleapis.com", "models/gemini-2.0-flash", true),
        )
    }

    @Test
    fun emptyBaseReturnsEmpty() {
        assertEquals("", UrlResolver.resolve(Protocol.OPENAI, "", "gpt-4o-mini", true))
        assertEquals("", UrlResolver.resolve(Protocol.OPENAI, "   ", "gpt-4o-mini", true))
    }

    // ---------------------------------------------------------- 模型列表端点

    @Test
    fun openAiModelsUrlAddsVersionWhenPathIsEmpty() {
        assertEquals(
            "https://api.openai.com/v1/models",
            UrlResolver.modelsUrl(Protocol.OPENAI, "https://api.openai.com"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/models",
            UrlResolver.modelsUrl(Protocol.OPENAI, "https://api.deepseek.com/v1/"),
        )
    }

    @Test
    fun openAiModelsUrlFallsBackFromFullChatEndpoint() {
        assertEquals(
            "https://relay.example.com/v1/models",
            UrlResolver.modelsUrl(Protocol.OPENAI, "https://relay.example.com/v1/chat/completions"),
        )
    }

    @Test
    fun anthropicModelsUrlUsesV1Models() {
        assertEquals(
            "https://api.anthropic.com/v1/models",
            UrlResolver.modelsUrl(Protocol.ANTHROPIC, "https://api.anthropic.com"),
        )
        assertEquals(
            "https://api.anthropic.com/v1/models",
            UrlResolver.modelsUrl(Protocol.ANTHROPIC, "https://api.anthropic.com/v1/messages"),
        )
    }

    @Test
    fun geminiModelsUrlUsesV1betaAndStripsModelName() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models",
            UrlResolver.modelsUrl(Protocol.GEMINI, "https://generativelanguage.googleapis.com"),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models",
            UrlResolver.modelsUrl(
                Protocol.GEMINI,
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:streamGenerateContent?alt=sse",
            ),
        )
    }

    @Test
    fun ollamaTagsUrlDropsPathAndKeepsPort() {
        assertEquals(
            "http://192.168.1.9:11434/api/tags",
            UrlResolver.ollamaTagsUrl("192.168.1.9:11434/v1"),
        )
        assertEquals(
            "http://192.168.1.9:11434/api/tags",
            UrlResolver.ollamaTagsUrl("http://192.168.1.9:11434/v1/"),
        )
    }
}

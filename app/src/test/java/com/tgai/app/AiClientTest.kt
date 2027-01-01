package com.tgai.app

import com.tgai.app.ai.AiClient
import com.tgai.app.ai.AiException
import com.tgai.app.data.AiConfig
import com.tgai.app.data.AiProvider
import com.tgai.app.telegram.ChatTurn
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiClientTest {

    private val base = AiConfig(
        provider = AiProvider.OPENROUTER,
        baseUrl = "https://openrouter.ai/api/v1",
        model = "openai/gpt-4o-mini",
        apiKey = "sk-or-test",
    )

    @Test
    fun endpointsForAllProviders() {
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            AiClient.endpoint(base),
        )
        val openAi = base.copy(provider = AiProvider.OPENAI, baseUrl = "https://api.openai.com/v1/")
        assertEquals("https://api.openai.com/v1/chat/completions", AiClient.endpoint(openAi))
        val gemini = base.copy(
            provider = AiProvider.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            model = "gemini-2.5-flash",
            apiKey = "AIza test",
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=AIza+test",
            AiClient.endpoint(gemini),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models?key=AIza+test",
            AiClient.modelsEndpoint(gemini),
        )
        assertEquals("https://api.openai.com/v1/models", AiClient.modelsEndpoint(openAi))
    }

    @Test
    fun openRouterRequestCarriesExtraParamsAndReasoning() {
        val cfg = base.copy(
            temperature = 0.8f,
            maxTokens = 300,
            topP = 0.9f,
            topK = 40,
            minP = 0.05f,
            presencePenalty = 0.2f,
            frequencyPenalty = 0.1f,
            repetitionPenalty = 1.1f,
            reasoning = "low",
        )
        val req = JSONObject(
            AiClient.buildOpenAiRequest(
                cfg,
                "system prompt",
                listOf(ChatTurn("user", "привет"), ChatTurn("assistant", "хай"), ChatTurn("user", "как дела")),
            ),
        )
        assertEquals("openai/gpt-4o-mini", req.getString("model"))
        assertEquals(0.8, req.getDouble("temperature"), 0.0001)
        assertEquals(0.9, req.getDouble("top_p"), 0.0001)
        assertEquals(300, req.getInt("max_tokens"))
        assertEquals(40, req.getInt("top_k"))
        assertEquals(0.05, req.getDouble("min_p"), 0.0001)
        assertEquals(0.2, req.getDouble("presence_penalty"), 0.0001)
        assertEquals(0.1, req.getDouble("frequency_penalty"), 0.0001)
        assertEquals(1.1, req.getDouble("repetition_penalty"), 0.0001)
        assertEquals("low", req.getJSONObject("reasoning").getString("effort"))
        assertTrue(req.getJSONObject("reasoning").getBoolean("exclude"))
        assertTrue(req.getJSONObject("usage").getBoolean("include"))
        val messages = req.getJSONArray("messages")
        assertEquals(4, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("привет", messages.getJSONObject(1).getString("content"))
    }

    @Test
    fun openAiCompatibleRequestSkipsOpenRouterOnlyFields() {
        val cfg = base.copy(
            provider = AiProvider.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            topK = 40,
            minP = 0.1f,
            repetitionPenalty = 1.2f,
            reasoning = "high",
            temperature = 0f,
        )
        val req = JSONObject(AiClient.buildOpenAiRequest(cfg, "sys", listOf(ChatTurn("user", "hi"))))
        assertFalse(req.has("top_k"))
        assertFalse(req.has("min_p"))
        assertFalse(req.has("repetition_penalty"))
        assertFalse(req.has("reasoning"))
        assertFalse(req.has("usage"))
        assertFalse(req.has("temperature"))
    }

    @Test
    fun imageTurnsUseOpenAiContentArray() {
        val cfg = base.copy(supportsImages = true)
        val req = JSONObject(
            AiClient.buildOpenAiRequest(
                cfg,
                "sys",
                listOf(ChatTurn("user", "что на фото?", "data:image/jpeg;base64,AAAA")),
            ),
        )
        val content = req.getJSONArray("messages").getJSONObject(1).getJSONArray("content")
        assertEquals(2, content.length())
        assertEquals("text", content.getJSONObject(0).getString("type"))
        assertEquals("image_url", content.getJSONObject(1).getString("type"))
        assertEquals(
            "data:image/jpeg;base64,AAAA",
            content.getJSONObject(1).getJSONObject("image_url").getString("url"),
        )
        val noVision = JSONObject(
            AiClient.buildOpenAiRequest(cfg.copy(supportsImages = false), "sys", listOf(ChatTurn("user", "photo", "data:image/jpeg;base64,AAAA"))),
        )
        assertEquals("photo", noVision.getJSONArray("messages").getJSONObject(1).getString("content"))
    }

    @Test
    fun parseOpenAiResponseHandlesStringArrayAndUsage() {
        val raw = """{"choices":[{"message":{"content":"  привет  "}}],"usage":{"prompt_tokens":10,"completion_tokens":3,"cost":0.00002}}"""
        val res = AiClient.parseOpenAiResponse(raw)
        assertEquals("привет", res.text)
        assertEquals(10, res.usage.promptTokens)
        assertEquals(3, res.usage.completionTokens)
        assertEquals(0.00002, res.usage.costUsd, 1e-9)

        val parts = """{"choices":[{"message":{"content":[{"type":"text","text":"a"},{"type":"text","text":"b"}]}}]}"""
        assertEquals("ab", AiClient.parseOpenAiResponse(parts).text)
    }

    @Test(expected = AiException::class)
    fun parseOpenAiErrorThrows() {
        AiClient.parseOpenAiResponse("""{"error":{"message":"Invalid key","code":401}}""")
    }

    @Test
    fun geminiRequestHasSystemInstructionInlineImageAndThinking() {
        val cfg = base.copy(
            provider = AiProvider.GEMINI,
            model = "gemini-2.5-flash",
            supportsImages = true,
            reasoning = "medium",
            maxTokens = 200,
        )
        val req = JSONObject(
            AiClient.buildGeminiRequest(
                cfg,
                "system prompt",
                listOf(
                    ChatTurn("user", "hi", "data:image/png;base64,QUJD"),
                    ChatTurn("assistant", "hello"),
                    ChatTurn("user", "again"),
                ),
            ),
        )
        assertEquals("system prompt", req.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text"))
        val contents = req.getJSONArray("contents")
        assertEquals(3, contents.length())
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        val inline = contents.getJSONObject(0).getJSONArray("parts").getJSONObject(1).getJSONObject("inline_data")
        assertEquals("image/png", inline.getString("mime_type"))
        assertEquals("QUJD", inline.getString("data"))
        val gen = req.getJSONObject("generationConfig")
        assertEquals(200, gen.getInt("maxOutputTokens"))
        assertEquals(4096, gen.getJSONObject("thinkingConfig").getInt("thinkingBudget"))
        assertFalse(gen.getJSONObject("thinkingConfig").getBoolean("includeThoughts"))
    }

    @Test
    fun geminiConsecutiveSameRoleTurnsAreMerged() {
        val req = JSONObject(
            AiClient.buildGeminiRequest(
                base.copy(provider = AiProvider.GEMINI, model = "gemini-2.0-flash"),
                "",
                listOf(ChatTurn("user", "one"), ChatTurn("user", "two")),
            ),
        )
        val contents = req.getJSONArray("contents")
        assertEquals(1, contents.length())
        assertEquals(2, contents.getJSONObject(0).getJSONArray("parts").length())
    }

    @Test
    fun gemmaGetsSystemPromptInsideFirstTurn() {
        val req = JSONObject(
            AiClient.buildGeminiRequest(
                base.copy(provider = AiProvider.GEMINI, model = "gemma-3-27b-it"),
                "be nice",
                listOf(ChatTurn("user", "hi")),
            ),
        )
        assertFalse(req.has("systemInstruction"))
        val parts = req.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("be nice", parts.getJSONObject(0).getString("text"))
        assertEquals("hi", parts.getJSONObject(1).getString("text"))
    }

    @Test
    fun parseGeminiSkipsThoughtsAndReadsUsage() {
        val raw = """{"candidates":[{"content":{"parts":[{"text":"думаю","thought":true},{"text":" ответ "}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":12,"candidatesTokenCount":5}}"""
        val res = AiClient.parseGeminiResponse(raw)
        assertEquals("ответ", res.text)
        assertEquals(12, res.usage.promptTokens)
        assertEquals(5, res.usage.completionTokens)
    }

    @Test(expected = AiException::class)
    fun parseGeminiBlockedThrows() {
        AiClient.parseGeminiResponse("""{"promptFeedback":{"blockReason":"SAFETY"}}""")
    }

    @Test
    fun parseModelLists() {
        val openAi = """{"data":[{"id":"gpt-4o"},{"id":"gpt-4o-mini"}]}"""
        assertEquals(listOf("gpt-4o", "gpt-4o-mini"), AiClient.parseModels(AiProvider.OPENAI, openAi))
        val or = """{"data":[{"id":"openai/gpt-4o-mini"},{"id":"deepseek/deepseek-chat"}]}"""
        assertEquals(2, AiClient.parseModels(AiProvider.OPENROUTER, or).size)
        val gemini = """{"models":[{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent","countTokens"]},{"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]},{"name":"models/gemini-2.5-pro","supportedGenerationMethods":["generateContent"]}]}"""
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-2.5-pro"),
            AiClient.parseModels(AiProvider.GEMINI, gemini),
        )
    }

    @Test
    fun blankBaseUrlAndModelFallBackToProviderDefaults() {
        val cfg = AiConfig(provider = AiProvider.OPENROUTER, baseUrl = "", model = "", apiKey = "k")
        assertEquals("https://openrouter.ai/api/v1/chat/completions", AiClient.endpoint(cfg))
        val req = JSONObject(AiClient.buildOpenAiRequest(cfg, "", listOf(ChatTurn("user", "hi"))))
        assertEquals("openai/gpt-4o-mini", req.getString("model"))
        assertNull(req.optJSONObject("reasoning"))
    }
}

package com.tgai.app

import com.tgai.app.ai.AiException
import com.tgai.app.ai.ImageGenClient
import com.tgai.app.data.AiConfig
import com.tgai.app.data.AiProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageGenClientTest {

    private val base = AiConfig(
        provider = AiProvider.OPENAI,
        baseUrl = "https://api.openai.com/v1",
        model = "gpt-4o-mini",
        apiKey = "sk-test",
    )

    @Test
    fun effectiveModelFallsBackToProviderDefault() {
        assertEquals("gpt-image-1", ImageGenClient.effectiveModel(base))
        assertEquals("dall-e-3", ImageGenClient.effectiveModel(base.copy(imageModel = "dall-e-3")))
        assertEquals(
            "gemini-2.5-flash-image",
            ImageGenClient.effectiveModel(base.copy(provider = AiProvider.GEMINI, imageModel = "")),
        )
        assertEquals(
            "google/gemini-2.5-flash-image",
            ImageGenClient.effectiveModel(base.copy(provider = AiProvider.OPENROUTER, imageModel = "  ")),
        )
    }

    @Test
    fun endpointsForProviders() {
        assertEquals("https://api.openai.com/v1/images/generations", ImageGenClient.imagesEndpoint(base))
        val gemini = base.copy(
            provider = AiProvider.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            apiKey = "AIza test",
            imageModel = "gemini-2.5-flash-image",
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-image:generateContent?key=AIza+test",
            ImageGenClient.geminiEndpoint(gemini),
        )
    }

    @Test
    fun openAiImageRequestShape() {
        val withFormat = JSONObject(ImageGenClient.buildOpenAiRequest("gpt-image-1", "a cat", true))
        assertEquals("gpt-image-1", withFormat.getString("model"))
        assertEquals("a cat", withFormat.getString("prompt"))
        assertEquals("1024x1024", withFormat.getString("size"))
        assertEquals(1, withFormat.getInt("n"))
        assertEquals("b64_json", withFormat.getString("response_format"))
        val noFormat = JSONObject(ImageGenClient.buildOpenAiRequest("gpt-image-1", "a cat", false))
        assertTrue(!noFormat.has("response_format"))
    }

    @Test
    fun geminiImageRequestHasResponseModalities() {
        val req = JSONObject(ImageGenClient.buildGeminiRequest("a red fox"))
        val parts = req.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("a red fox", parts.getJSONObject(0).getString("text"))
        val modalities = req.getJSONObject("generationConfig").getJSONArray("responseModalities")
        assertEquals(2, modalities.length())
        assertEquals("TEXT", modalities.getString(0))
        assertEquals("IMAGE", modalities.getString(1))
    }

    @Test
    fun openRouterRequestUsesImageModality() {
        val req = JSONObject(ImageGenClient.buildOpenRouterRequest("google/gemini-2.5-flash-image", "a blue whale"))
        assertEquals("google/gemini-2.5-flash-image", req.getString("model"))
        val modalities = req.getJSONArray("modalities")
        assertEquals("image", modalities.getString(0))
        assertEquals("text", modalities.getString(1))
        assertEquals("a blue whale", req.getJSONArray("messages").getJSONObject(0).getString("content"))
    }

    @Test
    fun parseOpenAiResponses() {
        val b64 = """{"data":[{"b64_json":"QUJD"}]}"""
        assertEquals("b64:QUJD", ImageGenClient.parseOpenAiResponse(b64))
        val url = """{"data":[{"url":"https://example.com/img.png"}]}"""
        assertEquals("url:https://example.com/img.png", ImageGenClient.parseOpenAiResponse(url))
    }

    @Test(expected = AiException::class)
    fun parseOpenAiErrorThrows() {
        ImageGenClient.parseOpenAiResponse("""{"error":{"message":"bad model"}}""")
    }

    @Test
    fun parseGeminiInlineImage() {
        val camel = """{"candidates":[{"content":{"parts":[{"text":"here"},{"inlineData":{"mimeType":"image/png","data":"QUJD"}}]}}]}"""
        val (b64, mime) = ImageGenClient.parseGeminiResponse(camel)
        assertEquals("QUJD", b64)
        assertEquals("image/png", mime)
        val snake = """{"candidates":[{"content":{"parts":[{"inline_data":{"mime_type":"image/jpeg","data":"WFla"}}]}}]}"""
        val (b64b, mimeB) = ImageGenClient.parseGeminiResponse(snake)
        assertEquals("WFla", b64b)
        assertEquals("image/jpeg", mimeB)
    }

    @Test(expected = AiException::class)
    fun parseGeminiWithoutImageThrows() {
        ImageGenClient.parseGeminiResponse("""{"candidates":[{"content":{"parts":[{"text":"no image"}]}}]}""")
    }

    @Test
    fun parseOpenRouterImagesArray() {
        val raw = """{"choices":[{"message":{"images":[{"type":"image_url","image_url":{"url":"data:image/png;base64,QUJD"}}]}}]}"""
        assertEquals("QUJD", ImageGenClient.parseOpenRouterResponse(raw))
    }

    @Test(expected = AiException::class)
    fun parseOpenRouterWithoutImageThrows() {
        ImageGenClient.parseOpenRouterResponse("""{"choices":[{"message":{"content":"no image"}}]}""")
    }
}

package com.antigravity.tamilai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class AiAction {
    TRANSLATE_EN,
    TRANSLATE_TA,
    GRAMMAR,
    ASK_AI,
    TONE_FORMAL
}

data class AiResult(
    val ok: Boolean,
    val text: String,
    val error: String = ""
)

object AiHelper {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private const val GROQ_API_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val POLLINATIONS_OPENAI_URL = "https://text.pollinations.ai/openai"

    private fun buildSystemPrompt(action: AiAction): String = when (action) {
        AiAction.TRANSLATE_EN ->
            "You are a fast mobile keyboard AI translator. Translate the user's Tanglish (Tamil written in English letters), Tamil, or rough English text into natural, grammatically correct English. Output ONLY the final translated English sentence with NO quotes and NO explanations."
        AiAction.TRANSLATE_TA ->
            "You are a fast mobile keyboard translator. Translate the user's text into natural, clean Tamil script (தமிழ்). Output ONLY the Tamil translation with NO quotes or extra explanation."
        AiAction.GRAMMAR ->
            "Fix spelling, punctuation, and English grammar in the user's text while keeping the exact meaning. Output ONLY the corrected text with NO explanations."
        AiAction.ASK_AI ->
            "You are a helpful AI assistant inside a mobile keyboard (like ChatGPT). Answer the user's prompt concisely and clearly so it is ready to send directly in chat or email."
        AiAction.TONE_FORMAL ->
            "Rewrite the user's text (including Tanglish or casual English) into a polite, professional formal English message. Output ONLY the rewritten message."
    }

    suspend fun process(inputText: String, action: AiAction, apiKey: String): AiResult = withContext(Dispatchers.IO) {
        val cleanText = inputText.trim()
        if (cleanText.isEmpty()) return@withContext AiResult(false, inputText, "Nothing to process")

        val cleanKey = apiKey.trim()
        val systemPrompt = buildSystemPrompt(action)

        // 1. User's optional Free Groq / Gemini Key (Ultra-fast priority)
        if (cleanKey.startsWith("AIza")) {
            val r = callGemini(cleanText, systemPrompt, cleanKey)
            if (r.ok) return@withContext r
        } else if (cleanKey.startsWith("gsk_")) {
            val r = callOpenAiCompat(GROQ_API_URL, "llama-3.1-8b-instant", cleanText, systemPrompt, cleanKey)
            if (r.ok) return@withContext r
        }

        // 2. Zero-Key Free Public AI (Pollinations OpenAI-compatible - 100% Free, No Key Required)
        val freeAi = callOpenAiCompat(POLLINATIONS_OPENAI_URL, "openai", cleanText, systemPrompt, null)
        if (freeAi.ok && freeAi.text.isNotBlank()) return@withContext freeAi

        // 3. Free Public Google Translate Endpoint Fallback for Translations
        if (action == AiAction.TRANSLATE_EN || action == AiAction.TRANSLATE_TA || action == AiAction.TONE_FORMAL) {
            val tl = if (action == AiAction.TRANSLATE_TA) "ta" else "en"
            val gt = callGoogleTranslatePublic(cleanText, tl)
            if (gt.ok && gt.text.isNotBlank()) return@withContext gt
        }

        AiResult(false, inputText, freeAi.error.ifEmpty { "Check mobile internet connection" })
    }

    private fun callOpenAiCompat(
        url: String,
        model: String,
        userText: String,
        systemPrompt: String,
        bearerKey: String?
    ): AiResult {
        return try {
            val jsonBody = JSONObject().apply {
                put("model", model)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userText)
                    })
                })
                put("temperature", 0.25)
            }
            val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val reqBuilder = Request.Builder()
                .url(url)
                .addHeader("Content-Type", "application/json")
                .post(body)
            if (!bearerKey.isNullOrBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $bearerKey")
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return AiResult(false, userText, "API ${response.code}")
                }
                val out = try {
                    JSONObject(raw)
                        .getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                        .trim()
                } catch (_: Exception) {
                    raw.trim()
                }
                if (out.isEmpty()) AiResult(false, userText, "Empty reply") else AiResult(true, out)
            }
        } catch (e: Exception) {
            AiResult(false, userText, e.message ?: "Network error")
        }
    }

    private fun callGemini(userText: String, systemPrompt: String, apiKey: String): AiResult {
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", "$systemPrompt\n\nText:\n$userText")
                            })
                        })
                    })
                })
            }
            val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder().url(url).post(body).build()
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string() ?: ""
                if (!response.isSuccessful) return AiResult(false, userText, "Gemini ${response.code}")
                val text = JSONObject(raw)
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()
                if (text.isEmpty()) AiResult(false, userText, "Empty Gemini reply") else AiResult(true, text)
            }
        } catch (e: Exception) {
            AiResult(false, userText, e.message ?: "Network error")
        }
    }

    private fun callGoogleTranslatePublic(text: String, targetLang: String): AiResult {
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0")
                .get()
                .build()
            client.newCall(req).execute().use { response ->
                val raw = response.body?.string() ?: ""
                if (!response.isSuccessful || raw.isEmpty()) return AiResult(false, text, "Translate ${response.code}")
                val outer = JSONArray(raw).getJSONArray(0)
                val sb = StringBuilder()
                for (i in 0 until outer.length()) {
                    sb.append(outer.getJSONArray(i).getString(0))
                }
                val result = sb.toString().trim()
                if (result.isEmpty()) AiResult(false, text, "Empty translate") else AiResult(true, result)
            }
        } catch (e: Exception) {
            AiResult(false, text, e.message ?: "Translate error")
        }
    }
}

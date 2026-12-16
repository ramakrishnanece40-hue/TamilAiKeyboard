package com.antigravity.tamilai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AiHelper {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private const val GROQ_API_URL = "https://api.groq.com/openai/v1/chat/completions"

    suspend fun polishTanglish(inputText: String, apiKey: String): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@withContext inputText

        // Support BOTH free Groq (gsk_...) and free Google Gemini (AIza...) keys seamlessly
        if (cleanKey.startsWith("AIza")) {
            return@withContext callGemini(inputText, cleanKey)
        }
        return@withContext callGroq(inputText, cleanKey)
    }

    private fun callGroq(inputText: String, apiKey: String): String {
        return try {
            val jsonBody = JSONObject().apply {
                put("model", "llama-3.1-8b-instant")
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put(
                            "content",
                            "You are a super-fast mobile keyboard AI. Translate Tanglish (Tamil written in English script) or rough Tamil/English into natural, grammatically correct English. Output ONLY the final polished text without quotes or extra words."
                        )
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", inputText)
                    })
                })
                put("temperature", 0.25)
            }
            val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(GROQ_API_URL)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return "Error: Groq ${response.code}"
                val responseBody = response.body?.string() ?: return inputText
                val jsonResponse = JSONObject(responseBody)
                val choices = jsonResponse.getJSONArray("choices")
                val message = choices.getJSONObject(0).getJSONObject("message")
                message.getString("content").trim()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            inputText
        }
    }

    private fun callGemini(inputText: String, apiKey: String): String {
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put(
                                    "text",
                                    "Translate this Tanglish/Tamil/rough English sentence into natural, grammatically correct English. Reply ONLY with the final polished sentence:\n\n$inputText"
                                )
                            })
                        })
                    })
                })
            }
            val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder().url(url).post(body).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return "Error: Gemini ${response.code}"
                val responseBody = response.body?.string() ?: return inputText
                val json = JSONObject(responseBody)
                json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            inputText
        }
    }
}

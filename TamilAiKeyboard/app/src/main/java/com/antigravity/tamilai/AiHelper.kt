package com.antigravity.tamilai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object AiHelper {
    private val client = OkHttpClient()
    private const val GROQ_API_URL = "https://api.groq.com/openai/v1/chat/completions"

    suspend fun polishTanglish(inputText: String, apiKey: String): String = withContext(Dispatchers.IO) {
        try {
            val jsonBody = JSONObject().apply {
                put("model", "llama3-8b-8192")
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "You are an expert AI assistant that translates Tanglish (Tamil written in English script) or rough Tamil into natural, grammatically correct English (or polished Tamil if requested). Only output the polished text directly without any extra conversation or markdown quotes.")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", inputText)
                    })
                })
                put("temperature", 0.3)
            }

            val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(GROQ_API_URL)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext "Error: API Key Invalid or Limit Reached"
                val responseBody = response.body?.string() ?: return@withContext inputText
                val jsonResponse = JSONObject(responseBody)
                val choices = jsonResponse.getJSONArray("choices")
                val message = choices.getJSONObject(0).getJSONObject("message")
                return@withContext message.getString("content").trim()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext inputText
        }
    }
}

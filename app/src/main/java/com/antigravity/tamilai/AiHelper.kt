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

data class AiResponse(
    val ok: Boolean,
    val items: List<String>,
    val error: String = ""
)

object AiHelper {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .build()

    private const val GROQ_API_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val POLLINATIONS_OPENAI_URL = "https://text.pollinations.ai/openai"

    private val tanglishHints = Regex(
        "\\b(nan|naan|nee|neenga|enaku|ennaku|unaku|avanga|ivanga|pannu|panna|pannitu|pannunga|sollu|solluran|sollunga|solren|iruku|iruka|irukken|irukinga|naalaiku|nalaiku|innaiku|inniku|nethu|ippo|ippom|appuram|epdi|eppadi|enna|ethum|ethuvum|venum|vendum|vendam|venam|aama|illa|illai|machan|machi|seri|sari|romba|konjam|poga|vaanga|varan|varen|poitu|pogalam|paaru|paarunga|theriyum|theriyala|puriyuthu|puriyala|thaan|mattum|kuda|kooda|aachu|aakuthu|aakala|mudiyum|mudiyala|mudiyathu|intha|antha|entha|athu|ithu|kitta|la|ku|oda)\\b",
        RegexOption.IGNORE_CASE
    )

    fun looksLikeTanglish(text: String): Boolean {
        val hasLatin = text.any { it in 'a'..'z' || it in 'A'..'Z' }
        val hasTamil = text.any { it in '\u0B80'..'\u0BFF' }
        return hasLatin && !hasTamil && tanglishHints.containsMatchIn(text)
    }

    fun langCodeFor(label: String): String = when {
        label.contains("Tamil", ignoreCase = true) || label.contains("தமிழ்") -> "ta"
        label.contains("Hindi", ignoreCase = true) -> "hi"
        label.contains("Malayalam", ignoreCase = true) -> "ml"
        label.contains("Telugu", ignoreCase = true) -> "te"
        label.contains("Kannada", ignoreCase = true) -> "kn"
        label.contains("French", ignoreCase = true) -> "fr"
        label.contains("Spanish", ignoreCase = true) -> "es"
        label.contains("Arabic", ignoreCase = true) -> "ar"
        else -> "en"
    }

    suspend fun runFeature(
        inputText: String,
        drawer: String,
        tab: String,
        subOption: String,
        targetLang: String,
        apiKey: String,
        customInstruction: String = ""
    ): AiResponse = withContext(Dispatchers.IO) {
        val raw = inputText.trim()
        if (raw.isEmpty()) return@withContext AiResponse(false, emptyList(), "Type or select text first")

        val cleanKey = apiKey.trim()
        val multiCount = when {
            drawer == "WRITE" && tab == "Reply" -> 3
            drawer == "TONE" -> 3
            else -> 1
        }

        val prompt = buildInstruction(drawer, tab, subOption, targetLang, multiCount, customInstruction)

        // 1. User's optional Free Gemini or Groq key
        if (cleanKey.startsWith("AIza")) {
            val r = callGemini(raw, prompt, cleanKey, multiCount)
            if (r.ok) return@withContext r
        } else if (cleanKey.startsWith("gsk_")) {
            val r = callOpenAiCompat(GROQ_API_URL, "llama-3.1-8b-instant", raw, prompt, cleanKey, multiCount)
            if (r.ok) return@withContext r
        }

        // 2. Direct Translate drawer -> Verified Zero-Key Google InputTools Tanglish Bridge + Google Translate
        if (drawer == "TRANSLATE") {
            val code = langCodeFor(targetLang)
            val translated = translateSmartZeroKey(raw, code)
            if (translated.isNotBlank()) {
                return@withContext AiResponse(true, listOf(translated))
            }
        }

        // 3. First convert Tanglish -> English base if needed so Grammar/Tone/Humanise/Reply work accurately!
        val englishBase = if (looksLikeTanglish(raw) || raw.any { it in '\u0B80'..'\u0BFF' }) {
            translateSmartZeroKey(raw, "en").ifBlank { raw }
        } else {
            raw
        }

        // 4. Try Pollinations free 'openai-fast' model (0-key)
        val poll = callOpenAiCompat(POLLINATIONS_OPENAI_URL, "openai-fast", raw, prompt, null, multiCount)
        if (poll.ok && poll.items.isNotEmpty()) {
            return@withContext poll
        }

        // 5. Bulletproof Local Zero-Key Fallback (never fails or loses text!)
        val items = localSmartFallback(raw, englishBase, drawer, tab, subOption, targetLang)
        AiResponse(true, items)
    }

    private fun buildInstruction(
        drawer: String,
        tab: String,
        subOption: String,
        targetLang: String,
        multiCount: Int,
        customInstruction: String
    ): String {
        if (customInstruction.isNotBlank()) {
            return "You are CleverType AI. Apply this user instruction to the input text (which may be Tanglish/Tamil/English): \"$customInstruction\". Output ONLY the result text."
        }
        val langNote = if (targetLang != "Auto" && targetLang != "English") " Respond in $targetLang." else ""
        return when (drawer) {
            "TRANSLATE" ->
                "Translate the user's text (including Tanglish - Tamil written in English letters, or Tamil script) into natural, accurate $targetLang. Output ONLY the translated text with zero quotes or explanation."
            "WRITE" -> when (tab) {
                "ChatGPT" -> "You are ChatGPT inside a mobile keyboard. Answer or fulfill the user's request concisely so it is ready to paste and send.$langNote"
                "Humanise" -> "Translate if Tanglish/Tamil and rewrite into warm, natural, human-sounding conversational English. Output ONLY the final text."
                "Reply" -> "The user received this message (may be Tanglish/Tamil/English). Write $multiCount short, natural $subOption reply options to send back. Output ONLY the $multiCount replies, separated by ||| with no numbering."
                "Idioms" -> "Understand the user's message (even if Tanglish/Tamil) and rephrase it naturally using common English idioms (like 'look into it and get back to you'). Output ONLY the single rewritten sentence."
                "Continue Writing" -> "Continue the user's thought naturally with 1-2 helpful sentences ready to send. Output ONLY the continuation."
                "Caption/Post" -> "Turn the user's idea into an engaging social media post/caption with 2-3 relevant hashtags."
                else -> "Rewrite or respond clearly to the user's text."
            }
            "GRAMMAR" -> when (tab) {
                "Grammar Fix" -> "Fix spelling, punctuation, and grammar in the input text. If the text is Tanglish, keep its natural intent and fix spelling/clarity. Output ONLY the fixed text.$langNote"
                "Rephrase" -> "Rephrase the input text (translating Tanglish if needed) cleanly and clearly while keeping the same meaning. Output ONLY the rephrased sentence."
                "Add emojis" -> "Take the user's text and naturally add fitting emojis to make it expressive. Keep the words readable and fun. Output ONLY the final text."
                "Realistic" -> "Rewrite the user's text into straightforward, realistic, everyday spoken English. Output ONLY the final sentence."
                else -> "Fix grammar and clarity of the text. Output ONLY the fixed text."
            }
            "TONE" ->
                "Understand the user's text (even if Tanglish/Tamil) and rewrite it into 3 distinct variations in a '$tab' tone. Output ONLY the 3 variations separated by ||| with NO numbering or quotes.$langNote"
            else -> "Polish and improve the text cleanly."
        }
    }

    private fun translateSmartZeroKey(text: String, targetCode: String): String {
        return try {
            var sourceLang = "auto"
            var queryText = text
            if (looksLikeTanglish(text)) {
                val ta = transliterateTanglishViaGoogle(text)
                if (ta.isNotBlank()) {
                    queryText = ta
                    sourceLang = "ta"
                } else {
                    queryText = text.split(Regex("\\s+")).joinToString(" ") { TamilTransliterator.toTamil(it) }
                    sourceLang = "ta"
                }
            }
            val encoded = URLEncoder.encode(queryText, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sourceLang&tl=$targetCode&dt=t&q=$encoded"
            val req = Request.Builder().url(url).addHeader("User-Agent", "Mozilla/5.0").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val body = resp.body?.string() ?: return ""
                val arr = JSONArray(body).getJSONArray(0)
                val sb = StringBuilder()
                for (i in 0 until arr.length()) {
                    sb.append(arr.getJSONArray(i).getString(0))
                }
                sb.toString().trim()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun transliterateTanglishViaGoogle(text: String): String {
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = "https://inputtools.google.com/request?text=$encoded&itc=ta-t-i0-und&num=2&cp=0&cs=1&ie=utf-8&oe=utf-8"
            val req = Request.Builder().url(url).addHeader("User-Agent", "Mozilla/5.0").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val body = resp.body?.string() ?: return ""
                val root = JSONArray(body)
                if (root.optString(0) != "SUCCESS") return ""
                val list = root.optJSONArray(1) ?: return ""
                val sb = StringBuilder()
                for (i in 0 until list.length()) {
                    val item = list.optJSONArray(i) ?: continue
                    val candidates = item.optJSONArray(1)
                    val picked = candidates?.optString(0)?.takeIf { it.isNotBlank() } ?: item.optString(0)
                    if (sb.isNotEmpty()) sb.append(' ')
                    sb.append(picked)
                }
                sb.toString().trim()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun splitMulti(text: String, expected: Int): List<String> {
        val cleaned = text.trim().removeSurrounding("\"")
        if (expected <= 1) return listOf(cleaned)
        val bySep = cleaned.split("|||").map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }
        if (bySep.size >= 2) return bySep.take(expected)
        val byLines = cleaned.lines()
            .map { it.replace(Regex("^\\d+[.)]\\s*"), "").trim().removeSurrounding("\"") }
            .filter { it.isNotEmpty() }
        return if (byLines.isNotEmpty()) byLines.take(expected) else listOf(cleaned)
    }

    private fun callOpenAiCompat(
        url: String,
        model: String,
        userText: String,
        systemPrompt: String,
        bearerKey: String?,
        expectedCount: Int
    ): AiResponse {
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
                put("temperature", 0.35)
            }
            val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url(url).addHeader("Content-Type", "application/json").post(body)
            if (!bearerKey.isNullOrBlank()) req.addHeader("Authorization", "Bearer $bearerKey")

            client.newCall(req.build()).execute().use { resp ->
                val raw = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return AiResponse(false, emptyList(), "API ${resp.code}")
                val content = JSONObject(raw)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .trim()
                if (content.isEmpty()) return AiResponse(false, emptyList(), "Empty reply")
                AiResponse(true, splitMulti(content, expectedCount))
            }
        } catch (e: Exception) {
            AiResponse(false, emptyList(), e.message ?: "Network error")
        }
    }

    private fun callGemini(userText: String, systemPrompt: String, apiKey: String, expectedCount: Int): AiResponse {
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", "$systemPrompt\n\nInput:\n$userText")
                            })
                        })
                    })
                })
            }
            val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url(url).post(body).build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return AiResponse(false, emptyList(), "Gemini ${resp.code}")
                val text = JSONObject(raw)
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()
                if (text.isEmpty()) AiResponse(false, emptyList(), "Empty Gemini reply")
                else AiResponse(true, splitMulti(text, expectedCount))
            }
        } catch (e: Exception) {
            AiResponse(false, emptyList(), e.message ?: "Network error")
        }
    }

    private fun polishCapsAndPunct(s: String): String {
        var out = s.trim()
            .replace(Regex("\\bi\\b"), "I")
            .replace(Regex("\\bim\\b", RegexOption.IGNORE_CASE), "I'm")
            .replace(Regex("\\bdont\\b", RegexOption.IGNORE_CASE), "don't")
            .replace(Regex("\\bcant\\b", RegexOption.IGNORE_CASE), "can't")
            .replace(Regex("\\bwont\\b", RegexOption.IGNORE_CASE), "won't")
        if (out.isNotEmpty()) {
            out = out[0].uppercaseChar() + out.substring(1)
            if (out.last().isLetterOrDigit()) out += "."
        }
        return out
    }

    private fun localSmartFallback(
        raw: String,
        englishBase: String,
        drawer: String,
        tab: String,
        subOption: String,
        targetLang: String
    ): List<String> {
        val cleanEn = polishCapsAndPunct(englishBase)
        val noPeriod = cleanEn.trimEnd('.', '!', '?')
        return when (drawer) {
            "TRANSLATE" -> listOf(cleanEn)
            "WRITE" -> when (tab) {
                "Humanise" -> listOf(cleanEn)
                "Idioms" -> listOf(
                    if (noPeriod.contains("check", true)) "I'll look into it and get back to you."
                    else "Let's touch base on this — $noPeriod."
                )
                "Reply" -> when (subOption) {
                    "Negative" -> listOf(
                        "Sorry, I won't be able to do that right now.",
                        "Thanks for reaching out, though I'll have to pass for now.",
                        "Appreciate the message, unfortunately it doesn't work on my end."
                    )
                    "Neutral" -> listOf(
                        "Got it, let me know once you have an update.",
                        "Noted, please keep me posted on this.",
                        "Thanks for sharing, I'll await your update."
                    )
                    else -> listOf(
                        "Thanks, I appreciate you checking!",
                        "Sounds good, let me know when you find out.",
                        "Great, thanks for looking into it for me."
                    )
                }
                "Continue Writing" -> listOf("$cleanEn Please let me know what you think.")
                "Caption/Post" -> listOf("$cleanEn ✨🚀 #Update #Productivity")
                else -> listOf(cleanEn)
            }
            "GRAMMAR" -> when (tab) {
                "Add emojis" -> listOf("$noPeriod 😊✨👍")
                "Rephrase" -> listOf(cleanEn)
                "Realistic" -> listOf(cleanEn)
                else -> listOf(polishCapsAndPunct(raw))
            }
            "TONE" -> when (tab) {
                "Empathetic" -> listOf(
                    "I completely understand — $noPeriod.",
                    "Thank you for your patience; ${noPeriod.replaceFirstChar { it.lowercase() }}.",
                    "I'm here to help, and $noPeriod."
                )
                "Funny" -> listOf(
                    "$noPeriod (no pressure 😄)",
                    "Plot twist: $noPeriod 😅",
                    "$noPeriod — coffee first, though! ☕"
                )
                "Poetic" -> listOf(
                    "With thoughtful care, $noPeriod.",
                    "As the moment unfolds, $noPeriod.",
                    "In quiet grace, $noPeriod."
                )
                "Shorten" -> listOf(
                    noPeriod.split(" ").take(6).joinToString(" "),
                    noPeriod,
                    "${noPeriod.split(" ").take(4).joinToString(" ")}."
                )
                "Sarcastic" -> listOf(
                    "Oh sure, $noPeriod — totally surprising 😉",
                    "Yeah, let's just say $noPeriod.",
                    "Because obviously, $noPeriod."
                )
                "Angry" -> listOf(
                    "$noPeriod — please handle this immediately!",
                    "This needs attention right now: $noPeriod.",
                    "Stop delaying — $noPeriod!"
                )
                "Flirty" -> listOf(
                    "$noPeriod 😉✨",
                    "Just for you — $noPeriod 😊",
                    "Couldn't help saying: $noPeriod ❤️"
                )
                "Gen-Z" -> listOf(
                    "lowkey $noPeriod fr 💀",
                    "ngl $noPeriod, no cap ✨",
                    "vibe check: $noPeriod 👀"
                )
                "Witty" -> listOf(
                    "$noPeriod — smart move, right? 😉",
                    "Spoiler alert: $noPeriod.",
                    "Quick plot update: $noPeriod."
                )
                "Professional" -> listOf(
                    "Kindly note: $cleanEn",
                    "Please be advised that ${noPeriod.replaceFirstChar { it.lowercase() }}.",
                    "Thank you — $cleanEn"
                )
                else -> listOf(
                    cleanEn,
                    "Hey, $noPeriod.",
                    "Just letting you know, $noPeriod."
                )
            }
            else -> listOf(if (targetLang == "English") cleanEn else englishBase)
        }
    }
}

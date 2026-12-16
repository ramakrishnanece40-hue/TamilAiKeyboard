package com.antigravity.tamilai

object TamilTransliterator {

    private val commonWords = mapOf(
        "vanakkam" to "வணக்கம்",
        "vanakam" to "வணக்கம்",
        "nandri" to "நன்றி",
        "nanri" to "நன்றி",
        "enna" to "என்ன",
        "epdi" to "எப்படி",
        "eppadi" to "எப்படி",
        "iruka" to "இருக்க",
        "irukinga" to "இருக்கீங்க",
        "irukingala" to "இருக்கீங்களா",
        "irukken" to "இருக்கேன்",
        "iruken" to "இருக்கேன்",
        "machan" to "மச்சான்",
        "machi" to "மச்சி",
        "nalla" to "நல்ல",
        "nallathu" to "நல்லது",
        "seri" to "சரி",
        "sari" to "சரி",
        "illa" to "இல்ல",
        "illai" to "இல்லை",
        "aama" to "ஆமா",
        "aamaam" to "ஆமாம்",
        "panna" to "பண்ண",
        "pannu" to "பண்ணு",
        "pannunga" to "பண்ணுங்க",
        "pannitten" to "பண்ணிட்டேன்",
        "varan" to "வரேன்",
        "varen" to "வரேன்",
        "varuva" to "வருவா",
        "vaanga" to "வாங்க",
        "ponga" to "போங்க",
        "pogalam" to "போகலாம்",
        "poitu" to "போயிட்டு",
        "amma" to "அம்மா",
        "appa" to "அப்பா",
        "anna" to "அண்ணா",
        "akka" to "அக்கா",
        "thambi" to "தம்பி",
        "nanban" to "நண்பன்",
        "kaalai" to "காலை",
        "maalai" to "மாலை",
        "iravu" to "இரவு",
        "naalaiku" to "நாளைக்கு",
        "nalaiku" to "நாளைக்கு",
        "innaiku" to "இன்னைக்கு",
        "inniku" to "இன்னிக்கு",
        "nethu" to "நேத்து",
        "ippo" to "இப்போ",
        "ippom" to "இப்போம்",
        "appuram" to "அப்புறம்",
        "romba" to "ரொம்ப",
        "konjam" to "கொஞ்சம்",
        "sollu" to "சொல்லு",
        "sollunga" to "சொல்லுங்க",
        "solluran" to "சொல்லுறேன்",
        "theriyum" to "தெரியும்",
        "theriyala" to "தெரியல",
        "puriyuthu" to "புரியுது",
        "puriyala" to "புரியல",
        "vendum" to "வேண்டும்",
        "venum" to "வேணும்",
        "vendam" to "வேண்டாம்",
        "venam" to "வேணாம்",
        "paaru" to "பாரு",
        "paarunga" to "பாருங்க",
        "tamil" to "தமிழ்",
        "thamizh" to "தமிழ்",
        "chennai" to "சென்னை",
        "kadhal" to "காதல்",
        "kaadhal" to "காதல்",
        "vazhthukkal" to "வாழ்த்துக்கள்",
        "santhosham" to "சந்தோஷம்"
    )

    private val independentVowels = listOf(
        "ai" to "ஐ", "au" to "ஔ", "aa" to "ஆ", "ee" to "ஈ", "oo" to "ஊ",
        "ae" to "ஏ", "oa" to "ஓ", "a" to "அ", "i" to "இ", "u" to "உ",
        "e" to "எ", "o" to "ஒ"
    )

    private val consonants = listOf(
        "nch" to "ஞ்ச", "nth" to "ந்த", "ng" to "ங்", "nj" to "ஞ்",
        "th" to "த", "dh" to "த", "ch" to "ச", "sh" to "ஷ",
        "zh" to "ழ", "tr" to "ற", "kh" to "க", "gh" to "க",
        "k" to "க", "g" to "க", "c" to "ச", "s" to "ச",
        "j" to "ஜ", "t" to "ட", "d" to "ட", "n" to "ந",
        "p" to "ப", "b" to "ப", "f" to "ப", "m" to "ம",
        "y" to "ய", "r" to "ர", "l" to "ல", "v" to "வ",
        "w" to "வ", "z" to "ழ", "h" to "ஹ"
    )

    private val vowelSigns = listOf(
        "ai" to "ை", "au" to "ௌ", "aa" to "ா", "ee" to "ீ", "oo" to "ூ",
        "ae" to "ே", "oa" to "ோ", "a" to "", "i" to "ி", "u" to "ு",
        "e" to "ெ", "o" to "ொ"
    )

    fun toTamil(word: String): String {
        val clean = word.trim().lowercase()
        if (clean.isEmpty()) return word
        commonWords[clean]?.let { return it }

        val sb = StringBuilder()
        var idx = 0
        val n = clean.length
        while (idx < n) {
            // 1. Check consonant at current position
            var matchedCons: Pair<String, String>? = null
            for (c in consonants) {
                if (clean.startsWith(c.first, idx)) {
                    matchedCons = c
                    break
                }
            }
            if (matchedCons != null) {
                idx += matchedCons.first.length
                // Clean base consonant (strip trailing pulli if present)
                val base = matchedCons.second.removeSuffix("்")
                var matchedVowel: Pair<String, String>? = null
                for (v in vowelSigns) {
                    if (clean.startsWith(v.first, idx)) {
                        matchedVowel = v
                        break
                    }
                }
                if (matchedVowel != null) {
                    idx += matchedVowel.first.length
                    sb.append(base).append(matchedVowel.second)
                } else {
                    sb.append(base).append("்")
                }
                continue
            }

            // 2. Check independent vowel
            var matchedIndVowel: Pair<String, String>? = null
            for (v in independentVowels) {
                if (clean.startsWith(v.first, idx)) {
                    matchedIndVowel = v
                    break
                }
            }
            if (matchedIndVowel != null) {
                idx += matchedIndVowel.first.length
                sb.append(matchedIndVowel.second)
                continue
            }

            // 3. Pass through other chars
            sb.append(clean[idx])
            idx++
        }
        return sb.toString()
    }

    private val englishVocabulary = listOf(
        "check", "please", "thanks", "thank you", "tomorrow", "today", "morning",
        "update", "meeting", "schedule", "confirmed", "available", "office",
        "sending", "shared", "working", "completed", "pending", "review",
        "message", "brother", "friend", "coming", "going", "sorry", "happy",
        "welcome", "problem", "resolved", "server", "keyboard", "translate"
    )

    fun suggestEnglish(prefix: String): List<String> {
        val p = prefix.trim().lowercase()
        if (p.isEmpty()) return listOf("Hello", "Thanks", "Okay")
        val hits = englishVocabulary.filter { it.startsWith(p) && it != p }.take(3)
        return if (hits.isNotEmpty()) hits else listOf(p, "${p}s", "${p}ing").take(3)
    }
}

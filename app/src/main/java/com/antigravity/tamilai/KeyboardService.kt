package com.antigravity.tamilai

import android.inputmethodservice.InputMethodService
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class KeyboardService : InputMethodService(), View.OnClickListener {

    private lateinit var keyboardView: View
    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var isUppercase = false
    private var isSymbolsMode = false
    private var isTamilMode = true // true = Tamil phonetic transliteration mode, false = English/Tanglish mode

    // Basic Tamil phonetic mapping table for lightning-fast typing
    private val tamilMap = mapOf(
        "a" to "அ", "aa" to "ஆ", "i" to "இ", "ee" to "ஈ", "u" to "உ", "oo" to "ஊ",
        "e" to "எ", "ae" to "ஏ", "ai" to "ஐ", "o" to "ஒ", "oo" to "ஓ", "au" to "ஔ",
        "k" to "க்", "ng" to "ங்", "ch" to "ச்", "j" to "ஜ்", "ny" to "ஞ்",
        "t" to "ட்", "N" to "ண்", "th" to "த்", "d" to "த்", "n" to "ன்",
        "p" to "ப்", "m" to "ம்", "y" to "ய்", "r" to "ர்", "l" to "ல்",
        "v" to "வ்", "zh" to "ழ்", "L" to "ள்", "R" to "ற்", "n" to "ன்",
        "sh" to "ஷ்", "s" to "ஸ்", "h" to "ஹ", "ksh" to "க்ஷ்"
    )

    override fun onCreateInputView(): View {
        keyboardView = layoutInflater.inflate(R.layout.keyboard_view, null)
        initKeyboardButtons(keyboardView)
        return keyboardView
    }

    private fun initKeyboardButtons(container: View) {
        val keys = listOf(
            R.id.btn_q, R.id.btn_w, R.id.btn_e, R.id.btn_r, R.id.btn_t,
            R.id.btn_y, R.id.btn_u, R.id.btn_i, R.id.btn_o, R.id.btn_p,
            R.id.btn_a, R.id.btn_s, R.id.btn_d, R.id.btn_f, R.id.btn_g,
            R.id.btn_h, R.id.btn_j, R.id.btn_k, R.id.btn_l,
            R.id.btn_z, R.id.btn_x, R.id.btn_c, R.id.btn_v, R.id.btn_b,
            R.id.btn_n, R.id.btn_m
        )
        for (id in keys) {
            container.findViewById<Button>(id)?.setOnClickListener(this)
        }
        container.findViewById<Button>(R.id.btnSpace)?.setOnClickListener(this)
        container.findViewById<Button>(R.id.btnDelete)?.setOnClickListener(this)
        container.findViewById<Button>(R.id.btnEnter)?.setOnClickListener(this)
        container.findViewById<Button>(R.id.btnShift)?.setOnClickListener(this)
        container.findViewById<Button>(R.id.btnSymbol)?.setOnClickListener(this)
        container.findViewById<Button>(R.id.btnAiPolish)?.setOnClickListener(this)
        container.findViewById<Button>(R.id.btnTamilToggle)?.setOnClickListener(this)
    }

    override fun onClick(v: View?) {
        val ic: InputConnection = currentInputConnection ?: return
        when (v?.id) {
            R.id.btnSpace -> ic.commitText(" ", 1)
            R.id.btnEnter -> ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            R.id.btnDelete -> {
                val selectedText = ic.getSelectedText(0)
                if (TextUtils.isEmpty(selectedText)) {
                    ic.deleteSurroundingText(1, 0)
                } else {
                    ic.commitText("", 1)
                }
            }
            R.id.btnShift -> {
                isUppercase = !isUppercase
                updateKeyboardLabels()
            }
            R.id.btnSymbol -> {
                isSymbolsMode = !isSymbolsMode
                updateKeyboardLabels()
            }
            R.id.btnTamilToggle -> {
                isTamilMode = !isTamilMode
                val toggleBtn = keyboardView.findViewById<Button>(R.id.btnTamilToggle)
                toggleBtn?.text = if (isTamilMode) "தமிழ் (Tamil)" else "Eng (English)"
                Toast.makeText(this, if (isTamilMode) "Tamil Phonetic Mode ON" else "English Mode ON", Toast.LENGTH_SHORT).show()
            }
            R.id.btnAiPolish -> {
                val currentText = ic.getTextBeforeCursor(300, 0)?.toString() ?: ""
                if (currentText.isBlank()) {
                    Toast.makeText(this, "Type Tanglish or Tamil text first!", Toast.LENGTH_SHORT).show()
                    return
                }
                val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
                val apiKey = prefs.getString("groq_api_key", "") ?: ""
                if (apiKey.isBlank()) {
                    Toast.makeText(this, "Open Tamil AI Keyboard app & save your free Groq/Gemini key!", Toast.LENGTH_LONG).show()
                    return
                }
                val loadingTag = " ✨..."
                ic.commitText(loadingTag, 1)
                serviceScope.launch {
                    val polished = AiHelper.polishTanglish(currentText, apiKey)
                    ic.deleteSurroundingText(currentText.length + loadingTag.length, 0)
                    ic.commitText(polished, 1)
                }
            }
            else -> {
                if (v is Button) {
                    var charStr = v.text.toString()
                    if (isSymbolsMode) {
                        ic.commitText(charStr, 1)
                        return
                    }
                    if (isTamilMode && charStr.length == 1) {
                        val lower = charStr.lowercase()
                        val mapped = tamilMap[lower] ?: charStr
                        charStr = if (isUppercase) mapped.uppercase() else mapped
                    } else {
                        if (isUppercase) charStr = charStr.uppercase()
                    }
                    ic.commitText(charStr, 1)
                }
            }
        }
    }

    private fun updateKeyboardLabels() {
        val keysMap = if (isSymbolsMode) {
            listOf(
                R.id.btn_q to "1", R.id.btn_w to "2", R.id.btn_e to "3", R.id.btn_r to "4", R.id.btn_t to "5",
                R.id.btn_y to "6", R.id.btn_u to "7", R.id.btn_i to "8", R.id.btn_o to "9", R.id.btn_p to "0",
                R.id.btn_a to "@", R.id.btn_s to "#", R.id.btn_d to "$", R.id.btn_f to "_", R.id.btn_g to "&",
                R.id.btn_h to "-", R.id.btn_j to "+", R.id.btn_k to "(", R.id.btn_l to ")",
                R.id.btn_z to "!", R.id.btn_x to "\"", R.id.btn_c to "'", R.id.btn_v to ":", R.id.btn_b to ";",
                R.id.btn_n to "/", R.id.btn_m to "?"
            )
        } else {
            val letters = if (isUppercase) {
                listOf("Q","W","E","R","T","Y","U","I","O","P","A","S","D","F","G","H","J","K","L","Z","X","C","V","B","N","M")
            } else {
                listOf("q","w","e","r","t","y","u","i","o","p","a","s","d","f","g","h","j","k","l","z","x","c","v","b","n","m")
            }
            val ids = listOf(
                R.id.btn_q, R.id.btn_w, R.id.btn_e, R.id.btn_r, R.id.btn_t,
                R.id.btn_y, R.id.btn_u, R.id.btn_i, R.id.btn_o, R.id.btn_p,
                R.id.btn_a, R.id.btn_s, R.id.btn_d, R.id.btn_f, R.id.btn_g,
                R.id.btn_h, R.id.btn_j, R.id.btn_k, R.id.btn_l,
                R.id.btn_z, R.id.btn_x, R.id.btn_c, R.id.btn_v, R.id.btn_b,
                R.id.btn_n, R.id.btn_m
            )
            ids.zip(letters)
        }

        for ((id, text) in keysMap) {
            keyboardView.findViewById<Button>(id)?.text = text
        }
        val symBtn = keyboardView.findViewById<Button>(R.id.btnSymbol)
        symBtn?.text = if (isSymbolsMode) "ABC" else "123"
        val shiftBtn = keyboardView.findViewById<Button>(R.id.btnShift)
        shiftBtn?.backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (isUppercase) android.graphics.Color.parseColor("#03DAC5") else android.graphics.Color.parseColor("#CFD8DC")
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }
}

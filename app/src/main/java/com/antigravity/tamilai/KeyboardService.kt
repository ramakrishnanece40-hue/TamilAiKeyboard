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
                Toast.makeText(this, if (isUppercase) "CAPS ON" else "caps off", Toast.LENGTH_SHORT).show()
            }
            R.id.btnSymbol -> ic.commitText("?", 1)
            R.id.btnAiPolish -> {
                val currentText = ic.getTextBeforeCursor(300, 0)?.toString() ?: ""
                if (currentText.isBlank()) {
                    Toast.makeText(this, "Type Tanglish or Tamil text first!", Toast.LENGTH_SHORT).show()
                    return
                }
                val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
                val apiKey = prefs.getString("groq_api_key", "") ?: ""
                if (apiKey.isBlank()) {
                    Toast.makeText(this, "Open Tamil AI Keyboard app and save free Groq (gsk_...) or Gemini (AIza...) key!", Toast.LENGTH_LONG).show()
                    return
                }
                val loadingTag = " [AI...]"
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
                    if (isUppercase) charStr = charStr.uppercase()
                    ic.commitText(charStr, 1)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }
}

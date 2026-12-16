package com.antigravity.tamilai

import android.inputmethodservice.InputMethodService
import android.text.TextUtils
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
        container.findViewById<Button>(R.id.btnAiPolish)?.setOnClickListener(this)
    }

    override fun onClick(v: View?) {
        val ic: InputConnection = currentInputConnection ?: return
        when (v?.id) {
            R.id.btnSpace -> ic.commitText(" ", 1)
            R.id.btnEnter -> ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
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
                Toast.makeText(this, if (isUppercase) "Caps ON" else "Caps OFF", Toast.LENGTH_SHORT).show()
            }
            R.id.btnAiPolish -> {
                val currentText = ic.getTextBeforeCursor(200, 0)?.toString() ?: ""
                if (currentText.isNotEmpty()) {
                    val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
                    val apiKey = prefs.getString("groq_api_key", "") ?: ""

                    if (apiKey.isEmpty()) {
                        Toast.makeText(this, "Please open Tamil AI Keyboard app and save your Groq API Key!", Toast.LENGTH_LONG).show()
                        return
                    }

                    ic.commitText(" ⏳ [AI Polishing...]", 1)

                    serviceScope.launch {
                        val polished = AiHelper.polishTanglish(currentText, apiKey)
                        // Delete loading tag + original text length approximately
                        ic.deleteSurroundingText(currentText.length + 19, 0)
                        ic.commitText(polished, 1)
                    }
                } else {
                    Toast.makeText(this, "Type some Tanglish text first!", Toast.LENGTH_SHORT).show()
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

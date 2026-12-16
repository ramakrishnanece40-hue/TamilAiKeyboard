package com.antigravity.tamilai

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.TextUtils
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class KeyboardService : InputMethodService() {

    private enum class KeyboardPage { ABC, SYM1, SYM2 }
    private enum class ShiftState { OFF, ONCE, LOCKED }

    private lateinit var rootView: View
    private lateinit var keysPanel: View
    private lateinit var emojiPanel: View
    private lateinit var clipboardPanel: View
    private lateinit var clipboardItemsContainer: LinearLayout

    private lateinit var btnShift: Button
    private lateinit var btnSymbol: Button
    private lateinit var btnSpace: Button
    private lateinit var btnTamilToggle: Button
    private lateinit var btnUndoAi: Button
    private lateinit var btnSug1: Button
    private lateinit var btnSug2: Button
    private lateinit var btnSug3: Button

    private val row1Buttons = mutableListOf<Button>()
    private val row2Buttons = mutableListOf<Button>()
    private val row3Buttons = mutableListOf<Button>()

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var page = KeyboardPage.ABC
    private var shiftState = ShiftState.ONCE
    private var tamilMode = false
    private var lastShiftTapTime = 0L
    private var lastSpaceTapTime = 0L

    private var currentWord = StringBuilder()
    private var undoOriginalText: String? = null
    private var undoAiLength: Int = 0
    private var undoWasSelection: Boolean = false

    private val clipHistory = ArrayDeque<String>()

    private val abcRow1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    private val abcRow2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    private val abcRow3 = listOf("z", "x", "c", "v", "b", "n", "m")

    private val sym1Row1 = listOf("@", "#", "₹", "_", "&", "-", "+", "(", ")", "/")
    private val sym1Row2 = listOf("*", "\"", "'", ":", ";", "!", "?", "~", "\\")
    private val sym1Row3 = listOf("=", "<", ">", "{", "}", "[", "]")

    private val sym2Row1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ")
    private val sym2Row2 = listOf("£", "€", "¥", "$", "¢", "^", "°", "%", "_")
    private val sym2Row3 = listOf("©", "®", "™", "✓", "[", "]", "\\")

    private val emojis = listOf(
        "😀", "😂", "🥰", "😍", "🤩", "😎", "🤔", "😢",
        "😭", "😡", "🙏", "👍", "👎", "👏", "🔥", "✨",
        "❤️", "💜", "🎉", "💯", "🚀", "⚡", "✅", "❌",
        "🤝", "🙌", "🥳", "😴", "🤯", "😇", "😉", "😊",
        "👌", "✌️", "💪", "🌟", "📌", "💡", "📱", "💻"
    )

    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            performBackspace()
            mainHandler.postDelayed(this, 55)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        rootView = layoutInflater.inflate(R.layout.keyboard_view, null)
        bindViews()
        setupTouchListeners()
        buildEmojiGrid()
        registerClipboardListener()
        renderKeyboardLabels()
        refreshSuggestions()
        return rootView
    }

    private fun bindViews() {
        keysPanel = rootView.findViewById(R.id.keysPanel)
        emojiPanel = rootView.findViewById(R.id.emojiPanel)
        clipboardPanel = rootView.findViewById(R.id.clipboardPanel)
        clipboardItemsContainer = rootView.findViewById(R.id.clipboardItemsContainer)

        btnShift = rootView.findViewById(R.id.btnShift)
        btnSymbol = rootView.findViewById(R.id.btnSymbol)
        btnSpace = rootView.findViewById(R.id.btnSpace)
        btnTamilToggle = rootView.findViewById(R.id.btnTamilToggle)
        btnUndoAi = rootView.findViewById(R.id.btnUndoAi)
        btnSug1 = rootView.findViewById(R.id.btnSug1)
        btnSug2 = rootView.findViewById(R.id.btnSug2)
        btnSug3 = rootView.findViewById(R.id.btnSug3)

        row1Buttons.clear()
        listOf(R.id.r1_0, R.id.r1_1, R.id.r1_2, R.id.r1_3, R.id.r1_4, R.id.r1_5, R.id.r1_6, R.id.r1_7, R.id.r1_8, R.id.r1_9)
            .forEach { row1Buttons.add(rootView.findViewById(it)) }

        row2Buttons.clear()
        listOf(R.id.r2_0, R.id.r2_1, R.id.r2_2, R.id.r2_3, R.id.r2_4, R.id.r2_5, R.id.r2_6, R.id.r2_7, R.id.r2_8)
            .forEach { row2Buttons.add(rootView.findViewById(it)) }

        row3Buttons.clear()
        listOf(R.id.r3_0, R.id.r3_1, R.id.r3_2, R.id.r3_3, R.id.r3_4, R.id.r3_5, R.id.r3_6)
            .forEach { row3Buttons.add(rootView.findViewById(it)) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindFastKey(btn: Button, onPress: () -> Unit) {
        btn.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                v.isPressed = true
                hapticTap()
                onPress()
            } else if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                v.isPressed = false
            }
            true
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchListeners() {
        // Dedicated always-on numbers 1..0
        val numIds = listOf(
            R.id.num_1 to "1", R.id.num_2 to "2", R.id.num_3 to "3", R.id.num_4 to "4", R.id.num_5 to "5",
            R.id.num_6 to "6", R.id.num_7 to "7", R.id.num_8 to "8", R.id.num_9 to "9", R.id.num_0 to "0"
        )
        for ((id, digit) in numIds) {
            bindFastKey(rootView.findViewById(id)) { commitCharacter(digit) }
        }

        // Mapped letter / symbol keys
        for (btn in row1Buttons + row2Buttons + row3Buttons) {
            bindFastKey(btn) { commitCharacter(btn.text.toString()) }
        }

        bindFastKey(rootView.findViewById(R.id.btnComma)) { commitPunctuation(",") }
        bindFastKey(rootView.findViewById(R.id.btnDot)) { commitPunctuation(".") }
        bindFastKey(rootView.findViewById(R.id.btnSpace)) { handleSpace() }
        bindFastKey(rootView.findViewById(R.id.btnEnter)) { handleEnter() }

        // Shift / Secondary symbol page toggle
        bindFastKey(btnShift) { handleShiftOrSym2() }

        // ?123 / ABC switcher
        bindFastKey(btnSymbol) {
            page = if (page == KeyboardPage.ABC) KeyboardPage.SYM1 else KeyboardPage.ABC
            renderKeyboardLabels()
        }

        // Fast continuous repeat Backspace
        val btnDelete = rootView.findViewById<Button>(R.id.btnDelete)
        btnDelete.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    hapticTap()
                    performBackspace()
                    mainHandler.postDelayed(deleteRepeatRunnable, 340)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(deleteRepeatRunnable)
                }
            }
            true
        }

        // AI Toolbar Actions
        rootView.findViewById<Button>(R.id.btnAiTranslateEn).setOnClickListener { runAiAction(AiAction.TRANSLATE_EN) }
        rootView.findViewById<Button>(R.id.btnAiGrammar).setOnClickListener { runAiAction(AiAction.GRAMMAR) }
        rootView.findViewById<Button>(R.id.btnAiAsk).setOnClickListener { runAiAction(AiAction.ASK_AI) }
        rootView.findViewById<Button>(R.id.btnAiTone).setOnClickListener { runAiAction(AiAction.TONE_FORMAL) }
        rootView.findViewById<Button>(R.id.btnAiTranslateTa).setOnClickListener { runAiAction(AiAction.TRANSLATE_TA) }

        btnTamilToggle.setOnClickListener {
            hapticTap()
            tamilMode = !tamilMode
            page = KeyboardPage.ABC
            renderKeyboardLabels()
            refreshSuggestions()
            Toast.makeText(
                this,
                if (tamilMode) "தமிழ் Phonetic Mode ON (Type Tanglish -> Space)" else "English Mode",
                Toast.LENGTH_SHORT
            ).show()
        }

        rootView.findViewById<Button>(R.id.btnEmojiToggle).setOnClickListener {
            showPanel(if (emojiPanel.visibility == View.VISIBLE) keysPanel else emojiPanel)
        }
        rootView.findViewById<Button>(R.id.btnEmojiBack).setOnClickListener { showPanel(keysPanel) }

        rootView.findViewById<Button>(R.id.btnClipboardToggle).setOnClickListener {
            refreshClipboardDrawer()
            showPanel(if (clipboardPanel.visibility == View.VISIBLE) keysPanel else clipboardPanel)
        }
        rootView.findViewById<Button>(R.id.btnClipBack).setOnClickListener { showPanel(keysPanel) }

        btnUndoAi.setOnClickListener { handleUndoAi() }

        for (sugBtn in listOf(btnSug1, btnSug2, btnSug3)) {
            sugBtn.setOnClickListener {
                val chosen = sugBtn.text.toString().trim()
                if (chosen.isNotEmpty() && !chosen.startsWith("AI ") && !chosen.startsWith("⏳")) {
                    applySuggestion(chosen)
                }
            }
        }
    }

    private fun showPanel(target: View) {
        keysPanel.visibility = if (target === keysPanel) View.VISIBLE else View.GONE
        emojiPanel.visibility = if (target === emojiPanel) View.VISIBLE else View.GONE
        clipboardPanel.visibility = if (target === clipboardPanel) View.VISIBLE else View.GONE
    }

    private fun renderKeyboardLabels() {
        val (r1, r2, r3) = when (page) {
            KeyboardPage.ABC -> {
                val upper = shiftState != ShiftState.OFF
                Triple(
                    abcRow1.map { if (upper) it.uppercase() else it },
                    abcRow2.map { if (upper) it.uppercase() else it },
                    abcRow3.map { if (upper) it.uppercase() else it }
                )
            }
            KeyboardPage.SYM1 -> Triple(sym1Row1, sym1Row2, sym1Row3)
            KeyboardPage.SYM2 -> Triple(sym2Row1, sym2Row2, sym2Row3)
        }

        row1Buttons.forEachIndexed { i, b -> b.text = r1[i] }
        row2Buttons.forEachIndexed { i, b -> b.text = r2[i] }
        row3Buttons.forEachIndexed { i, b -> b.text = r3[i] }

        btnShift.text = when (page) {
            KeyboardPage.ABC -> when (shiftState) {
                ShiftState.OFF -> "⇧"
                ShiftState.ONCE -> "⬆"
                ShiftState.LOCKED -> "⇪"
            }
            KeyboardPage.SYM1 -> "=\\<"
            KeyboardPage.SYM2 -> "123"
        }
        btnSymbol.text = if (page == KeyboardPage.ABC) "?123" else "ABC"
        btnSpace.text = if (tamilMode) "தமிழ் (Tanglish)" else "English"
        btnTamilToggle.text = if (tamilMode) "தமிழ் ON" else "EN ⇄ தமிழ்"
    }

    private fun handleShiftOrSym2() {
        when (page) {
            KeyboardPage.ABC -> {
                val now = System.currentTimeMillis()
                shiftState = if (shiftState == ShiftState.LOCKED) {
                    ShiftState.OFF
                } else if (now - lastShiftTapTime < 350 && shiftState != ShiftState.OFF) {
                    ShiftState.LOCKED
                } else if (shiftState == ShiftState.OFF) {
                    ShiftState.ONCE
                } else {
                    ShiftState.OFF
                }
                lastShiftTapTime = now
            }
            KeyboardPage.SYM1 -> page = KeyboardPage.SYM2
            KeyboardPage.SYM2 -> page = KeyboardPage.SYM1
        }
        renderKeyboardLabels()
    }

    private fun commitCharacter(ch: String) {
        val ic: InputConnection = currentInputConnection ?: return
        hideUndo()
        ic.commitText(ch, 1)

        if (ch.length == 1 && (ch[0].isLetter() || ch[0] == '\'')) {
            currentWord.append(ch)
        } else {
            currentWord.clear()
        }

        if (page == KeyboardPage.ABC && shiftState == ShiftState.ONCE) {
            shiftState = ShiftState.OFF
            renderKeyboardLabels()
        }
        refreshSuggestions()
    }

    private fun commitPunctuation(p: String) {
        val ic: InputConnection = currentInputConnection ?: return
        if (tamilMode && currentWord.isNotEmpty()) {
            val raw = currentWord.toString()
            val tamil = TamilTransliterator.toTamil(raw)
            ic.deleteSurroundingText(raw.length, 0)
            ic.commitText("$tamil$p ", 1)
        } else {
            ic.commitText(p, 1)
        }
        currentWord.clear()
        if (p == "." && page == KeyboardPage.ABC && shiftState == ShiftState.OFF) {
            shiftState = ShiftState.ONCE
            renderKeyboardLabels()
        }
        refreshSuggestions()
    }

    private fun handleSpace() {
        val ic: InputConnection = currentInputConnection ?: return
        val now = System.currentTimeMillis()

        if (tamilMode && currentWord.isNotEmpty()) {
            val raw = currentWord.toString()
            val tamil = TamilTransliterator.toTamil(raw)
            ic.deleteSurroundingText(raw.length, 0)
            ic.commitText("$tamil ", 1)
            currentWord.clear()
            lastSpaceTapTime = now
            refreshSuggestions()
            return
        }

        // Double-tap spacebar for quick period ". "
        val before = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
        if (now - lastSpaceTapTime < 320 && before.endsWith(" ") && !before.endsWith(". ") && before.trim().isNotEmpty()) {
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            if (page == KeyboardPage.ABC && shiftState == ShiftState.OFF) {
                shiftState = ShiftState.ONCE
                renderKeyboardLabels()
            }
        } else {
            ic.commitText(" ", 1)
        }
        currentWord.clear()
        lastSpaceTapTime = now
        refreshSuggestions()
    }

    private fun handleEnter() {
        val ic: InputConnection = currentInputConnection ?: return
        if (tamilMode && currentWord.isNotEmpty()) {
            val raw = currentWord.toString()
            val tamil = TamilTransliterator.toTamil(raw)
            ic.deleteSurroundingText(raw.length, 0)
            ic.commitText(tamil, 1)
        }
        currentWord.clear()
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        if (page == KeyboardPage.ABC && shiftState == ShiftState.OFF) {
            shiftState = ShiftState.ONCE
            renderKeyboardLabels()
        }
        refreshSuggestions()
    }

    private fun performBackspace() {
        val ic: InputConnection = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!TextUtils.isEmpty(selected)) {
            ic.commitText("", 1)
            currentWord.clear()
        } else {
            ic.deleteSurroundingText(1, 0)
            if (currentWord.isNotEmpty()) {
                currentWord.deleteCharAt(currentWord.length - 1)
            }
        }
        refreshSuggestions()
    }

    private fun refreshSuggestions() {
        val word = currentWord.toString()
        if (tamilMode && word.isNotEmpty()) {
            val tamil = TamilTransliterator.toTamil(word)
            btnSug1.text = word
            btnSug2.text = tamil
            btnSug3.text = "✨ Tap Space"
        } else {
            val sugs = TamilTransliterator.suggestEnglish(word)
            btnSug1.text = sugs.getOrElse(0) { "" }
            btnSug2.text = sugs.getOrElse(1) { "" }
            btnSug3.text = sugs.getOrElse(2) { "" }
        }
    }

    private fun applySuggestion(chosen: String) {
        val ic: InputConnection = currentInputConnection ?: return
        if (currentWord.isNotEmpty()) {
            ic.deleteSurroundingText(currentWord.length, 0)
        }
        ic.commitText("$chosen ", 1)
        currentWord.clear()
        refreshSuggestions()
    }

    private fun runAiAction(action: AiAction) {
        val ic: InputConnection = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString()
        val hasSelection = !selected.isNullOrBlank()
        val sourceText = if (hasSelection) selected!! else (ic.getTextBeforeCursor(400, 0)?.toString() ?: "")

        if (sourceText.isBlank()) {
            Toast.makeText(this, "Type or select text first!", Toast.LENGTH_SHORT).show()
            return
        }

        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        val apiKey = prefs.getString("groq_api_key", "") ?: ""

        btnSug1.text = "⏳ Working..."
        btnSug2.text = ""
        btnSug3.text = ""

        serviceScope.launch {
            val res = AiHelper.process(sourceText, action, apiKey)
            if (!res.ok) {
                refreshSuggestions()
                Toast.makeText(this@KeyboardService, "Translate failed: ${res.error}", Toast.LENGTH_LONG).show()
                return@launch
            }

            val finalIc = currentInputConnection ?: return@launch
            if (hasSelection) {
                finalIc.commitText(res.text, 1)
            } else {
                // Delete exact source length if cursor still follows sourceText
                val currentTail = finalIc.getTextBeforeCursor(sourceText.length + 10, 0)?.toString() ?: ""
                if (currentTail.endsWith(sourceText)) {
                    finalIc.deleteSurroundingText(sourceText.length, 0)
                }
                finalIc.commitText(res.text, 1)
            }

            undoOriginalText = sourceText
            undoAiLength = res.text.length
            undoWasSelection = hasSelection
            btnUndoAi.visibility = View.VISIBLE
            currentWord.clear()
            btnSug1.text = "✓ Done"
        }
    }

    private fun handleUndoAi() {
        val orig = undoOriginalText ?: return
        val ic = currentInputConnection ?: return
        ic.deleteSurroundingText(undoAiLength, 0)
        ic.commitText(orig, 1)
        hideUndo()
        refreshSuggestions()
    }

    private fun hideUndo() {
        undoOriginalText = null
        undoAiLength = 0
        btnUndoAi.visibility = View.GONE
    }

    private fun buildEmojiGrid() {
        val container = rootView.findViewById<LinearLayout>(R.id.emojiRowsContainer)
        container.removeAllViews()
        val cols = 8
        for (start in emojis.indices step cols) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (44 * resources.displayMetrics.density).toInt()
                )
            }
            for (c in 0 until cols) {
                val idx = start + c
                val emoji = if (idx < emojis.size) emojis[idx] else ""
                val btn = Button(this).apply {
                    text = emoji
                    textSize = 20f
                    setBackgroundColor(0x00000000)
                    setPadding(0, 0, 0, 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    if (emoji.isNotEmpty()) {
                        setOnClickListener {
                            hapticTap()
                            currentInputConnection?.commitText(emoji, 1)
                        }
                    }
                }
                row.addView(btn)
            }
            container.addView(row)
        }
    }

    private fun registerClipboardListener() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.getItemAt(0)?.text?.toString()?.let { addClip(it) }
            cm.addPrimaryClipChangedListener {
                cm.primaryClip?.getItemAt(0)?.text?.toString()?.let { addClip(it) }
            }
        } catch (_: Exception) {
        }
    }

    private fun addClip(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        clipHistory.remove(clean)
        clipHistory.addFirst(clean)
        while (clipHistory.size > 15) clipHistory.removeLast()
    }

    private fun refreshClipboardDrawer() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.getItemAt(0)?.text?.toString()?.let { addClip(it) }
        } catch (_: Exception) {
        }
        clipboardItemsContainer.removeAllViews()
        if (clipHistory.isEmpty()) {
            val emptyBtn = Button(this).apply {
                text = "Copy any text to see it here!"
                isAllCaps = false
                setTextColor(0xFF94A3B8.toInt())
                setBackgroundColor(0x00000000)
            }
            clipboardItemsContainer.addView(emptyBtn)
            return
        }
        for (item in clipHistory) {
            val btn = Button(this).apply {
                text = item
                isAllCaps = false
                maxLines = 2
                setTextColor(0xFFF1F5F9.toInt())
                setBackgroundResource(R.drawable.key_bg)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 6
                layoutParams = lp
                setOnClickListener {
                    hapticTap()
                    currentInputConnection?.commitText(item, 1)
                    showPanel(keysPanel)
                }
            }
            clipboardItemsContainer.addView(btn)
        }
    }

    private fun hapticTap() {
        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        if (!prefs.getBoolean("haptic_on", true)) return
        try {
            val vib = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(14, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(14)
            }
        } catch (_: Exception) {
        }
    }

    override fun onStartInput(attribute: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        currentWord.clear()
        page = KeyboardPage.ABC
        shiftState = ShiftState.ONCE
        if (::rootView.isInitialized) {
            showPanel(keysPanel)
            renderKeyboardLabels()
            refreshSuggestions()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        serviceJob.cancel()
        super.onDestroy()
    }
}

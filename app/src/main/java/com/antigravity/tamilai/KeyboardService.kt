package com.antigravity.tamilai

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class KeyboardService : InputMethodService() {

    private enum class KeyboardPage { ABC, SYM1, SYM2 }
    private enum class ShiftState { OFF, ONCE, LOCKED }

    private lateinit var rootView: View
    private lateinit var keyboardMainPanel: View
    private lateinit var aiDrawerPanel: View
    private lateinit var emojiPanel: View
    private lateinit var clipboardPanel: View
    private lateinit var numRowPanel: View

    private lateinit var tvDrawerTitle: TextView
    private lateinit var tvDrawerHint: TextView
    private lateinit var btnDrawerLang: Button
    private lateinit var drawerTabsContainer: LinearLayout
    private lateinit var drawerSubScroll: View
    private lateinit var drawerSubContainer: LinearLayout
    private lateinit var drawerResultsContainer: LinearLayout
    private lateinit var clipboardItemsContainer: LinearLayout

    private lateinit var btnShift: Button
    private lateinit var btnSymbol: Button
    private lateinit var btnSpace: Button
    private lateinit var btnUndoAi: Button
    private lateinit var btnSug1: Button
    private lateinit var btnSug2: Button
    private lateinit var btnSug3: Button

    private val row1Buttons = mutableListOf<Button>()
    private val row2Buttons = mutableListOf<Button>()
    private val row3Buttons = mutableListOf<Button>()

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var aiJob: Job? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var page = KeyboardPage.ABC
    private var shiftState = ShiftState.ONCE
    private var tamilMode = false
    private var showNumRow = true
    private var lastShiftTapTime = 0L
    private var lastSpaceTapTime = 0L

    private var currentWord = StringBuilder()

    // Undo buffer after Replace Text
    private var undoOriginalText: String? = null
    private var undoAiLength = 0

    // Captured text when opening AI drawer
    private var capturedText = ""
    private var capturedHasSelection = false
    private var capturedBeforeLen = 0
    private var capturedAfterLen = 0

    // Active AI drawer state
    private var currentDrawer = "TRANSLATE"
    private var currentTab = "Translate"
    private var currentSubOption = "Positive"
    private var currentTargetLang = "English"
    private var langPickerOpen = false

    private val clipHistory = ArrayDeque<String>()

    private val abcRow1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    private val abcRow2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    private val abcRow3 = listOf("z", "x", "c", "v", "b", "n", "m")

    private val sym1Row1WithNum = listOf("@", "#", "₹", "_", "&", "-", "+", "(", ")", "/")
    private val sym1Row1NoNum = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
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
            mainHandler.postDelayed(this, 50)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        rootView = layoutInflater.inflate(R.layout.keyboard_view, null)
        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        showNumRow = prefs.getBoolean("show_num_row", true)
        bindViews()
        setupListeners()
        buildEmojiGrid()
        registerClipboardListener()
        numRowPanel.visibility = if (showNumRow) View.VISIBLE else View.GONE
        renderKeyboardLabels()
        refreshSuggestions()
        return rootView
    }

    private fun bindViews() {
        keyboardMainPanel = rootView.findViewById(R.id.keyboardMainPanel)
        aiDrawerPanel = rootView.findViewById(R.id.aiDrawerPanel)
        emojiPanel = rootView.findViewById(R.id.emojiPanel)
        clipboardPanel = rootView.findViewById(R.id.clipboardPanel)
        numRowPanel = rootView.findViewById(R.id.numRowPanel)

        tvDrawerTitle = rootView.findViewById(R.id.tvDrawerTitle)
        tvDrawerHint = rootView.findViewById(R.id.tvDrawerHint)
        btnDrawerLang = rootView.findViewById(R.id.btnDrawerLang)
        drawerTabsContainer = rootView.findViewById(R.id.drawerTabsContainer)
        drawerSubScroll = rootView.findViewById(R.id.drawerSubScroll)
        drawerSubContainer = rootView.findViewById(R.id.drawerSubContainer)
        drawerResultsContainer = rootView.findViewById(R.id.drawerResultsContainer)
        clipboardItemsContainer = rootView.findViewById(R.id.clipboardItemsContainer)

        btnShift = rootView.findViewById(R.id.btnShift)
        btnSymbol = rootView.findViewById(R.id.btnSymbol)
        btnSpace = rootView.findViewById(R.id.btnSpace)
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
    private fun setupListeners() {
        // Dedicated 1..0 Number Row
        val numPairs = listOf(
            R.id.num_1 to "1", R.id.num_2 to "2", R.id.num_3 to "3", R.id.num_4 to "4", R.id.num_5 to "5",
            R.id.num_6 to "6", R.id.num_7 to "7", R.id.num_8 to "8", R.id.num_9 to "9", R.id.num_0 to "0"
        )
        for ((id, digit) in numPairs) {
            bindFastKey(rootView.findViewById(id)) { commitCharacter(digit) }
        }

        // Dynamic Letter / Symbol Rows
        for (btn in row1Buttons + row2Buttons + row3Buttons) {
            bindFastKey(btn) { commitCharacter(btn.text.toString()) }
        }

        bindFastKey(rootView.findViewById(R.id.btnDot)) { commitPunctuation(".") }
        bindFastKey(rootView.findViewById(R.id.btnSpace)) { handleSpace() }
        bindFastKey(rootView.findViewById(R.id.btnEnter)) { handleEnter() }
        bindFastKey(btnShift) { handleShiftOrSym2() }
        bindFastKey(btnSymbol) {
            page = if (page == KeyboardPage.ABC) KeyboardPage.SYM1 else KeyboardPage.ABC
            renderKeyboardLabels()
        }

        bindFastKey(rootView.findViewById(R.id.btnLangSwitch)) {
            tamilMode = !tamilMode
            page = KeyboardPage.ABC
            renderKeyboardLabels()
            refreshSuggestions()
            Toast.makeText(
                this,
                if (tamilMode) "தமிழ் (Tanglish Phonetic) Active" else "English (United States) Active",
                Toast.LENGTH_SHORT
            ).show()
        }

        val btnDelete = rootView.findViewById<Button>(R.id.btnDelete)
        btnDelete.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    hapticTap()
                    performBackspace()
                    mainHandler.postDelayed(deleteRepeatRunnable, 320)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(deleteRepeatRunnable)
                }
            }
            true
        }

        // CleverType Top Toolbar Icons
        rootView.findViewById<Button>(R.id.btnToolGrid).setOnClickListener { openCustomizationScreen() }
        rootView.findViewById<Button>(R.id.btnToolTranslate).setOnClickListener { openAiDrawer("TRANSLATE") }
        rootView.findViewById<Button>(R.id.btnToolWrite).setOnClickListener { openAiDrawer("WRITE") }
        rootView.findViewById<Button>(R.id.btnToolGrammar).setOnClickListener { openAiDrawer("GRAMMAR") }
        rootView.findViewById<Button>(R.id.btnToolTone).setOnClickListener { openAiDrawer("TONE") }
        rootView.findViewById<Button>(R.id.btnToolClip).setOnClickListener {
            refreshClipboardDrawer()
            showTopPanel(clipboardPanel)
        }
        rootView.findViewById<Button>(R.id.btnToolEmoji).setOnClickListener {
            showTopPanel(emojiPanel)
        }
        rootView.findViewById<Button>(R.id.btnToolNumRow).setOnClickListener {
            showNumRow = !showNumRow
            getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE).edit().putBoolean("show_num_row", showNumRow).apply()
            numRowPanel.visibility = if (showNumRow) View.VISIBLE else View.GONE
            renderKeyboardLabels()
        }

        // Suggestion strip & green quick checkmark
        btnUndoAi.setOnClickListener { handleUndoAi() }
        rootView.findViewById<Button>(R.id.btnQuickTranslateCheck).setOnClickListener {
            openAiDrawer("TRANSLATE")
        }
        for (sugBtn in listOf(btnSug1, btnSug2, btnSug3)) {
            sugBtn.setOnClickListener {
                val chosen = sugBtn.text.toString().trim()
                if (chosen.isNotEmpty() && !chosen.startsWith("Tap")) {
                    applySuggestion(chosen)
                }
            }
        }

        // Drawer Controls
        rootView.findViewById<Button>(R.id.btnDrawerBack).setOnClickListener { showTopPanel(keyboardMainPanel) }
        rootView.findViewById<Button>(R.id.btnDrawerCollapse).setOnClickListener { showTopPanel(keyboardMainPanel) }
        rootView.findViewById<Button>(R.id.btnDrawerRefresh).setOnClickListener { fetchDrawerResults() }
        btnDrawerLang.setOnClickListener { toggleLanguagePicker() }

        rootView.findViewById<Button>(R.id.btnEmojiBack).setOnClickListener { showTopPanel(keyboardMainPanel) }
        rootView.findViewById<Button>(R.id.btnEmojiBackTop).setOnClickListener { showTopPanel(keyboardMainPanel) }
        rootView.findViewById<Button>(R.id.btnClipBack).setOnClickListener { showTopPanel(keyboardMainPanel) }
        rootView.findViewById<Button>(R.id.btnClipBackTop).setOnClickListener { showTopPanel(keyboardMainPanel) }
    }

    private fun showTopPanel(target: View) {
        keyboardMainPanel.visibility = if (target === keyboardMainPanel) View.VISIBLE else View.GONE
        aiDrawerPanel.visibility = if (target === aiDrawerPanel) View.VISIBLE else View.GONE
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
            KeyboardPage.SYM1 -> Triple(if (showNumRow) sym1Row1WithNum else sym1Row1NoNum, sym1Row2, sym1Row3)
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
        btnSpace.text = if (tamilMode) "தமிழ் (Tanglish)" else "English (United States)"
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
        val ic = currentInputConnection ?: return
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
        val ic = currentInputConnection ?: return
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
        val ic = currentInputConnection ?: return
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
        val ic = currentInputConnection ?: return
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
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!TextUtils.isEmpty(selected)) {
            ic.commitText("", 1)
            currentWord.clear()
        } else {
            ic.deleteSurroundingText(1, 0)
            if (currentWord.isNotEmpty()) currentWord.deleteCharAt(currentWord.length - 1)
        }
        refreshSuggestions()
    }

    private fun refreshSuggestions() {
        val word = currentWord.toString()
        if (tamilMode && word.isNotEmpty()) {
            btnSug1.text = word
            btnSug2.text = TamilTransliterator.toTamil(word)
            btnSug3.text = "Tap Space"
        } else {
            val sugs = TamilTransliterator.suggestEnglish(word)
            btnSug1.text = sugs.getOrElse(0) { "" }
            btnSug2.text = sugs.getOrElse(1) { "" }
            btnSug3.text = sugs.getOrElse(2) { "" }
        }
    }

    private fun applySuggestion(chosen: String) {
        val ic = currentInputConnection ?: return
        if (currentWord.isNotEmpty()) ic.deleteSurroundingText(currentWord.length, 0)
        ic.commitText("$chosen ", 1)
        currentWord.clear()
        refreshSuggestions()
    }

    // ==================== CLEVERTYPE AI DRAWERS ====================

    private fun captureCurrentText() {
        val ic = currentInputConnection
        if (ic == null) {
            capturedText = ""
            capturedHasSelection = false
            capturedBeforeLen = 0
            capturedAfterLen = 0
            return
        }
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrBlank()) {
            capturedText = selected
            capturedHasSelection = true
            capturedBeforeLen = 0
            capturedAfterLen = 0
        } else {
            val before = ic.getTextBeforeCursor(500, 0)?.toString() ?: ""
            val after = ic.getTextAfterCursor(200, 0)?.toString() ?: ""
            capturedText = (before + after).trim()
            capturedHasSelection = false
            capturedBeforeLen = before.length
            capturedAfterLen = after.length
        }
    }

    private fun openAiDrawer(drawer: String) {
        captureCurrentText()
        if (capturedText.isBlank()) {
            Toast.makeText(this, "Type or select text first!", Toast.LENGTH_SHORT).show()
            return
        }
        currentDrawer = drawer
        langPickerOpen = false

        when (drawer) {
            "TRANSLATE" -> {
                tvDrawerTitle.text = "Translate"
                currentTab = "Translate"
                if (currentTargetLang == "Auto") currentTargetLang = "English"
            }
            "WRITE" -> {
                tvDrawerTitle.text = "AI Writing Assistance"
                currentTab = "Humanise"
                currentTargetLang = "English"
            }
            "GRAMMAR" -> {
                tvDrawerTitle.text = "Fix Grammar"
                currentTab = "Grammar Fix"
                currentTargetLang = "Auto"
            }
            "TONE" -> {
                tvDrawerTitle.text = "Word Tone"
                currentTab = "Conversational"
                currentTargetLang = "Auto"
            }
        }

        btnDrawerLang.text = "$currentTargetLang ▾"
        showTopPanel(aiDrawerPanel)
        renderDrawerTabs()
        renderDrawerSubPills()
        fetchDrawerResults()
    }

    private fun getCustomPrompts(category: String): List<Pair<String, String>> {
        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        val raw = prefs.getString("custom_prompts_json", "[]") ?: "[]"
        val out = mutableListOf<Pair<String, String>>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                if (obj.optString("category") == category) {
                    out.add(obj.optString("name") to obj.optString("instruction"))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun makeChipButton(label: String, active: Boolean, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(if (active) 0xFFFFFFFF.toInt() else 0xFFD4D4D8.toInt())
            setBackgroundResource(if (active) R.drawable.ai_chip_active_bg else R.drawable.ai_chip_bg)
            setPadding(dp(12), 0, dp(12), 0)
            minWidth = 0
            minHeight = 0
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(32))
            lp.marginEnd = dp(6)
            layoutParams = lp
            setOnClickListener {
                hapticTap()
                onClick()
            }
        }
    }

    private fun renderDrawerTabs() {
        drawerTabsContainer.removeAllViews()
        val tabs = mutableListOf<String>()
        when (currentDrawer) {
            "TRANSLATE" -> {
                listOf("English", "தமிழ் (Tamil)", "Hindi", "Malayalam", "Telugu", "French", "Spanish").forEach {
                    drawerTabsContainer.addView(
                        makeChipButton(it, currentTargetLang == it) {
                            currentTargetLang = it
                            btnDrawerLang.text = "$it ▾"
                            renderDrawerTabs()
                            fetchDrawerResults()
                        }
                    )
                }
                return
            }
            "WRITE" -> {
                tabs.addAll(listOf("ChatGPT", "Humanise", "Reply", "Idioms", "Continue Writing", "Caption/Post"))
                getCustomPrompts("WRITE").forEach { tabs.add(it.first) }
                tabs.add("+ Add More To Keyboard")
            }
            "GRAMMAR" -> {
                tabs.addAll(listOf("Grammar Fix", "Rephrase", "Add emojis", "Realistic"))
                getCustomPrompts("GRAMMAR").forEach { tabs.add(it.first) }
                tabs.add("+ Add Fix Grammar Prompt")
            }
            "TONE" -> {
                tabs.addAll(listOf(
                    "Conversational", "Empathetic", "Funny", "Poetic",
                    "Shorten", "Sarcastic", "Angry", "Flirty",
                    "Gen-Z", "Witty", "Professional"
                ))
                getCustomPrompts("TONE").forEach { tabs.add(it.first) }
                tabs.add("+ Add custom Tone")
            }
        }

        for (t in tabs) {
            val isAdd = t.startsWith("+ Add")
            val displayLabel = when (t) {
                "ChatGPT" -> "💬 ChatGPT"
                "Humanise" -> "💡 Humanise"
                "Reply" -> "💬 Reply"
                "Idioms" -> "🗣️ Idioms"
                "Grammar Fix" -> "🪄 Grammar Fix"
                "Rephrase" -> "📄 Rephrase"
                "Add emojis" -> "🎉 Add emojis"
                "Realistic" -> "💡 Realistic"
                "Professional" -> "⭐ Professional"
                else -> t
            }
            drawerTabsContainer.addView(
                makeChipButton(displayLabel, !isAdd && currentTab == t) {
                    if (isAdd) {
                        openCustomizationScreen()
                    } else {
                        currentTab = t
                        renderDrawerTabs()
                        renderDrawerSubPills()
                        fetchDrawerResults()
                    }
                }
            )
        }
    }

    private fun renderDrawerSubPills() {
        drawerSubContainer.removeAllViews()
        if (langPickerOpen) {
            drawerSubScroll.visibility = View.VISIBLE
            listOf("Auto", "English", "தமிழ் (Tamil)", "Hindi", "Malayalam", "Telugu", "French", "Spanish").forEach { lang ->
                drawerSubContainer.addView(
                    makeChipButton(lang, currentTargetLang == lang) {
                        currentTargetLang = lang
                        btnDrawerLang.text = "$lang ▾"
                        langPickerOpen = false
                        renderDrawerSubPills()
                        fetchDrawerResults()
                    }
                )
            }
            return
        }

        if (currentDrawer == "WRITE" && currentTab == "Reply") {
            drawerSubScroll.visibility = View.VISIBLE
            listOf("Positive", "Negative", "Neutral").forEach { sentiment ->
                drawerSubContainer.addView(
                    makeChipButton(sentiment, currentSubOption == sentiment) {
                        currentSubOption = sentiment
                        renderDrawerSubPills()
                        fetchDrawerResults()
                    }
                )
            }
            return
        }

        drawerSubScroll.visibility = View.GONE
    }

    private fun toggleLanguagePicker() {
        langPickerOpen = !langPickerOpen
        renderDrawerSubPills()
    }

    private fun updateDrawerHint() {
        val hint = when {
            currentDrawer == "WRITE" && currentTab == "ChatGPT" -> "ChatGPT responds to your text input. Ask anything!"
            currentDrawer == "WRITE" && currentTab == "Idioms" -> "It rephrases sentences as natural idioms."
            currentDrawer == "TONE" -> "Tap any tone variation below to replace your text:"
            else -> ""
        }
        if (hint.isNotEmpty()) {
            tvDrawerHint.text = hint
            tvDrawerHint.visibility = View.VISIBLE
        } else {
            tvDrawerHint.visibility = View.GONE
        }
    }

    private fun fetchDrawerResults() {
        updateDrawerHint()
        aiJob?.cancel()
        drawerResultsContainer.removeAllViews()

        // Skeleton loading cards matching CleverType video
        for (i in 0 until (if (currentDrawer == "TONE" || (currentDrawer == "WRITE" && currentTab == "Reply")) 3 else 1)) {
            val shimmer = TextView(this).apply {
                text = if (i == 0) "⏳ Generating clever response..." else "⏳ Preparing variation..."
                setTextColor(0xFF94A3B8.toInt())
                textSize = 13.5f
                setBackgroundResource(R.drawable.ai_card_bg)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = dp(8)
                layoutParams = lp
            }
            drawerResultsContainer.addView(shimmer)
        }

        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        val apiKey = prefs.getString("groq_api_key", "") ?: ""
        val customInstruction = getCustomPrompts(currentDrawer).firstOrNull { it.first == currentTab }?.second ?: ""

        aiJob = serviceScope.launch {
            val resp = AiHelper.runFeature(
                inputText = capturedText,
                drawer = currentDrawer,
                tab = currentTab,
                subOption = currentSubOption,
                targetLang = currentTargetLang,
                apiKey = apiKey,
                customInstruction = customInstruction
            )
            drawerResultsContainer.removeAllViews()

            if (!resp.ok || resp.items.isEmpty()) {
                val errTv = TextView(this@KeyboardService).apply {
                    text = "⚠️ ${resp.error.ifEmpty { "Check mobile internet connection" }}"
                    setTextColor(0xFFFCA5A5.toInt())
                    textSize = 13f
                    setBackgroundResource(R.drawable.ai_card_bg)
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                }
                drawerResultsContainer.addView(errTv)
                return@launch
            }

            val isMultiList = resp.items.size > 1
            for (optionText in resp.items) {
                if (isMultiList) {
                    val cardBtn = Button(this@KeyboardService).apply {
                        text = optionText
                        isAllCaps = false
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        setTextColor(0xFFF4F4F5.toInt())
                        textSize = 13.5f
                        setBackgroundResource(R.drawable.ai_card_bg)
                        setPadding(dp(14), dp(12), dp(14), dp(12))
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.bottomMargin = dp(8)
                        layoutParams = lp
                        setOnClickListener {
                            hapticTap()
                            replaceInputWith(optionText)
                        }
                    }
                    drawerResultsContainer.addView(cardBtn)
                } else {
                    val cardBox = LinearLayout(this@KeyboardService).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(R.drawable.ai_card_bg)
                        setPadding(dp(14), dp(12), dp(14), dp(12))
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.bottomMargin = dp(8)
                        layoutParams = lp
                    }
                    val resultTv = TextView(this@KeyboardService).apply {
                        text = optionText
                        setTextColor(0xFFF4F4F5.toInt())
                        textSize = 14.5f
                    }
                    val replaceBtn = Button(this@KeyboardService).apply {
                        text = "Replace Text"
                        isAllCaps = false
                        textSize = 12.5f
                        setTextColor(0xFFFFFFFF.toInt())
                        setBackgroundResource(R.drawable.key_enter_bg)
                        setPadding(dp(14), 0, dp(14), 0)
                        minWidth = 0
                        minHeight = 0
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34))
                        lp.topMargin = dp(10)
                        layoutParams = lp
                        setOnClickListener {
                            hapticTap()
                            replaceInputWith(optionText)
                        }
                    }
                    cardBox.addView(resultTv)
                    cardBox.addView(replaceBtn)
                    drawerResultsContainer.addView(cardBox)
                }
            }
        }
    }

    private fun replaceInputWith(newText: String) {
        val ic = currentInputConnection ?: return
        if (capturedHasSelection) {
            ic.commitText(newText, 1)
        } else {
            ic.deleteSurroundingText(capturedBeforeLen, capturedAfterLen)
            ic.commitText(newText, 1)
        }
        undoOriginalText = capturedText
        undoAiLength = newText.length
        btnUndoAi.visibility = View.VISIBLE
        currentWord.clear()
        showTopPanel(keyboardMainPanel)
        btnSug1.text = "✓ Replaced"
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

    private fun openCustomizationScreen() {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun buildEmojiGrid() {
        val container = rootView.findViewById<LinearLayout>(R.id.emojiRowsContainer)
        container.removeAllViews()
        val cols = 8
        for (start in emojis.indices step cols) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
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
                text = "Copy any text to see snippets here!"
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
                setTextColor(0xFFF4F4F5.toInt())
                setBackgroundResource(R.drawable.ai_card_bg)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = dp(6)
                layoutParams = lp
                setOnClickListener {
                    hapticTap()
                    currentInputConnection?.commitText(item, 1)
                    showTopPanel(keyboardMainPanel)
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
                vib.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(12)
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
            showTopPanel(keyboardMainPanel)
            renderKeyboardLabels()
            refreshSuggestions()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        serviceJob.cancelChildren()
        serviceJob.cancel()
        super.onDestroy()
    }
}

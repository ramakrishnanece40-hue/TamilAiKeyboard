package com.antigravity.tamilai

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var customPromptList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnEnable = findViewById<Button>(R.id.btnEnableKeyboard)
        val btnSelect = findViewById<Button>(R.id.btnSelectKeyboard)
        val cbVibration = findViewById<CheckBox>(R.id.cbVibration)
        val cbNumberRow = findViewById<CheckBox>(R.id.cbNumberRow)
        val spCategory = findViewById<Spinner>(R.id.spPromptCategory)
        val etCustomName = findViewById<EditText>(R.id.etCustomName)
        val etCustomInstruction = findViewById<EditText>(R.id.etCustomInstruction)
        val btnAddCustomPrompt = findViewById<Button>(R.id.btnAddCustomPrompt)
        customPromptList = findViewById(R.id.customPromptList)

        val etApiKey = findViewById<EditText>(R.id.etApiKey)
        val btnSaveKey = findViewById<Button>(R.id.btnSaveKey)

        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        etApiKey.setText(prefs.getString("groq_api_key", ""))
        cbVibration.isChecked = prefs.getBoolean("haptic_on", true)
        cbNumberRow.isChecked = prefs.getBoolean("show_num_row", true)

        val categories = listOf("WRITE" to "AI Writing Assistance", "GRAMMAR" to "Fix Grammar", "TONE" to "Word Tone")
        spCategory.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            categories.map { it.second }
        )

        btnEnable.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        btnSelect.setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        cbVibration.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("haptic_on", isChecked).apply()
        }

        cbNumberRow.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("show_num_row", isChecked).apply()
        }

        btnAddCustomPrompt.setOnClickListener {
            val name = etCustomName.text.toString().trim()
            val inst = etCustomInstruction.text.toString().trim()
            if (name.isEmpty() || inst.isEmpty()) {
                Toast.makeText(this, "Enter both Tab Name and Instruction!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val catCode = categories[spCategory.selectedItemPosition].first
            val arr = try {
                JSONArray(prefs.getString("custom_prompts_json", "[]") ?: "[]")
            } catch (_: Exception) {
                JSONArray()
            }
            arr.put(JSONObject().apply {
                put("category", catCode)
                put("name", name)
                put("instruction", inst)
            })
            prefs.edit().putString("custom_prompts_json", arr.toString()).apply()
            etCustomName.setText("")
            etCustomInstruction.setText("")
            renderCustomPrompts()
            Toast.makeText(this, "Added '$name' to Keyboard!", Toast.LENGTH_SHORT).show()
        }

        btnSaveKey.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            prefs.edit()
                .putString("groq_api_key", key)
                .putBoolean("haptic_on", cbVibration.isChecked)
                .putBoolean("show_num_row", cbNumberRow.isChecked)
                .apply()
            Toast.makeText(this, "All Settings Saved!", Toast.LENGTH_SHORT).show()
        }

        renderCustomPrompts()
    }

    private fun renderCustomPrompts() {
        customPromptList.removeAllViews()
        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString("custom_prompts_json", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val label = "[${obj.optString("category")}] ${obj.optString("name")} — Tap to Remove"
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 12f
                setTextColor(0xFFE2E8F0.toInt())
                setBackgroundColor(0xFF1E293B.toInt())
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = 6
                layoutParams = lp
                setOnClickListener {
                    val next = JSONArray()
                    for (j in 0 until arr.length()) {
                        if (j != i) next.put(arr.get(j))
                    }
                    prefs.edit().putString("custom_prompts_json", next.toString()).apply()
                    renderCustomPrompts()
                }
            }
            customPromptList.addView(btn)
        }
    }
}

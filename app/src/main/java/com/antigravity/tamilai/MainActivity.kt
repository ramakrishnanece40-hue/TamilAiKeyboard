package com.antigravity.tamilai

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnEnable = findViewById<Button>(R.id.btnEnableKeyboard)
        val btnSelect = findViewById<Button>(R.id.btnSelectKeyboard)
        val cbVibration = findViewById<CheckBox>(R.id.cbVibration)
        val etApiKey = findViewById<EditText>(R.id.etApiKey)
        val btnSaveKey = findViewById<Button>(R.id.btnSaveKey)

        val prefs = getSharedPreferences("TamilKeyPrefs", MODE_PRIVATE)
        etApiKey.setText(prefs.getString("groq_api_key", ""))
        cbVibration.isChecked = prefs.getBoolean("haptic_on", true)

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

        btnSaveKey.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            prefs.edit()
                .putString("groq_api_key", key)
                .putBoolean("haptic_on", cbVibration.isChecked)
                .apply()
            Toast.makeText(this, "Settings Saved! Free AI Ready.", Toast.LENGTH_SHORT).show()
        }
    }
}

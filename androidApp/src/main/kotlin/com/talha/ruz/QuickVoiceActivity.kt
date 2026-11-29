package com.talha.ruz

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.talha.ruz.widget.RuzWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Widget'taki 🎤: uygulamayı açmadan (şeffaf ekran) Türkçe konuşma tanımayı başlatır,
 * söyleneni doğrudan "Hızlı notlar" listesine görev olarak ekler.
 */
class QuickVoiceActivity : ComponentActivity() {
    private val recognize = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        } else {
            null
        }
        if (text.isNullOrBlank()) {
            finish()
            return@registerForActivityResult
        }
        val repo = (application as RuzApplication).deps.repository
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            val quick = repo.ensureQuickList()
            repo.addTask(quick, text.replaceFirstChar { it.uppercase() })
            Toast.makeText(applicationContext, "Hızlı notlara eklendi: $text", Toast.LENGTH_SHORT).show()
            runCatching { RuzWidget.refresh(applicationContext) }
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // tanıma penceresi zaten açık
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Hızlı not söyle")
        }
        try {
            recognize.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Bu telefonda konuşma tanıma bulunamadı.", Toast.LENGTH_LONG).show()
            finish()
        }
    }
}

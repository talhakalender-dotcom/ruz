package com.talha.ruz.wear

import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.wear.input.RemoteInputIntentHelper
import com.talha.ruz.agenda.WatchPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Saatte 🎤: söyleneni telefondaki Hızlı notlar'a ekler.
 * Sesli yazma yoksa saatin kendi giriş ekranı (ses/klavye) açılır.
 */
class VoiceNoteActivity : ComponentActivity() {
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        handle(r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull())
    }

    private val remote = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        handle(r.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(KEY)?.toString() })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Hızlı not")
        try {
            speech.launch(intent)
        } catch (e: ActivityNotFoundException) {
            launchRemoteInput()
        }
    }

    private fun launchRemoteInput() {
        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(RemoteInput.Builder(KEY).setLabel("Hızlı not").build()))
        try {
            remote.launch(intent)
        } catch (e: Exception) {
            finish()
        }
    }

    private fun handle(text: String?) {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) {
            finish()
            return
        }
        CoroutineScope(Dispatchers.Main.immediate).launch {
            val ok = Phone.send(applicationContext, WatchPaths.ADD, t)
            Toast.makeText(
                applicationContext,
                if (ok) "Hızlı notlara eklendi" else "Telefona ulaşılamadı",
                Toast.LENGTH_SHORT,
            ).show()
            finish()
        }
    }

    private companion object {
        const val KEY = "note"
    }
}

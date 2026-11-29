package com.talha.ruz

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.talha.ruz.ui.theme.RuzTheme
import com.talha.ruz.widget.EXTRA_LIST_ID
import com.talha.ruz.widget.ListWidgetPrefs
import com.talha.ruz.widget.RuzWidgets
import kotlinx.coroutines.launch

/** Liste widget'ında başlığa dokununca: hangi liste gösterilsin? (Google Görevler widget'ı gibi.) */
class ListPickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, -1)
        val current = intent.getStringExtra(EXTRA_LIST_ID)
        val repo = (application as RuzApplication).deps.repository
        setContent {
            RuzTheme {
                val lists by repo.lists.collectAsState(emptyList())
                val scope = rememberCoroutineScope()
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("Liste seç") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            lists.forEach { l ->
                                val selected = l.id == current
                                Text(
                                    l.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (selected) FontWeight.Bold else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (widgetId != -1) ListWidgetPrefs.setListId(applicationContext, widgetId, l.id)
                                            scope.launch {
                                                runCatching { RuzWidgets.refresh(applicationContext) }
                                                finish()
                                            }
                                        }
                                        .padding(vertical = 14.dp),
                                )
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { finish() }) { Text("Kapat") } },
                )
            }
        }
    }

    companion object {
        const val EXTRA_WIDGET_ID = "ruz.widgetId"
    }
}

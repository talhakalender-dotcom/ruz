package com.talha.ruz

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.talha.ruz.ui.localNow
import com.talha.ruz.ui.tasks.NewTaskSheet
import com.talha.ruz.ui.theme.RuzTheme
import com.talha.ruz.widget.EXTRA_LIST_ID
import kotlinx.coroutines.launch

/**
 * Widget'taki +: uygulamayı açmadan, ana ekranın üstünde alttan "Yeni görev" paneli (Google Görevler widget'ı gibi).
 * Görev widget'ta gösterilen listeye (varsayılan Hızlı notlar) eklenir; panelden başka liste seçilebilir.
 */
class QuickAddActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as RuzApplication).deps.repository
        val wanted = intent.getStringExtra(EXTRA_LIST_ID)
        setContent {
            RuzTheme {
                val lists by repo.lists.collectAsState(emptyList())
                var quickId by remember { mutableStateOf<String?>(null) }
                val scope = rememberCoroutineScope()
                LaunchedEffect(Unit) { quickId = repo.ensureQuickList() }
                // Widget'ta gösterilen liste (hâlâ varsa), yoksa Hızlı notlar.
                val target = lists.firstOrNull { it.id == wanted }?.id ?: quickId
                if (target != null && lists.isNotEmpty()) {
                    NewTaskSheet(
                        lists = lists,
                        initialListId = target,
                        chooseList = true,
                        today = localNow().date,
                        onSave = { n ->
                            scope.launch {
                                repo.addTask(n.listId, n.title, notes = n.notes, starred = n.starred, dates = n.dates)
                                val name = lists.firstOrNull { it.id == n.listId }?.name ?: ""
                                Toast.makeText(applicationContext, "\"$name\" listesine eklendi", Toast.LENGTH_SHORT).show()
                                finish()
                            }
                        },
                        onDismiss = { finish() },
                    )
                }
            }
        }
    }
}

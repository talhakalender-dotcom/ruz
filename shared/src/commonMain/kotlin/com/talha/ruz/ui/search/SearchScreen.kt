package com.talha.ruz.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.talha.ruz.data.RuzList
import com.talha.ruz.data.RuzTask
import com.talha.ruz.platform.PlatformBackHandler
import com.talha.ruz.ui.datesLabel
import kotlinx.datetime.LocalDate

/** Türkçe büyük/küçük harf farkı gözetmeden karşılaştırma için (İ/ı dahil). */
private fun String.fold(): String = replace('İ', 'i').replace('I', 'ı').lowercase()

/**
 * Bütün listelerde arama: başlıkta ve ayrıntıda geçen görevler (tamamlananlar sonda).
 * Sonuca dokununca görev açılır; geri gelince arama yerinde durur.
 */
@Composable
fun SearchScreen(
    lists: List<RuzList>,
    tasks: List<RuzTask>,
    today: LocalDate,
    onOpen: (RuzTask) -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    PlatformBackHandler(enabled = true, onBack = onClose)

    val listNames = lists.associate { it.id to it.name }
    val byId = tasks.associateBy { it.id }
    val q = query.trim().fold()
    val results = if (q.isEmpty()) {
        emptyList()
    } else {
        tasks.filter { it.listId in listNames && (it.title.fold().contains(q) || it.notes.fold().contains(q)) }
            .sortedWith(compareBy({ it.done }, { !it.title.fold().contains(q) }, { it.dates.firstAt == null }, { it.dates.firstAt }))
    }

    Surface(color = colors.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri") }
                TextField(
                    value = query,
                    onValueChange = { query = it.replace("\n", "") },
                    placeholder = { Text("Görevlerde ara") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Temizle") }
                        }
                    },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
            }
            HorizontalDivider(color = colors.outlineVariant)
            when {
                q.isEmpty() -> Hint("Başlıkta ya da ayrıntıda geçen bir kelime yaz.")
                results.isEmpty() -> Hint("\"${query.trim()}\" ile ilgili görev yok.")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        Text(
                            "${results.size} görev",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(results, key = { it.id }) { t ->
                        val parent = t.parentId?.let { byId[it]?.title }
                        val where = listOfNotNull(listNames[t.listId], parent).joinToString(" › ")
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onOpen(t) }
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    t.title.ifBlank { "(Başlıksız)" },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (t.done) colors.onSurfaceVariant else colors.onSurface,
                                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    where + if (t.done) " · tamamlandı" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            datesLabel(t.dates, today)?.let {
                                Spacer(Modifier.width(8.dp))
                                Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
    )
}

package io.github.wgquic.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wgquic.android.R
import io.github.wgquic.android.data.LogStore
import io.github.wgquic.android.model.LogEntry
import io.github.wgquic.android.model.LogLevel
import io.github.wgquic.android.ui.theme.LogErrorContainerDark
import io.github.wgquic.android.ui.theme.LogErrorContainerLight
import io.github.wgquic.android.ui.theme.LogErrorDark
import io.github.wgquic.android.ui.theme.LogErrorLight
import io.github.wgquic.android.ui.theme.LogWarnContainerDark
import io.github.wgquic.android.ui.theme.LogWarnContainerLight
import io.github.wgquic.android.ui.theme.LogWarnDark
import io.github.wgquic.android.ui.theme.LogWarnLight
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(
    logs: List<LogEntry>,
    onClearLogs: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val warnAccent = if (dark) LogWarnDark else LogWarnLight
    val warnContainer = if (dark) LogWarnContainerDark else LogWarnContainerLight
    val errorAccent = if (dark) LogErrorDark else LogErrorLight
    val errorContainer = if (dark) LogErrorContainerDark else LogErrorContainerLight

    var query by remember { mutableStateOf("") }
    var levelFilter by remember { mutableStateOf<LogLevel?>(null) }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
    val filtered = remember(logs, query, levelFilter) {
        val q = query.trim().lowercase()
        logs.asReversed().filter { entry ->
            val matchLevel = levelFilter == null || entry.level == levelFilter
            val matchQuery = q.isEmpty() ||
                entry.message.lowercase().contains(q) ||
                entry.tag.lowercase().contains(q)
            matchLevel && matchQuery
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.logs_title)) },
                actions = {
                    IconButton(
                        onClick = {
                            val text = LogStore.exportText()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("wg-quic logs", text))
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.logs_copied))
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.ContentCopy, stringResource(R.string.action_copy_all))
                    }
                    IconButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "wg-quic Android Logs")
                                putExtra(Intent.EXTRA_TEXT, LogStore.exportText())
                            }
                            context.startActivity(Intent.createChooser(shareIntent, null))
                        }
                    ) {
                        Icon(Icons.Outlined.Share, stringResource(R.string.action_share))
                    }
                    IconButton(
                        onClick = {
                            onClearLogs()
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.logs_cleared))
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.action_clear))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.logs_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = levelFilter == null,
                        onClick = { levelFilter = null },
                        label = { Text("ALL", maxLines = 1, softWrap = false) },
                    )
                    listOf(LogLevel.INFO, LogLevel.WARN, LogLevel.ERROR).forEach { lvl ->
                        val chipColors = when (lvl) {
                            LogLevel.WARN -> FilterChipDefaults.filterChipColors(
                                selectedContainerColor = warnContainer,
                                selectedLabelColor = warnAccent,
                            )
                            LogLevel.ERROR -> FilterChipDefaults.filterChipColors(
                                selectedContainerColor = errorContainer,
                                selectedLabelColor = errorAccent,
                            )
                            else -> FilterChipDefaults.filterChipColors()
                        }
                        FilterChip(
                            selected = levelFilter == lvl,
                            onClick = { levelFilter = if (levelFilter == lvl) null else lvl },
                            colors = chipColors,
                            label = { Text(lvl.name, maxLines = 1, softWrap = false) },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.logs_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        val (accentColor, cardColor, borderColor) = when (entry.level) {
                            LogLevel.ERROR -> Triple(
                                errorAccent,
                                errorContainer,
                                errorAccent.copy(alpha = 0.35f),
                            )
                            LogLevel.WARN -> Triple(
                                warnAccent,
                                warnContainer,
                                warnAccent.copy(alpha = 0.35f),
                            )
                            LogLevel.INFO -> Triple(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.surfaceContainerLowest,
                                Color.Transparent,
                            )
                            LogLevel.DEBUG -> Triple(
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                MaterialTheme.colorScheme.surfaceContainerLowest,
                                Color.Transparent,
                            )
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = cardColor,
                            shape = RoundedCornerShape(10.dp),
                            tonalElevation = if (entry.level == LogLevel.WARN || entry.level == LogLevel.ERROR) 0.dp else 1.dp,
                            border = if (borderColor != Color.Transparent) BorderStroke(1.dp, borderColor) else null,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                            ) {
                                if (entry.level == LogLevel.WARN || entry.level == LogLevel.ERROR) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .fillMaxHeight()
                                            .background(accentColor)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            color = accentColor.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(4.dp),
                                        ) {
                                            Text(
                                                text = entry.level.name,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = accentColor,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            )
                                        }
                                        Text(
                                            text = entry.tag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = timeFormat.format(Date(entry.timestampMillis)),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = entry.message,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = if (entry.level == LogLevel.ERROR) {
                                            accentColor
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

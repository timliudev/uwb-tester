package com.example.uwbtest.presentation.screen.logviewer

import android.content.Intent
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.uwbtest.R
import com.example.uwbtest.domain.model.LogEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogViewerScreen(
    onBack: () -> Unit,
    viewModel: LogViewerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val shareSubject = stringResource(R.string.log_share_subject)

    LaunchedEffect(uiState.filtered.size) {
        if (uiState.filtered.isNotEmpty()) {
            listState.animateScrollToItem(uiState.filtered.lastIndex)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.log_viewer_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (uiState.isCapturingLogcat) {
                        CircularProgressIndicator(modifier = Modifier.padding(12.dp))
                    } else {
                        IconButton(onClick = { viewModel.captureLogcat() }) {
                            Icon(Icons.Default.BugReport, stringResource(R.string.log_capture_logcat))
                        }
                    }
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.log_refresh))
                    }
                    IconButton(onClick = { viewModel.clearLogs() }) {
                        Icon(Icons.Default.Clear, stringResource(R.string.log_clear))
                    }
                    IconButton(onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                            putExtra(Intent.EXTRA_TEXT, viewModel.getShareText())
                        }
                        context.startActivity(Intent.createChooser(shareIntent, null))
                    }) {
                        Icon(Icons.Default.Share, stringResource(R.string.log_share))
                    }
                },
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // A share of the available height, so the log list keeps room on short screens too.
            val logcatMaxHeight = maxHeight * LOGCAT_HEIGHT_FRACTION
            Column(modifier = Modifier.fillMaxSize()) {
                // ── Search ─────────────────────────────────────────
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::onSearchChanged,
                    label = { Text(stringResource(R.string.log_search_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    singleLine = true,
                )

                // ── Level filter chips ──────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LogViewerViewModel.LevelFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = uiState.filter == filter,
                            onClick = { viewModel.onFilterChanged(filter) },
                            label = { Text(stringResource(filter.labelRes), style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${uiState.filtered.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }

                // ── Log entries ────────────────────────────────────
                if (uiState.filtered.isEmpty()) {
                    // weight, not fillMaxSize: leave room for the logcat card below.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            stringResource(R.string.log_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(uiState.filtered) { entry ->
                            LogEntryRow(entry)
                        }
                    }
                }

                // ── Logcat section (if captured) ───────────────────
                uiState.logcatText?.let { logcat ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = logcatMaxHeight)
                            .padding(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.log_logcat_section),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                        )
                        Text(
                            text = logcat.takeLast(3000),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            // reverseScrolling: opens at the newest lines, at the bottom.
                            modifier = Modifier
                                .verticalScroll(rememberScrollState(), reverseScrolling = true)
                                .padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

private const val LOGCAT_HEIGHT_FRACTION = 0.4f

// DateTimeFormatter is immutable and thread-safe (unlike SimpleDateFormat).
private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

private fun levelColor(level: Int): Color = when (level) {
    Log.VERBOSE -> Color(0xFF9E9E9E)
    Log.DEBUG   -> Color(0xFF2196F3)
    Log.INFO    -> Color(0xFF4CAF50)
    Log.WARN    -> Color(0xFFFF9800)
    Log.ERROR   -> Color(0xFFF44336)
    else        -> Color(0xFF9E9E9E)
}

private fun levelChar(level: Int): String = when (level) {
    Log.VERBOSE -> "V"
    Log.DEBUG   -> "D"
    Log.INFO    -> "I"
    Log.WARN    -> "W"
    Log.ERROR   -> "E"
    else        -> "?"
}

@Composable
private fun LogEntryRow(entry: LogEntry) {
    val time = Instant.ofEpochMilli(entry.timestampMs)
        .atZone(ZoneId.systemDefault())
        .format(timeFormatter)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = time,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = levelChar(entry.level),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = levelColor(entry.level),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "${entry.tag}: ${entry.message}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
        )
    }
    entry.throwable?.let { t ->
        Text(
            text = "  ${t.javaClass.simpleName}: ${t.message}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = levelColor(Log.ERROR),
            modifier = Modifier.padding(start = 16.dp, bottom = 2.dp),
        )
    }
}

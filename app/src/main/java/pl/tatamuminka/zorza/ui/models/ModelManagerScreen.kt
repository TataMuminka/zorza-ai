package pl.tatamuminka.zorza.ui.models

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.data.BenchmarkState
import pl.tatamuminka.zorza.data.DownloadStatus
import pl.tatamuminka.zorza.data.HfFile
import pl.tatamuminka.zorza.data.HfRepo
import pl.tatamuminka.zorza.data.InstalledModel
import pl.tatamuminka.zorza.data.ModelManager
import pl.tatamuminka.zorza.data.ModelManagerHolder
import pl.tatamuminka.zorza.data.RecommendedModels
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerScreen(
    currentModelPath: String?,
    onBack: () -> Unit,
    onUseModel: (String) -> Unit,
    onClearModel: () -> Unit,
) {
    val context = LocalContext.current
    val manager = remember { ModelManagerHolder.get(context) }
    val networkEnabled = remember { context.resources.getBoolean(R.bool.network_enabled) }
    val installed by manager.installed.collectAsStateWithLifecycle()
    val downloads by manager.downloads.collectAsStateWithLifecycle()
    val benchmarks by manager.benchmarks.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val device = remember { manager.deviceInfo }

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchPerformed by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<HfRepo>>(emptyList()) }
    var filesRepo by remember { mutableStateOf<String?>(null) }
    var repoFiles by remember { mutableStateOf<List<HfFile>>(emptyList()) }
    var loadingFiles by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { manager.refresh() }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.models_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.device_info, device.label, device.ramGb),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (!networkEnabled) {
                item {
                    Text(
                        text = stringResource(R.string.models_offline_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (networkEnabled) {
                item { SectionHeader(stringResource(R.string.models_recommended)) }
                val recommended = RecommendedModels.forRam(device.ramGb)
                items(items = recommended, key = { "rec-${it.id}" }) { model ->
                    val key = manager.downloadKey(model.repo, model.fileName)
                    val fileName = model.fileName.substringAfterLast('/')
                    val installedModel = installed.firstOrNull { it.name == fileName }
                    ModelCard(
                        title = model.title,
                        subtitle = "${model.description} · ${formatBytes(model.approxBytes)} · ≥ ${model.minRamGb} GB RAM",
                        status = downloads[key],
                        installed = installedModel,
                        isActive = installedModel != null && installedModel.path == currentModelPath,
                        benchmark = null,
                        onBenchmark = null,
                        onDownload = { manager.download(model.repo, model.fileName) },
                        onCancel = { manager.cancel(key) },
                        onUse = { installedModel?.let { onUseModel(it.path) } },
                        onDelete = installedModel?.let { m ->
                            {
                                manager.delete(m)
                                if (m.path == currentModelPath) onClearModel()
                            }
                        },
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.models_installed)) }
            if (installed.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.models_no_installed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(items = installed, key = { "inst-${it.path}" }) { model ->
                    ModelCard(
                        title = model.name,
                        subtitle = installedSubtitle(model),
                        status = null,
                        installed = model,
                        isActive = model.path == currentModelPath,
                        benchmark = benchmarks[model.path],
                        onBenchmark = { manager.benchmark(model) },
                        onDownload = {},
                        onCancel = {},
                        onUse = { onUseModel(model.path) },
                        onDelete = {
                            manager.delete(model)
                            if (model.path == currentModelPath) onClearModel()
                        },
                    )
                }
            }

            if (networkEnabled) {
                item { SectionHeader(stringResource(R.string.models_hf)) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(stringResource(R.string.models_search_hint)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (query.isBlank()) return@Button
                                searching = true
                                searchPerformed = true
                                filesRepo = null
                                repoFiles = emptyList()
                                scope.launch {
                                    results = runCatching { manager.search(query) }.getOrDefault(emptyList())
                                    searching = false
                                }
                            },
                            enabled = !searching,
                        ) {
                            Text(stringResource(R.string.models_search_button))
                        }
                    }
                }
                if (searching) {
                    item { Text(stringResource(R.string.models_loading), style = MaterialTheme.typography.bodySmall) }
                } else if (searchPerformed && results.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.models_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(items = results, key = { "repo-${it.id}" }) { repo ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = repo.id,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            TextButton(onClick = {
                                if (filesRepo == repo.id) {
                                    filesRepo = null
                                    repoFiles = emptyList()
                                } else {
                                    filesRepo = repo.id
                                    loadingFiles = true
                                    repoFiles = emptyList()
                                    scope.launch {
                                        repoFiles = runCatching { manager.files(repo.id) }.getOrDefault(emptyList())
                                        loadingFiles = false
                                    }
                                }
                            }) {
                                Text(stringResource(R.string.models_files))
                            }
                        }
                        if (filesRepo == repo.id) {
                            if (loadingFiles) {
                                Text(stringResource(R.string.models_loading), style = MaterialTheme.typography.bodySmall)
                            } else {
                                repoFiles.take(12).forEach { file ->
                                    val key = manager.downloadKey(repo.id, file.path)
                                    val fileName = file.path.substringAfterLast('/')
                                    val installedModel = installed.firstOrNull { it.name == fileName }
                                    ModelCard(
                                        title = fileName,
                                        subtitle = formatBytes(file.size),
                                        status = downloads[key],
                                        installed = installedModel,
                                        isActive = installedModel != null && installedModel.path == currentModelPath,
                                        benchmark = null,
                                        onBenchmark = null,
                                        onDownload = { manager.download(repo.id, file.path) },
                                        onCancel = { manager.cancel(key) },
                                        onUse = { installedModel?.let { onUseModel(it.path) } },
                                        onDelete = installedModel?.let { m ->
                                            {
                                                manager.delete(m)
                                                if (m.path == currentModelPath) onClearModel()
                                            }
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

private fun installedSubtitle(model: InstalledModel): String {
    val parts = mutableListOf<String>()
    model.meta?.quantization?.let { parts += it }
    model.meta?.architecture?.let { parts += it }
    model.meta?.contextLength?.let { parts += "$it ctx" }
    parts += formatBytes(model.sizeBytes)
    return parts.joinToString(" · ")
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun ModelCard(
    title: String,
    subtitle: String,
    status: DownloadStatus?,
    installed: InstalledModel?,
    isActive: Boolean,
    benchmark: BenchmarkState?,
    onBenchmark: (() -> Unit)?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onUse: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainer.copy(alpha = 0.72f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (onDelete != null && installed != null && status == null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.models_delete),
                        tint = scheme.onSurfaceVariant,
                    )
                }
            }
        }
        when (status) {
            is DownloadStatus.Running -> {
                val fraction = if (status.total > 0) (status.done.toFloat() / status.total).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (status.total > 0) "${formatBytes(status.done)} / ${formatBytes(status.total)}" else formatBytes(status.done),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.models_cancel)) }
                }
            }
            is DownloadStatus.Done -> {
                if (installed != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isActive) {
                            Text(
                                text = stringResource(R.string.models_active),
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                            OutlinedButton(onClick = onUse) { Text(stringResource(R.string.models_use)) }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.models_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            is DownloadStatus.Failed -> {
                Text(
                    text = stringResource(R.string.models_failed, status.message),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
                OutlinedButton(onClick = onDownload) { Text(stringResource(R.string.models_download)) }
            }
            null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (installed != null) {
                        if (isActive) {
                            Text(
                                text = stringResource(R.string.models_active),
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                            OutlinedButton(onClick = onUse) { Text(stringResource(R.string.models_use)) }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                        Button(onClick = onDownload) { Text(stringResource(R.string.models_download)) }
                    }
                }
            }
        }
        if (installed != null && status == null && onBenchmark != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (benchmark) {
                    is BenchmarkState.Running -> Text(
                        text = stringResource(R.string.benchmark_running),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    is BenchmarkState.Done -> Text(
                        text = stringResource(
                            R.string.benchmark_result,
                            String.format(Locale.getDefault(), "%.1f", benchmark.tokensPerSecond),
                            benchmark.tokens,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    is BenchmarkState.Failed -> Text(
                        text = benchmark.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    null -> Spacer(Modifier.weight(1f))
                }
                TextButton(onClick = onBenchmark, enabled = benchmark !is BenchmarkState.Running) {
                    Text(stringResource(R.string.benchmark_run))
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> String.format(Locale.getDefault(), "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.getDefault(), "%.0f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.getDefault(), "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

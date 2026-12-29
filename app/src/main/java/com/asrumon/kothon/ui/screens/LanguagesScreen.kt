package com.asrumon.kothon.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.asrumon.kothon.data.datastore.SettingsRepository
import com.asrumon.kothon.data.download.ModelDownloadWorker
import com.asrumon.kothon.data.model.CatalogItem
import com.asrumon.kothon.data.model.SpeechLanguage
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagesScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    val catalogItems = remember { loadCatalog(context) }

    val selectedLanguages by repository.selectedLanguagesFlow.collectAsState(initial = setOf("en", "bn"))

    val filteredItems = catalogItems.filter { pack ->
        pack.fileName.contains(searchQuery, ignoreCase = true) ||
                pack.languages.any { language ->
                    language.name.contains(searchQuery, ignoreCase = true) ||
                            language.nativeName.contains(searchQuery, ignoreCase = true) ||
                            language.code.contains(searchQuery, ignoreCase = true)
                }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Languages") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search languages") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(filteredItems, key = { it.fileName }) { pack ->
                    ModelPackCard(
                        item = pack,
                        selectedLanguages = selectedLanguages,
                        onLanguageSelected = { code, checked ->
                            val newSet = selectedLanguages.toMutableSet()
                            if (checked) newSet.add(code) else newSet.remove(code)
                            scope.launch { repository.setSelectedLanguages(newSet) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelPackCard(
    item: CatalogItem,
    selectedLanguages: Set<String>,
    onLanguageSelected: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val workInfos by remember(item.fileName) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("download_${item.fileName}")
    }.collectAsState(initial = emptyList())

    val workInfo = workInfos.firstOrNull()
    val isRunning = workInfo?.state == WorkInfo.State.RUNNING || workInfo?.state == WorkInfo.State.ENQUEUED
    val isFailed = workInfo?.state == WorkInfo.State.FAILED
    val progress = workInfo?.progress?.getInt(ModelDownloadWorker.KEY_PROGRESS, 0) ?: 0

    val modelsDir = remember { File(context.filesDir, "models") }
    var fileExists by remember { mutableStateOf(File(modelsDir, item.fileName).let { it.exists() && it.length() > 0 }) }
    val modelFile = remember { File(modelsDir, item.fileName) }

    // Refresh file check when download succeeds
    LaunchedEffect(workInfo?.state) {
        fileExists = modelFile.exists() && modelFile.length() > 0
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.languages.joinToString(" | ") { it.name }, style = MaterialTheme.typography.titleMedium)

                    val statusText = when {
                        fileExists -> "Installed - ${(modelFile.length() / (1024 * 1024))} MB"
                        isRunning -> if (progress > 0) "Downloading... $progress%" else "Starting download..."
                        isFailed -> "Download failed. Tap retry."
                        else -> "Not installed - about 30-40 MB"
                    }

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            fileExists -> MaterialTheme.colorScheme.primary
                            isRunning -> MaterialTheme.colorScheme.secondary
                            isFailed -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outline
                        }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isRunning) {
                        IconButton(onClick = { WorkManager.getInstance(context).cancelUniqueWork("download_${item.fileName}") }) {
                            Icon(Icons.Default.Cancel, contentDescription = "Cancel download", tint = MaterialTheme.colorScheme.error)
                        }
                    } else if (!fileExists) {
                        IconButton(onClick = { ModelDownloadWorker.enqueueDownload(context, item.url, item.fileName) }) {
                            Icon(imageVector = if (isFailed) Icons.Default.Refresh else Icons.Default.Download, contentDescription = "Download model pack")
                        }
                    } else {
                        IconButton(onClick = {
                            modelFile.delete()
                            fileExists = false
                            item.languages.forEach { onLanguageSelected(it.code, false) }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete model pack", tint = MaterialTheme.colorScheme.error)
                        }
                    }

                }
            }

            item.languages.forEach { language ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = selectedLanguages.contains(language.code),
                        enabled = fileExists,
                        onCheckedChange = { checked -> onLanguageSelected(language.code, checked) }
                    )
                    Text("${language.name} (${language.nativeName})")
                }
            }

            // Live Download Progress Bar
            if (isRunning) {
                Spacer(modifier = Modifier.height(8.dp))
                if (progress > 0) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun loadCatalog(context: Context): List<CatalogItem> {
    return try {
        val jsonString = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
        val array = JSONArray(jsonString)
        val list = mutableListOf<CatalogItem>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            list.add(
                CatalogItem(
                    fileName = obj.getString("fileName"),
                    languages = obj.getJSONArray("languages").let { languageArray ->
                        (0 until languageArray.length()).map { index ->
                            val language = languageArray.getJSONArray(index)
                            val code = language.getString(0)
                            val locale = Locale.forLanguageTag(code)
                            SpeechLanguage(code, language.getString(1), locale.getDisplayLanguage(locale).ifBlank { code })
                        }
                    },
                    url = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/444b8ff/models/${obj.getString("fileName")}?download=true"
                )
            )
        }
        list
    } catch (e: Exception) {
        emptyList()
    }
}

package com.asrumon.kothon.ui.screens

import android.content.Intent
import android.provider.Settings
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.asrumon.kothon.data.datastore.SettingsRepository
import com.asrumon.kothon.data.model.AppTheme
import com.asrumon.kothon.data.model.TypingMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()

    val typingMode by repository.typingModeFlow.collectAsState(initial = TypingMode.DIRECT_INSERT)
    val vibrationEnabled by repository.vibrationEnabledFlow.collectAsState(initial = true)
    val soundEnabled by repository.soundEnabledFlow.collectAsState(initial = true)
    val historyEnabled by repository.historyEnabledFlow.collectAsState(initial = true)
    val autoStopSilenceSec by repository.autoStopSilenceSecFlow.collectAsState(initial = 3)
    val themeMode by repository.themeModeFlow.collectAsState(initial = AppTheme.SYSTEM)
    val dynamicColor by repository.dynamicColorFlow.collectAsState(initial = true)
    val minifiedMode by repository.minifiedModeFlow.collectAsState(initial = false)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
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
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Theme & Appearance
            Text("Appearance & Theme", style = MaterialTheme.typography.titleMedium)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Theme", style = MaterialTheme.typography.bodyMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = themeMode == AppTheme.SYSTEM,
                        onClick = { scope.launch { repository.setThemeMode(AppTheme.SYSTEM) } },
                        label = { Text("System Default") }
                    )
                    FilterChip(
                        selected = themeMode == AppTheme.LIGHT,
                        onClick = { scope.launch { repository.setThemeMode(AppTheme.LIGHT) } },
                        label = { Text("Light") }
                    )
                    FilterChip(
                        selected = themeMode == AppTheme.DARK,
                        onClick = { scope.launch { repository.setThemeMode(AppTheme.DARK) } },
                        label = { Text("Dark") }
                    )
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ListItem(
                    headlineContent = { Text("Material You / Dynamic Colors") },
                    supportingContent = { Text("Use system wallpaper colors for app UI") },
                    trailingContent = {
                        Switch(
                            checked = dynamicColor,
                            onCheckedChange = { scope.launch { repository.setDynamicColor(it) } }
                        )
                    }
                )
            }

            HorizontalDivider()

            // Floating Overlay Settings
            Text("Floating Bar Layout", style = MaterialTheme.typography.titleMedium)

            ListItem(
                headlineContent = { Text("Voice keyboard") },
                supportingContent = { Text("Enable Kothon Voice Keyboard in Android settings. Choose it from the keyboard switcher whenever you want to dictate.") },
                trailingContent = {
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    }) {
                        Text("Set up")
                    }
                }
            )

            ListItem(
                headlineContent = { Text("Minified Floating Bar") },
                supportingContent = { Text("Only display microphone icon and language switcher on overlay") },
                trailingContent = {
                    Switch(
                        checked = minifiedMode,
                        onCheckedChange = { scope.launch { repository.setMinifiedMode(it) } }
                    )
                }
            )

            HorizontalDivider()

            // Typing Behavior
            Text("Typing Behavior", style = MaterialTheme.typography.titleMedium)

            ListItem(
                headlineContent = { Text("Direct Insertion Mode") },
                supportingContent = { Text("Type text directly into focused text field") },
                trailingContent = {
                    Switch(
                        checked = typingMode == TypingMode.DIRECT_INSERT,
                        onCheckedChange = { checked ->
                            scope.launch {
                                repository.setTypingMode(if (checked) TypingMode.DIRECT_INSERT else TypingMode.CLIPBOARD)
                            }
                        }
                    )
                }
            )

            HorizontalDivider()

            // Feedback & History
            Text("Feedback & Silence", style = MaterialTheme.typography.titleMedium)

            ListItem(
                headlineContent = { Text("Vibration Feedback") },
                trailingContent = {
                    Switch(
                        checked = vibrationEnabled,
                        onCheckedChange = { scope.launch { repository.setVibrationEnabled(it) } }
                    )
                }
            )

            ListItem(
                headlineContent = { Text("Audio Tones") },
                trailingContent = {
                    Switch(
                        checked = soundEnabled,
                        onCheckedChange = { scope.launch { repository.setSoundEnabled(it) } }
                    )
                }
            )

            ListItem(
                headlineContent = { Text("History Recording") },
                supportingContent = { Text("Save last 100 voice transcriptions locally") },
                trailingContent = {
                    Switch(
                        checked = historyEnabled,
                        onCheckedChange = { scope.launch { repository.setHistoryEnabled(it) } }
                    )
                }
            )

            HorizontalDivider()

            Text("Auto-stop after Silence", style = MaterialTheme.typography.titleMedium)
            Text("$autoStopSilenceSec seconds", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = autoStopSilenceSec.toFloat(),
                onValueChange = { scope.launch { repository.setAutoStopSilenceSec(it.toInt()) } },
                valueRange = 1f..10f,
                steps = 8
            )
        }
    }
}

package com.asrumon.kothon.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.asrumon.kothon.R
import com.asrumon.kothon.data.datastore.SettingsRepository
import com.asrumon.kothon.service.KothonAccessibilityService

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToLanguages: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToHistory: () -> Unit
) {
    val context = LocalContext.current
    var testText by remember { mutableStateOf("") }
    val isAccessibilityEnabled = KothonAccessibilityService.instance != null
    var isOverlayVisible by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_kothon_logo),
                            contentDescription = "Logo",
                            modifier = Modifier.size(28.dp)
                        )
                        Text("Kothon Voice Typing")
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToHistory) {
                        Icon(Icons.Default.History, contentDescription = "History")
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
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
            // Status Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isAccessibilityEnabled)
                        MaterialTheme.colorScheme.primaryContainer
                    else
                        MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = if (isAccessibilityEnabled) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAccessibilityEnabled) "Service Active" else "Accessibility Disabled",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isAccessibilityEnabled)
                                "Floating overlay bar is ready above keyboards."
                            else
                                "Tap here to enable Kothon Accessibility Service in Android Settings.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (!isAccessibilityEnabled) {
                        Button(
                            onClick = {
                                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                context.startActivity(intent)
                            }
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            // Quick Actions Section
            Text("Quick Actions", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedCard(
                    onClick = onNavigateToLanguages,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Language, contentDescription = null)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Languages", style = MaterialTheme.typography.labelLarge)
                    }
                }

                OutlinedCard(
                    onClick = onNavigateToHistory,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.History, contentDescription = null)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("History", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Test Text Box
            Text("Test Voice Typing Here", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = testText,
                onValueChange = { testText = it },
                label = { Text("Focused input field") },
                placeholder = { Text("Tap here to open keyboard and use voice typing...") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4
            )

            if (isAccessibilityEnabled) {
                OutlinedButton(
                    onClick = {
                        isOverlayVisible = !isOverlayVisible
                        if (isOverlayVisible) {
                            KothonAccessibilityService.instance?.showOverlayPreview()
                        } else {
                            KothonAccessibilityService.instance?.hideOverlayPreview()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isOverlayVisible) "Hide Floating Bar Preview" else "Show Floating Bar Preview")
                }
            }
        }
    }
}

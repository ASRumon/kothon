package com.asrumon.kothon.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.asrumon.kothon.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About Kothon") },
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
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_kothon_logo),
                contentDescription = "Kothon Logo",
                modifier = Modifier.size(96.dp)
            )

            Text(
                text = "Kothon Voice Typing",
                style = MaterialTheme.typography.headlineMedium
            )

            Text(
                text = "Version 1.0.1 (Build 2)",
                style = MaterialTheme.typography.bodyMedium
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Open Source & Privacy First",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Kothon is an offline multilingual voice typing application built with Kotlin, Jetpack Compose and TinyASR.\n\n" +
                                "Speech Engine: TinyASR (GPL-3.0)\n" +
                                "All voice processing runs entirely offline on your phone.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

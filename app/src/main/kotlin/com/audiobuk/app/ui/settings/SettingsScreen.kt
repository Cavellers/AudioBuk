package com.audiobuk.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            ListItem(
                headlineContent = { Text("On-device neural voice") },
                supportingContent = { Text("Manage offline Sherpa-ONNX voice models") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                    )
                },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Playback defaults") },
                supportingContent = { Text("Default speed and skip intervals") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = null,
                    )
                },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Chapter audio cache") },
                supportingContent = { Text("Inspect and clear cached chapter audio files") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Filled.Storage,
                        contentDescription = null,
                    )
                },
            )
        }
    }
}

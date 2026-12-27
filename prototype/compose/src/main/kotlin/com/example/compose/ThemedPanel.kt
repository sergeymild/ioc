package com.example.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.profile.ThemedDialogs
import com.ioc.inject

@Composable
fun ThemedPanel(dialogs: ThemedDialogs = inject()) {
    var open by remember { mutableStateOf(false) }
    Column {
        Button(onClick = { open = true }, modifier = Modifier.testTag("example.screen.panel")) {
            Text("Compose dialog\n${dialogs.describe()}", textAlign = TextAlign.Center)
        }
        if (open) {
            Dialog(onDismissRequest = { open = false }) {
                ThemedPanelDialog()
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ThemedPanelDialog(dialogs: ThemedDialogs = inject()) {
    Surface(Modifier.semantics { testTagsAsResourceId = true }) {
        Text(
            "Inside the dialog\n${dialogs.describe()}",
            Modifier
                .testTag("example.screen.panelDialog")
                .padding(24.dp)
        )
    }
}

package com.example.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

@Composable
fun Fact(label: String, value: String, tag: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge
        )
        Text(
            value,
            modifier = Modifier.testTag(tag),
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
fun Action(text: String, tag: String, onPress: () -> Unit) {
    Button(onClick = onPress, modifier = Modifier.testTag(tag)) {
        Text(text)
    }
}

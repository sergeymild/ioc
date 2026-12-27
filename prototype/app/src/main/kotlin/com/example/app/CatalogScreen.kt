package com.example.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun CatalogScreen(onExamplePress: (Example) -> Unit) {
    Scaffold(
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        topBar = { TopAppBar(title = { Text("DI examples") }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("catalog.list"),
            contentPadding = padding
        ) {
            examples.groupBy { it.topic }.forEach { (topic, group) ->
                item(key = topic) {
                    Text(
                        topic,
                        modifier = Modifier
                            .padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 4.dp)
                            .semantics { heading() },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                items(group, key = { it.name }) { example ->
                    ListItem(
                        modifier = Modifier
                            .testTag("catalog.${example.name}")
                            .clickable { onExamplePress(example) },
                        supportingContent = { Text(example.summary) }
                    ) {
                        Text(example.title)
                    }
                }
            }
        }
    }
}

package com.example.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.api.label
import com.ioc.inject

@Composable
fun KeysScreen() {
    var evening by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyedGreeting(if (evening) "Good evening" else "Hello", "left", Modifier.weight(1f))
            KeyedGreeting(if (evening) "Good night" else "Goodbye", "right", Modifier.weight(1f))
        }
        Action(if (evening) "Pass the first words" else "Pass other words", "example.keys.words") {
            evening = !evening
        }
    }
}

@Composable
private fun KeyedGreeting(
    word: String,
    side: String,
    modifier: Modifier,
    model: GreetingViewModel = inject(word, key = side)
) {
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        Fact("Passed now", word, "example.keys.$side.word")
        Fact("Key \"$side\"", model.text, "example.keys.$side.text")
        Fact("Object", label("GreetingViewModel", model), "example.keys.$side.model")
    }
}

package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.api.compare
import com.example.compose.Action
import com.example.compose.Fact
import com.example.feature.EditorScreen

class SingletonActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("singleton") {
            val first = remember { EditorScreen() }
            var second by remember { mutableStateOf(EditorScreen()) }
            Fact(
                "@Singleton class Settings",
                compare("Settings", first.settings, second.settings),
                "example.singleton.settings"
            )
            Fact("class Draft", compare("Draft", first.draft, second.draft), "example.singleton.draft")
            Action("Ask again", "example.singleton.again") { second = EditorScreen() }
        }
    }
}

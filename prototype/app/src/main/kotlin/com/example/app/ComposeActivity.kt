package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.compose.Action
import com.example.compose.ComposeScreen

class ComposeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("compose") {
            ComposeScreen()
            Action("Recreate the screen", "example.compose.recreate", ::recreate)
        }
    }
}

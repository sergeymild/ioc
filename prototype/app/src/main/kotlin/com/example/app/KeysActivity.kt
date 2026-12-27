package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.compose.KeysScreen

class KeysActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("keys") {
            KeysScreen()
        }
    }
}

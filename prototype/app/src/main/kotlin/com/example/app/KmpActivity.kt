package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.compose.Fact
import com.example.kmp.shared.Greeting

class KmpActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("kmp") {
            Fact("Greeting().text()", Greeting().text(), "example.kmp.text")
        }
    }
}

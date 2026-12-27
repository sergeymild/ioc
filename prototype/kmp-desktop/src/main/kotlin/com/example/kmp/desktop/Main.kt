package com.example.kmp.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.example.kmp.shared.CmpApp
import com.example.kmp.shared.Greeting

fun main() {
    println(Greeting().text())
    application {
        Window(onCloseRequest = ::exitApplication, title = "DI CMP") {
            CmpApp()
        }
    }
}

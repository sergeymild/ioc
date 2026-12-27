package com.example.kmp.shared

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

fun cmpViewController(): UIViewController {
    return ComposeUIViewController {
        CmpApp()
    }
}

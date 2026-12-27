package com.example.kmp.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.ioc.AppNavigation

@Composable
fun CmpApp() {
    val background = if (isSystemInDarkTheme()) Color(0xFF141218) else Color.White
    Box(Modifier.fillMaxSize().background(background).safeContentPadding()) {
        AppNavigation(start = CmpProfile)
    }
}

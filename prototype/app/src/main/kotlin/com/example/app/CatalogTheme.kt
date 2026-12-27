package com.example.app

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val light = lightColorScheme()
private val dark = darkColorScheme()

val Context.catalogColors: ColorScheme
    get() {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return if (night == Configuration.UI_MODE_NIGHT_YES) dark else light
    }

@Composable
fun CatalogTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LocalContext.current.catalogColors, content = content)
}

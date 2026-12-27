package com.example.cmp.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

@Composable
fun Line(text: String, tag: String, onClick: (() -> Unit)? = null) {
    val dark = isSystemInDarkTheme()
    val clickable = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (dark) Color(0xFF4A4458) else Color(0xFFE8DEF8))
            .clickable(onClick = onClick)
    }
    val style = TextStyle(if (dark) Color.White else Color.Black)
    BasicText(text, clickable.testTag(tag).padding(12.dp), style)
}

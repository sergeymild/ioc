package com.example.app

import android.app.AlertDialog
import android.content.DialogInterface
import androidx.core.graphics.ColorUtils
import com.example.profile.ThemedDialogs
import com.example.profile.ThemedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
class DialogThemeTest {
    private fun checkAccents() {
        val first = Robolectric.buildActivity(ScreenContextActivity::class.java).setup().get()
        val second = Robolectric.buildActivity(SecondScreenContextActivity::class.java).setup().get()
        val label = first.findViewById<ThemedLabel>(R.id.screen_label)

        checkAccent(first.dialogs, R.color.accent)
        checkAccent(second.dialogs, R.color.accent_second)
        checkAccent(label.dialogs, R.color.accent_view)
    }

    private fun checkAccent(dialogs: ThemedDialogs, accent: Int) {
        dialogs.show()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()

        val text = dialog.getButton(DialogInterface.BUTTON_POSITIVE).currentTextColor
        assertEquals(dialogs.context.getColor(accent), text)
        assertTrue(ColorUtils.calculateContrast(text, background(dialog)) >= 4.5)
    }

    private fun background(dialog: AlertDialog): Int {
        val colors = dialog.context.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackgroundFloating))
        try {
            return colors.getColor(0, 0)
        } finally {
            colors.recycle()
        }
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `shows the accent of its context on the button of a light dialog`() {
        checkAccents()
    }

    @Test
    @Config(qualifiers = "night")
    fun `shows the accent of its context on the button of a dark dialog`() {
        checkAccents()
    }
}

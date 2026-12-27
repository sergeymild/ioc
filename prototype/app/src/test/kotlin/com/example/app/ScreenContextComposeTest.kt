package com.example.app

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.window.Dialog
import com.example.api.label
import com.example.profile.ScreenFinisher
import com.example.profile.ThemedDialogs
import com.ioc.inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScreenContextComposeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ScreenContextActivity>()

    private fun described(start: String): String {
        val node = compose.onNodeWithText(start, substring = true).fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text.substringAfter('\n')
    }

    @Test
    fun `gives a dialog its own themed context`() {
        val screen = described("Compose dialog")
        assertEquals(label("Activity", compose.activity), screen)

        compose.onNodeWithText("Compose dialog", substring = true).performClick()

        assertNotEquals(screen, described("Inside the dialog"))
    }

    @Test
    fun `gives the activity of the screen inside a dialog`() {
        val activity = compose.activity
        compose.runOnUiThread {
            activity.setContentView(
                ComposeView(activity).apply {
                    setContent {
                        Dialog(onDismissRequest = {}) {
                            val finisher: ScreenFinisher = inject()
                            Button(onClick = { finisher.finish() }) {
                                Text("Finish from the dialog")
                            }
                        }
                    }
                }
            )
        }

        compose.onNodeWithText("Finish from the dialog").performClick()

        assertTrue(activity.isFinishing)
    }

    @Test
    fun `gives a new object after recreation`() {
        val screen = described("Compose dialog")

        compose.activityRule.scenario.recreate()

        assertNotEquals(screen, described("Compose dialog"))
    }

    @Test
    fun `gives a new object when the local context changes`() {
        val activity = compose.activity
        val themed = ContextThemeWrapper(activity, android.R.style.Theme_DeviceDefault_Light)
        var context by mutableStateOf<Context>(activity)
        val seen = mutableListOf<ThemedDialogs>()
        compose.runOnUiThread {
            activity.setContentView(
                ComposeView(activity).apply {
                    setContent {
                        CompositionLocalProvider(LocalContext provides context) {
                            val dialogs: ThemedDialogs = inject()
                            seen.add(dialogs)
                        }
                    }
                }
            )
        }
        compose.waitForIdle()
        val first = seen.last()
        assertSame(activity, first.context)

        context = themed
        compose.waitForIdle()

        assertNotSame(first, seen.last())
        assertSame(themed, seen.last().context)
    }
}

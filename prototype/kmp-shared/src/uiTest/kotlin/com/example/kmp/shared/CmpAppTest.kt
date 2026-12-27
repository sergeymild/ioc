package com.example.kmp.shared

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.example.cmp.details.Instances
import com.ioc.Inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalTestApi::class)
class CmpAppTest {
    @Inject
    private lateinit var instances: Instances

    private fun ComposeUiTest.click(tag: String) {
        onNodeWithTag(tag).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.text(tag: String): String {
        return onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].single().text
    }

    @Test
    fun injectsTheViewModelAndKeepsItsSavedState() = runComposeUiTest {
        setContent { CmpApp() }

        onNodeWithTag("profile.text").assertTextContains("Hello", substring = true)
        onNodeWithTag("profile.count").assertTextEquals("Count: 0")
        val profile = text("profile.instance")

        click("profile.count")
        click("profile.alice")
        click("user.back")

        onNodeWithTag("profile.count").assertTextEquals("Count: 1")
        assertEquals(profile, text("profile.instance"))
    }

    @Test
    fun givesEveryUserItsOwnViewModel() = runComposeUiTest {
        setContent { CmpApp() }

        click("profile.alice")
        onNodeWithTag("user.id").assertTextEquals("userId: 1")
        val alice = text("user.instance")
        click("user.count")
        click("user.back")
        assertEquals(1, instances.cleared.count { "ViewModel instance: $it" == alice })
        click("profile.bob")

        onNodeWithTag("user.id").assertTextEquals("userId: 2")
        onNodeWithTag("user.count").assertTextEquals("Count: 0")
        assertNotEquals(alice, text("user.instance"))
    }
}

package com.example.app

import android.os.Bundle
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class CmpActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var controller: ActivityController<CmpActivity>

    @Before
    fun launch() {
        ShadowLog.clear()
        controller = Robolectric.buildActivity(CmpActivity::class.java).setup()
    }

    private fun click(tag: String) {
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    private fun shown(tag: String, text: String) {
        compose.onNodeWithTag(tag).assertTextEquals(text)
    }

    private fun instance(tag: String): String {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text.substringAfter(": ")
    }

    private fun cleared(): List<String> {
        return ShadowLog.getLogsForTag("DI").map { it.msg }
    }

    @Test
    fun `shows the common screen with the Android string`() {
        shown("profile.text", "Hello from shared code. This is Android.")
    }

    @Test
    fun `keeps the view models and their state through rotation`() {
        val profile = instance("profile.instance")
        click("profile.count")
        click("profile.alice")
        val alice = instance("user.instance")
        click("user.count")

        controller.recreate()
        compose.waitForIdle()

        shown("user.count", "Count: 1")
        assertEquals(alice, instance("user.instance"))
        click("user.back")
        shown("profile.count", "Count: 1")
        assertEquals(profile, instance("profile.instance"))
        assertEquals(listOf("onCleared CmpUserViewModel 1 $alice"), cleared())
    }

    @Test
    fun `clears the view model of each user once on back`() {
        click("profile.alice")
        val alice = instance("user.instance")
        click("user.back")
        click("profile.bob")
        val bob = instance("user.instance")
        click("user.back")

        assertNotEquals(alice, bob)
        assertEquals(listOf("onCleared CmpUserViewModel 1 $alice", "onCleared CmpUserViewModel 2 $bob"), cleared())
    }

    @Test
    fun `clears the view model of the screen once when the activity is closed`() {
        val profile = instance("profile.instance")

        controller.pause().stop().destroy()

        assertEquals(listOf("onCleared CmpProfileViewModel $profile"), cleared())
    }

    @Test
    fun `restores the state after the process is gone`() {
        click("profile.alice")
        click("user.count")
        val state = Bundle()
        controller.saveInstanceState(state).pause().stop().destroy()

        controller = Robolectric.buildActivity(CmpActivity::class.java).setup(state)
        compose.waitForIdle()

        shown("user.id", "userId: 1")
        shown("user.count", "Count: 1")
    }
}

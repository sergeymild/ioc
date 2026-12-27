package com.example.app

import android.os.Bundle
import android.os.Parcel
import android.util.SparseArray
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

fun bundles(bundle: Bundle): List<Bundle> {
    val nested = bundle.keySet().flatMap { key ->
        val value = bundle.get(key)
        if (value is SparseArray<*>) {
            return@flatMap (0 until value.size()).mapNotNull { value.valueAt(it) as? Bundle }
        }
        return@flatMap listOfNotNull(value as? Bundle)
    }
    return listOf(bundle) + nested.flatMap(::bundles)
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "h1200dp")
class NavigationActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var controller: ActivityController<NavigationActivity>

    @Before
    fun launch() {
        controller = start(null)
    }

    private fun start(state: Bundle?): ActivityController<NavigationActivity> {
        val built = Robolectric.buildActivity(NavigationActivity::class.java)
        return if (state == null) built.setup() else built.setup(state)
    }

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun back() {
        controller.get().onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
    }

    private fun shown(text: String) {
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun model(): String {
        val node = compose.onNodeWithTag("example.navigation.model").fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text.substringAfter(": ")
    }

    private fun cleared(): List<String> {
        return ShadowLog.getLogsForTag("DI").map { it.msg.removePrefix("Cleared ") }
    }

    private fun restart(change: (Bundle) -> Unit = {}) {
        val state = Bundle()
        controller.saveInstanceState(state).pause().stop().destroy()
        val parcel = Parcel.obtain()
        parcel.writeBundle(state)
        parcel.setDataPosition(0)
        val restored = checkNotNull(parcel.readBundle(javaClass.classLoader))
        change(restored)
        controller = start(restored)
        compose.waitForIdle()
    }

    private fun startsOverAfter(change: (Bundle) -> Unit) {
        click("Alice")

        restart { state ->
            val changed = bundles(state).filter { it.containsKey("userId") || it.getString("type") != null }
            assertTrue(changed.isNotEmpty())
            changed.forEach(change)
        }

        shown("Users")
        val warnings = ShadowLog.getLogsForTag("ioc").map { it.msg }
        assertEquals(listOf("The saved back stack cannot be read, it starts over."), warnings)
        click("Bob")
        shown("userId: 2")
    }

    @Test
    fun `starts over when a saved route no longer exists`() {
        startsOverAfter {
            if (it.getString("type") != null) {
                it.putString("type", "com.example.routes.Gone")
            }
        }
    }

    @Test
    fun `starts over when a saved route lacks a property`() {
        startsOverAfter { it.remove("userId") }
    }

    @Test
    fun `starts over when a saved property has another type`() {
        startsOverAfter {
            if (it.containsKey("userId")) {
                it.putInt("userId", 1)
            }
        }
    }

    @Test
    fun `puts no class name of the library into the saved state`() {
        click("Alice")
        val state = Bundle()

        controller.saveInstanceState(state)

        val keys = bundles(state).flatMap { it.keySet() }
        assertEquals(emptyList<String>(), keys.filter { "ScreenStack" in it })
    }

    @Test
    fun `opens a user, goes back and leaves the app at the list`() {
        shown("Users")

        click("Alice")
        shown("userId: 1")
        shown("Name: Alice")
        val first = model()

        back()
        shown("Users")
        assertEquals(listOf("$first of user 1"), cleared())

        back()
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun `gives every entry its own view model, even with equal routes`() {
        click("Alice")
        val first = model()
        click("Count: 0")

        click("Open Bob")
        shown("Name: Bob")
        shown("Count: 0")
        val second = model()

        click("Open Alice")
        shown("Name: Alice")
        shown("Count: 0")
        val third = model()

        assertEquals(3, setOf(first, second, third).size)

        back()
        assertEquals(second, model())
        back()
        assertEquals(first, model())
        shown("Count: 1")
        assertEquals(listOf("$third of user 1", "$second of user 2"), cleared())
    }

    @Test
    fun `keeps the stack, the state and the view models through rotation`() {
        click("Alice")
        click("Count: 0")
        click("Open Bob")
        val second = model()

        controller.recreate()
        compose.waitForIdle()

        shown("userId: 2")
        assertEquals(second, model())
        assertEquals(emptyList<String>(), cleared())
        back()
        shown("userId: 1")
        shown("Count: 1")
        assertEquals(listOf("$second of user 2"), cleared())
    }

    @Test
    fun `restores the stack and the state from the saved state`() {
        click("Alice")
        click("Count: 0")
        click("Open Bob")
        click("Count: 0")
        val second = model()

        restart()

        shown("userId: 2")
        shown("Count: 1")
        assertNotEquals(second, model())
        back()
        shown("userId: 1")
        shown("Count: 1")
        back()
        shown("Users")
    }
}

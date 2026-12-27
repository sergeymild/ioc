package com.example.app

import android.app.Activity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.api.journal
import com.example.compose.BuildReport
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

@RunWith(RobolectricTestRunner::class)
class ExamplesTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun clearEvents() {
        events.clear()
    }

    private fun <T : Activity> open(type: Class<T>): ActivityController<T> {
        return Robolectric.buildActivity(type).setup()
    }

    private fun shown(tag: String, text: String) {
        compose.onNodeWithTag("example.$tag").assertTextEquals(text)
    }

    private fun text(tag: String): String {
        val node = compose.onNodeWithTag("example.$tag").fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text
    }

    private fun click(tag: String) {
        compose.onNodeWithTag("example.$tag").performClick()
        compose.waitForIdle()
    }

    private fun objects(tag: String): List<String> {
        return text(tag).substringBefore(": ").split(" and ")
    }

    @Test
    fun `gives the implementation from a module that the app does not see`() {
        open(InterfaceActivity::class.java)

        shown("interface.answer", "user")
    }

    @Test
    fun `creates the whole chain again for each request`() {
        open(ChainActivity::class.java)
        val tags = listOf("coffee", "machine", "pump", "heater").map { "chain.$it" }
        val first = tags.map(::text)

        click("chain.again")

        val second = tags.map(::text)
        assertEquals(8, (first + second).toSet().size)
    }

    @Test
    fun `gives one singleton and a new plain object for each request`() {
        open(SingletonActivity::class.java)
        val settings = objects("singleton.settings")
        val draft = objects("singleton.draft")
        assertEquals(settings[0], settings[1])
        assertNotEquals(draft[0], draft[1])

        click("singleton.again")

        shown("singleton.settings", "${settings[0]} and ${settings[0]}: the same object")
        val next = objects("singleton.draft")
        shown("singleton.draft", "${draft[0]} and ${next[1]}: not the same object")
        assertNotEquals(draft[1], next[1])
    }

    @Test
    fun `chooses the repository by the qualifier`() {
        open(QualifiersActivity::class.java)

        shown("qualifiers.plain", "user")
        shown("qualifiers.online", "Online: user")
        shown("qualifiers.offline", "Offline: saved copy")
        shown("qualifiers.cache", "cached")
    }

    @Test
    fun `uses the default word`() {
        open(DefaultsActivity::class.java)

        shown("defaults.text", "Hello, user")
    }

    @Test
    fun `calls a function for each request and a singleton function once`() {
        open(ProvidersActivity::class.java)
        val every = text("providers.every")
        shown("providers.once", "call 1")
        val clock = text("providers.clock")

        click("providers.again")

        assertNotEquals(every, text("providers.every"))
        shown("providers.once", "call 1")
        shown("providers.clock", clock)
    }

    @Test
    fun `keeps the application context when the screen is recreated`() {
        val controller = open(ApplicationActivity::class.java)
        val context = text("application.context")
        val activity = text("application.activity")
        assertTrue(context.endsWith(": the same object"))
        shown("application.title", "DI examples")
        shown("application.started", (controller.get().application as CatalogApp).startedAt)

        controller.recreate()
        compose.waitForIdle()

        shown("application.context", context)
        assertNotEquals(activity, text("application.activity"))
    }

    @Test
    fun `creates the slow object at the first call`() {
        val activity = open(LazyActivity::class.java).get()
        shown("lazy.result", "not called on this screen")
        assertEquals(emptyList<String>(), events.toList())

        click("lazy.call")
        compose.waitUntil(10_000) { text("lazy.result").startsWith("answered") }

        assertEquals("HeavyDatabase created", events.single().substringAfter(" "))
        assertTrue(text("lazy.events").endsWith("HeavyDatabase created"))
        click("lazy.call")
        compose.waitUntil(10_000) { text("lazy.result").startsWith("answered") }
        assertEquals(1, events.size)
        assertEquals("user", activity.db.value.userName())
    }

    @Test
    fun `comes back to the same player through the playlist`() {
        open(CycleActivity::class.java)
        val player = text("cycle.player")

        shown("cycle.same", "$player and $player: the same object")
    }

    @Test
    fun `keeps the view model and its saved taps when the activity is recreated`() {
        val controller = open(ProfileActivity::class.java)
        val model = text("viewmodel.model")
        val activity = text("viewmodel.activity")
        shown("viewmodel.title", "extra from the intent")
        click("viewmodel.taps")

        controller.recreate()
        compose.waitForIdle()

        shown("viewmodel.model", model)
        shown("viewmodel.taps", "Taps: 1")
        assertNotEquals(activity, text("viewmodel.activity"))
    }

    @Test
    fun `creates the lazy report at the first count and shows no events of others`() {
        open(ComposeActivity::class.java)
        journal("ProfileViewModel cleared")
        compose.waitForIdle()
        compose.onNodeWithTag("example.compose.events").assertDoesNotExist()

        click("compose.count")

        assertEquals("FakeReport created", text("compose.events").substringAfter(" "))
    }

    @Test
    fun `shows no event of a user in the fragment example`() {
        journal("Cleared UserDetailsViewModel #1 of user 1")

        open(DetailsActivity::class.java)

        compose.onNodeWithTag("example.fragment.events").assertDoesNotExist()
    }

    @Test
    fun `records the creation of the real report`() {
        open(ComposeActivity::class.java)

        BuildReport()

        assertEquals("BuildReport created", text("compose.events").substringAfter(" "))
    }

    @Test
    fun `gives two keys two view models and ignores later values`() {
        val controller = open(KeysActivity::class.java)
        val left = text("keys.left.model")
        val right = text("keys.right.model")
        assertNotEquals(left, right)
        shown("keys.left.text", "Hello, user")
        shown("keys.right.text", "Goodbye, user")

        click("keys.words")
        controller.recreate()
        compose.waitForIdle()

        shown("keys.left.word", "Good evening")
        shown("keys.left.text", "Hello, user")
        shown("keys.left.model", left)
        shown("keys.right.text", "Goodbye, user")
        shown("keys.right.model", right)
    }

    @Test
    fun `shows the addresses of the build type`() {
        open(RetrofitActivity::class.java)

        shown("retrofit.type", "debug")
        shown("retrofit.base", "https://debug.example.com/")
        shown("retrofit.uploads", "https://uploads-debug.example.com/")
    }

    @Test
    fun `gets the Android name in common code`() {
        open(KmpActivity::class.java)

        shown("kmp.text", "Hello from shared code. This is Android.")
    }
}

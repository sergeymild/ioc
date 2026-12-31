package com.example.app

import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File

@RunWith(RobolectricTestRunner::class)
class CatalogTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun text(tag: String): String {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text
    }

    @Test
    fun `lists every example and opens it`() {
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        examples.forEach { example ->
            val row = "catalog.${example.name}"
            compose.onNodeWithTag("catalog.list").performScrollToNode(hasTestTag(row))
            compose.onNodeWithText(example.title).assertIsDisplayed()
            compose.onNodeWithText(example.summary).assertIsDisplayed()
            compose.onNodeWithTag(row).performClick()

            val opened = shadowOf(home).nextStartedActivity.component?.className
            assertEquals(example.activity.name, opened)
        }
    }

    @Test
    fun `shows the result, the code and the graph of every example`() {
        val views = mapOf(
            "screen" to R.id.screen_dialog,
            "fragment" to R.id.details_first,
            "view" to R.id.player_first
        )
        val results = mapOf(
            "interface" to "example.interface.answer",
            "chain" to "example.chain.coffee",
            "singleton" to "example.singleton.settings",
            "qualifiers" to "example.qualifiers.online",
            "defaults" to "example.defaults.text",
            "providers" to "example.providers.every",
            "application" to "example.application.context",
            "lazy" to "example.lazy.result",
            "cycle" to "example.cycle.same",
            "viewmodel" to "example.viewmodel.model",
            "compose" to "example.compose.model",
            "keys" to "example.keys.left.text",
            "navigation" to "example.navigation.user1",
            "posts" to "example.posts.post1",
            "retrofit" to "example.retrofit.base",
            "kmp" to "example.kmp.text",
            "cmp" to "profile.text"
        )
        assertEquals(examples.map { it.name }.toSet(), views.keys + results.keys)

        examples.forEach { example ->
            val controller = Robolectric.buildActivity(example.activity).setup()
            val activity = controller.get()

            results[example.name]?.let { compose.onNodeWithTag(it).assertExists() }
            views[example.name]?.let { assertTrue(activity.findViewById<View>(it).height > 0) }
            val tag = "example.${example.name}"
            compose.onNodeWithTag("$tag.look").assertTextEquals(example.look)
            assertFalse(text("$tag.code").lines().any { it.startsWith("package ") || it.startsWith("import ") })
            assertTrue(text("$tag.code").isNotBlank())
            assertTrue(text("$tag.generated").contains(" -> "))
            compose.onNodeWithTag("$tag.generated.1").performClick()
            assertTrue(text("$tag.generated").startsWith("// "))
            compose.onNodeWithTag("$tag.back").performClick()
            assertTrue(activity.isFinishing)
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `shows the sources of this build without the package and the imports`() {
        val assets = RuntimeEnvironment.getApplication().assets

        examples.forEach { example ->
            ExampleAssets(assets, example).code.forEach { file ->
                val (module, name) = file.path.split("/")
                val source = File("../$module/src").walk()
                    .onEnter { it.name !in listOf("release", "staging") }
                    .single { it.name == name }
                    .readText().trimEnd()
                assertTrue(file.path, source.endsWith("\n${file.text}"))
                val header = source.removeSuffix(file.text).lines().filter { it.isNotEmpty() }
                assertTrue(file.path, header.all { it.startsWith("package ") || it.startsWith("import ") })
            }
        }
    }

    @Test
    fun `finds every request of an example in the generated files`() {
        val assets = RuntimeEnvironment.getApplication().assets

        val missing = examples.flatMap { example ->
            val lines = ExampleAssets(assets, example).generated.flatMap { it.text.lines() }
            return@flatMap example.requests.filterNot { request -> lines.any { it.startsWith(request) } }
        }

        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun `leaves other examples out of the generated files`() {
        val assets = RuntimeEnvironment.getApplication().assets

        val coffee = examples.filter { example ->
            ExampleAssets(assets, example).generated.any { "Coffee" in it.text }
        }

        assertEquals(listOf("chain"), coffee.map { it.name })
    }

    @Test
    fun `has every activity of the manifest in the list and one launcher entry`() {
        val app = RuntimeEnvironment.getApplication()
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES)
        val activities = checkNotNull(info.activities).filter { it.name.startsWith("com.example.") }
        val others = listOf(MainActivity::class.java.name, SecondScreenContextActivity::class.java.name)

        assertEquals(
            (examples.map { it.activity.name } + others).sorted(),
            activities.map { it.name }.sorted()
        )
        activities.forEach { assertEquals(it.name == MainActivity::class.java.name, it.exported) }
        assertTrue(activities.all { it.taskAffinity == app.packageName })
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val entries = app.packageManager.queryIntentActivities(launcher, 0)
        assertEquals(listOf(MainActivity::class.java.name), entries.map { it.activityInfo.name })
    }
}

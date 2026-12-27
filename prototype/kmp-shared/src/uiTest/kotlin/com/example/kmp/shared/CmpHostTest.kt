package com.example.kmp.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.DefaultArchitectureComponentsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedState
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import com.example.cmp.details.Instances
import com.ioc.Inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(InternalComposeUiApi::class)
private class Host(saved: SavedState? = null, remembered: Map<String, List<Any?>>? = null) {
    val owner = DefaultArchitectureComponentsOwner(saved, enforceMainThread = false)
    val registry = SaveableStateRegistry(remembered) { true }

    init {
        owner.enableSavedStateHandles()
        owner.setLifecycleState(Lifecycle.State.RESUMED)
    }

    @Composable
    fun Content() {
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides owner,
            LocalSavedStateRegistryOwner provides owner,
            LocalLifecycleOwner provides owner,
            LocalSaveableStateRegistry provides registry
        ) {
            CmpApp()
        }
    }
}

@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class CmpHostTest {
    @Inject
    private lateinit var instances: Instances

    private var host by mutableStateOf<Host?>(null)

    private fun ComposeUiTest.show(next: Host?) {
        runOnIdle { host = next }
        waitForIdle()
    }

    private fun ComposeUiTest.click(tag: String) {
        onNodeWithTag(tag).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.instance(tag: String, index: Int = 0): Int {
        val node = onAllNodesWithTag(tag)[index].fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text.substringAfter(": ").toInt()
    }

    private fun ComposeUiTest.setHostContent() {
        setContent { host?.Content() }
    }

    @Test
    fun restoresTheSavedStateIntoNewViewModels() = runComposeUiTest {
        setHostContent()
        val first = Host()
        show(first)
        click("profile.count")
        val profile = instance("profile.instance")
        click("profile.alice")
        click("user.count")
        val user = instance("user.instance")

        val saved = runOnIdle { first.owner.saveState() }
        val remembered = runOnIdle { first.registry.performSave() }
        show(null)
        show(Host(saved, remembered))

        onNodeWithTag("user.id").assertTextEquals("userId: 1")
        onNodeWithTag("user.count").assertTextEquals("Count: 1")
        assertNotEquals(user, instance("user.instance"))
        click("user.back")
        onNodeWithTag("profile.count").assertTextEquals("Count: 1")
        assertNotEquals(profile, instance("profile.instance"))
    }

    @Test
    fun clearsEveryViewModelOnceWhenItsHostCloses() = runComposeUiTest {
        setHostContent()
        val closed = Host()
        show(closed)
        val profile = instance("profile.instance")
        click("profile.alice")
        val user = instance("user.instance")

        show(null)
        runOnIdle { closed.owner.setLifecycleState(Lifecycle.State.DESTROYED) }
        waitForIdle()

        assertEquals(1, instances.cleared.count { it == profile })
        assertEquals(1, instances.cleared.count { it == user })
    }

    @Test
    fun givesTheSameScreenInTwoHostsItsOwnViewModels() = runComposeUiTest {
        setContent {
            Column {
                repeat(2) {
                    Box(Modifier.weight(1f)) {
                        CmpApp()
                    }
                }
            }
        }

        assertNotEquals(instance("profile.instance", 0), instance("profile.instance", 1))
    }
}

package com.example.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import com.ioc.AppNavigation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

class NavigationFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { AppNavigation(start = Step(1)) }
        }
    }
}

class NavigationHostActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(FrameLayout(this).apply { id = android.R.id.primary })
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(android.R.id.primary, NavigationFragment())
                .commit()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class FragmentNavigationTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun shown(text: String) {
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun start(state: Bundle?): ActivityController<NavigationHostActivity> {
        val built = Robolectric.buildActivity(NavigationHostActivity::class.java)
        return if (state == null) built.setup() else built.setup(state)
    }

    @Test
    fun `keeps the stack and the view models of a fragment`() {
        cleared.clear()
        var controller = start(null)
        click("Open")

        controller.recreate()
        compose.waitForIdle()
        shown("Step 2")

        controller.get().supportFragmentManager.beginTransaction()
            .replace(android.R.id.primary, Fragment())
            .addToBackStack(null)
            .commit()
        compose.waitForIdle()
        controller.get().supportFragmentManager.popBackStack()
        compose.waitForIdle()
        shown("Step 2")
        assertEquals(emptyList<Int>(), cleared)

        val state = Bundle()
        controller.saveInstanceState(state).pause().stop().destroy()
        controller = start(state)
        compose.waitForIdle()

        shown("Step 2")
        click("Back")
        shown("Step 1")
    }
}

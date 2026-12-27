package com.example.app

import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.view.ContextThemeWrapper
import android.view.View
import androidx.fragment.app.FragmentActivity
import com.example.profile.ThemedFragment
import com.example.profile.ThemedLabel
import com.ioc.Inject
import com.ioc.ScreenContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

class Toaster(@ScreenContext val context: Context)

class LazyScreen : Activity() {
    @Inject
    lateinit var later: Lazy<Toaster>

    fun isSet(): Boolean {
        return ::later.isInitialized
    }
}

class Gate(val activity: FragmentActivity)

class GateLabel(context: Context) : View(context) {
    @Inject
    lateinit var gate: Gate
}

@RunWith(RobolectricTestRunner::class)
class ScreenContextTest {
    private fun screen(): ScreenContextActivity {
        return Robolectric.buildActivity(ScreenContextActivity::class.java).setup().get()
    }

    private fun FragmentActivity.add(fragment: ThemedFragment) {
        supportFragmentManager.beginTransaction()
            .add(android.R.id.content, fragment)
            .commitNow()
    }

    private fun FragmentActivity.remove(fragment: ThemedFragment) {
        supportFragmentManager.beginTransaction()
            .remove(fragment)
            .commitNow()
    }

    @Test
    fun `gives two activities two objects with their own context`() {
        val first = screen()
        val second = Robolectric.buildActivity(SecondScreenContextActivity::class.java).setup().get()

        assertSame(first, first.dialogs.context)
        assertSame(second, second.dialogs.context)
        assertNotSame(first.dialogs, second.dialogs)
        assertSame(first.dialogs, first.dialogs)
    }

    @Test
    fun `gives a new object to the recreated activity`() {
        val controller = Robolectric.buildActivity(ScreenContextActivity::class.java).setup()
        val dialogs = controller.get().dialogs

        controller.recreate()

        assertNotSame(dialogs, controller.get().dialogs)
        assertSame(controller.get(), controller.get().dialogs.context)
    }

    @Test
    fun `gives a fragment the context of the activity that it is attached to now`() {
        val first = screen()
        val second = screen()
        val fragment = ThemedFragment()
        first.add(fragment)
        val dialogs = fragment.dialogs
        val later = fragment.later
        assertSame(first, dialogs.context)
        assertSame(first, later.value.context)

        first.remove(fragment)
        second.add(fragment)

        assertNotSame(dialogs, fragment.dialogs)
        assertSame(second, fragment.dialogs.context)
        assertSame(second, later.value.context)
    }

    @Test
    fun `refuses to give the context without an activity`() {
        val activity = screen()
        val fragment = ThemedFragment()
        activity.add(fragment)
        fragment.dialogs
        activity.remove(fragment)

        val failures = listOf(
            assertThrows(IllegalStateException::class.java) { ScreenContextActivity().dialogs },
            assertThrows(IllegalStateException::class.java) { ThemedFragment().dialogs },
            assertThrows(IllegalStateException::class.java) { fragment.dialogs }
        )

        assertEquals(
            listOf("ScreenContextActivity.dialogs", "ThemedFragment.dialogs", "ThemedFragment.dialogs").map {
                "Cannot read $it, it needs a screen and there is none: the activity or the fragment " +
                    "is not attached. Read it in onCreate or onAttach and later."
            },
            failures.map { it.message }
        )
    }

    @Test
    fun `gives a view its own context and a new object to a rebased wrapper`() {
        val first = screen()
        val second = screen()
        val themed = ContextThemeWrapper(first, android.R.style.Theme_DeviceDefault_Light_Dialog)
        assertSame(themed, ThemedLabel(themed).dialogs.context)
        val wrapper = MutableContextWrapper(first)
        val label = ThemedLabel(wrapper)
        val dialogs = label.dialogs
        assertSame(dialogs, label.dialogs)

        wrapper.baseContext = second

        assertNotSame(dialogs, label.dialogs)
        assertSame(wrapper, label.dialogs.context)
    }

    @Test
    fun `gives the activity of the screen`() {
        val first = screen()
        val second = screen()

        second.finisher.finish()

        assertTrue(second.isFinishing)
        assertFalse(first.isFinishing)
    }

    @Test
    fun `creates a Lazy that no other field asks for`() {
        val activity = Robolectric.buildActivity(LazyScreen::class.java).setup().get()
        assertFalse(activity.isSet())

        assertSame(activity, activity.later.value.context)

        assertTrue(activity.isSet())
    }

    @Test
    fun `says that the screen has another activity or none`() {
        val plain = Robolectric.buildActivity(Activity::class.java).setup().get()
        val application = RuntimeEnvironment.getApplication()
        val activity = screen()

        assertSame(activity, GateLabel(ContextThemeWrapper(activity, 0)).gate.activity)
        val failures = listOf(
            assertThrows(IllegalStateException::class.java) { GateLabel(plain).gate },
            assertThrows(IllegalStateException::class.java) { GateLabel(application).gate }
        )

        assertEquals(
            listOf("android.app.Activity", "none, the context is com.example.app.CatalogApp").map {
                "Cannot get androidx.fragment.app.FragmentActivity, the activity of this screen is $it."
            },
            failures.map { it.message }
        )
    }

    @Test
    fun `keeps a value set by hand`() {
        val activity = screen()
        val other = screen().dialogs

        activity.dialogs = other

        assertSame(other, activity.dialogs)
    }
}

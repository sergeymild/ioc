package com.example.app

import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.api.Offline
import com.example.api.UserRepo
import com.ioc.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

class ScreenModel(val state: SavedStateHandle) : ViewModel() {
    var cleared = 0

    override fun onCleared() {
        cleared++
    }
}

class Clock

class HostActivity : FragmentActivity() {
    @Inject
    lateinit var model: ScreenModel
}

interface SharedHost {
    val shared: ScreenModel
}

class SharingActivity : FragmentActivity(), SharedHost {
    @Inject
    override lateinit var shared: ScreenModel
}

class SharingFragment : Fragment() {
    val shared: ScreenModel
        get() = (requireActivity() as SharedHost).shared
}

class ScreenFragment : Fragment() {
    @Inject
    lateinit var model: ScreenModel
}

open class BaseFragment : Fragment() {
    @Inject
    lateinit var model: ScreenModel

    @Inject
    lateinit var repo: UserRepo
}

class ChildFragment : BaseFragment() {
    @Inject
    @Offline
    lateinit var offline: UserRepo

    @Inject
    lateinit var clock: Lazy<Clock>
}

class ScreenDialog : DialogFragment() {
    @Inject
    lateinit var model: ScreenModel
}

class EarlyInInitializer : Fragment() {
    @Inject
    lateinit var model: ScreenModel

    val state = model.state
}

class EarlyInInit : Fragment() {
    @Inject
    lateinit var model: ScreenModel

    init {
        model.state
    }
}

class EarlyInConstructor : Fragment {
    @Inject
    lateinit var model: ScreenModel

    constructor() : super() {
        model.state
    }
}

@RunWith(RobolectricTestRunner::class)
class FragmentViewModelTest {
    private fun host(): ActivityController<HostActivity> {
        return Robolectric.buildActivity(HostActivity::class.java).setup()
    }

    private fun <T : Fragment> FragmentActivity.add(fragment: T, tag: String): T {
        supportFragmentManager.beginTransaction()
            .add(android.R.id.content, fragment, tag)
            .commitNow()
        return fragment
    }

    private fun FragmentActivity.remove(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .remove(fragment)
            .commitNow()
    }

    private fun FragmentActivity.screen(tag: String): ScreenFragment {
        return supportFragmentManager.findFragmentByTag(tag) as ScreenFragment
    }

    private fun arguments(id: String): Bundle {
        val arguments = Bundle()
        arguments.putString("id", id)
        return arguments
    }

    private fun parceled(state: Bundle): Bundle {
        val parcel = Parcel.obtain()
        parcel.writeBundle(state)
        parcel.setDataPosition(0)
        val restored = checkNotNull(parcel.readBundle(javaClass.classLoader))
        parcel.recycle()
        return restored
    }

    private fun IllegalStateException.withoutIds(): String {
        return checkNotNull(message).replace(Regex("\\{.*\\)"), "")
    }

    @Test
    fun `gives the activity and each fragment a view model of their own`() {
        val activity = host().get()
        val first = activity.add(ScreenFragment(), "first")
        val second = activity.add(ScreenFragment(), "second")

        assertSame(ViewModelProvider(first)[ScreenModel::class.java], first.model)
        assertNotSame(activity.model, first.model)
        assertNotSame(activity.model, second.model)
        assertNotSame(first.model, second.model)
    }

    @Test
    fun `keeps the view model when the activity is recreated`() {
        val controller = host()
        val fragment = controller.get().add(ScreenFragment(), "screen")
        val model = fragment.model

        controller.recreate()

        val recreated = controller.get().screen("screen")
        assertNotSame(fragment, recreated)
        assertSame(model, recreated.model)
        assertEquals(0, model.cleared)
    }

    @Test
    fun `shares the view model of the activity with fragments through an interface`() {
        val controller = Robolectric.buildActivity(SharingActivity::class.java).setup()
        val activity = controller.get()
        val first = activity.add(SharingFragment(), "first")
        val second = activity.add(SharingFragment(), "second")

        val model = first.shared
        assertSame(model, second.shared)
        assertSame(model, activity.shared)

        controller.recreate()

        val recreated = controller.get().supportFragmentManager.findFragmentByTag("first") as SharingFragment
        assertNotSame(first, recreated)
        assertSame(model, recreated.shared)
        assertEquals(0, model.cleared)
    }

    @Test
    fun `clears the view model once when the fragment is removed`() {
        val controller = host()
        val activity = controller.get()
        val model = activity.add(ScreenFragment(), "screen").model

        activity.remove(activity.screen("screen"))

        assertEquals(1, model.cleared)
        assertNotSame(model, activity.add(ScreenFragment(), "screen").model)
        controller.pause().stop().destroy()
        assertEquals(1, model.cleared)
    }

    @Test
    fun `keeps the view model of a fragment on the back stack`() {
        val activity = host().get()
        val fragment = activity.add(ScreenFragment(), "screen")
        val model = fragment.model

        activity.supportFragmentManager.beginTransaction()
            .replace(android.R.id.content, ScreenFragment())
            .addToBackStack(null)
            .commit()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, model.cleared)
        activity.supportFragmentManager.popBackStackImmediate()

        assertSame(model, ViewModelProvider(activity.screen("screen"))[ScreenModel::class.java])
        assertEquals(0, model.cleared)
    }

    @Test
    fun `restores the arguments and the saved state after process death`() {
        val controller = host()
        val fragment = ScreenFragment()
        fragment.arguments = arguments("42")
        val model = controller.get().add(fragment, "screen").model
        assertEquals("42", model.state.get<String>("id"))
        model.state["query"] = "typed"

        val state = Bundle()
        controller.pause().stop().saveInstanceState(state)
        val restored = Robolectric.buildActivity(HostActivity::class.java).setup(parceled(state))

        val other = restored.get().screen("screen").model
        assertNotSame(model, other)
        assertEquals("42", other.state.get<String>("id"))
        assertEquals("typed", other.state.get<String>("query"))
    }

    @Test
    fun `fills own and inherited fields of a fragment`() {
        val fragment = host().get().add(ChildFragment(), "child")

        assertEquals("user", fragment.repo.userName())
        assertEquals("Offline: saved copy", fragment.offline.userName())
        assertSame(fragment.clock.value, fragment.clock.value)
        assertSame(ViewModelProvider(fragment)[ScreenModel::class.java], fragment.model)
    }

    @Test
    fun `fills the field of a dialog fragment`() {
        val activity = host().get()
        val dialog = ScreenDialog()

        dialog.showNow(activity.supportFragmentManager, "dialog")

        val model = dialog.model
        assertNotSame(activity.model, model)
        dialog.dismissNow()
        assertEquals(1, model.cleared)
    }

    @Test
    fun `refuses to read the field before the fragment is attached`() {
        val failures = listOf(
            assertThrows(IllegalStateException::class.java) { EarlyInInitializer() },
            assertThrows(IllegalStateException::class.java) { EarlyInInit() },
            assertThrows(IllegalStateException::class.java) { EarlyInConstructor() },
            assertThrows(IllegalStateException::class.java) { ScreenFragment().model }
        )

        assertEquals(
            listOf("EarlyInInitializer", "EarlyInInit", "EarlyInConstructor", "ScreenFragment")
                .map { "Fragment $it not attached to a context." },
            failures.map { it.withoutIds() }
        )
    }

    @Test
    fun `keeps a field that was read after the fragment is detached`() {
        val activity = host().get()
        val read = activity.add(ScreenFragment(), "read")
        val unread = activity.add(ScreenFragment(), "unread")
        val model = read.model

        activity.remove(read)
        activity.remove(unread)

        assertSame(model, read.model)
        val failure = assertThrows(IllegalStateException::class.java) { unread.model }
        assertEquals("Fragment ScreenFragment not attached to a context.", failure.withoutIds())
    }
}

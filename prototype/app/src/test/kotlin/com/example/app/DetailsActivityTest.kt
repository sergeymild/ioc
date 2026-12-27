package com.example.app

import android.widget.Button
import android.widget.TextView
import com.example.api.label
import com.example.profile.DetailsFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class DetailsActivityTest {
    private fun DetailsActivity.fragment(id: Int): DetailsFragment? {
        return supportFragmentManager.findFragmentById(id) as DetailsFragment?
    }

    private fun DetailsFragment.lines(): List<String> {
        return (requireView() as TextView).text.lines()
    }

    @Test
    fun `shows two fragments with their own arguments and view models`() {
        val activity = Robolectric.buildActivity(DetailsActivity::class.java).setup().get()

        for ((id, argument) in listOf(R.id.details_first to "first", R.id.details_second to "second")) {
            val fragment = checkNotNull(activity.fragment(id))

            assertEquals(
                listOf(
                    "Argument: $argument",
                    "Repository: user",
                    "Own: ${label("DetailsViewModel", fragment.model)}",
                    "Shared: ${label("VisitViewModel", activity.visit)}"
                ),
                fragment.lines()
            )
        }
    }

    @Test
    fun `removes the second fragment and clears its view model`() {
        val controller = Robolectric.buildActivity(DetailsActivity::class.java).setup()
        val activity = controller.get()
        val first = checkNotNull(activity.fragment(R.id.details_first)).model
        ShadowLog.clear()

        activity.findViewById<Button>(R.id.details_remove).performClick()
        shadowOf(activity.mainLooper).idle()

        assertNull(activity.fragment(R.id.details_second))
        assertEquals(
            listOf("DetailsViewModel cleared second"),
            ShadowLog.getLogsForTag("DI").map { it.msg }
        )
        controller.recreate()
        assertNull(controller.get().fragment(R.id.details_second))
        assertSame(first, controller.get().fragment(R.id.details_first)?.model)
    }
}

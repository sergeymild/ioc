package com.example.app

import android.os.Looper
import android.view.View
import android.widget.Button
import com.example.api.label
import com.example.profile.PlayerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class PlayerActivityTest {
    private fun PlayerActivity.click(id: Int) {
        findViewById<Button>(id).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun PlayerActivity.player(id: Int): PlayerView {
        return findViewById(id)
    }

    @Test
    fun `keeps the players through rotation`() {
        val controller = Robolectric.buildActivity(PlayerActivity::class.java).setup()
        val first = controller.get().player(R.id.player_first).model
        val second = controller.get().player(R.id.player_second).model

        controller.recreate()

        assertSame(first, controller.get().player(R.id.player_first).model)
        assertSame(second, controller.get().player(R.id.player_second).model)
    }

    @Test
    fun `removes the second player and adds it back with a new view model`() {
        val activity = Robolectric.buildActivity(PlayerActivity::class.java).setup().get()
        val first = activity.player(R.id.player_first).model
        val second = activity.player(R.id.player_second).model
        assertNotSame(first, second)
        ShadowLog.clear()

        activity.click(R.id.player_remove)
        activity.click(R.id.player_remove)

        assertEquals(null, activity.findViewById<View>(R.id.player_second))
        assertEquals(
            listOf("${label("PlayerViewModel", second)} cleared"),
            ShadowLog.getLogsForTag("DI").map { it.msg }
        )
        activity.click(R.id.player_add)
        activity.click(R.id.player_add)
        assertSame(first, activity.player(R.id.player_first).model)
        assertNotSame(second, activity.player(R.id.player_second).model)
    }
}

package com.example.app

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import com.ioc.inject
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

class Ticket

private class NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) {
    }

    override fun insertBottomUp(index: Int, instance: Unit) {
    }

    override fun remove(index: Int, count: Int) {
    }

    override fun move(from: Int, to: Int, count: Int) {
    }

    override fun onClear() {
    }
}

@RunWith(RobolectricTestRunner::class)
class ScreenContextCompositionTest {
    @Test
    fun `gives a composition without a view what needs no screen`() {
        val seen = mutableListOf<Any>()
        val recomposer = Recomposer(Dispatchers.Unconfined)
        val composition = Composition(NoNodes(), recomposer)

        composition.setContent { Present(seen) }

        composition.dispose()
        recomposer.cancel()
        val built = listOf(seen[0], (seen[1] as Lazy<*>).value)
        assertEquals(listOf(Ticket::class.java, Ticket::class.java), built.map { it?.javaClass })
    }

    @Composable
    private fun Present(seen: MutableList<Any>) {
        val ticket: Ticket = inject()
        val later: Lazy<Ticket> = inject()
        seen.add(ticket)
        seen.add(later)
    }
}

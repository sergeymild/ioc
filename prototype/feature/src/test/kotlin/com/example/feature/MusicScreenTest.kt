package com.example.feature

import org.junit.Assert.assertSame
import org.junit.Test

class MusicScreenTest {
    @Test
    fun `lets the player and the playlist see each other`() {
        val screen = MusicScreen()

        assertSame(screen.player, screen.player.playlist.player.value)
    }
}

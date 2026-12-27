package com.example.app

import com.example.feature.ProfileScreen
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URL

class GraphTest {
    @Test
    fun `uses the test graph with the real implementations`() {
        val graph = Class.forName("com.ioc.generated.Graph")

        assertEquals(location(javaClass), location(graph))
        assertEquals("user", ProfileScreen().repo.userName())
    }

    @Test
    fun `tells the implementations apart by qualifier`() {
        val screen = ProfileScreen()

        assertEquals("Online: user", screen.online.userName())
        assertEquals("Offline: saved copy", screen.offline.userName())
    }

    private fun location(type: Class<*>): URL {
        return checkNotNull(type.protectionDomain).codeSource.location
    }
}

package com.example.feature

import com.example.api.UserRepo
import com.ioc.Inject
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileScreenTest {
    @Inject
    lateinit var userRepo: UserRepo

    @Test
    fun `gets the fake repository`() {
        assertEquals("fake", userRepo.userName())
        assertEquals("fake", ProfileScreen().repo.userName())
    }

    @Test
    fun `gets the fake with the requested qualifier`() {
        val screen = ProfileScreen()

        assertEquals("fake online", screen.online.userName())
        assertEquals("fake offline", screen.offline.userName())
    }
}

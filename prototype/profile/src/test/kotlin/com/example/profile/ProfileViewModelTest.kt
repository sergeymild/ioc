package com.example.profile

import com.ioc.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileViewModelTest {
    @Inject
    lateinit var model: ProfileViewModel

    @Test
    fun `gets the fake repositories and an empty saved state`() {
        assertEquals("fake", model.name)
        assertEquals("fake offline", model.offlineName)
        assertNull(model.title)
    }
}

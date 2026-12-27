package com.example.profile

import androidx.lifecycle.SavedStateHandle
import com.ioc.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailsViewModelTest {
    @Inject
    lateinit var injected: DetailsViewModel

    @Test
    fun `is created for a test class with an empty saved state`() {
        assertNull(injected.argument)
        assertEquals("fake", injected.name)
    }

    @Test
    fun `takes the argument and the name from a fake`() {
        val model = DetailsViewModel(FakeUserRepo(), SavedStateHandle(mapOf("argument" to "first")))

        assertEquals("first", model.argument)
        assertEquals("fake", model.name)
    }
}

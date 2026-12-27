package com.example.app

import com.ioc.Inject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppInfoTest {
    @Inject
    lateinit var info: AppInfo

    @Test
    fun `gets the application context without a provider`() {
        assertEquals("DI examples", info.title())
    }
}

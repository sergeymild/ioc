package com.example.kmp.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class FakeDeviceName : DeviceName {
    override fun name(): String {
        return "a test"
    }
}

class GreetingTest {
    @Test
    fun greetsFromTheFake() {
        assertEquals("Hello from shared code. This is a test.", Greeting().text())
    }
}

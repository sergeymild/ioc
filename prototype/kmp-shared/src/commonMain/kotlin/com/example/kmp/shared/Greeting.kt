package com.example.kmp.shared

import com.example.kmp.data.SharedText
import com.ioc.Inject

interface DeviceName {
    fun name(): String
}

class Greeting {
    @Inject
    private lateinit var device: DeviceName

    @Inject
    private lateinit var shared: SharedText

    fun text(): String {
        return "${shared.hello}. This is ${device.name()}."
    }
}

package com.example.app

import com.ioc.Dependency
import com.ioc.Qualifier
import com.ioc.Singleton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

interface PhoneClock {
    fun time(): String
}

private object SystemPhoneClock : PhoneClock {
    override fun time(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
    }
}

@Dependency
val phoneClock: PhoneClock = SystemPhoneClock

@Qualifier
annotation class EveryTime

@Qualifier
annotation class Once

private val everyCalls = AtomicInteger()
private val onceCalls = AtomicInteger()

@Dependency
@EveryTime
fun everyCall(): String {
    return "call ${everyCalls.incrementAndGet()}"
}

@Dependency
@Singleton
@Once
fun onceCall(): String {
    return "call ${onceCalls.incrementAndGet()}"
}

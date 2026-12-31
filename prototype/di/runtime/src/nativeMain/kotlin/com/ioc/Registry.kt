@file:OptIn(ExperimentalForeignApi::class, ExperimentalStdlibApi::class)
@file:Suppress("DEPRECATION")

package com.ioc

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.pthread_self
import platform.posix.usleep
import kotlin.concurrent.Volatile
import kotlin.native.EagerInitialization
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@EagerInitialization
private val initializingThread = pthread_self()

object Registry {
    private val pending = mutableMapOf<String, (Any?, Any?) -> Any>()

    @Volatile
    private var providers = emptyMap<String, (Any?, Any?) -> Any>()

    @Volatile
    private var fakes = emptyMap<String, (Any?, Any?) -> Any>()

    fun register(key: String, provider: (Any?, Any?) -> Any) {
        pending[key] = provider
    }

    fun publish(test: Boolean) {
        if (test) fakes += pending else providers += pending
        pending.clear()
    }

    fun get(key: String, type: String, place: String, owner: Any?, values: Any?): Any {
        val provider = checkNotNull(find(key) ?: await(key)) {
            if (providers.isEmpty()) noGraphMessage(type, place) else noCodeMessage(type, place)
        }
        return provider(owner, values)
    }

    private fun await(key: String): ((Any?, Any?) -> Any)? {
        val deadline = TimeSource.Monotonic.markNow() + 5.seconds
        while (find(key) == null && pthread_self() != initializingThread && deadline.hasNotPassedNow()) {
            usleep(1_000u)
        }
        return find(key)
    }

    private fun find(key: String): ((Any?, Any?) -> Any)? {
        return fakes[key] ?: providers[key]
    }
}

package com.ioc

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

class SingletonLocks {
    private val locks = ConcurrentHashMap<Int, ReentrantLock>()

    fun lock(index: Int, name: String): ReentrantLock {
        val lock = locks.getOrPut(index) { ReentrantLock() }
        check(!lock.isHeldByCurrentThread) {
            requestedWhileCreated(name)
        }
        lock.lock()
        return lock
    }
}

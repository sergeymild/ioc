package com.ioc

import platform.Foundation.NSThread

internal actual fun isMainThread(): Boolean {
    return NSThread.isMainThread
}

internal actual fun warn(message: String, error: Throwable) {
    println("ioc: $message\n${error.stackTraceToString()}")
}

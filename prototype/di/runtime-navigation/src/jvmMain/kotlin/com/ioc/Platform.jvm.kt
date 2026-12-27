package com.ioc

import android.os.Looper
import android.util.Log

internal actual fun isMainThread(): Boolean {
    try {
        return Looper.myLooper() == Looper.getMainLooper()
    } catch (desktop: NoClassDefFoundError) {
        return true
    }
}

internal actual fun warn(message: String, error: Throwable) {
    try {
        Log.w("ioc", message, error)
    } catch (desktop: NoClassDefFoundError) {
        System.err.println("ioc: $message\n${error.stackTraceToString()}")
    }
}

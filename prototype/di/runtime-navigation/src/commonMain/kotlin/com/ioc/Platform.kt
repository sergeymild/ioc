package com.ioc

internal expect fun isMainThread(): Boolean

internal expect fun warn(message: String, error: Throwable)

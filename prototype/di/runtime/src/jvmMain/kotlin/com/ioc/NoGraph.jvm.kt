package com.ioc

actual fun Throwable.explained(type: String, place: String): Throwable {
    if (this is NoClassDefFoundError && message?.contains("com/ioc/generated/Graph") == true) {
        return IllegalStateException(noGraphMessage(type, place), this)
    }
    return this
}

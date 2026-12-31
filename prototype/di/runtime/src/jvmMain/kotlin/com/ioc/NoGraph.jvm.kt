package com.ioc

actual fun Throwable.explained(type: String, place: String): Throwable {
    if (this is NoClassDefFoundError && message?.contains("com/ioc/generated/Graph") == true) {
        return IllegalStateException(noGraphMessage(type, place), this)
    }
    if (this is NoSuchMethodError && message?.contains("com.ioc.generated.Graph") == true) {
        return IllegalStateException(noCodeMessage(type, place), this)
    }
    return this
}

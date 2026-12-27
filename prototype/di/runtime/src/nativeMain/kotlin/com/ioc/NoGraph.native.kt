package com.ioc

actual fun Throwable.explained(type: String, place: String): Throwable {
    return this
}

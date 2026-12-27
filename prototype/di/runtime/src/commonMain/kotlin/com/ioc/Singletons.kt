package com.ioc

fun <T> singleton(name: String, create: () -> T): Lazy<T> {
    var creating = false
    return lazy {
        check(!creating) {
            "$name is requested while it is being created. Do not read its Lazy in a constructor or init block."
        }
        creating = true
        try {
            return@lazy create()
        } finally {
            creating = false
        }
    }
}

package com.example.api

import java.util.WeakHashMap

private val labels = WeakHashMap<Any, String>()
private val counts = mutableMapOf<String, Int>()

@Synchronized
fun label(name: String, value: Any): String {
    return labels.getOrPut(value) {
        val number = (counts[name] ?: 0) + 1
        counts[name] = number
        return@getOrPut "$name #$number"
    }
}

fun compare(name: String, first: Any, second: Any): String {
    val result = if (first === second) "the same object" else "not the same object"
    return "${label(name, first)} and ${label(name, second)}: $result"
}

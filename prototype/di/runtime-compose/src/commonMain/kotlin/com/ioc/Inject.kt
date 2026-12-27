package com.ioc

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner

@Composable
fun <T> inject(vararg values: Any?, key: String? = null): T {
    error("inject() was not replaced, apply the com.ioc.di Gradle plugin to this module.")
}

@Composable
fun <T> injected(place: String, create: () -> T, type: String): T {
    val preview = LocalInspectionMode.current
    return remember { created(place, type, preview, create) }
}

@Composable
fun <T> injectedOnScreen(place: String, screen: CompositionLocal<*>, create: (Any?) -> T?, type: String): T {
    val preview = LocalInspectionMode.current
    val anywhere = remember { created(place, type, preview) { create(null) } }
    if (anywhere != null) {
        return anywhere
    }
    val context = screen.current
    return remember(context) { created(place, type, preview) { checkNotNull(create(context)) } }
}

@Composable
fun <T> injectedViewModel(
    place: String,
    create: (Any, Array<out Any?>) -> T,
    type: String,
    key: String?,
    vararg values: Any?
): T {
    val owner = LocalViewModelStoreOwner.current
    return created(place, type, LocalInspectionMode.current) {
        val store = checkNotNull(owner) {
            "No ViewModelStoreOwner for the ViewModel of $place. " +
                "Call it inside setContent or provide LocalViewModelStoreOwner."
        }
        return@created create(if (key == null) store else KeyedOwner(store, key), values)
    }
}

private fun <T> created(place: String, type: String, preview: Boolean, create: () -> T): T {
    try {
        return create()
    } catch (error: Throwable) {
        if (!preview) {
            throw error.explained(type, place)
        }
        val message = "inject() does not work in a preview: $place. Pass the value as an argument."
        throw IllegalStateException(message, error)
    }
}

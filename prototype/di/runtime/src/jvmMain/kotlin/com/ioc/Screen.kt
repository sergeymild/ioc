package com.ioc

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import kotlin.reflect.KClass
import kotlin.reflect.cast

fun screenContext(screen: Any): Context {
    return screen as Context
}

fun <T : Any> screenActivity(screen: Any, type: KClass<T>): T {
    val context = screen as Context
    val activity = context.find<Activity>()
    check(type.isInstance(activity)) {
        val found = activity?.javaClass?.name ?: "none, the context is ${context.javaClass.name}"
        "Cannot get ${type.qualifiedName}, the activity of this screen is $found."
    }
    return type.cast(activity)
}

class ScreenValue<T>(
    private val place: String,
    private val screen: () -> Any?,
    private val create: (Any) -> T
) : Lazy<T> {
    private var context: Context? = null
    private var activity: Activity? = null
    private var created: Lazy<T>? = null

    override val value: T
        get() {
            val current = screen() as Context?
            check(current != null && (current !is ContextWrapper || current.baseContext != null)) {
                "Cannot read $place, it needs a screen and there is none: the activity or the fragment " +
                    "is not attached. Read it in onCreate or onAttach and later."
            }
            val found = current.find<Activity>()
            val cached = created?.takeIf { context === current && activity === found }
            if (cached != null) {
                return cached.value
            }
            val value = create(current)
            context = current
            activity = found
            created = lazyOf(value)
            return value
        }

    override fun isInitialized(): Boolean {
        return created != null
    }
}

fun isScreenValueSet(assigned: Any?, holder: ScreenValue<*>?): Boolean {
    return assigned != null || holder?.isInitialized() == true
}

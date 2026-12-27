package com.ioc

import android.app.Application
import android.content.Context

fun androidContext(): Context {
    return application(Context::class.java)
}

fun androidApplication(): Application {
    return application(Application::class.java)
}

private fun application(requested: Class<*>): Application {
    return checkNotNull(currentApplication()) {
        "Cannot build ${requested.name}, there is no Android application. " +
            "In an app, read it in Application.onCreate or later. In a unit test, run the test with Robolectric " +
            "or add a @Dependency function or property that returns it to the test sources."
    }
}

private fun currentApplication(): Application? {
    val activityThread = try {
        Class.forName("android.app.ActivityThread")
    } catch (e: ClassNotFoundException) {
        return null
    }
    return activityThread.getMethod("currentApplication").invoke(null) as Application?
}

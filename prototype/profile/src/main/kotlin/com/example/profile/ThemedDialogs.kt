package com.example.profile

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import com.example.api.label
import com.ioc.ScreenContext

class ScreenFinisher(private val activity: Activity) {
    fun finish() {
        activity.finish()
    }
}

class ThemedDialogs(@ScreenContext val context: Context) {
    fun describe(): String {
        val name = if (context is Activity) "Activity" else "Themed context"
        return label(name, context)
    }

    fun show() {
        AlertDialog.Builder(context)
            .setTitle("Themed dialog")
            .setMessage(describe())
            .setPositiveButton("OK", null)
            .show()
    }
}

package com.example.app

import android.content.Context

class AppInfo(val context: Context) {
    fun title(): String {
        return context.applicationInfo.loadLabel(context.packageManager).toString()
    }
}

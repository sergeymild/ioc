package com.example.profile

import android.content.Context
import android.widget.Button
import com.ioc.Inject

class ThemedLabel(context: Context) : Button(context) {
    @Inject
    lateinit var dialogs: ThemedDialogs

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        text = "View dialog\n${dialogs.describe()}"
        setOnClickListener {
            dialogs.show()
        }
    }
}

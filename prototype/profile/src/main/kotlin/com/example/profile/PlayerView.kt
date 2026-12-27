package com.example.profile

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import android.widget.TextView
import com.example.api.label
import com.ioc.Inject

class PlayerView(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    @Inject
    lateinit var model: PlayerViewModel

    private val label = TextView(context)

    init {
        label.textSize = 16f
        addView(label)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isInEditMode) {
            return
        }
        label.text = "${model.track}: ${label("PlayerViewModel", model)}"
    }
}

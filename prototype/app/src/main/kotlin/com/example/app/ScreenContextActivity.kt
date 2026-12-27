package com.example.app

import android.content.Intent
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import com.example.compose.ThemedPanel
import com.example.profile.ScreenFinisher
import com.example.profile.ThemedDialogs
import com.example.profile.ThemedFragment
import com.example.profile.ThemedLabel
import com.ioc.Inject

open class ScreenContextActivity : FragmentActivity() {
    @Inject
    lateinit var dialogs: ThemedDialogs

    @Inject
    lateinit var finisher: ScreenFinisher

    open val barTitle: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = LinearLayout(this)
        view.orientation = LinearLayout.VERTICAL
        view.addView(button(R.id.screen_dialog, "Activity dialog\n${dialogs.describe()}") { dialogs.show() })
        val container = FrameLayout(this)
        container.id = R.id.screen_fragment
        view.addView(container)
        val label = ThemedLabel(ContextThemeWrapper(this, R.style.Theme_Catalog_View))
        label.id = R.id.screen_label
        label.layoutParams = wrapContent()
        view.addView(label)
        view.addView(section(R.id.screen_panel) { ThemedPanel() })
        view.addView(
            button(R.id.screen_second, "Open the second screen") {
                startActivity(Intent(this, SecondScreenContextActivity::class.java))
            }
        )
        view.addView(button(R.id.screen_recreate, "Recreate the screen", ::recreate))
        view.addView(button(R.id.screen_finish, "Finish this screen", finisher::finish))
        showExample("screen", view, barTitle)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(R.id.screen_fragment, ThemedFragment())
                .commit()
        }
    }
}

class SecondScreenContextActivity : ScreenContextActivity() {
    override val barTitle = "Second screen"
}

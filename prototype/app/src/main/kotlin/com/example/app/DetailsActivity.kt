package com.example.app

import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import com.example.profile.DetailsFragment
import com.example.profile.VisitHost
import com.example.profile.VisitViewModel
import com.ioc.Inject

class DetailsActivity : FragmentActivity(), VisitHost {
    @Inject
    override lateinit var visit: VisitViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = LinearLayout(this)
        view.orientation = LinearLayout.VERTICAL
        view.addView(container(R.id.details_first))
        view.addView(container(R.id.details_second))
        view.addView(
            button(R.id.details_remove, "Remove the second fragment") {
                val second = supportFragmentManager.findFragmentById(R.id.details_second) ?: return@button
                supportFragmentManager.beginTransaction()
                    .remove(second)
                    .commit()
            }
        )
        view.addView(button(R.id.details_recreate, "Recreate the screen", ::recreate))
        showExample("fragment", view)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(R.id.details_first, details("first"))
                .add(R.id.details_second, details("second"))
                .commit()
        }
    }

    private fun container(containerId: Int): FrameLayout {
        val container = FrameLayout(this)
        container.id = containerId
        return container
    }

    private fun details(argument: String): DetailsFragment {
        val arguments = Bundle()
        arguments.putString("argument", argument)
        val fragment = DetailsFragment()
        fragment.arguments = arguments
        return fragment
    }
}

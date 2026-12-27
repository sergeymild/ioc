package com.example.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.fragment.app.Fragment
import com.ioc.Inject

class ThemedFragment : Fragment() {
    @Inject
    lateinit var dialogs: ThemedDialogs

    @Inject
    lateinit var later: Lazy<ThemedDialogs>

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val button = Button(requireContext())
        button.id = R.id.themed_fragment_dialog
        button.text = "Fragment dialog\n${dialogs.describe()}"
        button.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        button.setOnClickListener {
            dialogs.show()
        }
        return button
    }
}

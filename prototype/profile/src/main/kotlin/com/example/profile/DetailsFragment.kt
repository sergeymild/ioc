package com.example.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.example.api.label
import com.ioc.Inject

class DetailsFragment : Fragment() {
    @Inject
    lateinit var model: DetailsViewModel

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = TextView(requireContext())
        view.text = listOf(
            "Argument: ${model.argument}",
            "Repository: ${model.name}",
            "Own: ${label("DetailsViewModel", model)}",
            "Shared: ${label("VisitViewModel", (requireActivity() as VisitHost).visit)}"
        ).joinToString("\n")
        view.textSize = 16f
        view.setPadding(0, 0, 0, 24)
        return view
    }
}

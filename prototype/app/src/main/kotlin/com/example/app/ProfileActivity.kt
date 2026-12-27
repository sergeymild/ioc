package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.api.label
import com.example.compose.Action
import com.example.compose.Fact
import com.example.profile.ProfileViewModel
import com.ioc.Inject

class ProfileActivity : ComponentActivity() {
    @Inject
    lateinit var model: ProfileViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!intent.hasExtra("title")) {
            intent.putExtra("title", "extra from the intent")
        }
        showExample("viewmodel") {
            val taps by model.taps.collectAsState()
            Fact("This screen", label("Activity", this), "example.viewmodel.activity")
            Fact("ViewModel", label("ProfileViewModel", model), "example.viewmodel.model")
            Fact("Repositories", "${model.name}, ${model.offlineName}", "example.viewmodel.names")
            Fact("Title in SavedStateHandle", model.title.toString(), "example.viewmodel.title")
            Action("Taps: $taps", "example.viewmodel.taps", model::tap)
            Action("Recreate the screen", "example.viewmodel.recreate", ::recreate)
        }
    }
}

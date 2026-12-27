package com.example.profile

import androidx.lifecycle.ViewModel
import com.example.api.journal
import com.example.api.label

interface TrackSource {
    fun track(): String
}

class DemoTrackSource : TrackSource {
    override fun track(): String {
        return "demo track"
    }
}

class PlayerViewModel(source: TrackSource) : ViewModel() {
    val track = source.track()

    override fun onCleared() {
        journal("${label("PlayerViewModel", this)} cleared")
    }
}

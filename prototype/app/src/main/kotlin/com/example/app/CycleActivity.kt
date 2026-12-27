package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import com.example.api.compare
import com.example.api.label
import com.example.compose.Fact
import com.example.feature.MusicScreen

class CycleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("cycle") {
            val player = remember { MusicScreen().player }
            Fact("player", label("Player", player), "example.cycle.player")
            Fact("player.playlist", label("Playlist", player.playlist), "example.cycle.playlist")
            Fact(
                "player and player.playlist.player.value",
                compare("Player", player, player.playlist.player.value),
                "example.cycle.same"
            )
        }
    }
}

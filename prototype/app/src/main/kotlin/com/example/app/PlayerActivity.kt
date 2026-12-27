package com.example.app

import android.os.Bundle
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import com.example.profile.PlayerView

class PlayerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val players = LinearLayout(this)
        players.orientation = LinearLayout.VERTICAL
        players.addView(player(R.id.player_first))
        players.addView(player(R.id.player_second))
        val view = LinearLayout(this)
        view.orientation = LinearLayout.VERTICAL
        view.addView(players)
        view.addView(
            button(R.id.player_remove, "Remove the second player") {
                players.findViewById<PlayerView>(R.id.player_second)?.let(players::removeView)
            }
        )
        view.addView(
            button(R.id.player_add, "Add the second player") {
                if (players.findViewById<PlayerView>(R.id.player_second) == null) {
                    players.addView(player(R.id.player_second))
                }
            }
        )
        view.addView(button(R.id.player_recreate, "Recreate the screen", ::recreate))
        showExample("view", view)
    }

    private fun player(id: Int): PlayerView {
        val player = PlayerView(this)
        player.id = id
        return player
    }
}

package com.example.feature

import com.ioc.Inject
import com.ioc.Singleton

@Singleton
class Player(val playlist: Playlist)

@Singleton
class Playlist(val player: Lazy<Player>)

class MusicScreen {
    @Inject
    lateinit var player: Player
}

package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.api.Offline
import com.example.api.Online
import com.example.api.UserRepo
import com.example.compose.Fact
import com.ioc.Inject
import com.ioc.Qualifier

class QualifiersActivity : ComponentActivity() {
    @Inject
    lateinit var repo: UserRepo

    @Inject
    @Online
    lateinit var online: UserRepo

    @Inject
    @Offline
    lateinit var offline: UserRepo

    @Inject
    @Qualifier("cache")
    lateinit var cache: UserRepo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("qualifiers") {
            Fact("No qualifier", repo.userName(), "example.qualifiers.plain")
            Fact("@Online", online.userName(), "example.qualifiers.online")
            Fact("@Offline", offline.userName(), "example.qualifiers.offline")
            Fact("@Qualifier(\"cache\")", cache.userName(), "example.qualifiers.cache")
        }
    }
}

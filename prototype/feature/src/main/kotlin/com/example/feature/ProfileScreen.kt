package com.example.feature

import com.example.api.Offline
import com.example.api.Online
import com.example.api.UserRepo
import com.ioc.Inject

class ProfileScreen {
    @Inject
    lateinit var repo: UserRepo

    @Inject
    @Online
    lateinit var online: UserRepo

    @Inject
    @Offline
    lateinit var offline: UserRepo
}

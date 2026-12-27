package com.example.feature

import com.example.api.Offline
import com.example.api.UserRepo

@Offline
class FakeOfflineUserRepo : UserRepo {
    override fun userName(): String {
        return "fake offline"
    }
}

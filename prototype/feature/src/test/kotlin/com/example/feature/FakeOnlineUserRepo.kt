package com.example.feature

import com.example.api.Online
import com.example.api.UserRepo

@Online
class FakeOnlineUserRepo : UserRepo {
    override fun userName(): String {
        return "fake online"
    }
}

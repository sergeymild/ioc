package com.example.data

import com.example.api.Online
import com.example.api.UserRepo

@Online
class OnlineUserRepo(val db: Database) : UserRepo {
    override fun userName(): String {
        return "Online: ${db.userName()}"
    }
}

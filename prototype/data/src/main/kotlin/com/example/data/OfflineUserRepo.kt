package com.example.data

import com.example.api.Offline
import com.example.api.UserRepo

@Offline
class OfflineUserRepo : UserRepo {
    override fun userName(): String {
        return "Offline: saved copy"
    }
}

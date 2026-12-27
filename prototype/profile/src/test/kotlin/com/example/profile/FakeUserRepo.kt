package com.example.profile

import com.example.api.UserRepo

class FakeUserRepo : UserRepo {
    override fun userName(): String {
        return "fake"
    }
}

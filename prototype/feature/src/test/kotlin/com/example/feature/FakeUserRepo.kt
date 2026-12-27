package com.example.feature

import com.example.api.UserRepo

class FakeUserRepo : UserRepo {
    override fun userName(): String {
        return "fake"
    }
}

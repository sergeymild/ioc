package com.example.data

import com.example.api.UserRepo

class UserRepoImpl(val db: Database) : UserRepo {
    override fun userName(): String {
        return db.userName()
    }
}

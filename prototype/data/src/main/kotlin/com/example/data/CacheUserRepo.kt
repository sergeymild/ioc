package com.example.data

import com.example.api.UserRepo
import com.ioc.Qualifier

@Qualifier("cache")
class CacheUserRepo : UserRepo {
    override fun userName(): String {
        return "cached"
    }
}

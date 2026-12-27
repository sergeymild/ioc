package com.example.cmp.details

import com.ioc.Singleton

@Singleton
class Instances {
    private var count = 0
    val cleared = mutableListOf<Int>()

    fun next(): Int {
        count += 1
        return count
    }
}

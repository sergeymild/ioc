package com.example.network

import com.ioc.Dependency
import mockwebserver3.MockWebServer

val server = MockWebServer().apply { start() }

@Dependency
@BaseUrl
val serverUrl: String
    get() = server.url("/").toString()

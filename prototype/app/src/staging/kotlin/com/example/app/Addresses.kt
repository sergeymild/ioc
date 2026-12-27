package com.example.app

import com.example.network.BaseUrl
import com.example.network.Uploads
import com.ioc.Dependency

@Dependency
@BaseUrl
val baseUrl = "https://staging.example.com/"

@Dependency
@Uploads
val uploadUrl = "https://uploads-staging.example.com/"

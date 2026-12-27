package com.example.app

import com.example.network.BaseUrl
import com.example.network.Uploads
import com.ioc.Dependency

@Dependency
@BaseUrl
val baseUrl = "https://api.example.com/"

@Dependency
@Uploads
val uploadUrl = "https://uploads.example.com/"

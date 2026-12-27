package com.example.network

import com.ioc.Dependency
import com.ioc.Qualifier
import com.ioc.Singleton
import retrofit2.Retrofit

@Qualifier
annotation class BaseUrl

@Qualifier
annotation class Uploads

@Dependency
@Singleton
fun retrofit(@BaseUrl url: String): Retrofit {
    return Retrofit.Builder().baseUrl(url).build()
}

@Dependency
@Singleton
@Uploads
fun uploadRetrofit(@Uploads url: String): Retrofit {
    return Retrofit.Builder().baseUrl(url).build()
}

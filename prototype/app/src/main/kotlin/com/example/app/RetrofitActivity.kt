package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.compose.Fact
import com.example.network.Uploads
import com.ioc.Inject
import retrofit2.Retrofit

class RetrofitActivity : ComponentActivity() {
    @Inject
    lateinit var retrofit: Retrofit

    @Inject
    @Uploads
    lateinit var uploads: Retrofit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("retrofit") {
            Fact("Build type", BuildConfig.BUILD_TYPE, "example.retrofit.type")
            Fact("Retrofit", retrofit.baseUrl().toString(), "example.retrofit.base")
            Fact("@Uploads Retrofit", uploads.baseUrl().toString(), "example.retrofit.uploads")
        }
    }
}

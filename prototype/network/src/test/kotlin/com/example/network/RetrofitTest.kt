package com.example.network

import com.ioc.Inject
import mockwebserver3.MockResponse
import okhttp3.ResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.http.GET

interface StatusService {
    @GET("status")
    fun status(): Call<ResponseBody>
}

class RetrofitTest {
    @Inject
    lateinit var retrofit: Retrofit

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `sends a request to the fake address`() {
        server.enqueue(MockResponse(body = "ready"))

        val response = retrofit.create(StatusService::class.java).status().execute()

        assertEquals("ready", response.body()?.string())
        assertEquals("/status", server.takeRequest().url.encodedPath)
    }
}

package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.api.UserRepo
import com.example.compose.Fact
import com.ioc.Inject

class InterfaceActivity : ComponentActivity() {
    @Inject
    lateinit var repo: UserRepo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("interface") {
            Fact("repo.userName() answers", repo.userName(), "example.interface.answer")
        }
    }
}

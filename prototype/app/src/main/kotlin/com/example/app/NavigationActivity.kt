package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.routes.UserList
import com.ioc.AppNavigation

class NavigationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("navigation") {
            NestedScreen {
                AppNavigation(start = UserList)
            }
        }
    }
}

package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.kmp.shared.CmpApp

class CmpActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("cmp") {
            NestedScreen {
                CmpApp()
            }
        }
    }
}

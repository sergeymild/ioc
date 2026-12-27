package com.example.compose

import androidx.lifecycle.ViewModel
import com.example.api.UserRepo

class CounterViewModel(val repo: UserRepo) : ViewModel()

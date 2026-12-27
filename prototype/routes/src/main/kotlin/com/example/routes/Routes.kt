package com.example.routes

import com.ioc.Route
import kotlinx.serialization.Serializable

@Serializable
data object UserList : Route

@Serializable
data class UserDetails(val userId: String) : Route

package com.example.cmp.details

import com.ioc.Route
import kotlinx.serialization.Serializable

@Serializable
data class CmpUser(val userId: String) : Route

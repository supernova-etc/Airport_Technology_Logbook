package com.atlogbook.app.data.remote

import com.google.gson.annotations.SerializedName

data class AuthActionRequest(
    @SerializedName("action")
    val action: String,
    @SerializedName("apiKey")
    val apiKey: String,
    @SerializedName("username")
    val username: String? = null,
    @SerializedName("passwordHash")
    val passwordHash: String? = null,
    @SerializedName("fullName")
    val fullName: String? = null,
    @SerializedName("role")
    val role: String? = null
)

data class RemoteUserDto(
    @SerializedName("username")
    val username: String,
    @SerializedName("fullName")
    val fullName: String,
    @SerializedName("passwordHash")
    val passwordHash: String? = null,
    @SerializedName("role")
    val role: String,
    @SerializedName("isOnline")
    val isOnline: Boolean? = null,
    @SerializedName("lastActiveAt")
    val lastActiveAt: String? = null
)

data class AuthResponse(
    @SerializedName("status")
    val status: String? = null,
    @SerializedName("message")
    val message: String? = null,
    @SerializedName("user")
    val user: RemoteUserDto? = null,
    @SerializedName("users")
    val users: List<RemoteUserDto>? = null
)

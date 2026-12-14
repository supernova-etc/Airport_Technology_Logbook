package com.atlogbook.app.data.remote

import com.google.gson.annotations.SerializedName

data class LogbookResponse(
    @SerializedName("status")
    val status: String? = null,
    @SerializedName("message")
    val message: String? = null,
    @SerializedName("rowNumber")
    val rowNumber: Int? = null
)


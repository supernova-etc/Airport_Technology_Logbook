package com.atlogbook.app.data.remote

import com.google.gson.annotations.SerializedName

data class DeleteLogbookRequest(
    @SerializedName("action")
    val action: String = "delete",
    @SerializedName("apiKey")
    val apiKey: String,
    @SerializedName("rowNumber")
    val rowNumber: Int,
    @SerializedName("tglJamKerusakan")
    val tglJamKerusakan: String,
    @SerializedName("peralatan")
    val peralatan: String
)


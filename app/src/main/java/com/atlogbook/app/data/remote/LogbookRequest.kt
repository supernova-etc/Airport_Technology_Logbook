package com.atlogbook.app.data.remote

import com.google.gson.annotations.SerializedName

data class LogbookRequest(
    @SerializedName("apiKey")
    val apiKey: String,
    @SerializedName("peralatan")
    val peralatan: String,
    @SerializedName("kategori")
    val kategori: String,
    @SerializedName("lokasi")
    val lokasi: String,
    @SerializedName("tindakan")
    val tindakan: String,
    @SerializedName("tglJamKerusakan")
    val tglJamKerusakan: String,
    @SerializedName("tglJamSelesai")
    val tglJamSelesai: String,
    @SerializedName("petugas")
    val petugas: String,
    @SerializedName("dokumentasiBase64")
    val dokumentasiBase64: String,
    @SerializedName("submittedByUsername")
    val submittedByUsername: String = "",
    @SerializedName("submittedByName")
    val submittedByName: String = ""
)

package com.atlogbook.app.data.remote

import com.google.gson.annotations.SerializedName

data class UpdateLogbookRequest(
    @SerializedName("action")
    val action: String = "update",
    @SerializedName("apiKey")
    val apiKey: String,
    @SerializedName("originalRowNumber")
    val originalRowNumber: Int,
    @SerializedName("originalSheetName")
    val originalSheetName: String? = null,
    @SerializedName("originalPeralatan")
    val originalPeralatan: String,
    @SerializedName("originalTglJamKerusakan")
    val originalTglJamKerusakan: String,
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
    @SerializedName("imageAction")
    val imageAction: String,
    @SerializedName("dokumentasiBase64")
    val dokumentasiBase64: String = ""
)

package com.atlogbook.app.data.remote

import com.google.gson.annotations.SerializedName

data class ListLogbooksRequest(
    @SerializedName("action")
    val action: String = "list_logbooks",
    @SerializedName("apiKey")
    val apiKey: String,
    @SerializedName("page")
    val page: Int = 1,
    @SerializedName("pageSize")
    val pageSize: Int = 10,
    @SerializedName("startDate")
    val startDate: String? = null,
    @SerializedName("endDate")
    val endDate: String? = null,
    @SerializedName("username")
    val username: String? = null
)

data class RemoteLogbookDto(
    @SerializedName("sheetName")
    val sheetName: String? = null,
    @SerializedName("rowNumber")
    val rowNumber: Int? = null,
    @SerializedName("peralatan")
    val peralatan: String? = null,
    @SerializedName("kategori")
    val kategori: String? = null,
    @SerializedName("lokasi")
    val lokasi: String? = null,
    @SerializedName("tindakan")
    val tindakan: String? = null,
    @SerializedName("tglJamKerusakan")
    val tglJamKerusakan: String? = null,
    @SerializedName("tglJamSelesai")
    val tglJamSelesai: String? = null,
    @SerializedName("durasiJam")
    val durasiJam: Double? = null,
    @SerializedName("imageUrl")
    val imageUrl: String? = null,
    @SerializedName("petugas")
    val petugas: String? = null,
    @SerializedName("submittedByUsername")
    val submittedByUsername: String? = null,
    @SerializedName("submittedByName")
    val submittedByName: String? = null
)

data class ListLogbooksResponse(
    @SerializedName("status")
    val status: String? = null,
    @SerializedName("message")
    val message: String? = null,
    @SerializedName("page")
    val page: Int? = null,
    @SerializedName("pageSize")
    val pageSize: Int? = null,
    @SerializedName("totalCount")
    val totalCount: Int? = null,
    @SerializedName("totalPages")
    val totalPages: Int? = null,
    @SerializedName("logbooks")
    val logbooks: List<RemoteLogbookDto>? = null
)

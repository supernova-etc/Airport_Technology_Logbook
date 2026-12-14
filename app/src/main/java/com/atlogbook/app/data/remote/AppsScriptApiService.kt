package com.atlogbook.app.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url

interface AppsScriptApiService {
    @POST
    suspend fun submitLogbook(
        @Url url: String,
        @Body request: LogbookRequest
    ): Response<LogbookResponse>

    @POST
    suspend fun updateLogbook(
        @Url url: String,
        @Body request: UpdateLogbookRequest
    ): Response<LogbookResponse>

    @POST
    suspend fun deleteLogbook(
        @Url url: String,
        @Body request: DeleteLogbookRequest
    ): Response<LogbookResponse>

    @POST
    suspend fun listLogbooks(
        @Url url: String,
        @Body request: ListLogbooksRequest
    ): Response<ListLogbooksResponse>

    @POST
    suspend fun executeAuthAction(
        @Url url: String,
        @Body request: AuthActionRequest
    ): Response<AuthResponse>
}

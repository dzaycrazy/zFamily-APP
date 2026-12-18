package org.dzaycrazy.zfamily.next.data.remote

import kotlinx.serialization.json.JsonObject
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Khai báo Retrofit cho server zFamily. Thân trả về giữ nguyên JsonObject: server có nhiều trường thừa và `ok:false`
 * đi kèm mã 200 ở vài chỗ, nên việc đọc/ánh xạ làm ở [ZfRemote] + [Mappers] (có test), không để converter đoán.
 * Giao ước đầy đủ: Docs/API.md.
 */
interface ZfApi {
    @POST("api/login") suspend fun login(@Body body: JsonObject): Response<JsonObject>
    @POST("api/logout") suspend fun logout(@Body body: JsonObject): Response<JsonObject>
    @POST("api/push/fcm") suspend fun pushRegister(@Body body: JsonObject): Response<JsonObject>
    @POST("api/push/fcm/remove") suspend fun pushRemove(@Body body: JsonObject): Response<JsonObject>
    @GET("api/account/me") suspend fun me(): Response<JsonObject>

    @GET("api/chat/conversations") suspend fun conversations(): Response<JsonObject>
    @GET("api/chat/messages") suspend fun messages(
        @Query("conversationId") cid: String,
        @Query("limit") limit: Int,
        @Query("before") before: Long?,
    ): Response<JsonObject>
    @POST("api/chat/send") suspend fun send(@Body body: JsonObject): Response<JsonObject>
    @POST("api/chat/upload-part") suspend fun uploadPart(
        @Query("k") kind: String,
        @Query("u") key: String,
        @Query("i") index: Int,
        @Query("n") count: Int,
        @Body body: RequestBody,
    ): Response<JsonObject>
    @GET("api/chat/upload-status") suspend fun uploadStatus(@Query("u") key: String): Response<JsonObject>
    @POST("api/chat/upload-finish") suspend fun uploadFinish(@Body body: JsonObject): Response<JsonObject>
    @POST("api/chat/upload-voice") suspend fun uploadVoice(@Body body: JsonObject): Response<JsonObject>
    @POST("api/chat/upload-cancel") suspend fun uploadCancel(@Query("u") key: String): Response<JsonObject>
    @POST("api/chat/seen") suspend fun seen(@Body body: JsonObject): Response<JsonObject>

    @GET("api/call/ice") suspend fun callIce(): Response<JsonObject>
    @POST("api/call/start") suspend fun callStart(@Body body: JsonObject): Response<JsonObject>
    @POST("api/call/accept") suspend fun callAccept(@Body body: JsonObject): Response<JsonObject>
    @POST("api/call/decline") suspend fun callDecline(@Body body: JsonObject): Response<JsonObject>
    @POST("api/call/end") suspend fun callEnd(@Body body: JsonObject): Response<JsonObject>
    @POST("api/call/ping") suspend fun callPing(@Body body: JsonObject): Response<JsonObject>
    @POST("api/call/signal") suspend fun callSignal(@Body body: JsonObject): Response<JsonObject>
}

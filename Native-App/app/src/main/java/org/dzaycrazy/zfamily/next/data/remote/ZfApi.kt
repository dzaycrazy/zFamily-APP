package org.dzaycrazy.zfamily.next.data.remote

import kotlinx.serialization.json.JsonObject
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Khai báo Retrofit cho server zFamily. Thân trả về giữ nguyên JsonObject: server có nhiều trường thừa và `ok:false`
 * đi kèm mã 200 ở vài chỗ, nên việc đọc/ánh xạ làm ở [ZfRemote] + [Mappers] (có test), không để converter đoán.
 * Giao ước đầy đủ: Docs/API.md.
 */
interface ZfApi {
    @GET("api/auth/config") suspend fun authConfig(): Response<JsonObject>
    @GET("api/auth/locale") suspend fun authLocale(): Response<JsonObject>
    @POST("api/auth/forgot") suspend fun forgot(@Body body: JsonObject): Response<JsonObject>
    @POST("api/register") suspend fun register(@Body body: JsonObject): Response<JsonObject>
    @POST("api/login") suspend fun login(@Body body: JsonObject): Response<JsonObject>
    @POST("api/logout") suspend fun logout(@Body body: JsonObject): Response<JsonObject>
    @POST("api/push/fcm") suspend fun pushRegister(@Body body: JsonObject): Response<JsonObject>
    @POST("api/push/fcm/remove") suspend fun pushRemove(@Body body: JsonObject): Response<JsonObject>
    @GET("api/account/me") suspend fun me(): Response<JsonObject>
    @GET("api/account/sessions") suspend fun sessions(): Response<JsonObject>
    @GET("api/profile/{user}") suspend fun userProfile(@Path("user") user: String): Response<JsonObject>
    @POST("api/account/profile") suspend fun saveProfile(@Body body: JsonObject): Response<JsonObject>
    @POST("api/account/banner-color") suspend fun bannerColor(@Body body: JsonObject): Response<JsonObject>
    /** [kind] là `avatar` hoặc `banner`; thân là ảnh thô (không JSON). */
    @POST("api/account/{kind}") suspend fun uploadProfileImage(@Path("kind") kind: String, @Body body: RequestBody): Response<JsonObject>
    @DELETE("api/account/{kind}") suspend fun removeProfileImage(@Path("kind") kind: String): Response<JsonObject>
    @POST("api/friends/request") suspend fun friendRequest(@Body body: JsonObject): Response<JsonObject>
    @POST("api/friends/cancel") suspend fun friendCancel(@Body body: JsonObject): Response<JsonObject>
    @POST("api/friends/accept") suspend fun friendAccept(@Body body: JsonObject): Response<JsonObject>
    @POST("api/friends/reject") suspend fun friendReject(@Body body: JsonObject): Response<JsonObject>
    @DELETE("api/friends/{user}") suspend fun unfriend(@Path("user") user: String): Response<JsonObject>
    @POST("api/friends/block") suspend fun friendBlock(@Body body: JsonObject): Response<JsonObject>
    @POST("api/friends/unblock") suspend fun friendUnblock(@Body body: JsonObject): Response<JsonObject>
    @GET("api/friends/search") suspend fun friendSearch(@Query("q") q: String): Response<JsonObject>
    @GET("api/friends/suggestions") suspend fun friendSuggestions(): Response<JsonObject>
    @GET("api/friends/list") suspend fun friendList(): Response<JsonObject>
    @POST("api/chat/conversations/group") suspend fun createGroup(@Body body: JsonObject): Response<JsonObject>
    @POST("api/chat/conversations/dm") suspend fun openDm(@Body body: JsonObject): Response<JsonObject>
    @POST("api/account/sessions/logout") suspend fun sessionLogout(@Body body: JsonObject): Response<JsonObject>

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

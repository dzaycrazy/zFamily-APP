package org.dzaycrazy.zfamily.next.di

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.dzaycrazy.zfamily.next.BuildConfig
import org.dzaycrazy.zfamily.next.data.local.ChatMetaDao
import org.dzaycrazy.zfamily.next.data.local.ConvDao
import org.dzaycrazy.zfamily.next.data.local.MsgDao
import org.dzaycrazy.zfamily.next.data.local.OutboxDao
import org.dzaycrazy.zfamily.next.data.local.MIGRATION_1_2
import org.dzaycrazy.zfamily.next.data.local.MIGRATION_2_3
import org.dzaycrazy.zfamily.next.data.local.ZfDatabase
import org.dzaycrazy.zfamily.next.data.auth.AuthInterceptor
import org.dzaycrazy.zfamily.next.data.auth.HttpRefresher
import org.dzaycrazy.zfamily.next.data.auth.KeystoreVault
import org.dzaycrazy.zfamily.next.data.auth.PrefsTokenStorage
import org.dzaycrazy.zfamily.next.data.auth.TokenAuthenticator
import org.dzaycrazy.zfamily.next.data.auth.TokenManager
import org.dzaycrazy.zfamily.next.data.auth.TokenStorage
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.decode.VideoFrameDecoder
import org.dzaycrazy.zfamily.next.data.media.DraftStore
import org.dzaycrazy.zfamily.next.data.media.FileDownloader
import org.dzaycrazy.zfamily.next.data.media.VoiceRecorder
import org.dzaycrazy.zfamily.next.domain.repo.DraftRepository
import org.dzaycrazy.zfamily.next.domain.repo.VoiceCapture
import org.dzaycrazy.zfamily.next.data.media.MediaUploader
import org.dzaycrazy.zfamily.next.domain.repo.FileFetcher
import org.dzaycrazy.zfamily.next.data.remote.DeviceInfo
import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.data.remote.ZfApi
import org.dzaycrazy.zfamily.next.data.repo.AuthRepositoryImpl
import org.dzaycrazy.zfamily.next.data.repo.Backoff
import org.dzaycrazy.zfamily.next.data.repo.CallRepositoryImpl
import org.dzaycrazy.zfamily.next.data.repo.ChatRepositoryImpl
import org.dzaycrazy.zfamily.next.data.repo.Clock
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.domain.repo.CallRepository
import org.dzaycrazy.zfamily.next.domain.repo.ChatRepository
import org.dzaycrazy.zfamily.next.domain.repo.Notifier
import org.dzaycrazy.zfamily.next.notify.AndroidNotifier
import retrofit2.Retrofit
import uniffi.zf_uniffi.backoffDelayMs
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @ServerUrl fun serverUrl(): String = BuildConfig.SERVER_URL

    @Provides @Singleton @ApplicationScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton @RefreshClient
    fun refreshClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton
    fun tokenStorage(@ApplicationContext c: Context): TokenStorage =
        PrefsTokenStorage(c.getSharedPreferences("zf_tokens", Context.MODE_PRIVATE), KeystoreVault())

    @Provides @Singleton
    fun tokenManager(storage: TokenStorage, @RefreshClient client: OkHttpClient, @ServerUrl url: String) =
        TokenManager(storage, System::currentTimeMillis, HttpRefresher(client, url))

    @Provides @Singleton
    fun deviceInfo() = DeviceInfo(
        model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        os = "Android ${Build.VERSION.RELEASE}",
        run = "zFamily app ${BuildConfig.VERSION_NAME}",
    )

    @Provides @Singleton
    fun okHttp(tokens: TokenManager): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(tokens))
        .authenticator(TokenAuthenticator(tokens))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton @StreamClient
    fun streamClient(base: OkHttpClient): OkHttpClient = base.newBuilder().readTimeout(40, TimeUnit.SECONDS).build()

    @Provides @Singleton
    fun retrofit(client: OkHttpClient, @ServerUrl url: String): Retrofit = Retrofit.Builder()
        .baseUrl(url.trimEnd('/') + "/")
        .client(client)
        .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json; charset=utf-8".toMediaType()))
        .build()

    @Provides @Singleton
    fun imageLoader(@ApplicationContext c: Context, client: OkHttpClient): ImageLoader = ImageLoader.Builder(c)
        .okHttpClient(client) // cùng client với API: có Bearer, tự làm mới token khi 401
        .components {
            if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
            add(VideoFrameDecoder.Factory()) // khung hình đầu của video chờ gửi (poster của video đã gửi do server tạo)
            add(SvgDecoder.Factory()) // sticker dựng sẵn
        }
        .build()

    @Provides @Singleton
    fun mediaUploader(remote: ZfRemote): MediaUploader = MediaUploader(remote)

    @Provides @Singleton fun api(r: Retrofit): ZfApi = r.create(ZfApi::class.java)

    @Provides @Singleton
    fun database(@ApplicationContext c: Context): ZfDatabase = Room.databaseBuilder(c, ZfDatabase::class.java, "zfamily.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()

    @Provides fun convDao(db: ZfDatabase): ConvDao = db.convs()
    @Provides fun msgDao(db: ZfDatabase): MsgDao = db.msgs()
    @Provides fun metaDao(db: ZfDatabase): ChatMetaDao = db.meta()
    @Provides fun outboxDao(db: ZfDatabase): OutboxDao = db.outbox()

    @Provides @Singleton
    fun dataStore(@ApplicationContext c: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { c.preferencesDataStoreFile("zf_prefs") }

    // Lõi Rust quyết định độ trễ thử lại; Kotlin chỉ cấp hạt giống ngẫu nhiên.
    @Provides fun backoff(): Backoff = Backoff { a -> backoffDelayMs(a.toUInt(), System.nanoTime().toULong()).toLong() }
    @Provides fun clock(): Clock = Clock { System.currentTimeMillis() }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingModule {
    @Binds abstract fun auth(i: AuthRepositoryImpl): AuthRepository
    @Binds abstract fun authLang(i: org.dzaycrazy.zfamily.next.data.repo.AuthLangRepositoryImpl): org.dzaycrazy.zfamily.next.domain.repo.AuthLangRepository
    @Binds abstract fun chat(i: ChatRepositoryImpl): ChatRepository
    @Binds abstract fun call(i: CallRepositoryImpl): CallRepository
    @Binds abstract fun profile(i: org.dzaycrazy.zfamily.next.data.repo.ProfileRepositoryImpl): org.dzaycrazy.zfamily.next.domain.repo.ProfileRepository
    @Binds abstract fun friends(i: org.dzaycrazy.zfamily.next.data.repo.FriendRepositoryImpl): org.dzaycrazy.zfamily.next.domain.repo.FriendRepository
    @Binds abstract fun devices(i: org.dzaycrazy.zfamily.next.data.repo.DeviceRepositoryImpl): org.dzaycrazy.zfamily.next.domain.repo.DeviceRepository
    @Binds abstract fun notifier(i: AndroidNotifier): Notifier
    @Binds abstract fun push(i: org.dzaycrazy.zfamily.next.data.push.FcmRegistry): org.dzaycrazy.zfamily.next.domain.repo.PushRegistry
    @Binds abstract fun files(i: FileDownloader): FileFetcher
    @Binds abstract fun drafts(i: DraftStore): DraftRepository
    @Binds abstract fun voice(i: VoiceRecorder): VoiceCapture
}

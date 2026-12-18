package org.dzaycrazy.zfamily.next.di

import javax.inject.Qualifier

@Qualifier @Retention(AnnotationRetention.RUNTIME) annotation class ApplicationScope
/** OkHttp cho SSE: readTimeout 40 giây (server gửi nhịp mỗi 15 giây). */
@Qualifier @Retention(AnnotationRetention.RUNTIME) annotation class StreamClient
@Qualifier @Retention(AnnotationRetention.RUNTIME) annotation class ServerUrl
/** OkHttp trần (không interceptor/authenticator) chỉ dùng để gọi /api/auth/refresh. */
@Qualifier @Retention(AnnotationRetention.RUNTIME) annotation class RefreshClient

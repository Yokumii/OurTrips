package cn.yokumi.ourtrips.core.di

import android.util.Log
import cn.yokumi.ourtrips.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object HttpClientModule {

    // 单次请求空闲超时 30 秒，整次请求最长 120 秒。
    @Provides
    @Singleton
    fun provideHttpClient(): HttpClient = HttpClient(Android) {
        install(HttpTimeout) {
            requestTimeoutMillis = 120_000
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 30_000
        }
        if (BuildConfig.DEBUG) {
            // debug日志，只记录方法、地址和状态码。
            install(Logging) {
                level = LogLevel.INFO
                logger = object : Logger {
                    override fun log(message: String) {
                        Log.d(HTTP_LOG_TAG, redactSensitiveQueryParams(message))
                    }
                }
            }
        }
    }

    internal fun redactSensitiveQueryParams(message: String): String =
        message.replace(ACCESS_TOKEN_QUERY_REGEX, "$1REDACTED")

    private val ACCESS_TOKEN_QUERY_REGEX = Regex("""([?&]access_token=)[^&\s#]+""", RegexOption.IGNORE_CASE)
    private const val HTTP_LOG_TAG = "OurTripsHttp"
}

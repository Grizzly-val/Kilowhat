package com.kilowhat.app.data.network

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Provides the two distinct Retrofit instances required by the spec:
 * - [simulatorApi]: short timeouts (connect 2s, read 3s) for 1 Hz polling against port 8001.
 * - [backendApi]: standard timeouts (connect 5s, read 10s) against port 8080.
 */
object NetworkModule {

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val contentType = "application/json".toMediaType()

    private val simulatorOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .build()

    private val backendOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    /** Rebuilt by [configure]; read these on each call instead of holding a reference. */
    @Volatile
    var simulatorApi: SimulatorApi = createSimulatorApi(ServerConfig.DEFAULT.simulatorUrl)
        private set

    @Volatile
    var backendApi: BackendApi = createBackendApi(ServerConfig.DEFAULT.backendUrl)
        private set

    /** Points both APIs at new addresses. URLs must be normalized by [ServerConfig]. */
    fun configure(config: ServerConfig) {
        simulatorApi = createSimulatorApi(config.simulatorUrl)
        backendApi = createBackendApi(config.backendUrl)
    }

    private fun createSimulatorApi(baseUrl: String): SimulatorApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(simulatorOkHttpClient)
        .addConverterFactory(json.asConverterFactory(contentType))
        .build()
        .create(SimulatorApi::class.java)

    private fun createBackendApi(baseUrl: String): BackendApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(backendOkHttpClient)
        .addConverterFactory(json.asConverterFactory(contentType))
        .build()
        .create(BackendApi::class.java)
}

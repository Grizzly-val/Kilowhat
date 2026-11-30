package com.spark.app.data.network

import com.spark.app.data.model.BleStreamReading
import com.spark.app.data.model.PairResponse
import com.spark.app.data.model.UnpairResponse
import retrofit2.http.GET
import retrofit2.http.POST

/**
 * Python hardware simulator HTTP contract (port 8001).
 */
interface SimulatorApi {

    @POST("pair")
    suspend fun pair(): PairResponse

    @POST("unpair")
    suspend fun unpair(): UnpairResponse

    @GET("ble-stream")
    suspend fun getBleStream(): BleStreamReading
}

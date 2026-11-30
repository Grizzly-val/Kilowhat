package com.spark.backend.controller

import com.spark.backend.dto.HealthResponse
import com.spark.backend.service.DatabaseService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class HealthController(private val database: DatabaseService) {

    @GetMapping("/api/health")
    fun health(): HealthResponse = database.health()
}

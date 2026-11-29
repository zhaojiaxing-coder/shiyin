package com.shiyin.server.web

import com.shiyin.server.service.SyncService
import jakarta.validation.Valid
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
class SyncController(private val sync: SyncService) {

    @PostMapping("/devices/register")
    fun registerDevice(
        @Valid @RequestBody request: DeviceRegisterRequest,
        @AuthenticationPrincipal principal: String,
    ): AcceptedResponse {
        sync.registerDevice(principal.requireUserId(), request.deviceId, request.platform)
        return AcceptedResponse("设备已登记")
    }

    @PostMapping("/sync/push")
    fun push(
        @Valid @RequestBody request: SyncPushRequest,
        @AuthenticationPrincipal principal: String,
    ): SyncPushResponse = sync.push(principal.requireUserId(), request.deviceId, request.changes)

    @GetMapping("/sync/pull")
    fun pull(
        @RequestParam(name = "deviceId", required = false) deviceId: String?,
        @RequestParam(name = "since", defaultValue = "0") since: Long,
        @RequestParam(name = "limit", defaultValue = "200") limit: Int,
        @AuthenticationPrincipal principal: String,
    ): SyncPullResponse = sync.pull(principal.requireUserId(), deviceId, since, limit)

    @GetMapping("/sync/status")
    fun status(@AuthenticationPrincipal principal: String): SyncStatusResponse =
        sync.status(principal.requireUserId())

    private fun String.requireUserId(): Long =
        toLongOrNull() ?: throw ApiException(
            org.springframework.http.HttpStatus.UNAUTHORIZED,
            "unauthorized",
            "登录状态无效",
        )
}

package com.aicane.app.data.repository

import com.aicane.app.data.local.TokenStorage
import com.aicane.app.data.remote.api.DeviceApi
import com.aicane.app.data.remote.dto.device.RegisterDeviceRequest
import com.aicane.app.domain.model.Device
import com.aicane.app.domain.model.DeviceStatus
import com.aicane.app.domain.repository.DeviceRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceRepositoryImpl @Inject constructor(
    private val deviceApi: DeviceApi,
    private val tokenStorage: TokenStorage,
) : DeviceRepository {

    override suspend fun registerDevice(deviceId: String): Result<Device> = runCatching {
        val response = deviceApi.registerDevice(RegisterDeviceRequest(deviceId))
        tokenStorage.deviceId = response.deviceId
        Device(response.deviceId, response.name)
    }

    /**
     * 서버 목록을 기준으로 로컬 등록 기기 ID(SOS 기록·기기 상태 조회에 사용)를 맞춘다.
     * 저장된 ID가 서버에 없으면(다른 폰에서 삭제·재설치 등) 첫 기기로 바꾸고, 기기가 없으면 비운다.
     */
    override suspend fun getDevices(): Result<List<Device>> = runCatching {
        val devices = deviceApi.getDevices().map { Device(it.deviceId, it.name) }
        if (devices.none { it.deviceId == tokenStorage.deviceId }) {
            tokenStorage.deviceId = devices.firstOrNull()?.deviceId
        }
        devices
    }

    override suspend fun deleteDevice(deviceId: String): Result<Unit> = runCatching {
        deviceApi.deleteDevice(deviceId)
        if (tokenStorage.deviceId == deviceId) tokenStorage.deviceId = null
    }

    override suspend fun getDeviceStatus(deviceId: String): Result<DeviceStatus> = runCatching {
        val response = deviceApi.getDeviceStatus(deviceId)
        DeviceStatus(response.deviceId, response.battery, connected = response.networkOk)
    }

    override fun getPairedDeviceId(): String? = tokenStorage.deviceId
}

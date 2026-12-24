package com.aicane.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CaneBle"
private const val STATUS_LINK_LOST = -1

/**
 * 지팡이 BLE GATT Client.
 *
 * 스레드 모델: 연결 상태와 GATT 핸들은 전용 단일 스레드([dispatcher])에서만 변경한다.
 * GATT 콜백(바인더 스레드)은 [scope]로 넘겨 직렬화하고, Write/Read 완료만 [CompletableDeferred]로 직접 전달한다.
 * Android GATT는 한 번에 한 작업만 가능하므로 Write/Read는 [opLock]로 직렬화한다.
 */
@SuppressLint("MissingPermission") // 모든 진입점에서 BlePermissions로 확인하고 SecurityException을 잡는다.
@Singleton
class CaneBleManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pinStore: CanePinStore,
) {
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "cane-ble") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private val adapter: BluetoothAdapter?
        get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    private val _state = MutableStateFlow<CaneConnectionState>(CaneConnectionState.Idle)
    val state: StateFlow<CaneConnectionState> = _state.asStateFlow()

    private val _scanResults = MutableStateFlow<List<ScannedCane>>(emptyList())
    val scanResults: StateFlow<List<ScannedCane>> = _scanResults.asStateFlow()

    /** 마지막 Read 결과. 연결이 끊기면 null. */
    private val _lastResponse = MutableStateFlow<CaneResponse?>(null)
    val lastResponse: StateFlow<CaneResponse?> = _lastResponse.asStateFlow()

    /** 마지막으로 받은 충격 값(Notify 또는 Read). 연결이 끊기면 null. */
    private val _impact = MutableStateFlow<CaneImpact?>(null)
    val impact: StateFlow<CaneImpact?> = _impact.asStateFlow()

    /** 이 기기가 BLE를 지원하는지. 미지원 기기에서도 앱(백엔드 길안내)은 동작해야 하므로 런타임에 확인한다. */
    val isBleSupported: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) && adapter != null

    val isBluetoothEnabled: Boolean get() = adapter?.isEnabled == true
    val isReady: Boolean get() = _state.value is CaneConnectionState.Ready

    /** 연결된 지팡이가 간판 OCR 결과를 제공하는지. */
    val supportsOcr: Boolean
        get() = gatt?.getService(CaneBleSpec.SERVICE_UUID)
            ?.getCharacteristic(CaneBleSpec.OCR_CHARACTERISTIC_UUID) != null

    // ---- 아래 필드는 dispatcher 스레드에서만 변경 ----
    /** GATT 콜백(바인더 스레드)에서 현재 연결의 콜백인지 비교하므로 @Volatile */
    @Volatile private var gatt: BluetoothGatt? = null
    private var characteristic: BluetoothGattCharacteristic? = null
    private var currentDevice: ScannedCane? = null
    private var userRequestedDisconnect = false
    private var reconnectJob: Job? = null
    private var reconnectAttempt: CompletableDeferred<Boolean>? = null
    private var connectTimeoutJob: Job? = null
    private var scanTimeoutJob: Job? = null
    private var isScanning = false
    /** 현재 GATT 연결에서 충격 Notify를 구독했는지. closeGatt()에서 초기화. */
    @Volatile private var impactNotifying = false
    /** 현재 GATT 연결에서 캐시 갱신 재탐색을 이미 했는지. 무한 재탐색 방지. closeGatt()에서 초기화. */
    private var gattCacheRefreshed = false

    // ---- GATT 작업 ----
    private val opLock = PriorityLock()
    @Volatile private var pendingWrite: CompletableDeferred<Int>? = null
    @Volatile private var expectedRead = CaneBleSpec.CHARACTERISTIC_UUID
    @Volatile private var pendingRead: CompletableDeferred<ReadOutcome>? = null
    @Volatile private var pendingDescriptorWrite: CompletableDeferred<Int>? = null

    private class ReadOutcome(val status: Int, val value: ByteArray?)

    // =========================================================================
    // 스캔
    // =========================================================================

    fun startScan() {
        scope.launch {
            if (!BlePermissions.hasAll(context)) return@launch
            val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return@launch
            if (isScanning) stopScanInternal()

            _scanResults.value = emptyList()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            // 임베디드가 광고에 Service UUID를 넣는지 미확인 → 하드웨어 필터 없이 스캔하고 소프트웨어로 거른다.
            val started = runCatching { scanner.startScan(null, settings, scanCallback) }
                .onFailure { Log.w(TAG, "스캔 시작 실패", it) }
                .isSuccess
            if (!started) return@launch

            isScanning = true
            if (_state.value.isIdleLike()) _state.value = CaneConnectionState.Scanning
            scanTimeoutJob = scope.launch {
                delay(CaneBleSpec.SCAN_TIMEOUT_MS)
                stopScanInternal()
            }
        }
    }

    fun stopScan() {
        scope.launch { stopScanInternal() }
    }

    private fun stopScanInternal() {
        if (!isScanning) return
        isScanning = false
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        if (_state.value is CaneConnectionState.Scanning) _state.value = CaneConnectionState.Idle
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            scope.launch { onScanResultInternal(result) }
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            scope.launch { results.forEach { onScanResultInternal(it) } }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "스캔 실패: $errorCode")
            scope.launch { stopScanInternal() }
        }
    }

    private fun onScanResultInternal(result: ScanResult) {
        if (!isScanning) return
        val name = result.scanRecord?.deviceName
            ?: runCatching { result.device.name }.getOrNull()
        val advertisesService = result.scanRecord?.serviceUuids
            ?.contains(ParcelUuid(CaneBleSpec.SERVICE_UUID)) == true
        if (name != CaneBleSpec.DEVICE_NAME && !advertisesService) return

        val found = ScannedCane(
            name = name ?: CaneBleSpec.DEVICE_NAME,
            address = result.device.address,
            rssi = result.rssi,
        )
        val others = _scanResults.value.filterNot { it.address == found.address }
        _scanResults.value = (others + found).sortedByDescending { it.rssi }
    }

    // =========================================================================
    // 연결 · 해제
    // =========================================================================

    fun connect(device: ScannedCane) {
        scope.launch {
            stopScanInternal()
            cancelReconnect()
            userRequestedDisconnect = false
            currentDevice = device
            _lastResponse.value = null
            _state.value = CaneConnectionState.Connecting(device)
            if (!openGatt(device)) {
                _state.value = CaneConnectionState.Failed(FailReason.CONNECT_FAILED, device)
                return@launch
            }
            // 최초 연결 + 서비스 탐색에도 시간 제한을 둔다 (일부 기기에서 탐색 콜백이 오지 않는 경우).
            connectTimeoutJob = scope.launch {
                delay(CaneBleSpec.CONNECT_TIMEOUT_MS)
                if (_state.value == CaneConnectionState.Connecting(device)) {
                    Log.w(TAG, "최초 연결 시간 초과")
                    closeGatt()
                    _state.value = CaneConnectionState.Failed(FailReason.CONNECT_FAILED, device)
                }
            }
        }
    }

    /** 사용자 요청 해제. 재연결하지 않는다. */
    fun disconnect() {
        scope.launch {
            userRequestedDisconnect = true
            pinStore.clearCanePin()
            cancelReconnect()
            stopScanInternal()
            closeGatt()
            currentDevice = null
            _lastResponse.value = null
            _state.value = CaneConnectionState.Idle
        }
    }

    /** 명령 응답이 LOCKED이면 호출. 인증 만료로 전환한다. */
    fun onAuthExpired() {
        scope.launch {
            val ready = _state.value as? CaneConnectionState.Ready ?: return@launch
            // 같은 연결에서 재인증해도 이전 LOCKED가 다시 처리되지 않도록 비운다. Notify 구독(CCCD)은 연결 동안 유지된다.
            _impact.value = null
            _state.value = CaneConnectionState.AwaitingAuth(ready.device, AuthReason.EXPIRED)
            authenticateWithStoredPin(ready.device)
        }
    }

    private fun openGatt(device: ScannedCane): Boolean {
        closeGatt()
        if (!BlePermissions.hasAll(context)) return false
        val a = adapter?.takeIf { it.isEnabled } ?: return false
        val remote = runCatching { a.getRemoteDevice(device.address) }.getOrNull() ?: return false
        gatt = runCatching {
            remote.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        }.onFailure { Log.w(TAG, "connectGatt 실패", it) }.getOrNull()
        return gatt != null
    }

    /** 숨김 API BluetoothGatt.refresh()로 이 기기의 GATT 캐시를 비운다. 실패하면 false. */
    private fun refreshGattCache(g: BluetoothGatt): Boolean = runCatching {
        g.javaClass.getMethod("refresh").invoke(g) as Boolean
    }.onFailure { Log.w(TAG, "GATT 캐시 갱신 실패", it) }.getOrDefault(false)

    private fun closeGatt() {
        gattCacheRefreshed = false
        gatt?.let { g ->
            runCatching { g.disconnect() }
            runCatching { g.close() }
        }
        gatt = null
        characteristic = null
        impactNotifying = false
        _impact.value = null
        failPendingOps()
    }

    private fun failPendingOps() {
        pendingWrite?.complete(STATUS_LINK_LOST)
        pendingRead?.complete(ReadOutcome(STATUS_LINK_LOST, null))
        pendingDescriptorWrite?.complete(STATUS_LINK_LOST)
    }

    private fun cancelReconnect() {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempt?.complete(false)
        reconnectAttempt = null
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            scope.launch { onConnectionStateChangeInternal(g, status, newState) }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            scope.launch { onServicesDiscoveredInternal(g, status) }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            if (g === gatt && ch.uuid == CaneBleSpec.CHARACTERISTIC_UUID) pendingWrite?.complete(status)
        }

        // API 33+
        override fun onCharacteristicRead(
            g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int,
        ) {
            if (g === gatt && ch.uuid == expectedRead) pendingRead?.complete(ReadOutcome(status, value))
        }

        // API 32 이하
        @Deprecated("API 33부터 value 파라미터 버전 사용")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            @Suppress("DEPRECATION")
            if (g === gatt && ch.uuid == expectedRead) pendingRead?.complete(ReadOutcome(status, ch.value))
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (g === gatt && descriptor.uuid == CaneBleSpec.CCCD_UUID) pendingDescriptorWrite?.complete(status)
        }

        // API 33+
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            onImpactChanged(g, ch.uuid, value)
        }

        // API 32 이하
        @Deprecated("API 33부터 value 파라미터 버전 사용")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            @Suppress("DEPRECATION")
            onImpactChanged(g, ch.uuid, ch.value)
        }
    }

    private fun onImpactChanged(g: BluetoothGatt, uuid: UUID, value: ByteArray?) {
        if (g !== gatt || uuid != CaneBleSpec.IMPACT_CHARACTERISTIC_UUID || value == null) return
        _impact.value = CaneImpact.parse(value.toString(Charsets.UTF_8))
    }

    private fun onConnectionStateChangeInternal(g: BluetoothGatt, status: Int, newState: Int) {
        if (g !== gatt) {
            // 이미 닫은 이전 연결의 늦은 콜백
            runCatching { g.close() }
            return
        }
        Log.d(TAG, "connection state=$newState status=$status")
        if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
            val started = runCatching { g.discoverServices() }.getOrDefault(false)
            if (!started) onLinkLost()
        } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
            onLinkLost()
        }
    }

    private fun onServicesDiscoveredInternal(g: BluetoothGatt, status: Int) {
        if (g !== gatt) return
        val device = currentDevice ?: return
        val service = if (status == BluetoothGatt.GATT_SUCCESS) g.getService(CaneBleSpec.SERVICE_UUID) else null
        val ch = service?.getCharacteristic(CaneBleSpec.CHARACTERISTIC_UUID)
        val missingImpact = service?.getCharacteristic(CaneBleSpec.IMPACT_CHARACTERISTIC_UUID) == null
        val missingOcr = service?.getCharacteristic(CaneBleSpec.OCR_CHARACTERISTIC_UUID) == null
        if (ch != null && (missingImpact || missingOcr)) {
            // 안드로이드는 이전에 연결한 기기의 GATT 목록을 캐시한다. 임베디드에 나중에 추가된 충격 · OCR Characteristic이
            // 캐시 때문에 보이지 않으면 Notify 구독도 Read 폴링도 시작되지 않는다 → 연결당 한 번 캐시를 비우고 다시 탐색한다.
            // 연결 시간 제한(connectTimeoutJob)은 재탐색이 끝날 때까지 유지한다.
            if (!gattCacheRefreshed) {
                gattCacheRefreshed = true
                if (refreshGattCache(g) && runCatching { g.discoverServices() }.getOrDefault(false)) {
                    Log.i(TAG, "충격 · OCR Characteristic 없음 → GATT 캐시 갱신 후 재탐색")
                    return
                }
            }
            if (missingImpact) Log.w(TAG, "충격 Characteristic 없음 (캐시 갱신 후에도) → SOS 수신 불가")
        }
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        if (ch == null) {
            Log.w(TAG, "서비스/Characteristic 없음 (status=$status)")
            userRequestedDisconnect = true
            cancelReconnect()
            closeGatt()
            _state.value = CaneConnectionState.Failed(FailReason.SERVICE_NOT_FOUND, device)
            return
        }
        characteristic = ch
        val attempt = reconnectAttempt
        // 끊긴 뒤에는 지팡이 인증이 만료되므로 항상 인증부터 다시 받는다.
        val reason = if (attempt != null) AuthReason.RECONNECTED else AuthReason.FIRST
        _state.value = CaneConnectionState.AwaitingAuth(device, reason)
        attempt?.complete(true)
        authenticateWithStoredPin(device)
    }

    /** 저장한 PIN이 있으면 사용자 입력 없이 인증한다. 화면이 잠긴 채 재연결돼도 SOS를 다시 받기 위함. */
    private fun authenticateWithStoredPin(device: ScannedCane) {
        val pin = pinStore.loadCanePin(device.address) ?: return
        scope.launch {
            // 일시적인 전송 오류만 다시 시도한다. 틀린 번호 · 연결 끊김이면 멈춘다.
            repeat(CaneBleSpec.AUTO_AUTH_ATTEMPTS) {
                if (authenticate(pin) != AuthResult.ERROR) return@launch
                delay(CaneBleSpec.AUTO_AUTH_RETRY_MS)
            }
        }
    }

    /**
     * 연결 끊김 처리. 다음 상태를 **먼저** 동기적으로 정한 뒤 GATT를 닫는다.
     * closeGatt()가 대기 중인 Write/Read를 실패시키면 [authenticate]가 재개되는데,
     * 그때 이미 끊김 상태여야 "연결 끊김"으로 판단할 수 있다.
     */
    private fun onLinkLost() {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        val wasConnecting = _state.value is CaneConnectionState.Connecting
        val device = currentDevice
        val attempt = reconnectAttempt
        when {
            userRequestedDisconnect || device == null ->
                _state.value = CaneConnectionState.Idle
            attempt != null ->
                Unit // 재연결 루프가 다음 시도를 진행 (상태는 이미 Reconnecting)
            wasConnecting ->
                _state.value = CaneConnectionState.Failed(FailReason.CONNECT_FAILED, device)
            else ->
                _state.value = CaneConnectionState.Reconnecting(device, 1)
        }
        _lastResponse.value = null
        closeGatt()
        attempt?.complete(false)
        if (attempt == null && !userRequestedDisconnect && device != null && !wasConnecting) startReconnect(device)
    }

    private fun startReconnect(device: ScannedCane) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            for ((index, backoff) in CaneBleSpec.RECONNECT_BACKOFF_MS.withIndex()) {
                _state.value = CaneConnectionState.Reconnecting(device, index + 1)
                delay(backoff)
                val attempt = CompletableDeferred<Boolean>()
                reconnectAttempt = attempt
                val connected = openGatt(device) &&
                    withTimeoutOrNull(CaneBleSpec.CONNECT_TIMEOUT_MS) { attempt.await() } == true
                reconnectAttempt = null
                if (connected) return@launch // onServicesDiscovered가 AwaitingAuth(RECONNECTED)로 전환했다.
                closeGatt()
            }
            _state.value = CaneConnectionState.Failed(FailReason.RECONNECT_GAVE_UP, device)
        }
    }

    // =========================================================================
    // 인증 · 명령
    // =========================================================================

    suspend fun authenticate(code: String): AuthResult = withContext(dispatcher) {
        if (!CaneBleSpec.isValidAuthCode(code)) return@withContext AuthResult.WRONG_CODE
        val awaiting = _state.value as? CaneConnectionState.AwaitingAuth
            ?: return@withContext AuthResult.NOT_CONNECTED
        _state.value = CaneConnectionState.Authenticating(awaiting.device)

        if (write(code) !is WriteResult.Success) {
            if (_state.value !is CaneConnectionState.Authenticating) return@withContext AuthResult.NOT_CONNECTED
            _state.value = awaiting
            return@withContext AuthResult.ERROR
        }
        delay(CaneBleSpec.AUTH_READ_DELAY_MS)
        val response = readResponse()

        // 인증 도중 연결이 끊겼으면 재연결 상태를 덮어쓰지 않는다.
        if (_state.value !is CaneConnectionState.Authenticating) return@withContext AuthResult.NOT_CONNECTED
        when (response) {
            CaneResponse.Ready -> {
                pinStore.saveCanePin(awaiting.device.address, code)
                _state.value = CaneConnectionState.Ready(awaiting.device)
                AuthResult.SUCCESS
            }
            CaneResponse.Locked -> {
                pinStore.clearCanePin()
                _state.value = CaneConnectionState.AwaitingAuth(awaiting.device, AuthReason.WRONG_CODE)
                AuthResult.WRONG_CODE
            }
            else -> {
                _state.value = awaiting
                AuthResult.ERROR
            }
        }
    }

    /** BLE 쓰기 성공 여부만 반환한다. 지팡이 처리 결과는 [readResponse]로 확인한다. */
    suspend fun writeCommand(command: CaneCommand): WriteResult = write(command.wire)

    /** 방향 명령이 아닌 제어 문자열(OCR · HIT). */
    suspend fun writeControl(text: String): WriteResult = write(text)

    /** 간판 OCR 결과 원문. 다른 GATT 작업이 기다리면 뒤로 미룬다. 실패하면 null. */
    suspend fun readOcr(): String? {
        if (!isReady) return null
        return readText(CaneBleSpec.OCR_CHARACTERISTIC_UUID, background = true)
    }

    private suspend fun write(text: String): WriteResult = withContext(dispatcher) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > CaneBleSpec.MAX_PAYLOAD_BYTES) return@withContext WriteResult.Failure(null)
        opLock.withLock {
            val g = gatt
            val ch = characteristic
            if (g == null || ch == null) return@withLock WriteResult.Failure(null)

            val deferred = CompletableDeferred<Int>()
            pendingWrite = deferred
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(ch, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                        BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    @Suppress("DEPRECATION")
                    ch.value = bytes
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(ch)
                }
            }.getOrDefault(false)
            val status = if (started) withTimeoutOrNull(CaneBleSpec.GATT_OP_TIMEOUT_MS) { deferred.await() } else null
            pendingWrite = null
            if (started && status == null) onOpTimeout(g)
            if (status == BluetoothGatt.GATT_SUCCESS) WriteResult.Success else WriteResult.Failure(status)
        }
    }

    /** Characteristic을 Read해 임베디드의 마지막 처리 상태를 반환한다. 실패 시 null. */
    suspend fun readResponse(): CaneResponse? =
        readText(CaneBleSpec.CHARACTERISTIC_UUID)?.let { text ->
            CaneResponse.parse(text).also { _lastResponse.value = it }
        }

    /** 충격 Characteristic을 한 번 Read한다(초기값 · Notify 미지원 시 폴링). 결과는 [impact]에도 반영. 실패 시 null. */
    suspend fun readImpact(): CaneImpact? {
        if (!isReady) return null
        return readText(CaneBleSpec.IMPACT_CHARACTERISTIC_UUID)
            ?.let(CaneImpact::parse)
            ?.also { _impact.value = it }
    }

    /**
     * 충격 Characteristic의 Notify(또는 Indicate)를 구독한다. 이미 구독 중이면 true.
     * Characteristic이 없거나 Notify/Indicate를 지원하지 않거나 CCCD 쓰기에 실패하면 false → 호출자는 Read 폴링으로 대체한다.
     */
    suspend fun enableImpactNotify(): Boolean = withContext(dispatcher) {
        if (!isReady) return@withContext false
        opLock.withLock {
            if (impactNotifying) return@withLock true
            val g = gatt ?: return@withLock false
            val ch = g.getService(CaneBleSpec.SERVICE_UUID)
                ?.getCharacteristic(CaneBleSpec.IMPACT_CHARACTERISTIC_UUID)
                ?: run {
                    Log.w(TAG, "충격 Notify 불가: Characteristic 없음 ${CaneBleSpec.IMPACT_CHARACTERISTIC_UUID}")
                    return@withLock false
                }
            val cccd = ch.getDescriptor(CaneBleSpec.CCCD_UUID) ?: run {
                Log.w(TAG, "충격 Notify 불가: CCCD 없음 (properties=${ch.properties})")
                return@withLock false
            }
            val value = when {
                ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 ->
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                ch.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0 ->
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                else -> {
                    Log.w(TAG, "충격 Notify 불가: NOTIFY/INDICATE 미지원 (properties=${ch.properties})")
                    return@withLock false
                }
            }
            if (!runCatching { g.setCharacteristicNotification(ch, true) }.getOrDefault(false)) {
                Log.w(TAG, "충격 Notify 불가: setCharacteristicNotification 실패")
                return@withLock false
            }

            val deferred = CompletableDeferred<Int>()
            pendingDescriptorWrite = deferred
            try {
                val started = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = value
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(cccd)
                    }
                }.getOrDefault(false)
                if (!started) {
                    Log.w(TAG, "충격 Notify 불가: CCCD 쓰기 시작 실패")
                    return@withLock false
                }
                val status = withContext(NonCancellable) {
                    withTimeoutOrNull(CaneBleSpec.GATT_OP_TIMEOUT_MS) { deferred.await() }
                }
                if (status == null) onOpTimeout(g)
                Log.i(TAG, "충격 CCCD 쓰기 결과 status=$status")
                (status == BluetoothGatt.GATT_SUCCESS && g === gatt).also { impactNotifying = it }
            } finally {
                pendingDescriptorWrite = null
            }
        }
    }

    private suspend fun readText(id: UUID, background: Boolean = false): String? = withContext(dispatcher) {
        opLock.withLock(background) {
            val g = gatt ?: return@withLock null
            val ch = g.getService(CaneBleSpec.SERVICE_UUID)?.getCharacteristic(id)
                ?: return@withLock null
            val deferred = CompletableDeferred<ReadOutcome>()
            expectedRead = id
            pendingRead = deferred
            try {
                if (!runCatching { g.readCharacteristic(ch) }.getOrDefault(false)) return@withLock null
                val outcome = withContext(NonCancellable) {
                    withTimeoutOrNull(CaneBleSpec.GATT_OP_TIMEOUT_MS) { deferred.await() }
                }
                if (outcome == null) onOpTimeout(g)
                if (outcome?.status != BluetoothGatt.GATT_SUCCESS) return@withLock null
                outcome.value?.toString(Charsets.UTF_8)
            } finally {
                pendingRead = null
            }
        }
    }

    /**
     * Write/Read 응답이 시간 안에 오지 않으면 GATT가 멈춘 것으로 보고 연결을 끊고 재연결한다.
     * 늦게 도착한 콜백이 다음 작업의 결과로 잘못 처리되거나, 바쁜 스택 때문에 다음 작업이 실패하는 것을 막는다.
     * (dispatcher 스레드에서 호출된다)
     */
    private fun onOpTimeout(g: BluetoothGatt) {
        if (g !== gatt) return
        Log.w(TAG, "GATT 작업 시간 초과 → 재연결")
        onLinkLost()
    }

    private fun CaneConnectionState.isIdleLike(): Boolean =
        this is CaneConnectionState.Idle ||
            this is CaneConnectionState.Scanning ||
            this is CaneConnectionState.Failed
}

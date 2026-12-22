package com.example.uwbtest.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.uwb.RangingParameters
import androidx.core.uwb.UwbClientSessionScope
import androidx.core.uwb.UwbComplexChannel
import androidx.core.uwb.UwbControleeSessionScope
import androidx.core.uwb.UwbControllerSessionScope
import androidx.core.uwb.UwbDevice
import com.example.uwbtest.data.uwb.RangingResultMapper
import com.example.uwbtest.data.uwb.UwbManagerWrapper
import com.example.uwbtest.domain.model.FailureReason
import com.example.uwbtest.domain.model.OobParams
import com.example.uwbtest.domain.model.RangingState
import com.example.uwbtest.domain.model.UnavailableReason
import com.example.uwbtest.domain.model.UwbCapability
import com.example.uwbtest.domain.model.UwbDeviceInfo
import com.example.uwbtest.domain.model.UwbRangingCapabilities
import com.example.uwbtest.domain.model.UwbRole
import com.example.uwbtest.domain.repository.UwbRepository
import com.example.uwbtest.util.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "UwbRepository"

/**
 * UwbRepository 的實作，位於 data 層。
 *
 * ── Scope 快取策略 ────────────────────────────────────────────────
 * UwbScope（controller 或 controlee）每次建立都會產生新的 localAddress。
 * OobExchangeScreen 顯示的地址和 startRanging 使用的 scope「必須是同一個」，
 * 否則對端使用舊地址但 ranging 用新地址，session 永遠無法建立。
 *
 * 因此：
 *   1. getLocalDeviceInfo() 建立並快取 scope
 *   2. startRanging() 重用該 scope
 *   3. startRanging() 取用時即清除快取（scope 僅能使用一次），下次需重新取得地址
 * ──────────────────────────────────────────────────────────────────
 */
@Singleton
class UwbRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val wrapper: UwbManagerWrapper,
    private val mapper: RangingResultMapper,
) : UwbRepository {

    // 快取的 scope（兩者互斥，同時只有一個非 null）
    private var controllerScope: UwbControllerSessionScope? = null
    private var controleeScope: UwbControleeSessionScope? = null

    // ─────────────────────────────────────────────────────────────
    // checkCapability
    // ─────────────────────────────────────────────────────────────

    override suspend fun checkCapability(): UwbCapability {
        val hardwarePresent = context.packageManager
            .hasSystemFeature(PackageManager.FEATURE_UWB)

        // Android 13 (API 33) 及以下版本存在 UWB 地址 byte-order 問題。
        // 這是 OS 層問題，與裝置型號或韌體地區版本（BRI/CHC）無關。
        val isAndroid13OrLower = Build.VERSION.SDK_INT <= Build.VERSION_CODES.TIRAMISU

        if (!hardwarePresent) {
            return UwbCapability(
                hardwarePresent = false,
                isAvailable = false,
                unavailableReason = UnavailableReason.NoHardware,
                isAndroid13OrLower = isAndroid13OrLower,
            )
        }

        // ── 軟體層檢查 ───────────────────────────────────────────
        val isAvailable: Boolean
        val reason: UnavailableReason?

        try {
            isAvailable = wrapper.isAvailable()
            reason = if (!isAvailable) UnavailableReason.SoftwareUnavailable else null
        } catch (e: UnsupportedOperationException) {
            AppLogger.w(TAG, "checkCapability: UnsupportedOperationException", e)
            return UwbCapability(
                hardwarePresent = true,
                isAvailable = false,
                unavailableReason = UnavailableReason.DisabledBySystem(e.message),
                isAndroid13OrLower = isAndroid13OrLower,
            )
        } catch (e: SecurityException) {
            AppLogger.e(TAG, "checkCapability: SecurityException — UWB_RANGING permission not granted", e)
            return UwbCapability(
                hardwarePresent = true,
                isAvailable = false,
                unavailableReason = UnavailableReason.PermissionNotGranted,
                isAndroid13OrLower = isAndroid13OrLower,
            )
        } catch (e: Exception) {
            AppLogger.e(TAG, "checkCapability: Unexpected exception", e)
            return UwbCapability(
                hardwarePresent = true,
                isAvailable = false,
                unavailableReason = UnavailableReason.Unexpected(e.message),
                isAndroid13OrLower = isAndroid13OrLower,
            )
        }

        val rangingCapabilities: UwbRangingCapabilities? = if (isAvailable) {
            try {
                val raw = wrapper.getRangingCapabilities()
                UwbRangingCapabilities(
                    isDistanceSupported                   = raw.isDistanceSupported,
                    isAzimuthalAngleSupported             = raw.isAzimuthalAngleSupported,
                    isElevationAngleSupported             = raw.isElevationAngleSupported,
                    minRangingInterval                    = raw.minRangingInterval,
                    supportedChannels                     = raw.supportedChannels,
                    supportedNtfConfigs                   = raw.supportedNtfConfigs,
                    supportedConfigIds                    = raw.supportedConfigIds,
                    supportedSlotDurations                = raw.supportedSlotDurations,
                    supportedRangingUpdateRates           = raw.supportedRangingUpdateRates,
                    isRangingIntervalReconfigureSupported = raw.isRangingIntervalReconfigureSupported,
                    isBackgroundRangingSupported          = raw.isBackgroundRangingSupported,
                )
            } catch (e: Exception) {
                AppLogger.w(TAG, "checkCapability: getRangingCapabilities failed, skipping", e)
                null
            }
        } else null

        return UwbCapability(
            hardwarePresent = true,
            isAvailable = isAvailable,
            unavailableReason = reason,
            isAndroid13OrLower = isAndroid13OrLower,
            rangingCapabilities = rangingCapabilities,
        )
    }

    // ─────────────────────────────────────────────────────────────
    // getLocalDeviceInfo — 建立並快取 scope
    // ─────────────────────────────────────────────────────────────

    override suspend fun getLocalDeviceInfo(isController: Boolean): Result<UwbDeviceInfo> =
        runCatching {
            // 清除舊快取，確保每次 OOB 流程使用新 scope
            controllerScope = null
            controleeScope = null

            if (isController) {
                val scope = wrapper.createControllerScope()
                controllerScope = scope
                AppLogger.d(TAG, "Controller scope created. address=${scope.localAddress.address.toHex()}, " +
                    "channel=${scope.uwbComplexChannel.channel}, preamble=${scope.uwbComplexChannel.preambleIndex}")
                UwbDeviceInfo(
                    localAddress = scope.localAddress.address,
                    role = UwbRole.Controller,
                    channelNumber = scope.uwbComplexChannel.channel,
                    preambleIndex = scope.uwbComplexChannel.preambleIndex,
                )
            } else {
                val scope = wrapper.createControleeScope()
                controleeScope = scope
                AppLogger.d(TAG, "Controlee scope created. address=${scope.localAddress.address.toHex()}")
                UwbDeviceInfo(
                    localAddress = scope.localAddress.address,
                    role = UwbRole.Controlee,
                )
            }
        }.onFailure { if (it is CancellationException) throw it }

    // ─────────────────────────────────────────────────────────────
    // startRanging — 重用快取 scope，建立 Flow<RangingState>
    // ─────────────────────────────────────────────────────────────

    override fun startRanging(oobParams: OobParams): Flow<RangingState> = flow {
        // ── 參數準備 ─────────────────────────────────────────────

        // 決定 peer address（可選 reverse bytes，用於 Android 13 byte-order debug）
        val rawPeerAddress = if (oobParams.reverseBytes) {
            oobParams.peerAddress.reversedArray()
        } else {
            oobParams.peerAddress
        }

        // 解析 Session Key（16 hex chars → 8 bytes）
        val sessionKey = oobParams.sessionKeyHex
            .chunked(2)
            .map { it.toInt(16).toByte() }
            .toByteArray()

        // 1.0.0：createForAddress 直接接受 ByteArray，不再包裝成 UwbAddress
        val peerDevice = UwbDevice.createForAddress(rawPeerAddress)
        val complexChannel = UwbComplexChannel(oobParams.channelNumber, oobParams.preambleIndex)

        // 1.0.0：RangingParameters 新增必填欄位 subSessionId + subSessionKeyInfo
        // 單一 session 不使用 sub-session，填 0 / null 即可
        val params = RangingParameters(
            uwbConfigType = RangingParameters.CONFIG_UNICAST_DS_TWR,
            sessionId = 0,           // 0 = auto-generate
            subSessionId = 0,        // 新增（1.0.0-alpha06+）；不使用 sub-session 填 0
            sessionKeyInfo = sessionKey,
            subSessionKeyInfo = null, // 新增（1.0.0-alpha06+）；不使用 sub-session 填 null
            complexChannel = complexChannel,
            peerDevices = listOf(peerDevice),
            updateRateType = RangingParameters.RANGING_UPDATE_RATE_AUTOMATIC,
        )

        AppLogger.d(TAG, "startRanging: peer=${rawPeerAddress.toHex()}, channel=${oobParams.channelNumber}, " +
            "preamble=${oobParams.preambleIndex}")

        // 重用快取的 scope；若無快取則拋出例外
        val scope: UwbClientSessionScope? = controllerScope ?: controleeScope
        if (scope == null) {
            AppLogger.e(TAG, "UWB session expired — please return to OOB exchange to start a new session.")
            emit(RangingState.Failure(FailureReason.SessionExpired))
            return@flow
        }

        // UwbClientSessionScope is single-use. Consume the cache now so the next
        // startRanging() call fails fast with "session expired" rather than the opaque
        // "Ranging has already started" from the UWB library. Clearing it when this flow
        // ends instead could wipe a newer scope created while this one was being cancelled.
        controllerScope = null
        controleeScope = null

        // 1.0.0：prepareSession() 是 suspend fun，直接回傳 Flow<RangingResult>
        // （舊版 alpha 的 .execute() 已移除）
        val rangingFlow = scope.prepareSession(params)
        emitAll(
            rangingFlow.map { result ->
                // Per-result logs stay out of AppLogger so they do not flush its buffer.
                Log.v(TAG, "RangingResult: ${result::class.simpleName}")
                mapper.map(result)
            }
        )
    }.catch { e ->
        AppLogger.e(TAG, "Ranging flow error", e)
        emit(RangingState.Failure(FailureReason.RangingError(e.message)))
    }

    // ─────────────────────────────────────────────────────────────
    // Helper
    // ─────────────────────────────────────────────────────────────

    private fun ByteArray.toHex(): String = joinToString(":") { "%02X".format(it) }
}

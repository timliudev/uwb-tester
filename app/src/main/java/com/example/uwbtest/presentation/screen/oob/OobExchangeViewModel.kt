package com.example.uwbtest.presentation.screen.oob

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.uwbtest.R
import com.example.uwbtest.domain.model.OobParams
import com.example.uwbtest.domain.model.UwbDeviceInfo
import com.example.uwbtest.domain.usecase.GetLocalAddressUseCase
import com.example.uwbtest.presentation.util.QrCodeUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.SecureRandom
import javax.inject.Inject

/** 待 UI 層解析的字串：資源 id 加上格式參數（讓 ViewModel 不需要 Context） */
data class UiMessage(
    @param:StringRes val resId: Int,
    val args: List<Any> = emptyList(),
)

/** QR 掃描失敗的原因；使用者主動取消不算失敗 */
enum class ScanError(@param:StringRes val messageRes: Int) {
    InvalidContent(R.string.oob_qr_invalid),
    ScannerFailed(R.string.oob_qr_scanner_failed),
    PermissionMissing(R.string.oob_qr_permission_missing),
}

// android.ranging.uwb.UwbComplexChannel 的 UWB_CHANNEL_* / UWB_PREAMBLE_CODE_INDEX_* 常數
// （androidx.core.uwb 1.0.0 本身未定義）
private val SUPPORTED_CHANNELS = listOf(5, 6, 8, 9, 10, 12, 13, 14)
private val SUPPORTED_PREAMBLE_INDICES = (9..12) + (25..32)

/**
 * OobExchangeScreen 的 ViewModel。
 *
 * 職責：
 *  1. 從 SavedStateHandle 讀取導航參數 isController
 *  2. 取得本機地址（並快取 UwbScope）
 *  3. 接收使用者輸入的對端參數
 *  4. 驗證輸入後組裝 OobParams，供 RangingViewModel 使用
 */
@HiltViewModel
class OobExchangeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getLocalAddress: GetLocalAddressUseCase,
) : ViewModel() {

    val isController: Boolean = checkNotNull(savedStateHandle["isController"])

    // ── UI State ───────────────────────────────────────────────
    data class UiState(
        val isLoadingAddress: Boolean = true,
        val localDeviceInfo: UwbDeviceInfo? = null,
        val addressError: UiMessage? = null,

        // 使用者輸入
        val peerAddressHex: String = "",
        val channelNumber: String = "9",      // Controller 預設值
        val preambleIndex: String = "10",     // Controller 預設值
        val sessionKeyHex: String = "",       // Controller 側 init 時隨機生成；Controlee 側由 QR 掃描填入
        val reverseBytes: Boolean = false,

        // 驗證結果
        val peerAddressError: UiMessage? = null,
        val sessionKeyError: UiMessage? = null,
        val scanError: ScanError? = null,
    ) {
        // Library 回報給 Controller 的值一律接受，即使不在清單內
        val channelError: UiMessage?
            get() = parameterError(
                channelNumber, SUPPORTED_CHANNELS, localDeviceInfo?.channelNumber,
                R.string.oob_error_channel,
            )
        val preambleError: UiMessage?
            get() = parameterError(
                preambleIndex, SUPPORTED_PREAMBLE_INDICES, localDeviceInfo?.preambleIndex,
                R.string.oob_error_preamble,
            )

        val canProceed: Boolean
            get() = localDeviceInfo != null &&
                peerAddressHex.isValidHexAddress() &&
                sessionKeyHex.isValidSessionKey() &&
                channelNumber.isNotEmpty() &&
                preambleIndex.isNotEmpty() &&
                channelError == null &&
                preambleError == null &&
                peerAddressError == null &&
                sessionKeyError == null
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        if (isController) {
            _uiState.update { it.copy(sessionKeyHex = generateRandomSessionKey()) }
        }
        loadLocalAddress()
    }

    // ── Public Actions ─────────────────────────────────────────

    fun onPeerAddressChanged(value: String) {
        val cleaned = value.uppercase().filter { it.isHexChar() || it == ':' }
        _uiState.update {
            it.copy(
                peerAddressHex = cleaned,
                peerAddressError = if (cleaned.isEmpty() || cleaned.isValidHexAddress()) null
                    else UiMessage(R.string.oob_error_peer_address),
            )
        }
    }

    fun onChannelChanged(value: String) {
        _uiState.update { it.copy(channelNumber = value.filter(Char::isDigit)) }
    }

    fun onPreambleChanged(value: String) {
        _uiState.update { it.copy(preambleIndex = value.filter(Char::isDigit)) }
    }

    fun onSessionKeyChanged(value: String) {
        val cleaned = value.uppercase().filter(Char::isHexChar)
        _uiState.update {
            it.copy(
                sessionKeyHex = cleaned,
                sessionKeyError = when {
                    cleaned.isEmpty() -> null
                    cleaned.length != 16 -> UiMessage(R.string.oob_error_session_key)
                    else -> null
                },
            )
        }
    }

    fun onReverseBytesChanged(value: Boolean) {
        _uiState.update { it.copy(reverseBytes = value) }
    }

    fun onScanStarted() {
        _uiState.update { it.copy(scanError = null) }
    }

    fun onScanFailed(error: ScanError) {
        _uiState.update { it.copy(scanError = error) }
    }

    fun onQrScanned(raw: String) {
        val map = QrCodeUtils.parseQrContent(raw)
        val address = map?.get("addr")
        if (address == null || address.none { it.isHexChar() }) {
            onScanFailed(ScanError.InvalidContent)
            return
        }
        onScanStarted()
        onPeerAddressChanged(address)
        // Controller 的 channel/preamble 由自己的 session scope 決定，不可被對端覆蓋
        if (!isController) {
            map["ch"]?.let { onChannelChanged(it) }
            map["pr"]?.let { onPreambleChanged(it) }
        }
        map["key"]?.let { onSessionKeyChanged(it) }
    }

    /** 組裝 OobParams 並儲存到 SavedStateHandle（供 RangingViewModel 取用） */
    fun buildOobParams(): OobParams {
        val state = _uiState.value
        val peerAddress = state.peerAddressHex
            .split(":")
            .map { it.toInt(16).toByte() }
            .toByteArray()
        return OobParams(
            peerAddress = peerAddress,
            channelNumber = state.channelNumber.toInt(),
            preambleIndex = state.preambleIndex.toInt(),
            sessionKeyHex = state.sessionKeyHex,
            reverseBytes = state.reverseBytes,
        )
    }

    // ── Private ────────────────────────────────────────────────

    private fun generateRandomSessionKey(): String {
        val bytes = ByteArray(8)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02X".format(it) }
    }

    private fun loadLocalAddress() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAddress = true) }
            getLocalAddress(isController = isController)
                .onSuccess { info ->
                    _uiState.update {
                        it.copy(
                            isLoadingAddress = false,
                            localDeviceInfo = info,
                            // Controller：用 scope 提供的 channel/preamble 覆蓋預設值
                            channelNumber = info.channelNumber?.toString() ?: it.channelNumber,
                            preambleIndex = info.preambleIndex?.toString() ?: it.preambleIndex,
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isLoadingAddress = false,
                            addressError = UiMessage(
                                R.string.oob_error_local_address,
                                listOf(e.message ?: e.javaClass.simpleName),
                            ),
                        )
                    }
                }
        }
    }
}

// ── Extension helpers ──────────────────────────────────────────

private fun Char.isHexChar() = this in '0'..'9' || this in 'A'..'F' || this in 'a'..'f'

/**
 * 驗證 UWB 地址格式：2 bytes，格式 "XX:XX"。
 *   平台的 UwbAddress.fromBytes 只接受 2 或 8 bytes，本 App 使用 2 bytes 短地址。
 */
private fun String.isValidHexAddress(): Boolean {
    val parts = split(":")
    return parts.size == 2 && parts.all { it.length == 2 && it.all(Char::isHexChar) }
}

private fun String.isValidSessionKey(): Boolean = length == 16 && all(Char::isHexChar)

/** 空字串不顯示錯誤（由 canProceed 擋下） */
private fun parameterError(
    value: String,
    supported: List<Int>,
    reportedByLibrary: Int?,
    @StringRes messageRes: Int,
): UiMessage? {
    if (value.isEmpty()) return null
    val number = value.toIntOrNull()
    if (number != null && (number in supported || number == reportedByLibrary)) return null
    return UiMessage(messageRes, listOf(supported.joinToString(", ")))
}

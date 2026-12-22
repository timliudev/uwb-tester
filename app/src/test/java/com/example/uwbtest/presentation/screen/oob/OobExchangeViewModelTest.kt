package com.example.uwbtest.presentation.screen.oob

import androidx.lifecycle.SavedStateHandle
import com.example.uwbtest.R
import com.example.uwbtest.domain.model.UwbDeviceInfo
import com.example.uwbtest.domain.model.UwbRole
import com.example.uwbtest.domain.usecase.GetLocalAddressUseCase
import com.example.uwbtest.presentation.util.UiMessage
import com.example.uwbtest.util.MainDispatcherExtension
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.IOException

class OobExchangeViewModelTest {

    @JvmField
    @RegisterExtension
    val mainDispatcherRule = MainDispatcherExtension()

    private lateinit var getLocalAddress: GetLocalAddressUseCase

    private val controllerDeviceInfo = UwbDeviceInfo(
        localAddress = byteArrayOf(0xA1.toByte(), 0xB2.toByte()),
        role = UwbRole.Controller,
        channelNumber = 9,
        preambleIndex = 10,
    )

    private val controleeDeviceInfo = UwbDeviceInfo(
        localAddress = byteArrayOf(0xC3.toByte(), 0xD4.toByte()),
        role = UwbRole.Controlee,
    )

    @BeforeEach
    fun setUp() {
        getLocalAddress = mock()
    }

    private fun buildViewModel(isController: Boolean = true): OobExchangeViewModel {
        return OobExchangeViewModel(
            savedStateHandle = SavedStateHandle(mapOf("isController" to isController)),
            getLocalAddress = getLocalAddress,
        )
    }

    @Test
    fun `isController - reads true from SavedStateHandle`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel(isController = true)
        assertThat(vm.isController).isTrue()
    }

    @Test
    fun `isController - reads false from SavedStateHandle`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        assertThat(vm.isController).isFalse()
    }

    @Test
    fun `init - on success sets localDeviceInfo and clears loading`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))

        val vm = buildViewModel(isController = true)

        assertThat(vm.uiState.value.isLoadingAddress).isFalse()
        assertThat(vm.uiState.value.localDeviceInfo).isEqualTo(controllerDeviceInfo)
        assertThat(vm.uiState.value.addressError).isNull()
    }

    @Test
    fun `init - controller overrides channel and preamble from device info`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))

        val vm = buildViewModel(isController = true)

        assertThat(vm.uiState.value.channelNumber).isEqualTo("9")
        assertThat(vm.uiState.value.preambleIndex).isEqualTo("10")
    }

    @Test
    fun `init - controlee keeps default channel and preamble`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))

        val vm = buildViewModel(isController = false)

        assertThat(vm.uiState.value.channelNumber).isEqualTo("9")
        assertThat(vm.uiState.value.preambleIndex).isEqualTo("10")
    }

    @Test
    fun `init - on failure sets addressError and clears loading`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.failure(IOException("nope")))

        val vm = buildViewModel(isController = true)

        assertThat(vm.uiState.value.isLoadingAddress).isFalse()
        assertThat(vm.uiState.value.addressError)
            .isEqualTo(UiMessage(R.string.oob_error_local_address, listOf("nope")))
        assertThat(vm.uiState.value.localDeviceInfo).isNull()
    }

    @Test
    fun `onPeerAddressChanged - uppercases input`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onPeerAddressChanged("a1:b2")

        assertThat(vm.uiState.value.peerAddressHex).isEqualTo("A1:B2")
    }

    @Test
    fun `onPeerAddressChanged - filters non-hex non-colon chars`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onPeerAddressChanged("A1:ZZ")

        assertThat(vm.uiState.value.peerAddressHex).isEqualTo("A1:")
    }

    @Test
    fun `onPeerAddressChanged - sets error for invalid format`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onPeerAddressChanged("A1:B2:C3")

        assertThat(vm.uiState.value.peerAddressError)
            .isEqualTo(UiMessage(R.string.oob_error_peer_address))
    }

    @Test
    fun `onPeerAddressChanged - rejects a single byte address`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onPeerAddressChanged("A1")

        assertThat(vm.uiState.value.peerAddressError)
            .isEqualTo(UiMessage(R.string.oob_error_peer_address))
        assertThat(vm.uiState.value.canProceed).isFalse()
    }

    @Test
    fun `onPeerAddressChanged - clears error for valid format`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onPeerAddressChanged("A1:B2:C3")
        assertThat(vm.uiState.value.peerAddressError).isNotNull()

        vm.onPeerAddressChanged("A1:B2")
        assertThat(vm.uiState.value.peerAddressError).isNull()
    }

    @Test
    fun `onPeerAddressChanged - clears error for empty input`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onPeerAddressChanged("A1:B2:C3")
        vm.onPeerAddressChanged("")

        assertThat(vm.uiState.value.peerAddressError).isNull()
    }

    @Test
    fun `onChannelChanged - filters non-digit chars`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onChannelChanged("9abc")

        assertThat(vm.uiState.value.channelNumber).isEqualTo("9")
    }

    @Test
    fun `onSessionKeyChanged - uppercases input`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onSessionKeyChanged("0102030405060708")

        assertThat(vm.uiState.value.sessionKeyHex).isEqualTo("0102030405060708")
    }

    @Test
    fun `onSessionKeyChanged - sets error when not 16 chars`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onSessionKeyChanged("0102")

        assertThat(vm.uiState.value.sessionKeyError)
            .isEqualTo(UiMessage(R.string.oob_error_session_key))
    }

    @Test
    fun `channel - accepts every supported value`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        vm.onPeerAddressChanged("A1:B2")
        vm.onSessionKeyChanged("0102030405060708")

        listOf(5, 6, 8, 9, 10, 12, 13, 14).forEach {
            vm.onChannelChanged("$it")
            assertThat(vm.uiState.value.channelError).isNull()
            assertThat(vm.uiState.value.canProceed).isTrue()
        }
    }

    @Test
    fun `channel - rejects unsupported values and blocks proceeding`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        vm.onPeerAddressChanged("A1:B2")
        vm.onSessionKeyChanged("0102030405060708")

        listOf("0", "7", "11", "15", "99999999999").forEach {
            vm.onChannelChanged(it)
            assertThat(vm.uiState.value.channelError?.resId).isEqualTo(R.string.oob_error_channel)
            assertThat(vm.uiState.value.canProceed).isFalse()
        }
    }

    @Test
    fun `preamble - accepts every supported value`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        vm.onPeerAddressChanged("A1:B2")
        vm.onSessionKeyChanged("0102030405060708")

        ((9..12) + (25..32)).forEach {
            vm.onPreambleChanged("$it")
            assertThat(vm.uiState.value.preambleError).isNull()
            assertThat(vm.uiState.value.canProceed).isTrue()
        }
    }

    @Test
    fun `preamble - rejects unsupported values and blocks proceeding`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        vm.onPeerAddressChanged("A1:B2")
        vm.onSessionKeyChanged("0102030405060708")

        listOf("8", "13", "24", "33").forEach {
            vm.onPreambleChanged(it)
            assertThat(vm.uiState.value.preambleError?.resId).isEqualTo(R.string.oob_error_preamble)
            assertThat(vm.uiState.value.canProceed).isFalse()
        }
    }

    @Test
    fun `channel and preamble - empty shows no error but blocks proceeding`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        vm.onPeerAddressChanged("A1:B2")
        vm.onSessionKeyChanged("0102030405060708")

        vm.onChannelChanged("")
        assertThat(vm.uiState.value.channelError).isNull()
        assertThat(vm.uiState.value.canProceed).isFalse()

        vm.onChannelChanged("9")
        vm.onPreambleChanged("")
        assertThat(vm.uiState.value.preambleError).isNull()
        assertThat(vm.uiState.value.canProceed).isFalse()
    }

    @Test
    fun `channel and preamble - controller values from the library are never rejected`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(
            Result.success(controllerDeviceInfo.copy(channelNumber = 7, preambleIndex = 40))
        )
        val vm = buildViewModel(isController = true)
        vm.onPeerAddressChanged("A1:B2")

        assertThat(vm.uiState.value.channelError).isNull()
        assertThat(vm.uiState.value.preambleError).isNull()
        assertThat(vm.uiState.value.canProceed).isTrue()
    }

    @Test
    fun `onSessionKeyChanged - clears error when exactly 16 hex chars`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onSessionKeyChanged("0102")
        vm.onSessionKeyChanged("0102030405060708")

        assertThat(vm.uiState.value.sessionKeyError).isNull()
    }

    @Test
    fun `onSessionKeyChanged - clears error for empty input`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onSessionKeyChanged("0102")
        vm.onSessionKeyChanged("")

        assertThat(vm.uiState.value.sessionKeyError).isNull()
    }

    @Test
    fun `onReverseBytesChanged - updates state`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel()

        vm.onReverseBytesChanged(true)
        assertThat(vm.uiState.value.reverseBytes).isTrue()

        vm.onReverseBytesChanged(false)
        assertThat(vm.uiState.value.reverseBytes).isFalse()
    }

    @Test
    fun `canProceed - false when localDeviceInfo is null`() = runTest {
        whenever(getLocalAddress(any())).thenReturn(Result.failure(IOException("err")))
        val vm = buildViewModel()

        assertThat(vm.uiState.value.canProceed).isFalse()
    }

    @Test
    fun `canProceed - true when all fields valid`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel(isController = true)

        vm.onPeerAddressChanged("A1:B2")

        assertThat(vm.uiState.value.canProceed).isTrue()
    }

    @Test
    fun `init - controller generates random session key of 16 hex chars`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel(isController = true)

        val key = vm.uiState.value.sessionKeyHex
        assertThat(key).hasLength(16)
        assertThat(key).matches("[0-9A-F]{16}")
    }

    @Test
    fun `init - controller generates different key each time`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))
        val vm1 = buildViewModel(isController = true)
        val vm2 = buildViewModel(isController = true)

        assertThat(vm1.uiState.value.sessionKeyHex).isNotEqualTo(vm2.uiState.value.sessionKeyHex)
    }

    @Test
    fun `init - controlee starts with empty session key`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)

        assertThat(vm.uiState.value.sessionKeyHex).isEmpty()
    }

    @Test
    fun `onQrScanned - fills peer address, channel, preamble and key from controller QR`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)

        vm.onQrScanned("""{"addr":"A1:B2","ch":9,"pr":11,"key":"DEADBEEFDEADBEEF"}""")

        assertThat(vm.uiState.value.peerAddressHex).isEqualTo("A1:B2")
        assertThat(vm.uiState.value.channelNumber).isEqualTo("9")
        assertThat(vm.uiState.value.preambleIndex).isEqualTo("11")
        assertThat(vm.uiState.value.sessionKeyHex).isEqualTo("DEADBEEFDEADBEEF")
    }

    @Test
    fun `onQrScanned - only fills addr when QR has no ch or pr`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        val originalChannel = vm.uiState.value.channelNumber

        vm.onQrScanned("""{"addr":"A1:B2","key":"DEADBEEFDEADBEEF"}""")

        assertThat(vm.uiState.value.peerAddressHex).isEqualTo("A1:B2")
        assertThat(vm.uiState.value.channelNumber).isEqualTo(originalChannel)
    }

    @Test
    fun `onQrScanned - reports unparseable QR content and keeps fields`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        vm.onPeerAddressChanged("A1:B2")

        listOf("not-a-valid-qr", "", """{"addr":"zz"}""").forEach {
            vm.onScanStarted()
            vm.onQrScanned(it)
            assertThat(vm.uiState.value.scanError).isEqualTo(ScanError.InvalidContent)
            assertThat(vm.uiState.value.peerAddressHex).isEqualTo("A1:B2")
        }
    }

    @Test
    fun `onQrScanned - valid QR clears a previous scan error`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)
        vm.onQrScanned("garbage")

        vm.onQrScanned("""{"addr":"A1:B2"}""")

        assertThat(vm.uiState.value.scanError).isNull()
    }

    @Test
    fun `onQrScanned - controller keeps its own channel and preamble`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel(isController = true)

        vm.onQrScanned("""{"addr":"C3:D4","ch":7,"pr":99}""")

        assertThat(vm.uiState.value.channelNumber).isEqualTo("9")
        assertThat(vm.uiState.value.preambleIndex).isEqualTo("10")
        assertThat(vm.uiState.value.canProceed).isTrue()
    }

    @Test
    fun `onScanFailed - sets the error and onScanStarted clears it`() = runTest {
        whenever(getLocalAddress(false)).thenReturn(Result.success(controleeDeviceInfo))
        val vm = buildViewModel(isController = false)

        ScanError.entries.forEach {
            vm.onScanFailed(it)
            assertThat(vm.uiState.value.scanError).isEqualTo(it)
        }

        vm.onScanStarted()
        assertThat(vm.uiState.value.scanError).isNull()
    }

    @Test
    fun `buildOobParams - constructs correctly from state`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel(isController = true)

        vm.onPeerAddressChanged("A1:B2")
        vm.onSessionKeyChanged("0102030405060708")
        vm.onReverseBytesChanged(false)

        val params = vm.buildOobParams()

        assertThat(params.channelNumber).isEqualTo(9)
        assertThat(params.preambleIndex).isEqualTo(10)
        assertThat(params.sessionKeyHex).isEqualTo("0102030405060708")
        assertThat(params.reverseBytes).isFalse()
    }

    @Test
    fun `buildOobParams - parses peerAddressHex to byte array correctly`() = runTest {
        whenever(getLocalAddress(true)).thenReturn(Result.success(controllerDeviceInfo))
        val vm = buildViewModel(isController = true)

        vm.onPeerAddressChanged("A1:B2")
        val params = vm.buildOobParams()

        assertThat(params.peerAddress).isEqualTo(byteArrayOf(0xA1.toByte(), 0xB2.toByte()))
    }
}

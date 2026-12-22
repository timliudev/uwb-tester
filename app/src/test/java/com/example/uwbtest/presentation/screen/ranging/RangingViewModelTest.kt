package com.example.uwbtest.presentation.screen.ranging

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.uwbtest.domain.model.FailureReason
import com.example.uwbtest.domain.model.RangingState
import com.example.uwbtest.domain.model.UwbCapabilityStore
import com.example.uwbtest.service.RangingServiceBridge
import com.example.uwbtest.service.UwbBackgroundRangingService
import com.example.uwbtest.util.MainDispatcherExtension
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.mockito.Mockito.mockConstruction
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * RangingViewModel tests.
 *
 * The ViewModel now delegates ranging to [com.example.uwbtest.service.UwbRangingService]
 * and subscribes to states via [RangingServiceBridge]. Tests inject states directly
 * into the bridge to verify ViewModel behavior without starting a real service.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RangingViewModelTest {

    @JvmField
    @RegisterExtension
    val mainDispatcherRule = MainDispatcherExtension()

    private lateinit var bridge: RangingServiceBridge
    private lateinit var mockContext: Context
    private lateinit var capabilityStore: UwbCapabilityStore

    @BeforeEach
    fun setUp() {
        bridge = RangingServiceBridge()
        mockContext = mock()
        capabilityStore = UwbCapabilityStore()
    }

    private fun buildViewModel() = RangingViewModel(mockContext, bridge, capabilityStore)

    // ── Capability store ────────────────────────────────────────

    @Test
    fun `backgroundRangingAvailable reflects capability store`() {
        val caps = com.example.uwbtest.domain.model.UwbRangingCapabilities(
            isDistanceSupported = true, isAzimuthalAngleSupported = true,
            isElevationAngleSupported = false, minRangingInterval = 200,
            supportedChannels = emptySet(), supportedNtfConfigs = emptySet(),
            supportedConfigIds = emptySet(), supportedSlotDurations = emptySet(),
            supportedRangingUpdateRates = emptySet(),
            isRangingIntervalReconfigureSupported = false,
            isBackgroundRangingSupported = true,
        )
        capabilityStore.lastCapability = com.example.uwbtest.domain.model.UwbCapability(
            hardwarePresent = true, isAvailable = true, rangingCapabilities = caps,
        )
        val vm = buildViewModel()
        assertThat(vm.uiState.value.backgroundRangingAvailable).isTrue()
    }

    @Test
    fun `backgroundRangingAvailable is false when capability store is empty`() {
        val vm = buildViewModel()
        assertThat(vm.uiState.value.backgroundRangingAvailable).isFalse()
    }

    // ── State collection from bridge ────────────────────────────

    @Test
    fun `initial state is Idle`() {
        val vm = buildViewModel()
        assertThat(vm.uiState.value.currentState).isEqualTo(RangingState.Idle)
    }

    @Test
    fun `bridge Active emission - updates currentState and history`() = runTest {
        val active = RangingState.Active(1.5f, 30f, null, 0L)
        val vm = buildViewModel()

        bridge.emit(active)
        advanceUntilIdle()

        assertThat(vm.uiState.value.currentState).isEqualTo(active)
        assertThat(vm.uiState.value.history).containsExactly(active)
    }

    @Test
    fun `bridge Disconnected emission - updates currentState, no history entry`() = runTest {
        val vm = buildViewModel()

        bridge.emit(RangingState.Disconnected)
        advanceUntilIdle()

        assertThat(vm.uiState.value.currentState).isEqualTo(RangingState.Disconnected)
        assertThat(vm.uiState.value.history).isEmpty()
    }

    @Test
    fun `bridge Failure emission - sets errorReason`() = runTest {
        val vm = buildViewModel()

        bridge.emit(RangingState.Failure(FailureReason.SessionFailure(3)))
        advanceUntilIdle()

        assertThat(vm.uiState.value.errorReason).isEqualTo(FailureReason.SessionFailure(3))
    }

    @Test
    fun `Active emission after Failure - clears errorReason`() = runTest {
        val active = RangingState.Active(2.0f, null, null, 1L)
        val vm = buildViewModel()

        bridge.emit(RangingState.Failure(FailureReason.RangingError("err")))
        advanceUntilIdle()
        bridge.emit(active)
        advanceUntilIdle()

        assertThat(vm.uiState.value.errorReason).isNull()
    }

    // ── History tracking ────────────────────────────────────────

    @Test
    fun `history is capped at 50 items`() = runTest {
        val vm = buildViewModel()

        repeat(55) { i ->
            bridge.emit(RangingState.Active(i.toFloat(), null, null, i.toLong()))
        }
        advanceUntilIdle()

        assertThat(vm.uiState.value.history).hasSize(50)
    }

    @Test
    fun `non-Active states are not added to history`() = runTest {
        val vm = buildViewModel()

        bridge.emit(RangingState.Initializing)
        bridge.emit(RangingState.Disconnected)
        advanceUntilIdle()

        assertThat(vm.uiState.value.history).isEmpty()
    }

    // ── Replay across sessions ─────────────────────────────────

    @Test
    fun `new session - Failure from the previous session is not replayed`() = runTest {
        bridge.emit(RangingState.Failure(FailureReason.SessionExpired))

        val vm = buildViewModel()
        advanceUntilIdle()

        assertThat(vm.uiState.value.currentState).isEqualTo(RangingState.Idle)
        assertThat(vm.uiState.value.errorReason).isNull()
        assertThat(withTimeoutOrNull(1) { vm.sessionExpiredEvent.first() }).isNull()
    }

    @Test
    fun `new session - Active from the previous session does not enter history`() = runTest {
        bridge.emit(RangingState.Active(1.0f, null, null, 0L))

        val vm = buildViewModel()
        advanceUntilIdle()

        assertThat(vm.uiState.value.history).isEmpty()
    }

    @Test
    fun `attach to running session - latest state is replayed`() = runTest {
        val active = RangingState.Active(1.0f, null, null, 0L)
        bridge.setRunning(true)
        bridge.emit(active)

        val vm = buildViewModel()
        advanceUntilIdle()

        assertThat(vm.uiState.value.currentState).isEqualTo(active)
    }

    // ── Stopped from outside the screen ─────────────────────────

    @Test
    fun `Idle from the service - offers a new OOB exchange`() = runTest {
        bridge.setRunning(true)
        val vm = buildViewModel()
        bridge.emit(RangingState.Active(1.0f, null, null, 0L))

        bridge.emit(RangingState.Idle)
        advanceUntilIdle()

        assertThat(vm.uiState.value.currentState).isEqualTo(RangingState.Idle)
        assertThat(withTimeoutOrNull(1) { vm.sessionExpiredEvent.first() }).isNotNull()
    }

    @Test
    fun `Idle after stop from this screen - no prompt`() = runTest {
        bridge.setRunning(true)
        val vm = buildViewModel()

        vm.stop()
        bridge.emit(RangingState.Idle)
        advanceUntilIdle()

        assertThat(withTimeoutOrNull(1) { vm.sessionExpiredEvent.first() }).isNull()
    }

    @Test
    fun `failure that lost the session - offers a new OOB exchange`() = runTest {
        listOf(FailureReason.SessionExpired, FailureReason.MissingOobParams).forEach { reason ->
            bridge.setRunning(true)
            val vm = buildViewModel()

            bridge.emit(RangingState.Failure(reason))
            advanceUntilIdle()

            assertThat(withTimeoutOrNull(1) { vm.sessionExpiredEvent.first() }).isNotNull()
        }
    }

    // ── Ranging mode ───────────────────────────────────────────

    @Test
    fun `selected mode - is used by the next ViewModel to start`() {
        buildViewModel().setRangingMode(RangingMode.BACKGROUND)

        val vm = buildViewModel()

        assertThat(vm.uiState.value.rangingMode).isEqualTo(RangingMode.BACKGROUND)
        // Only the first ViewModel started the foreground service.
        verify(mockContext, times(1)).startForegroundService(anyOrNull())
        verify(mockContext, times(1)).startService(anyOrNull())
    }

    @Test
    fun `mode change - asks for a new OOB exchange without a dialog`() = runTest {
        bridge.setRunning(true)
        val vm = buildViewModel()

        vm.setRangingMode(RangingMode.BACKGROUND)
        bridge.emit(RangingState.Idle)
        advanceUntilIdle()

        assertThat(vm.uiState.value.currentState).isEqualTo(RangingState.Idle)
        assertThat(vm.uiState.value.newExchangeReason).isEqualTo(NewExchangeReason.MODE_CHANGED)
        assertThat(withTimeoutOrNull(1) { vm.sessionExpiredEvent.first() }).isNull()
    }

    @Test
    fun `stopped from outside - keeps offering a new OOB exchange after the dialog`() = runTest {
        bridge.setRunning(true)
        val vm = buildViewModel()

        bridge.emit(RangingState.Idle)
        advanceUntilIdle()

        assertThat(vm.uiState.value.newExchangeReason).isEqualTo(NewExchangeReason.SESSION_ENDED)
    }

    // ── Permission ─────────────────────────────────────────────

    @Test
    fun `start without UWB_RANGING permission - Failure and no service`() {
        whenever(mockContext.checkSelfPermission(Manifest.permission.UWB_RANGING))
            .thenReturn(PackageManager.PERMISSION_DENIED)

        val vm = buildViewModel()

        assertThat(vm.uiState.value.currentState)
            .isEqualTo(RangingState.Failure(FailureReason.PermissionNotGranted))
        assertThat(vm.uiState.value.errorReason).isEqualTo(FailureReason.PermissionNotGranted)
        verify(mockContext, never()).startForegroundService(anyOrNull())
    }

    // ── Stop ───────────────────────────────────────────────────

    @Test
    fun `stop - sets currentState to Idle immediately`() = runTest {
        val vm = buildViewModel()
        bridge.emit(RangingState.Active(1.0f, null, null, 0L))
        advanceUntilIdle()

        vm.stop()

        assertThat(vm.uiState.value.currentState).isEqualTo(RangingState.Idle)
    }

    @Test
    fun `stop - can be called multiple times without exception`() = runTest {
        val vm = buildViewModel()

        vm.stop()
        vm.stop()

        assertThat(vm.uiState.value.currentState).isEqualTo(RangingState.Idle)
    }

    @Test
    fun `stop - sends a single stop intent to the running service`() {
        bridge.setRunning(true)
        val vm = buildViewModel()

        vm.stop()

        verify(mockContext, times(1)).startService(anyOrNull())
    }

    @Test
    fun `attach to running background session - stop targets the background service`() {
        bridge.setRunning(true, RangingMode.BACKGROUND)
        val targets = mutableMapOf<Any, Any?>()

        mockConstruction(Intent::class.java) { intent, construction ->
            targets[intent] = construction.arguments()[1]
        }.use {
            val vm = buildViewModel()
            assertThat(vm.uiState.value.rangingMode).isEqualTo(RangingMode.BACKGROUND)

            vm.stop()

            val sent = argumentCaptor<Intent>()
            verify(mockContext).startService(sent.capture())
            assertThat(targets[sent.firstValue]).isEqualTo(UwbBackgroundRangingService::class.java)
        }
    }
}

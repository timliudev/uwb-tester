package com.example.uwbtest.presentation.screen.ranging

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.uwbtest.domain.model.RangingState
import com.example.uwbtest.domain.model.UwbCapabilityStore
import com.example.uwbtest.service.RangingServiceBridge
import com.example.uwbtest.service.UwbBackgroundRangingService
import com.example.uwbtest.service.UwbRangingService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class RangingMode { FOREGROUND_SERVICE, BACKGROUND }

/** Why ranging sits in Idle and can only continue after a new OOB exchange. */
enum class NewExchangeReason { MODE_CHANGED, SESSION_ENDED }

@HiltViewModel
class RangingViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val bridge: RangingServiceBridge,
    private val capabilityStore: UwbCapabilityStore,
) : ViewModel() {

    data class UiState(
        val currentState: RangingState = RangingState.Idle,
        val history: List<RangingState.Active> = emptyList(),
        val errorMessage: String? = null,
        val rangingMode: RangingMode = RangingMode.FOREGROUND_SERVICE,
        val backgroundRangingAvailable: Boolean = false,
        /** Only shown while [currentState] is Idle. */
        val newExchangeReason: NewExchangeReason? = null,
    )

    private val _uiState = MutableStateFlow(
        UiState(
            // Re-attaching to a running session must show (and stop) that session's mode.
            rangingMode = if (bridge.isRunning) bridge.activeMode else bridge.selectedMode,
            backgroundRangingAvailable =
                capabilityStore.lastCapability?.rangingCapabilities?.isBackgroundRangingSupported
                    ?: false,
        ),
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _sessionExpiredEvent = Channel<Unit>(Channel.BUFFERED)
    val sessionExpiredEvent = _sessionExpiredEvent.receiveAsFlow()

    /** Distinguishes this screen's own [stop] from a stop by the notification action. */
    private var stopRequested = false

    init {
        start()
        collectBridgeState()
    }

    fun setRangingMode(mode: RangingMode) {
        if (_uiState.value.rangingMode == mode) return
        stop()
        bridge.selectedMode = mode
        // UwbClientSessionScope is single-use; auto-restart would immediately fail with
        // "Ranging has already started". User must redo OOB exchange for a fresh scope.
        _uiState.update {
            it.copy(rangingMode = mode, newExchangeReason = NewExchangeReason.MODE_CHANGED)
        }
    }

    fun start() {
        if (bridge.isRunning) return
        // New session: the previous session's last state must not be replayed into it.
        bridge.resetReplay()
        // Without it the foreground service's startForeground() throws on Android 14+.
        if (context.checkSelfPermission(Manifest.permission.UWB_RANGING) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            val reason = "UWB_RANGING permission not granted."
            _uiState.update {
                it.copy(currentState = RangingState.Failure(reason), errorMessage = reason)
            }
            return
        }
        stopRequested = false
        startServiceForMode(_uiState.value.rangingMode)
    }

    fun stop() {
        stopRequested = true
        // Guard: don't send a stop intent to a service that isn't running — doing so would
        // start a new instance just to destroy it, creating a race with startForegroundService.
        if (bridge.isRunning) {
            context.startService(
                when (bridge.activeMode) {
                    RangingMode.FOREGROUND_SERVICE -> UwbRangingService.stopIntent(context)
                    RangingMode.BACKGROUND -> UwbBackgroundRangingService.stopIntent(context)
                },
            )
        }
        _uiState.update { it.copy(currentState = RangingState.Idle) }
    }

    private fun startServiceForMode(mode: RangingMode) {
        when (mode) {
            RangingMode.FOREGROUND_SERVICE ->
                context.startForegroundService(UwbRangingService.startIntent(context))
            RangingMode.BACKGROUND ->
                context.startService(UwbBackgroundRangingService.startIntent(context))
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (bridge.isRunning) {
            stop()
        }
    }

    private fun collectBridgeState() {
        viewModelScope.launch {
            bridge.state.collect { state ->
                _uiState.update { current ->
                    val newHistory = if (state is RangingState.Active) {
                        (current.history + state).takeLast(50)
                    } else {
                        current.history
                    }
                    current.copy(
                        currentState = state,
                        history = newHistory,
                        errorMessage = if (state is RangingState.Failure) state.reason else null,
                    )
                }
                // Either way the single-use scope is gone: offer a new OOB exchange.
                val stoppedExternally = state is RangingState.Idle && !stopRequested
                if (stoppedExternally) {
                    _uiState.update { it.copy(newExchangeReason = NewExchangeReason.SESSION_ENDED) }
                }
                if (stoppedExternally ||
                    state is RangingState.Failure && isSessionExpiredFailure(state.reason)
                ) {
                    _sessionExpiredEvent.trySend(Unit)
                }
            }
        }
    }

    private fun isSessionExpiredFailure(reason: String?) =
        reason != null && (
            reason.contains("session expired", ignoreCase = true) ||
            reason.contains("OobParams not found", ignoreCase = true)
        )
}

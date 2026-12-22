package com.example.uwbtest.service

import com.example.uwbtest.domain.model.RangingState
import com.example.uwbtest.presentation.screen.ranging.RangingMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-process bridge between [UwbRangingService] and [RangingViewModel].
 *
 * The service emits [RangingState] updates here; the ViewModel collects them.
 * Using replay=1 so a new subscriber (e.g., after screen rotation) immediately
 * receives the latest state without waiting for the next emission.
 */
@Singleton
class RangingServiceBridge @Inject constructor() {

    private val _state = MutableSharedFlow<RangingState>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val state: SharedFlow<RangingState> = _state.asSharedFlow()

    var isRunning: Boolean = false
        private set

    /** Mode of the running service; only meaningful while [isRunning]. */
    var activeMode: RangingMode = RangingMode.FOREGROUND_SERVICE
        private set

    /** The user's choice, kept here so it survives the ranging screen's ViewModel. */
    var selectedMode: RangingMode = RangingMode.FOREGROUND_SERVICE
        internal set

    internal fun setRunning(running: Boolean, mode: RangingMode = activeMode) {
        isRunning = running
        activeMode = mode
    }

    /** Drops the previous session's replayed state. Call only when starting a new session. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun resetReplay() = _state.resetReplayCache()

    internal suspend fun emit(state: RangingState) = _state.emit(state)

    /** Non-suspending [emit] for stop paths, where the service's scope is about to be cancelled. */
    internal fun tryEmit(state: RangingState) = _state.tryEmit(state)
}

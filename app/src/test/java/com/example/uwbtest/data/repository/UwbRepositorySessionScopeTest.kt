package com.example.uwbtest.data.repository

import android.content.Context
import androidx.core.uwb.RangingResult
import androidx.core.uwb.UwbAddress
import androidx.core.uwb.UwbComplexChannel
import androidx.core.uwb.UwbControllerSessionScope
import com.example.uwbtest.data.uwb.RangingResultMapper
import com.example.uwbtest.data.uwb.UwbManagerWrapper
import com.example.uwbtest.domain.model.FailureReason
import com.example.uwbtest.domain.model.OobParams
import com.example.uwbtest.domain.model.RangingState
import com.example.uwbtest.util.AppLogger
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Ownership of the cached single-use UWB session scope. */
@OptIn(ExperimentalCoroutinesApi::class)
class UwbRepositorySessionScopeTest {

    private val wrapper: UwbManagerWrapper = mock()
    private val repository = UwbRepositoryImpl(mock<Context>(), wrapper, mock<RangingResultMapper>())

    private val params = OobParams(
        peerAddress = byteArrayOf(0x01, 0x02),
        channelNumber = 9,
        preambleIndex = 10,
        sessionKeyHex = "0102030405060708",
    )

    /** A scope whose ranging session stays open until cancelled. */
    private fun openEndedScope(): UwbControllerSessionScope {
        val scope: UwbControllerSessionScope = mock()
        whenever(scope.localAddress).thenReturn(UwbAddress(byteArrayOf(0x0A, 0x0B)))
        whenever(scope.uwbComplexChannel).thenReturn(UwbComplexChannel(9, 10))
        whenever(scope.prepareSession(any())).thenReturn(flow<RangingResult> { awaitCancellation() })
        return scope
    }

    private fun TestScope.collectRanging() =
        launch { repository.startRanging(params).collect {} }.also { runCurrent() }

    @Test
    fun `ending an old session does not clear a newer scope`() = runTest {
        val oldScope = openEndedScope()
        val newScope = openEndedScope()
        whenever(wrapper.createControllerScope()).thenReturn(oldScope, newScope)

        repository.getLocalDeviceInfo(isController = true)
        val oldSession = collectRanging()
        repository.getLocalDeviceInfo(isController = true)
        oldSession.cancel()
        runCurrent()

        val newSession = collectRanging()

        verify(newScope).prepareSession(any())
        newSession.cancel()
    }

    @Test
    fun `a scope that already started ranging cannot be reused`() = runTest {
        val scope = openEndedScope()
        whenever(wrapper.createControllerScope()).thenReturn(scope)
        repository.getLocalDeviceInfo(isController = true)
        val session = collectRanging()

        val state = repository.startRanging(params).first()

        assertThat(state).isEqualTo(RangingState.Failure(FailureReason.SessionExpired))
        verify(scope, times(1)).prepareSession(any())
        session.cancel()
    }

    @Test
    fun `ranging logs reach the in-app log buffer without the session key`() = runTest {
        val scope = openEndedScope()
        whenever(wrapper.createControllerScope()).thenReturn(scope)
        AppLogger.clear()

        repository.getLocalDeviceInfo(isController = true)
        val session = collectRanging()
        session.cancel()

        val messages = AppLogger.getEntries().map { it.message }
        assertThat(messages.any { it.startsWith("startRanging") }).isTrue()
        assertThat(messages.none { params.sessionKeyHex in it }).isTrue()
    }

    @Test
    fun `getLocalDeviceInfo does not swallow cancellation`() = runTest {
        whenever(wrapper.createControllerScope()).doThrow(CancellationException("cancelled"))

        var caught: Throwable? = null
        try {
            repository.getLocalDeviceInfo(isController = true)
        } catch (e: CancellationException) {
            caught = e
        }

        assertThat(caught).isNotNull()
    }
}

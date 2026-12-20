package com.example.uwbtest.data.repository

import android.content.Context
import android.content.pm.PackageManager
import app.cash.turbine.test
import com.example.uwbtest.data.uwb.RangingResultMapper
import com.example.uwbtest.data.uwb.UwbManagerWrapper
import com.example.uwbtest.domain.model.OobParams
import com.example.uwbtest.domain.model.RangingState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class UwbRepositoryImplTest {

    private lateinit var context: Context
    private lateinit var packageManager: PackageManager
    private lateinit var wrapper: UwbManagerWrapper
    private lateinit var mapper: RangingResultMapper
    private lateinit var repository: UwbRepositoryImpl

    @BeforeEach
    fun setUp() {
        context = mock()
        packageManager = mock()
        wrapper = mock()
        mapper = mock()
        whenever(context.packageManager).thenReturn(packageManager)
        repository = UwbRepositoryImpl(context, wrapper, mapper)
    }

    private fun hardware(present: Boolean) {
        whenever(packageManager.hasSystemFeature(any<String>())).thenReturn(present)
    }

    @Test
    fun `checkCapability reports no hardware when feature missing`() = runTest {
        hardware(false)

        val result = repository.checkCapability()

        assertThat(result.hardwarePresent).isFalse()
        assertThat(result.isAvailable).isFalse()
        assertThat(result.unavailableReason).contains("No UWB hardware")
    }

    @Test
    fun `checkCapability reports software unavailable`() = runTest {
        hardware(true)
        whenever(wrapper.isAvailable()).thenReturn(false)

        val result = repository.checkCapability()

        assertThat(result.hardwarePresent).isTrue()
        assertThat(result.isAvailable).isFalse()
        assertThat(result.unavailableReason).contains("software layer unavailable")
        assertThat(result.rangingCapabilities).isNull()
    }

    @Test
    fun `checkCapability maps SecurityException to permission reason`() = runTest {
        hardware(true)
        whenever(wrapper.isAvailable()).doThrow(SecurityException("denied"))

        val result = repository.checkCapability()

        assertThat(result.isAvailable).isFalse()
        assertThat(result.unavailableReason).contains("UWB_RANGING permission")
    }

    @Test
    fun `checkCapability maps UnsupportedOperationException to disabled reason`() = runTest {
        hardware(true)
        whenever(wrapper.isAvailable()).doThrow(UnsupportedOperationException("off"))

        val result = repository.checkCapability()

        assertThat(result.isAvailable).isFalse()
        assertThat(result.unavailableReason).contains("disabled")
    }

    @Test
    fun `checkCapability maps unexpected exception`() = runTest {
        hardware(true)
        whenever(wrapper.isAvailable()).doThrow(IllegalStateException("boom"))

        val result = repository.checkCapability()

        assertThat(result.isAvailable).isFalse()
        assertThat(result.unavailableReason).contains("boom")
    }

    @Test
    fun `getLocalDeviceInfo returns failure when scope creation throws`() = runTest {
        whenever(wrapper.createControllerScope()).doThrow(IllegalStateException("no scope"))

        val result = repository.getLocalDeviceInfo(isController = true)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).hasMessageThat().contains("no scope")
    }

    @Test
    fun `startRanging emits Failure when no scope is cached`() = runTest {
        val params = OobParams(
            peerAddress = byteArrayOf(0x01, 0x02),
            channelNumber = 9,
            preambleIndex = 10,
            sessionKeyHex = "0102030405060708",
        )

        repository.startRanging(params).test {
            val state = awaitItem()
            assertThat(state).isInstanceOf(RangingState.Failure::class.java)
            awaitComplete()
        }
    }
}

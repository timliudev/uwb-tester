package com.example.uwbtest.data.uwb

import androidx.core.uwb.RangingMeasurement
import androidx.core.uwb.RangingPosition
import androidx.core.uwb.RangingResult
import androidx.core.uwb.UwbDevice
import com.example.uwbtest.domain.model.FailureReason
import com.example.uwbtest.domain.model.RangingState
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class RangingResultMapperTest {

    private lateinit var mapper: RangingResultMapper

    private val dummyDevice = UwbDevice.createForAddress(byteArrayOf(0x01, 0x02))

    @BeforeEach
    fun setUp() {
        mapper = RangingResultMapper()
    }

    @Test
    fun `RangingResultInitialized maps to Initializing`() {
        val result = RangingResult.RangingResultInitialized(dummyDevice)
        assertThat(mapper.map(result)).isEqualTo(RangingState.Initializing)
    }

    @Test
    fun `RangingResultPeerDisconnected maps to Disconnected`() {
        val result = RangingResult.RangingResultPeerDisconnected(dummyDevice, reason = 0)
        assertThat(mapper.map(result)).isEqualTo(RangingState.Disconnected)
    }

    @Test
    fun `RangingResultPosition with all values maps to Active`() {
        val position = RangingPosition(
            distance = RangingMeasurement(1.5f),
            azimuth = RangingMeasurement(30.0f),
            elevation = RangingMeasurement(5.0f),
            elapsedRealtimeNanos = 0L,
        )
        val result = RangingResult.RangingResultPosition(dummyDevice, position)

        val state = mapper.map(result, timestampMs = 12345L)

        assertThat(state).isEqualTo(RangingState.Active(1.5f, 30.0f, 5.0f, 12345L))
    }

    @Test
    fun `RangingResultPosition with null distance maps to Active with null distance`() {
        val position = RangingPosition(
            distance = null,
            azimuth = null,
            elevation = null,
            elapsedRealtimeNanos = 0L,
        )
        val result = RangingResult.RangingResultPosition(dummyDevice, position)

        val state = mapper.map(result, timestampMs = 0L) as RangingState.Active

        assertThat(state.distanceMeters).isNull()
        assertThat(state.azimuthDegrees).isNull()
        assertThat(state.elevationDegrees).isNull()
    }

    @Test
    fun `RangingResultPosition with partial measurements maps correctly`() {
        val position = RangingPosition(
            distance = RangingMeasurement(2.5f),
            azimuth = null,
            elevation = null,
            elapsedRealtimeNanos = 0L,
        )
        val result = RangingResult.RangingResultPosition(dummyDevice, position)

        val state = mapper.map(result, timestampMs = 0L) as RangingState.Active

        assertThat(state.distanceMeters).isEqualTo(2.5f)
        assertThat(state.azimuthDegrees).isNull()
        assertThat(state.elevationDegrees).isNull()
    }

    @Test
    fun `RangingResultPosition uses provided timestamp`() {
        val position = RangingPosition(null, null, null, 0L)
        val result = RangingResult.RangingResultPosition(dummyDevice, position)

        val state = mapper.map(result, timestampMs = 99999L) as RangingState.Active

        assertThat(state.timestampMs).isEqualTo(99999L)
    }

    @Test
    fun `RangingResultFailure keeps the reason code`() {
        listOf(0, 1, 3, 99).forEach { code ->
            val result = RangingResult.RangingResultFailure(dummyDevice, reason = code)

            val state = mapper.map(result)

            assertThat(state).isEqualTo(RangingState.Failure(FailureReason.SessionFailure(code)))
        }
    }
}

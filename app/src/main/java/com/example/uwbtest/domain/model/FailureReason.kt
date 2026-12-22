package com.example.uwbtest.domain.model

/** Why a ranging session failed. The UI turns this into localized text. */
sealed interface FailureReason {

    /** The single-use UWB session scope is gone; a new OOB exchange is needed. */
    data object SessionExpired : FailureReason

    /** The service was started without OOB parameters (e.g. after process death). */
    data object MissingOobParams : FailureReason

    /** UWB_RANGING is not granted. */
    data object PermissionNotGranted : FailureReason

    /** The UWB stack reported a failure with this `RangingResultFailure` reason code. */
    data class SessionFailure(val code: Int) : FailureReason

    /** The ranging flow threw. [detail] is the exception message, as the system wrote it. */
    data class RangingError(val detail: String?) : FailureReason
}

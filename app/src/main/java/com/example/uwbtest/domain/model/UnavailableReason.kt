package com.example.uwbtest.domain.model

/** Why UWB cannot be used on this device. The UI turns this into localized text. */
sealed interface UnavailableReason {

    data object NoHardware : UnavailableReason

    /** The hardware is there but the software layer reports unavailable. */
    data object SoftwareUnavailable : UnavailableReason

    data object PermissionNotGranted : UnavailableReason

    data class DisabledBySystem(val detail: String?) : UnavailableReason

    data class Unexpected(val detail: String?) : UnavailableReason
}

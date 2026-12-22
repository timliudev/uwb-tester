package com.example.uwbtest.presentation.component

import android.Manifest
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/**
 * 同時申請 UWB_RANGING 與 POST_NOTIFICATIONS 執行期權限。
 *
 * - [onGranted] 在 UWB_RANGING 已授予時呼叫（通知權限為 best-effort，不影響測距）。
 * - [onDenied]  在 UWB_RANGING 被拒絕時呼叫；permanentlyDenied 為 true 表示系統不會再顯示對話框。
 *
 * 首次進入畫面時自動申請一次；回傳的函式可再次申請（Retry）。
 */
@Composable
fun rememberPermissionRequester(
    onGranted: () -> Unit,
    onDenied: (permanentlyDenied: Boolean) -> Unit,
): () -> Unit {
    val activity = LocalActivity.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { results ->
            if (results[Manifest.permission.UWB_RANGING] == true) {
                onGranted()
            } else {
                // An empty map means the request was interrupted, not answered.
                onDenied(
                    results.isNotEmpty() &&
                        activity?.shouldShowRequestPermissionRationale(Manifest.permission.UWB_RANGING) == false,
                )
            }
        },
    )

    val request = remember(launcher) {
        {
            launcher.launch(
                arrayOf(Manifest.permission.UWB_RANGING, Manifest.permission.POST_NOTIFICATIONS),
            )
        }
    }

    LaunchedEffect(Unit) { request() }

    return request
}

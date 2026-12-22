package com.example.uwbtest.presentation.util

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** 待 UI 層解析的字串：資源 id 加上格式參數（讓 ViewModel 不需要 Context） */
data class UiMessage(
    @param:StringRes val resId: Int,
    val args: List<Any> = emptyList(),
)

@Composable
fun UiMessage.asString(): String = stringResource(resId, *args.toTypedArray())

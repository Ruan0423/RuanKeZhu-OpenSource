package com.ruankezhu.app.utilities

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState> { error("") }

fun SnackbarHostState?.displaySnackbar(
    message: String,
    coroutineScope: CoroutineScope
) {
    this?.currentSnackbarData?.dismiss()
    coroutineScope.launch {
        this@displaySnackbar?.showSnackbar(message, withDismissAction = true)
    }
}
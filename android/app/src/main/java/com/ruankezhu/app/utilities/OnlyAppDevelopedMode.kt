package com.ruankezhu.app.utilities

import androidx.compose.runtime.Composable

@Retention(AnnotationRetention.SOURCE)
@Target(
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.LOCAL_VARIABLE,
    AnnotationTarget.EXPRESSION,
    AnnotationTarget.PROPERTY
)
annotation class OnlyAppDevelopedMode

@Suppress("unused")
@OnlyAppDevelopedMode
fun disableComposableCode(block: @Composable () -> Unit) {
}

@Suppress("unused")
@OnlyAppDevelopedMode
fun disableCode(block: suspend () -> Unit) {
}

package com.ruankezhu.app.components

import androidx.compose.runtime.Composable

@Composable
fun BlockedContent(content: @Composable () -> Unit) {
    content()
}

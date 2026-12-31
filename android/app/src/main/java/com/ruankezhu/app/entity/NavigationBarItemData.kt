package com.ruankezhu.app.entity

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable

@Immutable
data class NavigationBarItemData<T : Any>(
    val destination: T,
    val name: String,
    @DrawableRes val iconRes: Int
)
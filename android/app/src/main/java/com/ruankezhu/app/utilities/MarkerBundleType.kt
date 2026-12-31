package com.ruankezhu.app.utilities

const val MARKER_BUNDLE_ADDRESS = "address"
const val MARKER_BUNDLE_LABEL = "label"
const val MARKER_BUNDLE_TYPE = "type"

enum class MarkerBundleType(val value: String) {
    LOCATION("location"), FAVORITE("favorite"), LAST_SIGNED("lastSigned");

    override fun toString(): String {
        return value
    }
}
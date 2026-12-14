package com.limelight.utils

import android.content.Context

/**
 * Moonlight V+ syncs settings to external storage in the background. Artemis KR has no such
 * sync, so the Crown database's change notifications are dropped here.
 */
object ConfigurationSyncScheduler {
    @JvmStatic
    fun requestSyncSoon(context: Context) {
        // No configuration sync in Artemis KR
    }
}

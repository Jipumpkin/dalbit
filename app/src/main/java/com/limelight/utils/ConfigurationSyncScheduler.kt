/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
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

/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting

import com.limelight.binding.input.advance_setting.share.CrownProfileShareManager

/** Display data for one Crown profile in the picker and its callers. */
data class CrownConfigChoice(
    val name: String,
    val elementCount: Int,
    val preview: CrownProfileShareManager.ProfilePreview?,
    val configId: Long = -1L,
    val isCurrent: Boolean = false,
    val isSelectable: Boolean = true
)

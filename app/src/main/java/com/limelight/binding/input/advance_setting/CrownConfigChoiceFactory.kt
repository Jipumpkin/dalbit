/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting

import com.limelight.binding.input.advance_setting.share.CrownProfileSchema
import com.limelight.binding.input.advance_setting.share.CrownProfileShareManager
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper

/** Builds the data consumed by the shared Crown profile picker. */
object CrownConfigChoiceFactory {
    @JvmStatic
    fun create(
        database: SuperConfigDatabaseHelper,
        configIds: List<Long>,
        currentConfigId: Long
    ): List<CrownConfigChoice> {
        // Current profile first, then the rest in their stored order.
        val orderedConfigIds = buildList {
            if (currentConfigId in configIds) add(currentConfigId)
            configIds.forEach { if (it != currentConfigId) add(it) }
        }
        return orderedConfigIds.map { configId ->
            val name = database.queryConfigAttribute(
                configId,
                CrownProfileSchema.CONFIG_NAME_KEY,
                "default"
            ) as? String ?: "default"
            // The built-in profile reads "Default" in every language
            val shownName = if (name == "default") "Default" else name
            val preview = runCatching {
                CrownProfileShareManager.parsePreview(database.exportConfig(configId))
            }.getOrNull()

            CrownConfigChoice(
                name = shownName,
                elementCount = database.queryAllElementIds(configId).size,
                preview = preview,
                configId = configId,
                isCurrent = configId == currentConfigId,
                isSelectable = configId != currentConfigId
            )
        }
    }
}

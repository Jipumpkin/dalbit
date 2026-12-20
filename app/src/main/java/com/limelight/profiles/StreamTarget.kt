package com.limelight.profiles

/**
 * The PC and app a stream (or a settings screen) is for: which [SettingsLayers] apply.
 * [appKey] is null when only the PC is known.
 */
class StreamTarget(val pcUuid: String, val appKey: String?) {
    val pcLayer: SettingsLayers.Layer get() = SettingsLayers.Layer.pc(pcUuid)
    val appLayer: SettingsLayers.Layer? get() = appKey?.let { SettingsLayers.Layer.app(it) }

    override fun equals(other: Any?) = other is StreamTarget && other.pcUuid == pcUuid && other.appKey == appKey
    override fun hashCode() = 31 * pcUuid.hashCode() + (appKey?.hashCode() ?: 0)
    override fun toString() = appKey ?: pcUuid

    companion object {
        /** An app of a PC; null without a PC. */
        @JvmStatic fun app(pcUuid: String?, appUuid: String?, appId: Int): StreamTarget? =
            if (pcUuid.isNullOrEmpty()) null else StreamTarget(pcUuid, ProfilesManager.appKey(pcUuid, appUuid, appId))

        /** A PC alone; null without a PC. */
        @JvmStatic fun pc(pcUuid: String?): StreamTarget? =
            if (pcUuid.isNullOrEmpty()) null else StreamTarget(pcUuid, null)
    }
}

package com.limelight.profiles;

import java.util.Map;
import java.util.UUID;

public class SettingsProfile {
    /** Settings that depend on the connection; tagged for networks. */
    public static final int KIND_NETWORK = 0;
    /** Settings that depend on what the stream is used for. */
    public static final int KIND_USAGE = 1;

    private UUID uuid;
    private String name;
    private long createdUtc;
    private long modifiedUtc;
    private Map<String, Object> options;
    // KIND_NETWORK or KIND_USAGE (profiles saved before kinds existed read as network)
    private int kind;

    // Per-network preset tags (bit = 1 << NetworkProfileDetector.PROFILE_*)
    private int networkMask;
    // Networks for which this profile is the default preset
    private int defaultNetworkMask;
    // The PC whose display preset list this profile is in, or null: the shared list, used by
    // every PC that has no list of its own (and the list a PC's own list starts from)
    private String pcUuid;

    private transient boolean isActive;

    public SettingsProfile(UUID uuid, String name, long createdUtc, long modifiedUtc, Map<String, Object> options) {
        this.uuid = uuid;
        this.name = name;
        this.createdUtc = createdUtc;
        this.modifiedUtc = modifiedUtc;
        this.options = options;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getCreatedUtc() {
        return createdUtc;
    }

    public long getModifiedUtc() {
        return modifiedUtc;
    }

    public void setModifiedUtc(long modifiedUtc) {
        this.modifiedUtc = modifiedUtc;
    }

    public Map<String, Object> getOptions() {
        return options;
    }

    public void setOptions(Map<String, Object> options) {
        this.options = options;
    }

    public int getKind() {
        return kind;
    }

    public void setKind(int kind) {
        this.kind = kind;
    }

    public int getNetworkMask() {
        return networkMask;
    }

    public void setNetworkMask(int networkMask) {
        this.networkMask = networkMask;
    }

    public int getDefaultNetworkMask() {
        return defaultNetworkMask;
    }

    public void setDefaultNetworkMask(int defaultNetworkMask) {
        this.defaultNetworkMask = defaultNetworkMask;
    }

    public String getPcUuid() {
        return pcUuid;
    }

    public void setPcUuid(String pcUuid) {
        this.pcUuid = pcUuid;
    }

    /** Whether this profile is in the list of the given PC (null: the shared list). */
    public boolean isOwnedBy(String pc) {
        return pc == null ? pcUuid == null : pc.equals(pcUuid);
    }

    public boolean isForNetwork(int networkProfile) {
        return (networkMask & (1 << networkProfile)) != 0;
    }

    public boolean isDefaultForNetwork(int networkProfile) {
        return (defaultNetworkMask & (1 << networkProfile)) != 0;
    }

    public boolean isActive() {
        return isActive;
    }

    public void setActive(boolean active) {
        isActive = active;
    }
}
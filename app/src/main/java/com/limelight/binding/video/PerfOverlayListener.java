package com.limelight.binding.video;

public interface PerfOverlayListener {
    void onPerfUpdate(final String text);

    /** True when someone (Control Deck stream info buttons) wants stats without the overlay. */
    default boolean wantsPerfStats() {
        return false;
    }

    /** Stream stats keyed by the Control Deck template tokens (Decoder, FPS, Network RTT, ...). */
    default void onPerfStats(java.util.Map<String, String> stats) {
    }

    /** The first video frame went to the screen; called once per decoder, off the UI thread. */
    default void onFirstFrameRendered() {
    }
}

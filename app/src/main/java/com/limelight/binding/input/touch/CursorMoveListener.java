package com.limelight.binding.input.touch;

/**
 * Reports cursor movement from touch input contexts so PanZoomHandler can keep
 * the zoomed viewport centered on the active cursor in trackpad / absolute touch modes.
 */
public interface CursorMoveListener {
    /** Cursor moved to an absolute normalized position within the stream [0..1]. */
    void onCursorPosition(float normX, float normY);

    /** Cursor moved by a relative delta in the given reference dimensions. */
    void onCursorDelta(float deltaX, float deltaY, float refWidth, float refHeight);
}

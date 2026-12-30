package com.limelight.utils;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.limelight.Game;
import com.limelight.LimeLog;
import com.limelight.preferences.PreferenceConfiguration;

public class PanZoomHandler {
    static private final float MAX_SCALE = 10.0f;

    private final Game game;
    private final View streamView;
    private final PreferenceConfiguration prefConfig;
    private boolean isTopMode;
    private final ScaleGestureDetector scaleGestureDetector;
    private final GestureDetector gestureDetector;
    private View parent;
    private float scaleFactor = 1.0f;
    private float childX, childY = 0;
    private float parentWidth, parentHeight = 0;
    private float childWidth, childHeight = 0;
    private boolean cursorFollowMode = false;
    private boolean isScaling = false;
    private float cursorNormX = 0.5f;
    private float cursorNormY = 0.5f;

    public PanZoomHandler(Context context, Game game, View streamView, View parent, PreferenceConfiguration prefConfig) {
        this.game = game;
        this.streamView = streamView;
        this.parent = parent;
        this.prefConfig = prefConfig;
        this.isTopMode = prefConfig.alignDisplayTopCenter;
        scaleGestureDetector = new ScaleGestureDetector(context, new ScaleListener());
        gestureDetector = new GestureDetector(context, new GestureListener());

        // Everything gets easier with 0,0 as the pivot point
        streamView.setPivotX(0);
        streamView.setPivotY(0);
    }

    public void setTopMode(boolean isTopMode) {
        if (this.isTopMode == isTopMode) return;
        this.isTopMode = isTopMode;
        if (scaleFactor > 1.0f && streamView.getWidth() > 0 && parent.getWidth() > 0) {
            childWidth = streamView.getWidth() * scaleFactor;
            childHeight = streamView.getHeight() * scaleFactor;
            parentWidth = parent.getWidth();
            parentHeight = parent.getHeight();
            float[] adjusted = constrainOffset(childX, childY, childWidth, childHeight, parentWidth, parentHeight, isTopMode);
            childX = adjusted[0];
            childY = adjusted[1];
            streamView.setX(childX);
            streamView.setY(childY);
        }
    }

    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * Clamps a scaled child view's top-left offset inside its parent viewport.
     */
    public static float[] constrainOffset(
            float childX,
            float childY,
            float childWidth,
            float childHeight,
            float parentWidth,
            float parentHeight,
            boolean isTopMode
    ) {
        float clampedX;
        if (parentWidth >= childWidth) {
            clampedX = (parentWidth - childWidth) / 2f;
        } else {
            float boundaryX = parentWidth - childWidth;
            clampedX = clamp(childX, boundaryX, 0f);
        }

        float clampedY;
        if (parentHeight >= childHeight) {
            clampedY = isTopMode ? 0f : (parentHeight - childHeight) / 2f;
        } else {
            float boundaryY = parentHeight - childHeight;
            clampedY = clamp(childY, boundaryY, 0f);
        }

        return new float[] { clampedX, clampedY };
    }

    /**
     * Computes the constrained (childX, childY) that centers the zoomed viewport on
     * the normalized cursor position (cursorNormX, cursorNormY) in [0..1].
     */
    public static float[] computeCursorFollowOffset(
            float cursorNormX,
            float cursorNormY,
            float scaleFactor,
            float baseWidth,
            float baseHeight,
            float parentWidth,
            float parentHeight,
            boolean isTopMode
    ) {
        float safeScale = clamp(scaleFactor, 1.0f, MAX_SCALE);
        float normX = clamp(cursorNormX, 0f, 1f);
        float normY = clamp(cursorNormY, 0f, 1f);
        float scaledWidth = baseWidth * safeScale;
        float scaledHeight = baseHeight * safeScale;
        float desiredX = parentWidth / 2f - normX * scaledWidth;
        float desiredY = parentHeight / 2f - normY * scaledHeight;
        return constrainOffset(desiredX, desiredY, scaledWidth, scaledHeight, parentWidth, parentHeight, isTopMode);
    }

    /**
     * Maps a point in parent (streamContainer) coordinates to unscaled stream coordinates.
     */
    public static float[] containerToStream(
            float containerX,
            float containerY,
            float scaleFactor,
            float childX,
            float childY
    ) {
        float safeScale = scaleFactor > 0f ? scaleFactor : 1.0f;
        return new float[] {
                (containerX - childX) / safeScale,
                (containerY - childY) / safeScale
        };
    }

    /**
     * Maps a dragging finger in absolute touch mode relative to its touch-down anchor,
     * avoiding feedback loops while the zoomed viewport pans to follow the cursor.
     */
    public static float[] anchorDeltaToStream(
            float anchorStreamX,
            float anchorStreamY,
            float anchorContainerX,
            float anchorContainerY,
            float containerX,
            float containerY,
            float scaleFactor,
            float streamWidth,
            float streamHeight
    ) {
        float safeScale = scaleFactor > 0f ? scaleFactor : 1.0f;
        float streamX = anchorStreamX + (containerX - anchorContainerX) / safeScale;
        float streamY = anchorStreamY + (containerY - anchorContainerY) / safeScale;
        if (streamWidth > 0f) {
            streamX = clamp(streamX, 0f, streamWidth);
        }
        if (streamHeight > 0f) {
            streamY = clamp(streamY, 0f, streamHeight);
        }
        return new float[] { streamX, streamY };
    }

    /**
     * Advances a normalized cursor position [0..1] by a relative mouse delta.
     */
    public static float[] advanceCursorNorm(
            float cursorNormX,
            float cursorNormY,
            float deltaX,
            float deltaY,
            float refWidth,
            float refHeight
    ) {
        float nextX = refWidth > 0f ? clamp(cursorNormX + deltaX / refWidth, 0f, 1f) : clamp(cursorNormX, 0f, 1f);
        float nextY = refHeight > 0f ? clamp(cursorNormY + deltaY / refHeight, 0f, 1f) : clamp(cursorNormY, 0f, 1f);
        return new float[] { nextX, nextY };
    }

    public void setCursorFollowMode(boolean enabled) {
        this.cursorFollowMode = enabled;
        // Disable single-finger double-tap quick-scale in cursor-follow mode so trackpad
        // double-tap-to-drag and rapid taps are never hijacked as zoom gestures.
        scaleGestureDetector.setQuickScaleEnabled(!enabled);
        if (enabled && scaleFactor > 1.0f) {
            applyCursorFollowOffset();
        }
    }

    public boolean isCursorFollowMode() {
        return cursorFollowMode;
    }

    public boolean isScaling() {
        return isScaling || scaleGestureDetector.isInProgress();
    }

    public void handleTouchEvent(MotionEvent motionEvent) {
        scaleGestureDetector.onTouchEvent(motionEvent);
        gestureDetector.onTouchEvent(motionEvent);
    }

    /**
     * Handles pinch-to-zoom only (without single-finger drag panning), returning true while
     * a pinch scale gesture is actively in progress.
     */
    public boolean handleScaleEvent(MotionEvent motionEvent) {
        scaleGestureDetector.onTouchEvent(motionEvent);
        return isScaling();
    }

    public void updateCursorPosition(float normX, float normY) {
        cursorNormX = clamp(normX, 0f, 1f);
        cursorNormY = clamp(normY, 0f, 1f);
        if (cursorFollowMode && scaleFactor > 1.0f) {
            applyCursorFollowOffset();
        }
    }

    public void updateCursorDelta(float deltaX, float deltaY, float refWidth, float refHeight) {
        float[] next = advanceCursorNorm(cursorNormX, cursorNormY, deltaX, deltaY, refWidth, refHeight);
        cursorNormX = next[0];
        cursorNormY = next[1];
        if (cursorFollowMode && scaleFactor > 1.0f) {
            applyCursorFollowOffset();
        }
    }

    /**
     * Updates normalized cursor position from a physical mouse absolute/hover event and
     * centers the zoomed viewport whenever scaleFactor > 1f (regardless of touch mode).
     */
    public void updatePhysicalMousePosition(float normX, float normY) {
        cursorNormX = clamp(normX, 0f, 1f);
        cursorNormY = clamp(normY, 0f, 1f);
        if (scaleFactor > 1.0f) {
            applyCursorFollowOffset();
        }
    }

    /**
     * Advances normalized cursor position from a physical mouse relative delta event and
     * centers the zoomed viewport whenever scaleFactor > 1f (regardless of touch mode).
     */
    public void updatePhysicalMouseDelta(float deltaX, float deltaY, float refWidth, float refHeight) {
        float[] next = advanceCursorNorm(cursorNormX, cursorNormY, deltaX, deltaY, refWidth, refHeight);
        cursorNormX = next[0];
        cursorNormY = next[1];
        if (scaleFactor > 1.0f) {
            applyCursorFollowOffset();
        }
    }

    private void applyCursorFollowOffset() {
        if (parent == null) {
            return;
        }
        updateDimensions();
        if (parentWidth <= 0f || parentHeight <= 0f || streamView.getWidth() <= 0 || streamView.getHeight() <= 0) {
            return;
        }
        float[] offset = computeCursorFollowOffset(
                cursorNormX,
                cursorNormY,
                scaleFactor,
                streamView.getWidth(),
                streamView.getHeight(),
                parentWidth,
                parentHeight,
                isTopMode
        );
        childX = offset[0];
        childY = offset[1];
        streamView.setX(childX);
        streamView.setY(childY);
    }

    private void updateDimensions() {
        childHeight = streamView.getHeight() * scaleFactor;
        childWidth = streamView.getWidth() * scaleFactor;
        parentWidth = parent.getWidth();
        parentHeight = parent.getHeight();
    }

    private void constrainToBounds() {
        updateDimensions();
        float[] constrained = constrainOffset(childX, childY, childWidth, childHeight, parentWidth, parentHeight, isTopMode);
        childX = constrained[0];
        childY = constrained[1];

        streamView.setX(childX);
        streamView.setY(childY);
    }

    public void handleSurfaceChange() {
        if (childWidth == 0 || parent == null) {
            // Retrieve parent, should handle both built-in display and external display
            parent = (View)streamView.getParent();
            return;
        }

        if (cursorFollowMode && scaleFactor > 1.0f) {
            applyCursorFollowOffset();
            return;
        }

        float prevChildWidth = childWidth;
        float prevChildHeight = childHeight;
        float prevParentWidth = parentWidth;
        float prevParentHeight = parentHeight;

        updateDimensions();

        float viewScaleX = childWidth / prevChildWidth;
        float viewScaleY = childHeight / prevChildHeight;

        float dPivotX1 = childX - prevParentWidth / 2;
        float dPivotY1 = childY - prevParentHeight / 2;

        float dPivotX2 = dPivotX1 * viewScaleX;
        float dPivotY2 = dPivotY1 * viewScaleY;

        childX = dPivotX2 + parentWidth / 2;
        childY = dPivotY2 + parentHeight / 2;

        streamView.setX(childX);
        streamView.setY(childY);

        constrainToBounds();
    }

    private class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        @Override
        public boolean onScaleBegin(ScaleGestureDetector detector) {
            isScaling = true;
            return true;
        }

        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            float newScaleFactor = scaleFactor * detector.getScaleFactor();
            newScaleFactor = Math.max(1, Math.min(newScaleFactor, MAX_SCALE)); // Apply minimum scale

            if (cursorFollowMode) {
                scaleFactor = newScaleFactor;
                streamView.setScaleX(scaleFactor);
                streamView.setScaleY(scaleFactor);
                if (scaleFactor > 1.0f) {
                    applyCursorFollowOffset();
                } else {
                    constrainToBounds();
                }
                return true;
            }

            // Calculate pivot point
            float focusX = detector.getFocusX();
            float focusY = detector.getFocusY();

            float dPivotX = (childX - focusX) / scaleFactor * newScaleFactor;
            float dPivotY = (childY - focusY) / scaleFactor * newScaleFactor;

            childX = focusX + dPivotX;
            childY = focusY + dPivotY;

            scaleFactor = newScaleFactor;

            streamView.setScaleX(scaleFactor);
            streamView.setScaleY(scaleFactor);

            streamView.setX(childX);
            streamView.setY(childY);

            constrainToBounds();
            return true;
        }

        @Override
        public void onScaleEnd(ScaleGestureDetector detector) {
            isScaling = false;
            game.updatePipAutoEnter();
        }
    }

    private class GestureListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
            childX = streamView.getX() - distanceX;
            childY = streamView.getY() - distanceY;

            streamView.setX(childX);
            streamView.setY(childY);

            constrainToBounds();
            return true;
        }
    }

    public void setInitialZoomAndPan(float scale, float offsetX, float offsetY) {
        this.scaleFactor = clamp(scale, 1.0f, MAX_SCALE);
        // apply to view
        streamView.setScaleX(scaleFactor);
        streamView.setScaleY(scaleFactor);
        this.childX = offsetX;
        this.childY = offsetY;
        streamView.setX(childX);
        streamView.setY(childY);
        if (parent != null) {
            updateDimensions();
            if (scaleFactor > 1.0f && childWidth > 0f && childHeight > 0f && parentWidth > 0f && parentHeight > 0f) {
                cursorNormX = clamp((parentWidth / 2f - childX) / childWidth, 0f, 1f);
                cursorNormY = clamp((parentHeight / 2f - childY) / childHeight, 0f, 1f);
            }
        }
    }

    public float getScaleFactor() { return scaleFactor; }
    public float getChildX() { return childX; }
    public float getChildY() { return childY; }
    public float getCursorNormX() { return cursorNormX; }
    public float getCursorNormY() { return cursorNormY; }
}

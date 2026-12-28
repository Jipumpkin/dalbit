package com.limelight.binding.input;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.limelight.R;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardLayoutController;
import com.limelight.preferences.PreferenceConfiguration;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** However the full keyboard is closed, it leaves no key held down on the PC. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, application = android.app.Application.class)
public class FullKeyboardCloseTest {
    private static final int CTRL = KeyEvent.KEYCODE_CTRL_LEFT;

    /** "+113" for a key down, "-113" for a key up. */
    private final List<String> sent = new ArrayList<>();
    private FrameLayout root;
    private KeyBoardLayoutController keyboard;

    @Before
    public void setUp() {
        // Otherwise every frame of the keyboard's way in pushes the clock on, past the time of a long press
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.StreamTheme);
        root = new FrameLayout(activity);
        PreferenceConfiguration config = new PreferenceConfiguration();
        config.stickyModifierKey = true;
        config.oscKeyboardOpacity = 90;
        config.onscreenKeyboardAlignMode = "center";
        keyboard = new Recorder(root, activity, config);
        keyboard.refreshLayout();
    }

    private class Recorder extends KeyBoardLayoutController {
        Recorder(FrameLayout layout, Context context, PreferenceConfiguration config) {
            super(layout, context, config);
        }

        @Override
        public void sendKeyEvent(KeyEvent event) {
            sent.add((event.getAction() == KeyEvent.ACTION_DOWN ? "+" : "-") + event.getKeyCode());
        }
    }

    private void touch(int keyCode, int action) {
        touch(String.valueOf(keyCode), action);
    }

    private void touch(String tag, int action) {
        View key = root.findViewWithTag(tag);
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, 1, 0);
        key.dispatchTouchEvent(event);
        event.recycle();
    }

    private static void pass(int ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    @Test
    public void closesOnlyWhileItIsUp() {
        assertFalse("never shown", keyboard.close());
        keyboard.show();
        assertTrue(keyboard.close());
        assertFalse(keyboard.shown);
        assertFalse("already on its way out", keyboard.close());
        pass(500);
        assertFalse(keyboard.close());
        assertEquals(Collections.emptyList(), sent);
    }

    @Test
    public void letsGoOfALockedModifier() {
        keyboard.show();
        touch(CTRL, MotionEvent.ACTION_DOWN);
        pass(400);
        touch(CTRL, MotionEvent.ACTION_UP);
        assertTrue("locked by the long press", keyboard.isModifierKeyPressed(CTRL));
        assertEquals(Collections.singletonList("+113"), sent);

        assertTrue(keyboard.close());
        assertFalse(keyboard.isModifierKeyPressed(CTRL));
        assertEquals(Arrays.asList("+113", "-113"), sent);
    }

    @Test
    public void itsOwnHideKeyAndTheMenuLetGoToo() {
        Runnable[] ways = {
                () -> { touch("hide", MotionEvent.ACTION_DOWN); touch("hide", MotionEvent.ACTION_UP); },
                keyboard::toggleVisibility,
        };
        for (Runnable way : ways) {
            sent.clear();
            keyboard.show();
            touch(CTRL, MotionEvent.ACTION_DOWN);
            pass(400);
            touch(CTRL, MotionEvent.ACTION_UP);
            assertTrue(keyboard.isModifierKeyPressed(CTRL));
            way.run();
            assertFalse(keyboard.shown);
            assertFalse(keyboard.isModifierKeyPressed(CTRL));
            assertEquals(Arrays.asList("+113", "-113"), sent);
            pass(500);
        }
    }

    @Test
    public void aFingerStillOnAModifierDoesNotLockIt() {
        keyboard.show();
        touch(CTRL, MotionEvent.ACTION_DOWN);
        pass(100);
        assertTrue(keyboard.close());
        pass(400);
        touch(CTRL, MotionEvent.ACTION_UP);
        assertFalse(keyboard.isModifierKeyPressed(CTRL));
        assertEquals(Arrays.asList("+113", "-113"), sent);
    }
}

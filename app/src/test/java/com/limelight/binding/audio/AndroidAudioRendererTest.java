package com.limelight.binding.audio;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class AndroidAudioRendererTest {

    @Test
    public void isAudioFxEnabledReflectsConstructorFlag() {
        Context context = ApplicationProvider.getApplicationContext();

        AndroidAudioRenderer fxDisabled = new AndroidAudioRenderer(context, false);
        assertFalse(fxDisabled.isAudioFxEnabled());

        AndroidAudioRenderer fxEnabled = new AndroidAudioRenderer(context, true);
        assertTrue(fxEnabled.isAudioFxEnabled());
    }

    @Test
    public void backlogSheddingUsesHysteresis() {
        Context context = ApplicationProvider.getApplicationContext();
        AndroidAudioRenderer renderer = new AndroidAudioRenderer(context, false);

        // Below high watermark: keep all frames
        assertFalse(renderer.shouldDropPendingAudio(0));
        assertFalse(renderer.shouldDropPendingAudio(15));
        assertFalse(renderer.shouldDropPendingAudio(24));

        // Hits high watermark (25 ms): begin draining
        assertTrue(renderer.shouldDropPendingAudio(25));

        // Above low watermark (10 ms): continue draining
        assertTrue(renderer.shouldDropPendingAudio(20));
        assertTrue(renderer.shouldDropPendingAudio(11));

        // Reaches low watermark (<= 10 ms): stop draining
        assertFalse(renderer.shouldDropPendingAudio(10));

        // Stays normal until high watermark is hit again
        assertFalse(renderer.shouldDropPendingAudio(15));
        assertFalse(renderer.shouldDropPendingAudio(24));
        assertTrue(renderer.shouldDropPendingAudio(30));
        assertFalse(renderer.shouldDropPendingAudio(5));
    }
}

package com.limelight;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.TypedArray;
import android.os.Bundle;

import com.limelight.ui.status.Notice;
import com.limelight.profiles.ProfilesManager;

public class ArtemisApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        com.limelight.ui.ThemeMode.apply(this);
        ProfilesManager profilesManager = ProfilesManager.getInstance();
        if (!profilesManager.load(this)) {
            Notice.failed(this, R.string.profile_manager_failed_to_load);
        }

        com.limelight.ui.glass.GlassLook.start(this);
        com.limelight.ui.glass.WallpaperState.start(this);
        com.limelight.ui.glass.liquid.UISensorPrime.start(this);

        // Dalbit: on phones every screen is landscape (Game applies it in its own orientation logic)
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                if (isPhone(activity) && !(activity instanceof Game) && !isTranslucent(activity)) {
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                }
                com.limelight.ui.ThemeMode.onCreated(activity);
                if (savedInstanceState == null && !(activity instanceof Game) && !isTranslucent(activity)) {
                    com.limelight.ui.glass.ScreenMotionKt.screenComes();
                }
            }
            @Override public void onActivityStarted(Activity activity) {
                if (activity instanceof Game) com.limelight.ui.glass.WallpaperState.onStreamStart();
            }
            @Override public void onActivityResumed(Activity activity) {
                com.limelight.ui.ThemeMode.onResumed(activity);
            }
            @Override public void onActivityPaused(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {
                if (activity instanceof Game) com.limelight.ui.glass.WallpaperState.onStreamStop();
            }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
            @Override public void onActivityDestroyed(Activity activity) {}
        });
    }

    /** One the screen below shows through: it has that one's orientation, and Android 8.0 closes the app if it asks for its own. */
    private static boolean isTranslucent(Activity activity) {
        TypedArray style = activity.obtainStyledAttributes(new int[]{android.R.attr.windowIsTranslucent});
        try {
            return style.getBoolean(0, false);
        } finally {
            style.recycle();
        }
    }

    /** A phone-sized screen (smallest width under 600dp), as opposed to a tablet. */
    public static boolean isPhone(Context context) {
        return context.getResources().getConfiguration().smallestScreenWidthDp < 600;
    }
}
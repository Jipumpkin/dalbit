// 참고 없음: PcView.java에서 분리한 네이티브 SplashScreenView 호스트(API 31+) 및 안전 타이머/생명주기 관리(Y6-Refactor).
package com.limelight.ui.intro

import android.animation.ValueAnimator
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.ViewGroup
import android.view.WindowInsets
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import com.limelight.LimeLog
import com.limelight.R
import com.limelight.ui.settings.SettingsOver

/**
 * Owns the cold-start [LaunchSplashState], safety hold timer, missing-view grace timer, and API 31+
 * [SplashScreenView] handoff/fade animation so [com.limelight.PcView] stays focused on PC management.
 */
class LaunchSplashHost @JvmOverloads constructor(
    private val activity: ComponentActivity,
    freshLaunch: Boolean,
    private val animationsEnabled: () -> Boolean = { systemAnimationsEnabled(activity) },
) {
    val state: LaunchSplashState
    private val minHoldMs: Long = LaunchSplashState.minHoldMs(Build.VERSION.SDK_INT, isGameApp(activity))
    private val handler = Handler(Looper.getMainLooper())
    private val startMs = SystemClock.elapsedRealtime()
    private var pendingSplashView: SplashScreenView? = null
    private var exitingSplashView: SplashScreenView? = null
    private var destroyed = false

    private val timeoutRunnable = Runnable { state.markTimeout() }
    private val releaseRunnable = Runnable {
        if (!destroyed && state.active) {
            proceedToExit()
        }
    }
    private val missingViewRunnable = Runnable {
        if (pendingSplashView == null && exitingSplashView == null && state.active) {
            state.markDismissed()
            LimeLog.info("LaunchSplash dismissed (no SplashScreenView, elapsed=${elapsedMs()}ms)")
        }
    }

    init {
        val restoringSettings = freshLaunch && SettingsOver.isRestoring(activity)
        val holdSplash = LaunchSplashState.shouldHold(
            isFreshLaunch = freshLaunch,
            alreadyShownThisProcess = IntroPrefs.hasPlayedOpeningThisProcess(),
            restoringSettings = restoringSettings,
        )
        if (freshLaunch) {
            IntroPrefs.markOpeningPlayedThisProcess()
        }
        state = LaunchSplashState(holdSplash)
    }

    fun areAnimationsEnabled(): Boolean = animationsEnabled()

    /** Registers ready/timeout timers and the API 31+ exit listener. Call once from `onCreate()`. */
    fun install() {
        if (state.active) {
            state.setOnReadyListener {
                handler.removeCallbacks(timeoutRunnable)
                val elapsed = elapsedMs()
                LimeLog.info("LaunchSplash ready in ${elapsed}ms (timeout=${state.timedOut}, minHold=${minHoldMs}ms)")
                val remaining = (minHoldMs - elapsed).coerceAtLeast(0L)
                if (remaining > 0L) {
                    handler.removeCallbacks(releaseRunnable)
                    handler.postDelayed(releaseRunnable, remaining)
                } else {
                    proceedToExit()
                }
            }
            handler.postDelayed(timeoutRunnable, LaunchSplashState.MAX_HOLD_MS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            activity.splashScreen.setOnExitAnimationListener { splashView ->
                if (destroyed || !state.active) {
                    splashView.remove()
                    return@setOnExitAnimationListener
                }
                handler.removeCallbacks(missingViewRunnable)
                splashView.setBackgroundColor(activity.getColor(R.color.splash_ground))
                splashView.fitsSystemWindows = false
                splashView.setPadding(0, 0, 0, 0)
                val lp = splashView.layoutParams
                if (lp != null) {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    if (lp is ViewGroup.MarginLayoutParams) {
                        lp.setMargins(0, 0, 0, 0)
                    }
                    splashView.layoutParams = lp
                }
                splashView.setOnApplyWindowInsetsListener { _, _ -> WindowInsets.CONSUMED }
                splashView.isClickable = true
                splashView.isFocusable = true
                pendingSplashView = splashView
                if (state.ready && elapsedMs() >= minHoldMs) {
                    startExitIfNeeded()
                }
            }
        }
    }

    private fun proceedToExit() {
        if (destroyed || !state.active) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (pendingSplashView != null) {
                startExitIfNeeded()
            } else if (exitingSplashView == null) {
                handler.removeCallbacks(missingViewRunnable)
                handler.postDelayed(missingViewRunnable, LaunchSplashState.MISSING_VIEW_GRACE_MS)
            }
        }
    }

    /** Cancels pending timers, animations, and listeners from `onDestroy()`. */
    fun destroy() {
        destroyed = true
        cancelTimers()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            pendingSplashView?.animate()?.cancel()
            pendingSplashView?.remove()
            pendingSplashView = null
            exitingSplashView?.animate()?.cancel()
            exitingSplashView?.remove()
            exitingSplashView = null
        }
        state.clearListeners()
    }

    private fun cancelTimers() {
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(releaseRunnable)
        handler.removeCallbacks(missingViewRunnable)
    }

    private fun startExitIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || pendingSplashView == null || exitingSplashView != null || destroyed) {
            return
        }
        cancelTimers()
        val view = pendingSplashView ?: return
        pendingSplashView = null
        exitingSplashView = view
        // Let the Compose shield drop for one frame underneath the opaque SplashScreenView so the
        // ready PC list is already rendered before the fade begins.
        state.markExiting()
        val fadeMs = LaunchSplashState.exitFadeMs(animationsEnabled())
        val beginFade = Runnable {
            if (exitingSplashView !== view || destroyed || activity.isDestroyed) {
                return@Runnable
            }
            if (fadeMs == 0L) {
                view.isClickable = false
                view.isFocusable = false
                view.remove()
                exitingSplashView = null
                state.markDismissed()
                LimeLog.info("LaunchSplash dismissed (api=${Build.VERSION.SDK_INT}, fade=0ms, elapsed=${elapsedMs()}ms)")
                return@Runnable
            }
            view.isClickable = false
            view.isFocusable = false
            view.animate()
                .alpha(0f)
                .setDuration(fadeMs)
                .withEndAction {
                    view.remove()
                    if (exitingSplashView === view) {
                        exitingSplashView = null
                    }
                    state.markDismissed()
                    LimeLog.info("LaunchSplash dismissed (api=${Build.VERSION.SDK_INT}, fade=${fadeMs}ms, elapsed=${elapsedMs()}ms)")
                }
                .start()
        }
        if (view.isAttachedToWindow) {
            view.postOnAnimation(beginFade)
        } else {
            beginFade.run()
        }
    }

    private fun elapsedMs(): Long = SystemClock.elapsedRealtime() - startMs
}

private fun isGameApp(activity: ComponentActivity): Boolean {
    val info = activity.applicationInfo
    @Suppress("DEPRECATION")
    return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.category == ApplicationInfo.CATEGORY_GAME) ||
        (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
}

private fun systemAnimationsEnabled(activity: ComponentActivity): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ValueAnimator.areAnimatorsEnabled()
    else Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

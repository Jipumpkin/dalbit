// 참고 없음: 네이티브 심플 스플래시(#111112 + 흰색 픽셀 D) + 시작 시 프리워밍 통합(Y6-Fix) 및 첫 실행 3장 온보딩(Y6).
package com.limelight.ui.intro

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState

/** Explicit cold-start lifecycle driving splash shielding, eager pre-warming, and reveal choreography. */
enum class StartupPhase {
    WARMING,
    EXITING,
    REVEALED,
}

/**
 * Whether the launch splash has fully cleared (`StartupPhase.REVEALED`).
 * Defaults to `true` in activities without a launch splash.
 */
val LocalStartupRevealed = staticCompositionLocalOf<() -> Boolean> { { true } }

/** Current stage of the app intro modal overlay. */
enum class IntroStage {
    NONE,
    ONBOARDING,
}

/** Three core onboarding cards shown once to brand-new users (and on replay from More/Help). */
enum class IntroStep {
    CONNECT_PC,
    CONTROL_DECK,
    QUICK_MENU,
}

/** Launch decision separating the eager-warmup splash hold from first-run onboarding. */
data class IntroDecision(
    val holdSplash: Boolean,
    val showOnboarding: Boolean,
) {
    val initialStage: IntroStage
        get() = if (showOnboarding) IntroStage.ONBOARDING else IntroStage.NONE
}

/**
 * Pure launch rule:
 * - Splash hold runs once per process on a fresh cold start (skipped on rotation, recreation, or settings restore).
 * - Onboarding shows only on a fresh launch when never completed, no paired PC exists, not restoring settings,
 *   and not a direct deep-link pairing flow.
 */
fun decideIntro(
    isFreshLaunch: Boolean,
    alreadyShownThisProcess: Boolean,
    restoringSettings: Boolean,
    onboardingDone: Boolean,
    hasPairedPc: Boolean,
    skipAutoOnboarding: Boolean = false,
): IntroDecision {
    val holdSplash = LaunchSplashState.shouldHold(
        isFreshLaunch = isFreshLaunch,
        alreadyShownThisProcess = alreadyShownThisProcess,
        restoringSettings = restoringSettings,
    )
    val showOnboarding = isFreshLaunch && !restoringSettings && !onboardingDone && !hasPairedPc && !skipAutoOnboarding
    return IntroDecision(holdSplash = holdSplash, showOnboarding = showOnboarding)
}

/** Returns true when a real (non-debug) PC is already paired, meaning this is an existing user. */
fun isExistingPairedPc(details: ComputerDetails, isDebugPc: Boolean): Boolean =
    !isDebugPc && details.pairState == PairState.PAIRED

/**
 * Shared state coordinating the launch splash (native `SplashScreenView` on API 31+ or Compose
 * fallback on API 24–30) with eager background pre-warming.
 */
@Stable
class LaunchSplashState(activeInitially: Boolean) {
    var phase by mutableStateOf(if (activeInitially) StartupPhase.WARMING else StartupPhase.REVEALED)
        private set

    val active: Boolean
        get() = phase != StartupPhase.REVEALED

    var ready by mutableStateOf(!activeInitially)
        private set

    val exiting: Boolean
        get() = phase == StartupPhase.EXITING

    val revealed: Boolean
        get() = phase == StartupPhase.REVEALED

    var timedOut by mutableStateOf(false)
        private set

    private var onReady: (() -> Unit)? = null
    private val onRevealed = mutableListOf<() -> Unit>()

    fun setOnReadyListener(listener: (() -> Unit)?) {
        onReady = listener
        if (active && ready && listener != null) {
            listener.invoke()
        }
    }

    /** Registers a one-shot callback invoked when [phase] enters [StartupPhase.REVEALED] (immediately if already revealed). */
    fun addOnRevealedListener(listener: () -> Unit) {
        if (revealed) {
            listener.invoke()
            return
        }
        onRevealed += listener
    }

    fun removeOnRevealedListener(listener: () -> Unit) {
        onRevealed.remove(listener)
    }

    fun clearListeners() {
        onReady = null
        onRevealed.clear()
    }

    /** Marks eager pre-warming complete so the splash fades out immediately. */
    fun markReady() {
        if (ready) return
        ready = true
        onReady?.invoke()
    }

    /** Called by the safety timer so the splash can never hang on slow or unusual devices. */
    fun markTimeout() {
        if (ready) return
        timedOut = true
        markReady()
    }

    /** Drops the opaque Compose shield once the splash starts fading out. */
    fun markExiting() {
        if (phase != StartupPhase.WARMING) return
        phase = StartupPhase.EXITING
    }

    /** Called once the splash fade-out finishes (or immediately when animations are off). */
    fun markDismissed() {
        ready = true
        if (phase == StartupPhase.REVEALED) {
            clearListeners()
            return
        }
        phase = StartupPhase.REVEALED
        val listeners = onRevealed.toList()
        clearListeners()
        listeners.forEach { it.invoke() }
    }

    companion object {
        const val GAME_OVERLAY_MIN_HOLD_MS = 2050L
        const val MAX_HOLD_MS = 3200L
        const val EXIT_FADE_MS = 180L
        const val MISSING_VIEW_GRACE_MS = 250L

        @JvmStatic
        fun minHoldMs(sdkInt: Int, isGameApp: Boolean): Long =
            if (sdkInt >= Build.VERSION_CODES.TIRAMISU && isGameApp) GAME_OVERLAY_MIN_HOLD_MS else 0L

        @JvmStatic
        fun shouldHold(
            isFreshLaunch: Boolean,
            alreadyShownThisProcess: Boolean,
            restoringSettings: Boolean,
        ): Boolean = isFreshLaunch && !alreadyShownThisProcess && !restoringSettings

        @JvmStatic
        fun exitFadeMs(animationsEnabled: Boolean): Long =
            if (animationsEnabled) EXIT_FADE_MS else 0L
    }
}

/** Isolated preference storage for onboarding completion and in-process splash tracking. */
object IntroPrefs {
    internal const val PREF_FILE = "dalbit_intro"
    internal const val KEY_ONBOARDING_DONE = "onboarding_done"
    private const val COMPUTER_DB_NAME = "computers4.db"

    @Volatile
    private var openingPlayedInProcess = false

    @JvmStatic
    fun hasPlayedOpeningThisProcess(): Boolean = openingPlayedInProcess

    @JvmStatic
    fun markOpeningPlayedThisProcess() {
        openingPlayedInProcess = true
    }

    internal fun resetOpeningForTests() {
        openingPlayedInProcess = false
    }

    fun isOnboardingDone(context: Context): Boolean =
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARDING_DONE, false)

    fun markOnboardingDone(context: Context) {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .apply()
    }

    /**
     * Read-only check against `computers4.db` without opening [com.limelight.computers.ComputerDatabaseManager]
     * (so cold start never creates DB files or triggers legacy migrations on the main thread).
     * Call from a background thread.
     */
    fun hasPairedPc(context: Context): Boolean {
        val dbFile = context.getDatabasePath(COMPUTER_DB_NAME)
        if (!dbFile.exists()) return false
        return runCatching {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT 1 FROM Computers WHERE ServerCert IS NOT NULL LIMIT 1", null).use { cursor ->
                    cursor.moveToFirst()
                }
            }
        }.getOrDefault(false)
    }
}

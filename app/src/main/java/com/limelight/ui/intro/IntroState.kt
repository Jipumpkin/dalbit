// 참고 없음: 시안 ui-prototype/y1/y1-5-intro.html 안 C(0.6초 병렬 오프닝 + 첫 실행 3장 온보딩 + 기존 사용자 자동 건너뛰기).
package com.limelight.ui.intro

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import kotlin.math.pow

/** Current stage of the app intro overlay (Option C). */
enum class IntroStage {
    NONE,
    OPENING,
    ONBOARDING,
}

/** Three core onboarding cards shown once to brand-new users (and on replay from More/Help). */
enum class IntroStep {
    CONNECT_PC,
    CONTROL_DECK,
    QUICK_MENU,
}

/** Cold-start intro decision separating the parallel brand opening from first-run onboarding. */
data class IntroDecision(
    val showOpening: Boolean,
    val showOnboarding: Boolean,
) {
    val initialStage: IntroStage
        get() = when {
            showOpening -> IntroStage.OPENING
            showOnboarding -> IntroStage.ONBOARDING
            else -> IntroStage.NONE
        }
}

/**
 * Pure decision rule for Option C:
 * - Opening plays once per process on a fresh launch when system animations are enabled.
 * - Onboarding shows only on a fresh launch when it has never been completed, no paired PC exists,
 *   and the launch is not a direct deep-link pairing flow.
 */
fun decideIntro(
    animationsEnabled: Boolean,
    onboardingDone: Boolean,
    hasPairedPc: Boolean,
    alreadyShownThisProcess: Boolean,
    isFreshLaunch: Boolean,
    skipAutoOnboarding: Boolean = false,
): IntroDecision {
    val showOpening = isFreshLaunch && !alreadyShownThisProcess && animationsEnabled
    val showOnboarding = isFreshLaunch && !onboardingDone && !hasPairedPc && !skipAutoOnboarding
    return IntroDecision(showOpening = showOpening, showOnboarding = showOnboarding)
}

/** Returns true when a real (non-debug) PC is already paired, meaning this is an existing user. */
fun isExistingPairedPc(details: ComputerDetails, isDebugPc: Boolean): Boolean =
    !isDebugPc && details.pairState == PairState.PAIRED

/** Timing curves for the 0.6s parallel brand opening (single linear 0..1 clock, zero recomposition). */
internal object IntroOpeningTiming {
    const val TOTAL_MS = 600L

    private const val PIXEL_STAGGER_END = 0.28f
    private const val PIXEL_RISE_SPAN = 0.24f
    private const val WORDMARK_START = 0.16f
    private const val WORDMARK_SPAN = 0.34f
    private const val FADE_OUT_START = 0.68f
    private const val MAX_VEIL_ALPHA = 0.84f

    private fun easeOutCubic(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return 1f - (1f - c).pow(3)
    }

    /** 0..1 entrance progress for pixel [index] out of [total] (last index is the floating bit). */
    fun pixelProgress(progress: Float, index: Int, total: Int): Float {
        val denom = (total - 1).coerceAtLeast(1)
        val start = (index.toFloat() / denom) * PIXEL_STAGGER_END
        return easeOutCubic((progress - start) / PIXEL_RISE_SPAN)
    }

    /** 0..1 entrance progress for the "Dalbit" wordmark. */
    fun wordmarkProgress(progress: Float): Float =
        easeOutCubic((progress - WORDMARK_START) / WORDMARK_SPAN)

    /** 0..1 opacity multiplier for the opening mark during the final fade-out. */
    fun markAlpha(progress: Float): Float {
        if (progress <= FADE_OUT_START) return 1f
        val t = ((progress - FADE_OUT_START) / (1f - FADE_OUT_START)).coerceIn(0f, 1f)
        return 1f - easeOutCubic(t)
    }

    /** Background dark veil opacity letting the chosen Y4 wallpaper glow subtly beneath the logo. */
    fun veilAlpha(progress: Float): Float = MAX_VEIL_ALPHA * markAlpha(progress)

    /** Subtle lift scale as the opening dissolves into the PC list. */
    fun contentScale(progress: Float): Float {
        if (progress <= FADE_OUT_START) return 1f
        val t = ((progress - FADE_OUT_START) / (1f - FADE_OUT_START)).coerceIn(0f, 1f)
        return 1f + 0.03f * easeOutCubic(t)
    }
}

/** Isolated preference storage for onboarding completion and in-process opening tracking. */
object IntroPrefs {
    internal const val PREF_FILE = "dalbit_intro"
    internal const val KEY_ONBOARDING_DONE = "onboarding_done"
    private const val COMPUTER_DB_NAME = "computers4.db"

    @Volatile
    private var openingPlayedInProcess = false

    fun hasPlayedOpeningThisProcess(): Boolean = openingPlayedInProcess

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

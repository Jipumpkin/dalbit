package com.limelight.ui.intro

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.limelight.TestLogSuppressor
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(
    sdk = [33],
    shadows = [com.limelight.shadows.ShadowMoonBridge::class, com.limelight.shadows.ShadowGameManager::class],
)
@RunWith(RobolectricTestRunner::class)
class IntroStateTest {
    private lateinit var context: Context

    companion object {
        @BeforeClass @JvmStatic fun suppressLogs() = TestLogSuppressor.install()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(IntroPrefs.PREF_FILE, Context.MODE_PRIVATE).edit().clear().commit()
        context.deleteDatabase("computers4.db")
        IntroPrefs.resetOpeningForTests()
    }

    // ---- LaunchSplashState -------------------------------------------------------------------

    @Test
    fun `fresh cold start holds splash until eager warmup finishes`() {
        var readyCalls = 0
        var revealedCalls = 0
        val state = LaunchSplashState(activeInitially = true)
        state.setOnReadyListener { readyCalls++ }
        state.addOnRevealedListener { revealedCalls++ }

        assertEquals(StartupPhase.WARMING, state.phase)
        assertTrue(state.active)
        assertFalse(state.ready)
        assertFalse(state.exiting)
        assertFalse(state.revealed)
        assertFalse(state.timedOut)

        state.markReady()
        assertEquals(StartupPhase.WARMING, state.phase)
        assertTrue(state.ready)
        assertFalse(state.exiting)
        assertFalse(state.revealed)
        assertFalse(state.timedOut)
        assertTrue(state.active)
        assertEquals(1, readyCalls)
        assertEquals(0, revealedCalls)

        // Idempotent second ready call
        state.markReady()
        assertEquals(1, readyCalls)

        state.markExiting()
        assertEquals(StartupPhase.EXITING, state.phase)
        assertTrue(state.exiting)
        assertTrue(state.active)
        assertFalse(state.revealed)
        assertEquals(0, revealedCalls)

        state.markDismissed()
        assertEquals(StartupPhase.REVEALED, state.phase)
        assertFalse(state.active)
        assertFalse(state.exiting)
        assertTrue(state.revealed)
        assertTrue(state.ready)
        assertEquals(1, revealedCalls)

        // Idempotent second dismiss does not double-fire listeners
        state.markDismissed()
        assertEquals(1, revealedCalls)

        // markExiting after dismissal is a no-op
        state.markExiting()
        assertFalse(state.exiting)
        assertEquals(StartupPhase.REVEALED, state.phase)

        // Listener added after REVEALED fires immediately
        var lateRevealCalls = 0
        state.addOnRevealedListener { lateRevealCalls++ }
        assertEquals(1, lateRevealCalls)
    }

    @Test
    fun `missing view grace constant is positive`() {
        assertTrue(LaunchSplashState.MISSING_VIEW_GRACE_MS in 100L..1000L)
    }

    @Test
    fun `timeout releases splash cleanly when warmup stalls`() {
        var readyCalls = 0
        val state = LaunchSplashState(activeInitially = true)
        state.setOnReadyListener { readyCalls++ }

        state.markTimeout()
        assertTrue(state.ready)
        assertTrue(state.timedOut)
        assertEquals(1, readyCalls)

        // Late completion after timeout is ignored
        state.markReady()
        assertEquals(1, readyCalls)
        assertTrue(state.timedOut)

        state.markDismissed()
        assertFalse(state.active)
    }

    @Test
    fun `listener attached after markReady fires immediately while active`() {
        val state = LaunchSplashState(activeInitially = true)
        state.markReady()

        var fired = false
        state.setOnReadyListener { fired = true }
        assertTrue(fired)
    }

    @Test
    fun `shouldHold skips rotation recreation same-process relaunch and settings restore`() {
        assertTrue(LaunchSplashState.shouldHold(isFreshLaunch = true, alreadyShownThisProcess = false, restoringSettings = false))
        assertFalse(LaunchSplashState.shouldHold(isFreshLaunch = false, alreadyShownThisProcess = false, restoringSettings = false))
        assertFalse(LaunchSplashState.shouldHold(isFreshLaunch = true, alreadyShownThisProcess = true, restoringSettings = false))
        assertFalse(LaunchSplashState.shouldHold(isFreshLaunch = true, alreadyShownThisProcess = false, restoringSettings = true))

        val inactive = LaunchSplashState(activeInitially = false)
        assertEquals(StartupPhase.REVEALED, inactive.phase)
        assertFalse(inactive.active)
        assertTrue(inactive.revealed)
        assertTrue(inactive.ready)
    }

    @Test
    fun `removed and cleared revealed listeners do not fire`() {
        val state = LaunchSplashState(activeInitially = true)
        var removedCalls = 0
        var clearedCalls = 0
        val removed: () -> Unit = { removedCalls++ }
        state.addOnRevealedListener(removed)
        state.removeOnRevealedListener(removed)
        state.addOnRevealedListener { clearedCalls++ }
        state.clearListeners()
        state.markDismissed()
        assertEquals(0, removedCalls)
        assertEquals(0, clearedCalls)
    }

    @Test
    fun `exit fade respects system animations setting and hold cap is 3200ms`() {
        assertEquals(3200L, LaunchSplashState.MAX_HOLD_MS)
        assertEquals(180L, LaunchSplashState.exitFadeMs(animationsEnabled = true))
        assertEquals(0L, LaunchSplashState.exitFadeMs(animationsEnabled = false))
    }

    @Test
    fun `minHoldMs holds API 33 plus game builds for overlay stabilization`() {
        assertEquals(LaunchSplashState.GAME_OVERLAY_MIN_HOLD_MS, LaunchSplashState.minHoldMs(sdkInt = 33, isGameApp = true))
        assertEquals(LaunchSplashState.GAME_OVERLAY_MIN_HOLD_MS, LaunchSplashState.minHoldMs(sdkInt = 36, isGameApp = true))
        assertEquals(2050L, LaunchSplashState.GAME_OVERLAY_MIN_HOLD_MS)
        assertEquals(0L, LaunchSplashState.minHoldMs(sdkInt = 33, isGameApp = false))
        assertEquals(0L, LaunchSplashState.minHoldMs(sdkInt = 32, isGameApp = true))
        assertTrue(LaunchSplashState.MAX_HOLD_MS > LaunchSplashState.GAME_OVERLAY_MIN_HOLD_MS)
    }

    // ---- decideIntro branches ----------------------------------------------------------------

    @Test
    fun `first run holds splash and shows onboarding`() {
        val decision = decideIntro(
            isFreshLaunch = true,
            alreadyShownThisProcess = false,
            restoringSettings = false,
            onboardingDone = false,
            hasPairedPc = false,
        )
        assertTrue(decision.holdSplash)
        assertTrue(decision.showOnboarding)
        assertEquals(IntroStage.ONBOARDING, decision.initialStage)
    }

    @Test
    fun `repeat launch holds splash and skips onboarding`() {
        val decision = decideIntro(
            isFreshLaunch = true,
            alreadyShownThisProcess = false,
            restoringSettings = false,
            onboardingDone = true,
            hasPairedPc = false,
        )
        assertTrue(decision.holdSplash)
        assertFalse(decision.showOnboarding)
        assertEquals(IntroStage.NONE, decision.initialStage)
    }

    @Test
    fun `existing user upgrade with paired pc skips onboarding automatically`() {
        val decision = decideIntro(
            isFreshLaunch = true,
            alreadyShownThisProcess = false,
            restoringSettings = false,
            onboardingDone = false,
            hasPairedPc = true,
        )
        assertTrue(decision.holdSplash)
        assertFalse(decision.showOnboarding)
        assertEquals(IntroStage.NONE, decision.initialStage)
    }

    @Test
    fun `recreation or settings restore skips both splash and onboarding`() {
        val recreated = decideIntro(
            isFreshLaunch = false,
            alreadyShownThisProcess = false,
            restoringSettings = false,
            onboardingDone = false,
            hasPairedPc = false,
        )
        assertFalse(recreated.holdSplash)
        assertFalse(recreated.showOnboarding)

        val restored = decideIntro(
            isFreshLaunch = true,
            alreadyShownThisProcess = false,
            restoringSettings = true,
            onboardingDone = false,
            hasPairedPc = false,
        )
        assertFalse(restored.holdSplash)
        assertFalse(restored.showOnboarding)
    }

    @Test
    fun `same process relaunch skips splash while preserving new-user onboarding`() {
        val newUser = decideIntro(
            isFreshLaunch = true,
            alreadyShownThisProcess = true,
            restoringSettings = false,
            onboardingDone = false,
            hasPairedPc = false,
        )
        assertFalse(newUser.holdSplash)
        assertTrue(newUser.showOnboarding)

        val existingUser = decideIntro(
            isFreshLaunch = true,
            alreadyShownThisProcess = true,
            restoringSettings = false,
            onboardingDone = true,
            hasPairedPc = false,
        )
        assertFalse(existingUser.holdSplash)
        assertFalse(existingUser.showOnboarding)
    }

    @Test
    fun `direct pairing link skips auto onboarding`() {
        val decision = decideIntro(
            isFreshLaunch = true,
            alreadyShownThisProcess = false,
            restoringSettings = false,
            onboardingDone = false,
            hasPairedPc = false,
            skipAutoOnboarding = true,
        )
        assertTrue(decision.holdSplash)
        assertFalse(decision.showOnboarding)
    }

    @Test
    fun `isExistingPairedPc ignores debug and unpaired computers`() {
        val pairedReal = ComputerDetails().apply { pairState = PairState.PAIRED }
        val unpairedReal = ComputerDetails().apply { pairState = PairState.NOT_PAIRED }
        val pairedDebug = ComputerDetails().apply { pairState = PairState.PAIRED }

        assertTrue(isExistingPairedPc(pairedReal, isDebugPc = false))
        assertFalse(isExistingPairedPc(unpairedReal, isDebugPc = false))
        assertFalse(isExistingPairedPc(pairedDebug, isDebugPc = true))
    }

    // ---- IntroPrefs & read-only SQLite check -------------------------------------------------

    @Test
    fun `onboarding completion persists in isolated prefs`() {
        assertFalse(IntroPrefs.isOnboardingDone(context))
        IntroPrefs.markOnboardingDone(context)
        assertTrue(IntroPrefs.isOnboardingDone(context))
    }

    @Test
    fun `hasPairedPc reads computers4 db without creating missing db`() {
        val dbFile = context.getDatabasePath("computers4.db")
        assertFalse(dbFile.exists())
        assertFalse(IntroPrefs.hasPairedPc(context))
        assertFalse("missing db must not be created", dbFile.exists())

        createTestComputerDb(withCert = false)
        assertFalse(IntroPrefs.hasPairedPc(context))

        context.deleteDatabase("computers4.db")
        createTestComputerDb(withCert = true)
        assertTrue(IntroPrefs.hasPairedPc(context))
    }

    private fun createTestComputerDb(withCert: Boolean) {
        val dbFile = context.getDatabasePath("computers4.db")
        dbFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS Computers(" +
                    "UUID TEXT PRIMARY KEY, ComputerName TEXT NOT NULL, Addresses TEXT NOT NULL, " +
                    "MacAddress TEXT, ServerCert TEXT)"
            )
            if (withCert) {
                db.execSQL(
                    "INSERT INTO Computers(UUID, ComputerName, Addresses, MacAddress, ServerCert) " +
                        "VALUES('pc-1', 'Test PC', '{}', NULL, X'010203')"
                )
            } else {
                db.execSQL(
                    "INSERT INTO Computers(UUID, ComputerName, Addresses, MacAddress, ServerCert) " +
                        "VALUES('pc-1', 'Unpaired PC', '{}', NULL, NULL)"
                )
            }
        }
    }
}

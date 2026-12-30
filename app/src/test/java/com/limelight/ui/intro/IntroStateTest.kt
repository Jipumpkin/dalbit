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

    // ---- decideIntro branches ----------------------------------------------------------------

    @Test
    fun `first run with animations plays opening then onboarding`() {
        val decision = decideIntro(
            animationsEnabled = true,
            onboardingDone = false,
            hasPairedPc = false,
            alreadyShownThisProcess = false,
            isFreshLaunch = true,
        )
        assertTrue(decision.showOpening)
        assertTrue(decision.showOnboarding)
        assertEquals(IntroStage.OPENING, decision.initialStage)
    }

    @Test
    fun `first run with animations off skips opening and goes straight to onboarding`() {
        val decision = decideIntro(
            animationsEnabled = false,
            onboardingDone = false,
            hasPairedPc = false,
            alreadyShownThisProcess = false,
            isFreshLaunch = true,
        )
        assertFalse(decision.showOpening)
        assertTrue(decision.showOnboarding)
        assertEquals(IntroStage.ONBOARDING, decision.initialStage)
    }

    @Test
    fun `repeat launch skips onboarding but plays opening when animations are on`() {
        val decision = decideIntro(
            animationsEnabled = true,
            onboardingDone = true,
            hasPairedPc = false,
            alreadyShownThisProcess = false,
            isFreshLaunch = true,
        )
        assertTrue(decision.showOpening)
        assertFalse(decision.showOnboarding)
        assertEquals(IntroStage.OPENING, decision.initialStage)
    }

    @Test
    fun `repeat launch with animations off skips everything`() {
        val decision = decideIntro(
            animationsEnabled = false,
            onboardingDone = true,
            hasPairedPc = false,
            alreadyShownThisProcess = false,
            isFreshLaunch = true,
        )
        assertFalse(decision.showOpening)
        assertFalse(decision.showOnboarding)
        assertEquals(IntroStage.NONE, decision.initialStage)
    }

    @Test
    fun `existing user upgrade with paired pc skips onboarding automatically`() {
        val withAnim = decideIntro(
            animationsEnabled = true,
            onboardingDone = false,
            hasPairedPc = true,
            alreadyShownThisProcess = false,
            isFreshLaunch = true,
        )
        assertTrue(withAnim.showOpening)
        assertFalse(withAnim.showOnboarding)

        val noAnim = decideIntro(
            animationsEnabled = false,
            onboardingDone = false,
            hasPairedPc = true,
            alreadyShownThisProcess = false,
            isFreshLaunch = true,
        )
        assertFalse(noAnim.showOpening)
        assertFalse(noAnim.showOnboarding)
        assertEquals(IntroStage.NONE, noAnim.initialStage)
    }

    @Test
    fun `relaunch in same process or restored instance skips opening`() {
        val sameProcess = decideIntro(
            animationsEnabled = true,
            onboardingDone = true,
            hasPairedPc = false,
            alreadyShownThisProcess = true,
            isFreshLaunch = true,
        )
        assertFalse(sameProcess.showOpening)
        assertFalse(sameProcess.showOnboarding)

        val restored = decideIntro(
            animationsEnabled = true,
            onboardingDone = false,
            hasPairedPc = false,
            alreadyShownThisProcess = false,
            isFreshLaunch = false,
        )
        assertFalse(restored.showOpening)
        assertFalse(restored.showOnboarding)
    }

    @Test
    fun `direct pairing link skips auto onboarding`() {
        val decision = decideIntro(
            animationsEnabled = true,
            onboardingDone = false,
            hasPairedPc = false,
            alreadyShownThisProcess = false,
            isFreshLaunch = true,
            skipAutoOnboarding = true,
        )
        assertTrue(decision.showOpening)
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

    // ---- IntroOpeningTiming ------------------------------------------------------------------

    @Test
    fun `opening timing lasts 600ms and settles cleanly`() {
        assertEquals(600L, IntroOpeningTiming.TOTAL_MS)
        assertEquals(0f, IntroOpeningTiming.pixelProgress(0f, 12, 13), 0.001f)
        assertEquals(0f, IntroOpeningTiming.wordmarkProgress(0f), 0.001f)
        assertEquals(1f, IntroOpeningTiming.markAlpha(0.5f), 0.001f)
        assertTrue(IntroOpeningTiming.veilAlpha(0f) > 0.7f)

        assertEquals(1f, IntroOpeningTiming.pixelProgress(0.6f, 0, 13), 0.001f)
        assertEquals(1f, IntroOpeningTiming.pixelProgress(0.6f, 12, 13), 0.001f)
        assertEquals(1f, IntroOpeningTiming.wordmarkProgress(0.6f), 0.001f)

        assertEquals(0f, IntroOpeningTiming.markAlpha(1f), 0.001f)
        assertEquals(0f, IntroOpeningTiming.veilAlpha(1f), 0.001f)
        assertEquals(1.03f, IntroOpeningTiming.contentScale(1f), 0.001f)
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

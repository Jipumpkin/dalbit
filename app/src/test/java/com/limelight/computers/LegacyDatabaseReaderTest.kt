package com.limelight.computers

import android.app.Application
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LegacyDatabaseReaderTest {
    @Test
    fun missingLegacyDatabasesReturnEmptyWithoutCreatingFiles() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(context.getDatabasePath("computers.db").exists())
        assertFalse(context.getDatabasePath("computers2.db").exists())
        assertFalse(context.getDatabasePath("computers3.db").exists())

        assertTrue(LegacyDatabaseReader.migrateAllComputers(context).isEmpty())
        assertTrue(LegacyDatabaseReader2.migrateAllComputers(context).isEmpty())
        assertTrue(LegacyDatabaseReader3.migrateAllComputers(context).isEmpty())

        assertFalse(context.getDatabasePath("computers.db").exists())
        assertFalse(context.getDatabasePath("computers2.db").exists())
        assertFalse(context.getDatabasePath("computers3.db").exists())
    }
}

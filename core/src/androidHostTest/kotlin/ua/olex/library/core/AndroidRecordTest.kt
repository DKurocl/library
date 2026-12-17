package ua.olex.library.core

import app.cash.sqldelight.db.SqlDriver
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The record scenarios on the phone's driver (the platform SQLite through Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidRecordTest : RecordScenarios() {
    override fun driver(): SqlDriver = androidDriver(RuntimeEnvironment.getApplication(), null)
}

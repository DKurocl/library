package ua.olex.library.core

import app.cash.sqldelight.db.SqlDriver
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** The record scenarios on the PC's driver (SQLite over JDBC), plus a database file that is closed and opened again. */
class JvmRecordTest : RecordScenarios() {
    override fun driver(): SqlDriver = memoryDriver()

    @Test fun aDatabaseFileKeepsTheRecordAcrossRestarts() {
        val file = Files.createTempDirectory("library").resolve("library.db")
        val first = fileDriver(file.toString())
        val id = Library(first, "pc", { 1_000 }).add(Kind.BOOK, "Piranesi", Edit.Rating(5))
        first.close()
        val again = fileDriver(file.toString())
        assertEquals(5, Library(again, "pc", { 2_000 }).item(id)!!.rating)
        again.close()
    }
}

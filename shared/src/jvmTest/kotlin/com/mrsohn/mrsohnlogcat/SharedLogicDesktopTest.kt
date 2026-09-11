package com.mrsohn.mrsohnlogcat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharedLogicDesktopTest {

    private val sampleLines = listOf(
        "09-11 10:00:00.001  1234  1234 I MyTag: hello",
        "09-11 10:00:00.002  1234  1235 E MyTag: boom",
        "09-11 10:00:00.003  5678  5678 D Other: something"
    )

    private fun idsFrom(repo: JvmLogRepository): List<Long> =
        sampleLines.map { line ->
            val entry = repo.parseLogLine(line)
            assertNotNull(entry, "expected '$line' to parse")
            entry.id
        }

    @Test
    fun `ids are strictly increasing within a repository`() {
        val ids = idsFrom(JvmLogRepository("adb"))
        assertEquals(ids.sorted(), ids)
        assertEquals(ids.size, ids.distinct().size)
    }

    /**
     * The repository is recreated whenever the adb path changes, but entries from the previous
     * one can still be held by an in-flight filter pass. A per-instance id counter would restart
     * at 0 and hand out ids that are still live LazyColumn keys.
     */
    @Test
    fun `ids do not collide across repository instances`() {
        val first = idsFrom(JvmLogRepository("adb"))
        val second = idsFrom(JvmLogRepository("/some/other/adb"))

        assertTrue(second.min() > first.max(), "expected $second to continue past $first")
        assertEquals(first.size + second.size, (first + second).distinct().size)
    }
}

package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {
    private val day = 86_400_000L
    private val now = 1_000 * day
    private val new = AutoBackupState("content://folder", "Cimaise \"backups\"")

    @Test
    fun `is due at once, then every week`() {
        assertTrue(new.isDue(now))
        val saved = new.saved("a", now)
        assertFalse(saved.hasFailed)
        assertFalse(saved.isDue(now))
        assertFalse(saved.isDue(now + 7 * day - 1))
        assertTrue(saved.isDue(now + 7 * day))
    }

    @Test
    fun `tries again the day after a failure`() {
        val failed = new.saved("a", now).failed(now + 7 * day)
        assertTrue(failed.hasFailed)
        assertEquals(now, failed.savedAt)
        assertFalse(failed.isDue(now + 7 * day + 1))
        assertTrue(failed.isDue(now + 8 * day))
        assertTrue(new.failed(now).hasFailed)
        assertFalse(failed.saved("b", now + 8 * day).hasFailed)
    }

    @Test
    fun `does not wait for years when the clock was wrong`() {
        assertTrue(new.saved("a", now + 900 * day).isDue(now))
        assertTrue(new.saved("a", now).failed(now + 900 * day).isDue(now + 8 * day))
    }

    @Test
    fun `reads back what it wrote`() {
        val state = new.saved("content://a", now).saved("content://b", now + 1).failed(now + 2)
        assertEquals(state, AutoBackupState.decode(state.encode()))
        assertEquals(new, AutoBackupState.decode(new.encode()))
        assertNull(AutoBackupState.decode(""))
        assertNull(AutoBackupState.decode("{}"))
    }
}

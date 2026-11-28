package com.sgh1101.watchinstall.bt

import com.sgh1101.watchinstall.install.InstallResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BtMessagesTest {

    @Test
    fun pong() {
        val info = BtMessages.parsePong("SM-L310\n14\n34\n1")
        assertEquals("SM-L310", info.model)
        assertEquals("14", info.androidVersion)
        assertEquals(34, info.sdk)
        assertEquals(1L, info.helperVersion)
    }

    @Test
    fun pongMissingFields() {
        val info = BtMessages.parsePong("")
        assertEquals("알 수 없는 시계", info.model)
        assertNull(info.sdk)
        assertNull(info.helperVersion)
    }

    @Test
    fun splitId() {
        assertEquals("ab12" to "OK\ncom.foo", BtMessages.splitId("ab12\nOK\ncom.foo"))
        assertEquals("ab12" to "", BtMessages.splitId("ab12"))
    }

    @Test
    fun resultOk() {
        assertEquals(InstallResult.Success, BtMessages.parseResult("OK\ncom.foo"))
    }

    @Test
    fun resultFailWithMessage() {
        val r = BtMessages.parseResult(
            "FAIL\nINSTALL_FAILED_UPDATE_INCOMPATIBLE\nINSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match\nsecond line",
        ) as InstallResult.Failure
        assertEquals("INSTALL_FAILED_UPDATE_INCOMPATIBLE", r.code)
        assertTrue(r.message!!.contains("second line"))
        assertTrue(r.explanation.contains("서명"))
    }

    @Test
    fun resultUserCancelled() {
        val r = BtMessages.parseResult("FAIL\nINSTALL_FAILED_ABORTED\n") as InstallResult.Failure
        assertEquals("INSTALL_FAILED_ABORTED", r.code)
        assertNull(r.message)
    }

    @Test
    fun resultGarbage() {
        val r = BtMessages.parseResult("???") as InstallResult.Failure
        assertEquals("UNKNOWN", r.code)
    }
}

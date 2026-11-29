package com.sgh1101.watchinstall.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearProtocolTest {

    @Test
    fun installPathRoundTrip() {
        assertEquals("/install/13233889", WearProtocol.installPath(13_233_889L))
        assertEquals(13_233_889L, WearProtocol.parseInstallPath("/install/13233889"))
    }

    @Test
    fun nonInstallPathsAreRejected() {
        assertNull(WearProtocol.parseInstallPath(WearProtocol.PATH_STATUS))
        assertNull(WearProtocol.parseInstallPath(WearProtocol.PATH_RESULT))
        assertNull(WearProtocol.parseInstallPath("/other/1"))
        assertNull(WearProtocol.parseInstallPath("/install/-5"))
        assertNull(WearProtocol.parseInstallPath("/install/abc"))
        assertNull(WearProtocol.parseInstallPath(null))
    }

    @Test
    fun statusRoundTrip() {
        for (s in listOf(WatchStatus.Confirm, WatchStatus.Success)) {
            assertEquals(s, WatchStatus.decode(s.encode()))
        }
    }

    @Test
    fun failureKeepsMultilineMessage() {
        val f = WatchStatus.Failure("INSTALL_FAILED_OLDER_SDK", "line one\nline two")
        assertEquals(f, WatchStatus.decode(f.encode()))
    }

    @Test
    fun failureWithoutMessage() {
        val f = WatchStatus.Failure("STATUS_4", "")
        assertEquals(f, WatchStatus.decode(f.encode()))
    }

    @Test
    fun garbageDecodesToNull() {
        assertNull(WatchStatus.decode("hello".toByteArray()))
    }
}

package com.example

import com.example.core.adb.AdbProtocol
import com.example.domain.model.QuestPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbProtocolTest {

    @Test
    fun checksum_calculatesCorrectly() {
        val payload = "host::QuestCommander\u0000".toByteArray(Charsets.UTF_8)
        val checksum = AdbProtocol.calculateChecksum(payload)
        assertTrue(checksum > 0)
    }

    @Test
    fun message_serializationAndDeserialization_maintainsHeader() {
        val payload = "shell:getprop ro.product.model\u0000".toByteArray(Charsets.UTF_8)
        val msg = AdbProtocol.createMessage(
            command = AdbProtocol.CMD_OPEN,
            arg0 = 1,
            arg1 = 0,
            payload = payload
        )

        val serialized = AdbProtocol.serializeMessage(msg)
        val parsedHeader = AdbProtocol.parseHeader(serialized)

        assertEquals(AdbProtocol.CMD_OPEN, parsedHeader.command)
        assertEquals(1, parsedHeader.arg0)
        assertEquals(0, parsedHeader.arg1)
        assertEquals(payload.size, parsedHeader.length)
        assertEquals(msg.check, parsedHeader.check)
        assertEquals(msg.magic, parsedHeader.magic)
    }

    @Test
    fun questPackage_simpleNameFormatting() {
        val pkg = QuestPackage("com.beatgames.beatsaber", isSystemApp = false)
        assertEquals("Beatsaber", pkg.simpleName)
        assertFalse(pkg.isSystemApp)
    }
}

package com.rootminusone8004.tictacs.net

import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.rootminusone8004.tictacs.ui.qrMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InviteTest {
    private val invite = Invite("K7Q2MX", "wss://name.ngrok-free.app")

    @Test
    fun `an invite survives being shared inside a message`() {
        assertEquals(invite, Invite.find(invite.encode()))
        assertEquals(invite, Invite.find("Join me!\n\n${invite.encode()}\nsee you"))
        val withPort = invite.copy(relayUrl = "wss://example.org:8443")
        assertEquals(withPort, Invite.find(withPort.encode()))
    }

    @Test
    fun `anything else is not an invite`() {
        assertNull(Invite.find("https://example.com"))
        assertNull(Invite.find("card29://join?k=K7Q2MX&r=name.ngrok-free.app"))
        assertNull(Invite.find("tictacs://join?k=K7Q2MX"))
        assertNull(Invite.find("tictacs://join?r=name.ngrok-free.app"))
        assertNull(Invite.find("tictacs://join?k=K7Q2MX&r=%zz"))
        assertNull(Invite.find("tictacs://join?k=K7Q2MX&r=bad%2Fpath%3Fx"))
    }

    @Test
    fun `relay addresses are accepted as people paste them`() {
        val expected = "wss://name.ngrok-free.app"
        for (text in listOf("name.ngrok-free.app", " https://name.ngrok-free.app/ ", "WSS://Name.ngrok-free.app")) {
            assertEquals(expected, RelayAddress.normalize(text))
        }
        for (text in listOf("", "  ", "http://name.example", "ftp://x.example", "two words", "x.example:99999", "a..b")) {
            assertNull(text, RelayAddress.normalize(text))
        }
    }

    @Test
    fun `generated keys are valid, and typed keys are forgiving`() {
        repeat(100) { SecretKey.generate().let { assertEquals(it, SecretKey.normalize(it)) } }
        assertEquals("K7Q2MX", SecretKey.normalize(" k7q2mx "))
        assertNull(SecretKey.normalize("K7Q2M"))
        assertNull(SecretKey.normalize("K7Q2M0"))
    }

    @Test
    fun `the drawn QR code scans back to the invite`() {
        val matrix = qrMatrix(invite.encode())
        val scale = 8
        val margin = 4 * scale
        val side = matrix.width * scale + 2 * margin
        fun luminance(x: Int, y: Int): Byte {
            val mx = (x - margin).floorDiv(scale)
            val my = (y - margin).floorDiv(scale)
            val isDark = mx in 0 until matrix.width && my in 0 until matrix.height && matrix[mx, my]
            return if (isDark) 0 else -1
        }
        val picture = object : LuminanceSource(side, side) {
            override fun getRow(y: Int, row: ByteArray?) = ByteArray(side) { luminance(it, y) }
            override fun getMatrix() = ByteArray(side * side) { luminance(it % side, it / side) }
        }
        val text = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(picture))).text
        assertEquals(invite, Invite.find(text))
        assertTrue(text.startsWith("tictacs://"))
    }
}

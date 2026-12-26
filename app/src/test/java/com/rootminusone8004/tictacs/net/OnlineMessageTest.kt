package com.rootminusone8004.tictacs.net

import com.rootminusone8004.tictacs.game.Player
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineMessageTest {

    @Test
    fun `every message survives the trip`() {
        val messages = listOf(
            OnlineMessage.Hello("abc"),
            OnlineMessage.Hello("abc", claimedRound = 2),
            OnlineMessage.State(1, true, listOf(40), listOf(0, 1, 0), turnMsLeft = 0, forfeitedBy = Player.X),
            OnlineMessage.State(3, hostIsX = false, moves = listOf(40, 36, 0), score = listOf(1, 2, 0), turnMsLeft = 90_000),
            OnlineMessage.Claim(3, 12),
            OnlineMessage.Play(3, 12, 80),
            OnlineMessage.PlayAgain(3),
            OnlineMessage.Refused(LinkFailure.GAME_FULL),
            OnlineMessage.Bye,
        )
        for (message in messages) assertEquals(message, OnlineMessage.decode(message.encode()))
    }

    @Test
    fun `nonsense is ignored`() {
        for (text in listOf("", "hello", "[]", "{}", """{"t":"dance"}""", """{"t":"play","n":1}""",
            """{"t":"state","round":1,"hostX":true,"moves":["a"],"score":[0,0,0]}""",
            """{"t":"state","round":1,"hostX":true,"moves":[],"score":[]}""", """{"t":"refused","reason":"?"}""")) {
            assertNull(text, OnlineMessage.decode(text.toByteArray()))
        }
    }

    @Test
    fun `only the secret key opens a message`() {
        val keys = RelayKeys.derive("K7Q2MX")
        val same = RelayKeys.derive("K7Q2MX")
        val other = RelayKeys.derive("K7Q2MY")
        assertEquals(keys.room, same.room)
        // The web version must find the same room: web/web.test.js checks the same value.
        assertEquals("6e0d702edcda046db2602c4fade8283d", keys.room)
        assertNotEquals(keys.room, other.room)
        assertFalse(keys.room.contains("K7Q2MX", ignoreCase = true))

        val plain = "hello".toByteArray()
        val sealed = keys.seal(plain)
        assertArrayEquals(plain, same.open(sealed))
        assertNull(other.open(sealed))
        assertNull(keys.open(sealed.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() }))
        assertNull(keys.open(ByteArray(3)))
    }
}

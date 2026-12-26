package com.rootminusone8004.tictacs.viewmodel

import androidx.lifecycle.ViewModelStore
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.game.Outcome
import com.rootminusone8004.tictacs.game.Player
import com.rootminusone8004.tictacs.net.Invite
import com.rootminusone8004.tictacs.net.LinkFailure
import com.rootminusone8004.tictacs.net.LinkStatus
import com.rootminusone8004.tictacs.net.OnlineStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Two phones play through the real relay script, on this computer. */
@OptIn(ExperimentalCoroutinesApi::class)
class OnlineViewModelTest {

    private class FakeStore : OnlineStore {
        override var relay = ""
        override var match: String? = null
    }

    /** One phone. [kill] is the app being swiped away; [disk] is what survives that. */
    private inner class Phone(val disk: FakeStore = FakeStore(), private val turnMs: Long = TURN_MS) {
        private val store = ViewModelStore()
        val vm = OnlineViewModel(disk, claimAfterMs = 200, turnMs = turnMs, tickMs = 10).also { store.put("online", it) }
        val match get() = checkNotNull(vm.uiState.value.match)

        init {
            phones += this
        }

        fun kill() = store.clear()

        fun restarted(): Phone {
            kill()
            return Phone(disk, turnMs)
        }
    }

    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val phones = mutableListOf<Phone>()
    private val port = ServerSocket(0).use { it.localPort }
    private val url = "ws://127.0.0.1:$port"
    private var relay: Process? = null

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() {
        runBlocking(main) { phones.forEach { it.kill() } }
        stopRelay()
        Dispatchers.resetMain()
        main.close()
    }

    private fun startRelay() {
        val hasPython = try {
            ProcessBuilder("python3", "--version").start().waitFor(5, TimeUnit.SECONDS)
        } catch (_: IOException) {
            false
        }
        assumeTrue("Python is not installed", hasPython)
        // The tests run in app/.
        val script = File("../relay/tictacs_relay.py")
        val process = ProcessBuilder("python3", "-u", script.path, "--port", "$port").redirectErrorStream(true).start()
        relay = process
        val line = process.inputStream.bufferedReader().readLine().orEmpty()
        assertTrue("the relay did not start: $line", "listening" in line)
    }

    private fun stopRelay() {
        relay?.destroy()
        relay?.waitFor(5, TimeUnit.SECONDS)
    }

    private suspend fun waitFor(what: String, condition: () -> Boolean) {
        try {
            withTimeout(15_000) { while (!condition()) delay(10) }
        } catch (e: TimeoutCancellationException) {
            throw AssertionError("Timed out waiting for: $what. " + phones.map { it.vm.uiState.value.match }, e)
        }
    }

    private suspend fun connect(hostMovesFirst: Boolean = true, turnMs: Long = TURN_MS): Pair<Phone, Phone> {
        val host = Phone(turnMs = turnMs)
        host.vm.host(url, hostMovesFirst)
        waitFor("host online") { host.match.status == LinkStatus.Waiting }
        val guest = Phone(turnMs = turnMs)
        guest.vm.join(host.match.invite)
        waitFor("both connected") { bothConnected(host, guest) && guest.match.hasStarted }
        return host to guest
    }

    private fun bothConnected(a: Phone, b: Phone) =
        a.match.status == LinkStatus.Connected && b.match.status == LinkStatus.Connected

    private fun agree(a: Phone, b: Phone) = a.match.round == b.match.round &&
        a.match.play.moves == b.match.play.moves && a.match.play.score == b.match.play.score

    private fun test(block: suspend () -> Unit) {
        startRelay()
        runBlocking { withContext(main) { block() } }
    }

    @Test
    fun `two phones play a whole game, then another`() = test {
        val (host, guest) = connect(hostMovesFirst = false)
        assertFalse(guest.match.play.isOpponentTurn)
        assertTrue(host.match.play.isOpponentTurn)

        val random = Random(1)
        while (!host.match.play.game.isOver) {
            val (mover, other) = if (host.match.play.isOpponentTurn) guest to host else host to guest
            val move = mover.match.play.game.legalMoves().random(random)
            other.vm.play(move) // Ignored: not their turn.
            mover.vm.play(move)
            waitFor("move to arrive") { move in other.match.play.moves && agree(host, guest) }
        }
        val expected = Score().plus(host.match.play.game.outcome)
        assertEquals(expected, guest.match.play.score)

        guest.vm.playAgain()
        waitFor("next game") { guest.match.round == 2 && agree(host, guest) }
        assertTrue(host.match.play.moves.isEmpty())
        assertEquals(expected, host.match.play.score)
    }

    @Test
    fun `a wrong key finds no game, and a third player is turned away`() = test {
        val (host, guest) = connect()
        val lost = Phone()
        lost.vm.join(Invite("WRNGKY", url))
        waitFor("no game") { lost.match.status == LinkStatus.Failed(LinkFailure.NO_GAME) }
        val third = Phone()
        third.vm.join(host.match.invite)
        waitFor("refusal") { third.match.status == LinkStatus.Failed(LinkFailure.GAME_FULL) }
        assertFalse(third.match.hasStarted)
        assertTrue(bothConnected(host, guest))
    }

    @Test
    fun `the game carries on after the relay restarts`() = test {
        val (host, guest) = connect()
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        stopRelay()
        waitFor("both notice") {
            host.match.status == LinkStatus.Reconnecting && guest.match.status == LinkStatus.Reconnecting
        }
        guest.vm.play(Move(0, 0)) // Ignored: it could not be sent.
        assertEquals(1, guest.match.play.moves.size)

        startRelay()
        waitFor("reconnected") { bothConnected(host, guest) }
        guest.vm.play(Move(0, 0))
        waitFor("move after reconnecting") { host.match.play.moves.size == 2 }
    }

    @Test
    fun `either phone can be killed and come back`() = test {
        val (host, guest) = connect()
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }

        val guestAgain = guest.restarted()
        waitFor("guest back") { bothConnected(host, guestAgain) }
        guestAgain.vm.play(Move(0, 8))
        waitFor("guest's move") { host.match.play.moves.size == 2 }

        val hostAgain = host.restarted()
        waitFor("host back") { bothConnected(hostAgain, guestAgain) }
        hostAgain.vm.play(Move(8, 8))
        waitFor("host's move") { guestAgain.match.play.moves.size == 3 && agree(hostAgain, guestAgain) }
    }

    @Test
    fun `leaving gives up a game under way`() = test {
        val (host, guest) = connect()
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        guest.vm.leave()
        waitFor("host wins") { host.match.play.game.outcome == Outcome.X_WON }
        assertEquals(Player.O, host.match.forfeitedBy)
        assertEquals(Score(x = 1), host.match.play.score)
        assertNull(guest.disk.match)

        // They may come back for another game, and then the host leaves that one.
        guest.vm.join(host.match.invite)
        waitFor("guest sees the result") { bothConnected(host, guest) && guest.match.forfeitedBy == Player.O }
        guest.vm.playAgain()
        waitFor("next game") { guest.match.round == 2 && guest.match.forfeitedBy == null }
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        host.vm.leave()
        waitFor("guest wins") { guest.match.play.game.outcome == Outcome.O_WON }
        assertEquals(LinkStatus.Failed(LinkFailure.FRIEND_LEFT), guest.match.status)
        assertEquals(Score(x = 1, o = 1), guest.match.play.score)
    }

    @Test
    fun `the win can be claimed from a guest who stays away`() = test {
        val (host, guest) = connect()
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        guest.kill()
        waitFor("host waits") { host.match.status == LinkStatus.Waiting }
        host.vm.claimWin() // Ignored: too early.
        assertFalse(host.match.play.game.isOver)
        waitFor("claim allowed") { host.match.canClaimWin }
        host.vm.claimWin()
        assertEquals(Outcome.X_WON, host.match.play.game.outcome)

        val back = guest.restarted()
        waitFor("guest sees the loss") { back.match.forfeitedBy == Player.O && agree(host, back) }
        back.vm.playAgain()
        waitFor("next game") { host.match.round == 2 && agree(host, back) }
    }

    @Test
    fun `the win can be claimed from a host who stays away`() = test {
        val (host, guest) = connect()
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        host.kill()
        waitFor("claim allowed") { guest.match.canClaimWin }
        guest.vm.claimWin()
        assertEquals(Score(o = 1), guest.match.play.score)

        // Both apps restart, and the host still learns that it lost.
        val guestBack = guest.restarted()
        val hostBack = host.restarted()
        waitFor("host sees the loss") { bothConnected(hostBack, guestBack) && hostBack.match.forfeitedBy == Player.X }
        assertEquals(Score(o = 1), hostBack.match.play.score)
        waitFor("same score") { agree(hostBack, guestBack) }
    }

    @Test
    fun `the win can be claimed from a player who will not move`() = test {
        val (host, guest) = connect(turnMs = 400)
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        assertFalse(host.match.canClaimWin)
        waitFor("host may claim") { host.match.canClaimWin }
        assertFalse(guest.match.canClaimWin)

        // Late is still allowed until the win is claimed, and starts the other clock.
        guest.vm.play(Move(0, 0))
        waitFor("late move") { host.match.play.moves.size == 2 }
        assertFalse(host.match.canClaimWin)
        assertTrue(bothConnected(host, guest))

        waitFor("guest may claim") { guest.match.canClaimWin }
        guest.vm.claimWin()
        waitFor("both agree") { agree(host, guest) && guest.match.forfeitedBy == Player.X }
        assertEquals(Player.X, host.match.forfeitedBy)
        assertEquals(Score(o = 1), host.match.play.score)
    }

    @Test
    fun `reconnecting does not give a player more time`() = test {
        val (host, guest) = connect(turnMs = 60_000)
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        waitFor("time to pass") { host.match.turnMsLeft < 59_900 }
        val before = host.match.turnMsLeft
        val back = guest.restarted()
        waitFor("guest back") { bothConnected(host, back) }
        assertTrue(host.match.turnMsLeft <= before)
        assertTrue("guest sees ${back.match.turnMsLeft}", back.match.turnMsLeft <= before)
    }

    @Test
    fun `nobody can claim a win while their own connection is down`() = test {
        val (host, guest) = connect()
        host.vm.play(Move(4, 0))
        waitFor("move") { agree(host, guest) }
        stopRelay()
        waitFor("both offline") {
            host.match.status == LinkStatus.Reconnecting && guest.match.status == LinkStatus.Reconnecting
        }
        delay(500) // Longer than the claim delay.
        assertFalse(host.match.canClaimWin || guest.match.canClaimWin)
    }

    @Test
    fun `an old or damaged saved match is dropped`() {
        val match = OnlineMatch(isHost = true, Invite("K7Q2MX", url), "me", play = onlineGame(listOf(Move(4, 4))))
        val text = SavedMatch.encode(match, now = 1_000)
        assertEquals(match, SavedMatch.decode(text, now = 2_000))
        // On our own turn, the time the app was closed counts.
        val ourTurn = match.copy(play = onlineGame(listOf(Move(4, 4), Move(4, 0))), turnMsLeft = 50_000)
        val saved = SavedMatch.encode(ourTurn, now = 1_000)
        assertEquals(30_000L, SavedMatch.decode(saved, now = 21_000)?.turnMsLeft)
        assertEquals(0L, SavedMatch.decode(saved, now = 99_000)?.turnMsLeft)
        assertNull(SavedMatch.decode(text, now = 1_000 + 24 * 60 * 60 * 1000L))
        assertNull(SavedMatch.decode("{}", now = 0))
        assertNull(SavedMatch.decode(text.replace("[40]", "[40,40]"), now = 2_000))
    }

    @Test
    fun `leaving tells the friend`() = test {
        val (host, guest) = connect()
        guest.vm.leave()
        waitFor("host waits") { host.match.status == LinkStatus.Waiting }
        assertNull(guest.vm.uiState.value.match)

        guest.vm.join(host.match.invite)
        waitFor("guest returned") { bothConnected(host, guest) }
        host.vm.leave()
        waitFor("guest told") { guest.match.status == LinkStatus.Failed(LinkFailure.FRIEND_LEFT) }
    }

    @Test
    fun `a relay that is not running is reported`() = runBlocking {
        withContext(main) {
            val host = Phone()
            host.vm.host(url, hostMovesFirst = true)
            waitFor("failure") { host.match.status == LinkStatus.Failed(LinkFailure.RELAY_UNREACHABLE) }
            assertEquals(url, host.disk.relay)
        }
    }

    @Test
    fun `an outside link waits to be accepted, and never interrupts a match`() = runBlocking {
        withContext(main) {
            val phone = Phone()
            val invite = Invite("K7Q2MX", "wss://name.ngrok-free.app")
            phone.vm.offer(invite)
            assertEquals(OnlineUiState(isOpen = true, pendingInvite = invite), phone.vm.uiState.value)
            phone.vm.join(Invite("ABCDEF", url))
            phone.vm.offer(invite)
            assertEquals("ABCDEF", phone.match.invite.secretKey)
        }
    }
}

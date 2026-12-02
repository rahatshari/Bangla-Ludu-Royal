package com.ludu.game.engine

import com.ludu.game.net.Msg
import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import com.ludu.game.net.decodeMsg
import com.ludu.game.net.encode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameEngineTest {

    @Test
    fun boardGeometryIsConsistent() {
        assertEquals(52, Board.track.size)
        assertEquals(52, Board.track.toSet().size) // no duplicate squares
        for (c in PlayerColor.entries) {
            assertEquals(5, Board.homeColumn(c).size)
            assertTrue(Board.homeColumn(c).none { it in Board.track })
        }
    }

    @Test
    fun releaseAndExtraTurnOnSixIndividual() {
        val e = GameEngine(RuleSet(teamPlay = false))
        var s = e.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))
        s = e.roll(s, 4)
        assertEquals(1, s.current)
        assertEquals(Phase.ROLL, s.phase)

        s = e.roll(s, 6)
        assertEquals(Phase.MOVE, s.phase)
        assertEquals(listOf(0, 1, 2, 3).map { MoveChoice(1, it) }, s.movable)
        s = e.move(s, 0)
        assertEquals(0, s.players[1].tokens[0])
        assertEquals(1, s.current)
        assertEquals(Phase.ROLL, s.phase)
    }

    @Test
    fun regionalTeamRuleReleaseAndMovePartnerFreely() {
        val e = GameEngine(RuleSet())
        var s = e.newGame(PlayerColor.entries, listOf("Red", "Green", "Yellow", "Blue"))

        s = e.roll(s, 6)
        assertEquals(Phase.MOVE, s.phase)
        assertEquals(8, s.movable.size)
        assertTrue(MoveChoice(0, 0) in s.movable)
        assertTrue(MoveChoice(2, 0) in s.movable)
        assertFalse(s.movable.any { it.player == 1 || it.player == 3 })

        s = e.move(s, MoveChoice(player = 2, token = 0))
        assertEquals(0, s.players[2].tokens[0])
        assertEquals(listOf(-1, -1, -1, -1), s.players[0].tokens)
        assertEquals(0, s.current)
        assertEquals(Phase.ROLL, s.phase)

        s = e.roll(s, 4)
        assertEquals(listOf(MoveChoice(2, 0)), s.movable)
        s = e.move(s, MoveChoice(2, 0))
        assertEquals(4, s.players[2].tokens[0])
        assertEquals(1, s.current)
    }

    @Test
    fun teammatesDoNotCutEachOtherAndWinOnlyWhenAllEightTokensHome() {
        val e = GameEngine(RuleSet(teamPlay = true, partnerSharedControl = true))
        var s = e.newGame(PlayerColor.entries, listOf("Red", "Green", "Yellow", "Blue"))

        s = s.copy(players = listOf(
            s.players[0].copy(tokens = listOf(26, -1, -1, -1)),
            s.players[1].copy(tokens = listOf(16, -1, -1, -1)),
            s.players[2].copy(tokens = listOf(2, -1, -1, -1)),
            s.players[3],
        ))
        s = e.move(e.roll(s, 2), MoveChoice(0, 0))
        assertEquals(2, s.players[2].tokens[0])
        assertEquals(1, s.current)

        s = s.copy(current = 0, phase = Phase.ROLL)
        s = e.move(e.roll(s, 1), MoveChoice(2, 0))
        assertEquals(Board.YARD, s.players[1].tokens[0])
        assertEquals(0, s.current)

        s = s.copy(
            current = 0,
            phase = Phase.ROLL,
            players = listOf(
                s.players[0].copy(tokens = listOf(56, 56, 56, 56)),
                s.players[1],
                s.players[2].copy(tokens = listOf(54, 56, 56, 56)),
                s.players[3],
            ),
        )
        s = e.roll(s, 2)
        assertEquals(listOf(MoveChoice(2, 0)), s.movable)
        s = e.move(s, MoveChoice(2, 0))
        assertEquals(Phase.OVER, s.phase)
        assertEquals(listOf(0, 2), s.ranking.take(2))
    }

    @Test
    fun threeSixesForfeitsTurn() {
        val e = GameEngine(RuleSet(teamPlay = false, maxConsecutiveSixes = 3))
        var s = e.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("A", "B"))
        s = e.move(e.roll(s, 6), 0)
        s = e.move(e.roll(s, 6), 1)
        s = e.roll(s, 6)
        assertEquals(EventType.THREE_SIXES, s.lastEvent.type)
        assertEquals(1, s.current)
        assertEquals(Phase.ROLL, s.phase)
    }

    @Test
    fun captureAndSafeSquares() {
        val e = GameEngine(RuleSet(teamPlay = false))
        var s = e.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("A", "B"))
        s = s.copy(players = listOf(
            s.players[0].copy(tokens = listOf(10, -1, -1, -1)),
            s.players[1].copy(tokens = listOf(0, -1, -1, -1)),
        ))
        s = e.move(e.roll(s, 3), 0)
        assertEquals(0, s.players[1].tokens[0])
        assertEquals(1, s.current)

        s = e.move(e.roll(s, 1), 0)
        assertEquals(0, s.current)
        s = e.move(e.roll(s, 1), 0)
        assertEquals(Board.YARD, s.players[1].tokens[0])
        assertEquals(1, s.players[0].captures)
        assertEquals(0, s.current)
    }

    @Test
    fun regionalSwitchesWork() {
        val rules = RuleSet(teamPlay = false, releaseValues = setOf(1, 6), blockadeEnabled = true, mustCaptureToEnterHome = true)
        val e = GameEngine(rules)
        var s = e.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("A", "B"))
        s = e.move(e.roll(s, 1), 0)
        assertEquals(0, s.players[0].tokens[0])

        s = s.copy(current = 0, phase = Phase.ROLL, players = listOf(
            s.players[0].copy(tokens = listOf(49, -1, -1, -1), captures = 0),
            s.players[1],
        ))
        assertTrue(e.legalMoves(s, 0, 3).isEmpty())

        s = s.copy(players = listOf(
            s.players[0].copy(tokens = listOf(0, -1, -1, -1), captures = 1),
            s.players[1].copy(tokens = listOf(41, 41, -1, -1)),
        ))
        assertFalse(MoveChoice(0, 0) in e.legalMoves(s, 0, 4))
    }

    @Test
    fun modernQuickModeAndStartWithOneOutWork() {
        val rules = RulePreset.QUICK_RUSH.toRuleSet()
        val e = GameEngine(rules)
        val s = e.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))
        assertEquals(listOf(0, Board.YARD, Board.FINISH, Board.FINISH), s.players[0].tokens)
        assertFalse(s.players[0].finished)
    }

    @Test
    fun pairCutsPairAndBonusOnOneRegionalHooksWork() {
        val rules = RuleSet(
            teamPlay = false,
            doubleIsSafe = true,
            customRules = setOf("pair_cuts_pair", "bonus_on_one"),
        )
        val e = GameEngine(rules)
        var s = e.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("A", "B"))
        // Put RED token 0 already at abs 15 (rel 15), RED token 1 at rel 13, and GREEN pair at rel 2 (abs 15, unsafe)
        s = s.copy(players = listOf(
            s.players[0].copy(tokens = listOf(15, 13, -1, -1)),
            s.players[1].copy(tokens = listOf(2, 2, -1, -1)),
        ))
        // RED rolls 2 and moves token 1 from 13 -> 15 to form a pair on GREEN's pair -> cuts both GREEN tokens!
        s = e.move(e.roll(s, 2), 1)
        assertEquals(listOf(Board.YARD, Board.YARD, -1, -1), s.players[1].tokens)
        assertEquals(2, s.players[0].captures)
        assertEquals(0, s.current) // extra turn on capture

        // Rolling 1 with bonus_on_one grants extra turn
        s = e.move(e.roll(s, 1), 0)
        assertEquals(0, s.current)
    }

    @Test
    fun customRuleHookCanForbidMove() {
        val hook = object : RuleHook {
            override val id = "test"
            override fun allowMove(engine: GameEngine, state: GameState, roller: Int, owner: Int, token: Int, from: Int, to: Int) =
                token != 0
        }
        val e = GameEngine(RuleSet(teamPlay = false, customRules = setOf("test")), listOf(hook))
        val s = e.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))
        assertEquals(listOf(1, 2, 3).map { MoveChoice(0, it) }, e.legalMoves(s, 0, 6))
    }

    @Test
    fun fullTeamAiGameCompletes() {
        val e = GameEngine(RuleSet(teamPlay = true, partnerSharedControl = true))
        val rng = Random(42)
        var s = e.newGame(PlayerColor.entries, listOf("R", "G", "Y", "B"))
        var guard = 0
        while (s.phase != Phase.OVER && guard++ < 5000) {
            s = if (s.phase == Phase.ROLL) e.roll(s, e.rollDice(rng)) else e.move(s, Ai.chooseMove(e, s, AiDifficulty.HARD, rng))
        }
        assertEquals(Phase.OVER, s.phase)
        assertEquals(4, s.ranking.size)
        val w0 = s.ranking[0]
        val w1 = s.ranking[1]
        assertEquals(s.players[w0].color.teamId, s.players[w1].color.teamId)
        assertTrue(s.players[w0].finished && s.players[w1].finished)
    }

    @Test
    fun protocolRoundTrip() {
        val e = GameEngine(RuleSet())
        val state = e.newGame(PlayerColor.entries, listOf("রহিম", "করিম", "সালমা", "নাবিল"))
        val seats = listOf(Seat(PlayerColor.RED, "রহিম", SeatType.LOCAL, "host", "👑"))
        val startMsg: Msg = Msg.Start(seats, RuleSet(releaseValues = setOf(1, 6)), state)
        assertEquals(startMsg, decodeMsg(startMsg.encode()))

        val moveMsg: Msg = Msg.Move(MoveChoice(player = 2, token = 1))
        assertEquals(moveMsg, decodeMsg(moveMsg.encode()))

        val chatMsg: Msg = Msg.Chat(PlayerColor.RED, "রহিম", "🤝", "পার্টনার, আমার গুটি চালো!")
        assertEquals(chatMsg, decodeMsg(chatMsg.encode()))
    }
}

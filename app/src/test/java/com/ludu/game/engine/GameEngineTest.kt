package com.ludu.game.engine

import com.ludu.game.audio.WavSynth
import com.ludu.game.data.PlayerStats
import com.ludu.game.net.Msg
import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import com.ludu.game.net.decodeMsg
import com.ludu.game.net.encode
import com.ludu.game.ui.MatchStatsCalculator
import com.ludu.game.ui.Mode
import com.ludu.game.ui.TurnTimerController
import com.ludu.game.ui.UndoController
import com.ludu.game.ui.basePosition
import com.ludu.game.ui.captureReturnMsFor
import com.ludu.game.ui.hopStepsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

class GameEngineTest {

    // =========================================================================
    // Original 12 Baseline Tests (Preserved & Updated for RuleHook signature)
    // =========================================================================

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
        // With 0 captures, token loops onto main track (49 + 3 -> rel 1) and does NOT enter home column (>= 51)
        assertEquals(1, e.target(s, owner = 0, token = 0, dice = 3))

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
        s = s.copy(players = listOf(
            s.players[0].copy(tokens = listOf(15, 13, -1, -1)),
            s.players[1].copy(tokens = listOf(2, 2, -1, -1)),
        ))
        s = e.move(e.roll(s, 2), 1)
        assertEquals(listOf(Board.YARD, Board.YARD, -1, -1), s.players[1].tokens)
        assertEquals(2, s.players[0].captures)
        assertEquals(0, s.current)

        s = e.move(e.roll(s, 1), 0)
        assertEquals(0, s.current)
    }

    @Test
    fun customRuleHookCanForbidMove() {
        val hook = object : RuleHook {
            override val id = "test"
            override fun allowMove(
                engine: GameEngine,
                state: GameState,
                roller: Int,
                owner: Int,
                token: Int,
                from: Int,
                to: Int,
                dice: Int,
            ) = token != 0 && dice == 6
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
        val seats = listOf(Seat(PlayerColor.RED, "রহিম", SeatType.LOCAL, "host", "👑", isProfile = true))
        val startMsg: Msg = Msg.Start(seats, RuleSet(releaseValues = setOf(1, 6)), state)
        assertEquals(startMsg, decodeMsg(startMsg.encode()))

        val moveMsg: Msg = Msg.Move(MoveChoice(player = 2, token = 1))
        assertEquals(moveMsg, decodeMsg(moveMsg.encode()))

        val chatMsg: Msg = Msg.Chat(PlayerColor.RED, "রহিম", "🤝", "পার্টনার, আমার গুটি চালো!")
        assertEquals(chatMsg, decodeMsg(chatMsg.encode()))
    }

    // =========================================================================
    // Phase 1 Bug-Fix Verification Tests
    // =========================================================================

    @Test
    fun bug01_mustReleaseAndPartnerHooksUsePassedDiceParameterInsteadOfStaleStateDice() {
        // 1. MustReleaseWhenTrackEmpty: RED has token 0 at home column 51 (can move on 1..5), token 1 in YARD (-1),
        //    and stale state.dice = 2, while we query legalMoves(state, roller = 0, dice = 6)!
        val eRelease = GameEngine(RuleSet(teamPlay = false, exactRollToFinish = false, customRules = setOf("must_release_empty")))
        val sRelease = eRelease.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("A", "B")).copy(
            dice = 2, // stale dice!
            players = listOf(
                PlayerState(PlayerColor.RED, "A", listOf(51, Board.YARD, Board.FINISH, Board.FINISH)),
                PlayerState(PlayerColor.GREEN, "B", List(4) { Board.YARD }),
            ),
        )
        // With dice = 6, moving token 0 (inside home column) MUST be forbidden because track is empty and token 1 can release!
        assertEquals(listOf(MoveChoice(0, 1)), eRelease.legalMoves(sRelease, roller = 0, dice = 6))
        // Conversely, if stale state.dice = 6, querying dice = 2 must still allow moving token 0 inside home column!
        val sStaleSix = sRelease.copy(dice = 6)
        assertEquals(listOf(MoveChoice(0, 0)), eRelease.legalMoves(sStaleSix, roller = 0, dice = 2))

        // 2. PartnerAfterFirstHome: RED has 0 tokens finished, token 0 at 54 (needs <= 2 to finish), YELLOW (partner) has token 0 at 10.
        val ePartner = GameEngine(RuleSet(teamPlay = true, partnerSharedControl = true, customRules = setOf("partner_after_one_home")))
        val sPartner = ePartner.newGame(PlayerColor.entries, listOf("R", "G", "Y", "B")).copy(
            dice = 1, // stale dice where RED would have own move!
            players = listOf(
                PlayerState(PlayerColor.RED, "R", listOf(54, Board.YARD, Board.YARD, Board.YARD)),
                PlayerState(PlayerColor.GREEN, "G", List(4) { Board.YARD }),
                PlayerState(PlayerColor.YELLOW, "Y", listOf(10, Board.YARD, Board.YARD, Board.YARD)),
                PlayerState(PlayerColor.BLUE, "B", List(4) { Board.YARD }),
            ),
        )
        // Querying with dice = 4: RED cannot move 54+4 (overshoots 56) and cannot release on 4 -> RED has NO own move,
        // so PartnerAfterFirstHome MUST allow moving partner YELLOW's token 0 even though stale state.dice == 1!
        assertEquals(listOf(MoveChoice(2, 0)), ePartner.legalMoves(sPartner, roller = 0, dice = 4))
    }

    @Test
    fun bug10_safeStartSquareDoesNotBlockYardReleaseWhenBlockadeEnabled() {
        // GREEN relative 39 -> (13 + 39) % 52 == 0, which is RED's colored start square!
        val safeAndBlockade = GameEngine(RuleSet(teamPlay = false, safeSquares = true, blockadeEnabled = true))
        val base = safeAndBlockade.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("R", "G")).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "R", List(4) { Board.YARD }),
                PlayerState(PlayerColor.GREEN, "G", listOf(39, 39, Board.YARD, Board.YARD)),
            ),
        )
        // Because safeSquares = true, GREEN's pair resting on RED's safe start square must NOT deadlock RED in the yard!
        val movesWhenSafe = safeAndBlockade.legalMoves(base, roller = 0, dice = 6)
        assertEquals(4, movesWhenSafe.size)

        // When safeSquares = false, start squares are unsafe, so GREEN's blockade at abs 0 DOES block yard release.
        val unsafeAndBlockade = GameEngine(RuleSet(teamPlay = false, safeSquares = false, blockadeEnabled = true))
        assertTrue(unsafeAndBlockade.legalMoves(base, roller = 0, dice = 6).isEmpty())
    }

    @Test
    fun bug02_passAndPlaySoloStatsOnlyCountPrimaryProfileSeatEliminating100PercentWinBug() {
        val rules = RuleSet(teamPlay = false)
        val seats = listOf(
            Seat(PlayerColor.RED, "Rahat", SeatType.LOCAL, "host", "👑", isProfile = true),
            Seat(PlayerColor.GREEN, "Friend 2", SeatType.LOCAL, "host", "🌟", isProfile = false),
            Seat(PlayerColor.YELLOW, "Friend 3", SeatType.LOCAL, "host", "🔥", isProfile = false),
            Seat(PlayerColor.BLUE, "Friend 4", SeatType.LOCAL, "host", "💎", isProfile = false),
        )
        val players = listOf(
            PlayerState(PlayerColor.RED, "Rahat", List(4) { Board.FINISH }, captures = 1, sixes = 2),
            PlayerState(PlayerColor.GREEN, "Friend 2", List(4) { Board.FINISH }, captures = 4, sixes = 5),
            PlayerState(PlayerColor.YELLOW, "Friend 3", List(4) { Board.YARD }, captures = 2, sixes = 3),
            PlayerState(PlayerColor.BLUE, "Friend 4", List(4) { Board.YARD }, captures = 0, sixes = 1),
        )

        // Match 1: Friend 2 (index 1, NOT primary profile) wins 1st place!
        val lostState = GameState(players = players, phase = Phase.OVER, ranking = listOf(1, 0, 2, 3))
        val afterLoss = MatchStatsCalculator.computeUpdatedStats(
            current = PlayerStats(),
            state = lostState,
            rules = rules,
            seats = seats,
            mode = Mode.LOCAL,
            myClientId = "host",
            playerName = "Rahat",
        )!!
        assertEquals(1, afterLoss.gamesPlayed)
        assertEquals(0, afterLoss.wins) // NOT counted as a win!
        assertEquals(0, afterLoss.winRatePercent)
        assertEquals(1, afterLoss.totalCaptures) // Only Rahat's 1 capture, NOT 1+4+2=7!
        assertEquals(2, afterLoss.totalSixes) // Only Rahat's 2 sixes!

        // Match 2: Rahat (index 0, primary profile) wins 1st place!
        val wonState = lostState.copy(ranking = listOf(0, 1, 2, 3))
        val afterWin = MatchStatsCalculator.computeUpdatedStats(
            current = afterLoss,
            state = wonState,
            rules = rules,
            seats = seats,
            mode = Mode.LOCAL,
            myClientId = "host",
            playerName = "Rahat",
        )!!
        assertEquals(2, afterWin.gamesPlayed)
        assertEquals(1, afterWin.wins)
        assertEquals(50, afterWin.winRatePercent)
        assertEquals(1, afterWin.currentStreak)
    }

    @Test
    fun bug02_passAndPlayTeamStatsRespectSwappedProfileSeatAndAiSpectatorReturnsNull() {
        val rules = RuleSet(teamPlay = true, partnerSharedControl = true)
        // Suppose Rahat swapped into GREEN (index 1, Team 1 = GREEN + BLUE)
        val swappedSeats = listOf(
            Seat(PlayerColor.RED, "Friend", SeatType.LOCAL, "host", "🌟", isProfile = false),
            Seat(PlayerColor.GREEN, "Rahat", SeatType.LOCAL, "host", "👑", isProfile = true),
            Seat(PlayerColor.YELLOW, "AI 1", SeatType.AI, "host", "🤖", isProfile = false),
            Seat(PlayerColor.BLUE, "AI 2", SeatType.AI, "host", "🐯", isProfile = false),
        )
        val players = PlayerColor.entries.map { c -> PlayerState(c, c.name, List(4) { Board.FINISH }, captures = 2, sixes = 1) }

        // Team 0 (RED=0, YELLOW=2) wins -> Rahat (GREEN=1, Team 1) lost!
        val team0Win = GameState(players = players, phase = Phase.OVER, ranking = listOf(0, 2, 1, 3))
        val st1 = MatchStatsCalculator.computeUpdatedStats(PlayerStats(), team0Win, rules, swappedSeats, Mode.LOCAL, "host", "Rahat")!!
        assertEquals(0, st1.wins)
        assertEquals(0, st1.teamWins)

        // Team 1 (GREEN=1, BLUE=3) wins -> Rahat won!
        val team1Win = GameState(players = players, phase = Phase.OVER, ranking = listOf(3, 1, 0, 2))
        val st2 = MatchStatsCalculator.computeUpdatedStats(st1, team1Win, rules, swappedSeats, Mode.LOCAL, "host", "Rahat")!!
        assertEquals(1, st2.wins)
        assertEquals(1, st2.teamWins)

        // 4-AI spectator match -> returns null (does not pollute human profile stats)
        val aiOnlySeats = PlayerColor.entries.map { Seat(it, "Bot", SeatType.AI, "host") }
        assertNull(MatchStatsCalculator.computeUpdatedStats(st2, team1Win, rules, aiOnlySeats, Mode.LOCAL, "host", "Rahat"))
    }

    @Test
    fun bug04_undoRestoresExactMoveStateAndBlocksCrossTurnOrPostRollUndo() {
        val e = GameEngine(RuleSet(teamPlay = true, partnerSharedControl = true))
        val undo = UndoController()
        val initial = e.newGame(PlayerColor.entries, listOf("R", "G", "Y", "B")).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "R", listOf(5, 12, -1, -1)),
                PlayerState(PlayerColor.GREEN, "G", listOf(3, -1, -1, -1)),
                PlayerState(PlayerColor.YELLOW, "Y", listOf(8, -1, -1, -1)),
                PlayerState(PlayerColor.BLUE, "B", List(4) { Board.YARD }),
            ),
        )

        // Human RED (0) rolls 4 -> Phase.MOVE with 3 movable tokens (RED 0, RED 1, partner YELLOW 0)
        val beforeHumanMove = e.roll(initial, 4)
        assertEquals(Phase.MOVE, beforeHumanMove.phase)
        assertEquals(4, beforeHumanMove.dice)

        // Human moves RED token 0 -> turn passes to GREEN (1)
        val afterHumanMove = e.move(beforeHumanMove, MoveChoice(0, 0))
        undo.recordHumanMove(before = beforeHumanMove, after = afterHumanMove)
        assertTrue(undo.canUndo(Mode.LOCAL, afterHumanMove))

        // Immediate Undo before GREEN rolls -> restores exact Phase.MOVE, dice=4, current=0!
        val restored = undo.popUndo(Mode.LOCAL, afterHumanMove)
        assertNotNull(restored)
        assertEquals(beforeHumanMove, restored)
        assertFalse(undo.canUndo(Mode.LOCAL, restored)) // popped once

        // Now Human moves again, AND next player GREEN (AI or Human) rolls -> Undo MUST be blocked!
        val afterMove2 = e.move(beforeHumanMove, MoveChoice(2, 0))
        undo.recordHumanMove(before = beforeHumanMove, after = afterMove2)
        assertTrue(undo.canUndo(Mode.LOCAL, afterMove2))

        val afterOpponentRoll = e.roll(afterMove2, 3)
        // Even before explicit clear(), version mismatch blocks cross-turn undo!
        assertFalse(undo.canUndo(Mode.LOCAL, afterOpponentRoll))
        assertNull(undo.popUndo(Mode.LOCAL, afterOpponentRoll))
    }

    @Test
    fun multiTokenCapturePopulatesCapturedTokensAndValidAnimationTimings() {
        val e = GameEngine(RuleSet(teamPlay = false, doubleIsSafe = false))
        var s = e.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("R", "G"))
        // Place two GREEN tokens on GREEN rel 2 (abs 15, unsafe) and RED token 0 on RED rel 11 (abs 11)
        s = s.copy(players = listOf(
            s.players[0].copy(tokens = listOf(11, -1, -1, -1)),
            s.players[1].copy(tokens = listOf(2, 2, -1, -1)),
        ))
        s = e.move(e.roll(s, 4), 0)
        assertEquals(EventType.CAPTURED, s.lastEvent.type)
        assertEquals(11, s.lastEvent.fromPos)
        assertEquals(15, s.lastEvent.toPos)
        assertEquals(listOf(MoveChoice(1, 0), MoveChoice(1, 1)), s.lastEvent.capturedTokens)
        assertEquals(4, hopStepsFor(s.lastEvent))
        assertTrue(captureReturnMsFor(s.lastEvent.capturedTokens.size) > captureReturnMsFor(1))
    }

    @Test
    fun soundWavSynthesizerGeneratesValidRiffWavePcmForAllEffects() {
        for (effect in WavSynth.Effect.entries) {
            val wav = WavSynth.synthesizeWavBytes(effect.notes, seed = 42)
            assertTrue("WAV too short for $effect", wav.size > 44)
            assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
            assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
            assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
            val bb = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
            val dataSize = bb.getInt(40)
            assertEquals(wav.size - 44, dataSize)
        }
    }

    // =========================================================================
    // Phase 2 Verification Tests (Turn Timer & Board Coordinate Bounds)
    // =========================================================================

    @Test
    fun phase2_turnTimerControllerSupportsPauseResumeTurnChangeAndStop() {
        val timer = TurnTimerController()

        // 1. Disabled timer (0s)
        val off = timer.startTurn(limitSeconds = 0, turnVersion = 1, paused = false, nowMs = 1_000L)
        assertFalse(off.active)

        // 2. Start 30s turn at t = 1,000ms
        val started = timer.startTurn(limitSeconds = 30, turnVersion = 2, paused = false, nowMs = 1_000L)
        assertTrue(started.active)
        assertFalse(started.paused)
        assertEquals(30_000L, started.totalMs)
        assertEquals(1.0f, started.initialFraction, 0.0001f)

        // After 12.5s (t = 13,500ms), user opens Rules screen -> pause!
        val paused = timer.pause(nowMs = 13_500L)
        assertTrue(paused.paused)
        assertEquals(17_500L, paused.remainingAtStartMs)
        // While paused, time advancing to t = 25,000ms does NOT drain remaining time!
        assertEquals(17_500L, timer.currentRemainingMs(nowMs = 25_000L))

        // User closes Rules screen at t = 25,000ms -> resume from exact 17,500ms!
        val resumed = timer.resume(nowMs = 25_000L)
        assertFalse(resumed.paused)
        assertEquals(17_500L, resumed.remainingAtStartMs)
        assertTrue(resumed.epoch > paused.epoch)
        // 5s later (t = 30,000ms) -> 12,500ms left
        assertEquals(12_500L, timer.currentRemainingMs(nowMs = 30_000L))

        // 3. Turn changes (version = 3) -> resets cleanly to full 30,000ms!
        val nextTurn = timer.startTurn(limitSeconds = 30, turnVersion = 3, paused = false, nowMs = 31_000L)
        assertEquals(3, nextTurn.turnVersion)
        assertEquals(30_000L, nextTurn.remainingAtStartMs)

        // 4. Game Over / Leave -> stops cleanly
        val stopped = timer.stop()
        assertFalse(stopped.active)
        assertEquals(0L, timer.currentRemainingMs(nowMs = 40_000L))
    }

    @Test
    fun phase2_allBoardBasePositionsRemainStrictlyInside15x15Grid() {
        val positions = listOf(Board.YARD) + (0..Board.FINISH).toList()
        for (color in PlayerColor.entries) {
            for (token in 0..3) {
                for (rel in positions) {
                    val pos = basePosition(color, rel, token)
                    assertTrue("Out of X bounds: $color rel=$rel pos=$pos", pos.x in 0.5f..14.5f)
                    assertTrue("Out of Y bounds: $color rel=$rel pos=$pos", pos.y in 0.5f..14.5f)
                }
            }
        }
    }
}

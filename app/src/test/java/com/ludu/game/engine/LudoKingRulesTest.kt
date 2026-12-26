package com.ludu.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LudoKingRulesTest {

    @Test
    fun quickModeRequiresCaptureForHomeAndWinsOnFirstTokenHome() {
        val rules = RuleSet.forOfflineVariation(OfflineVariation.QUICK, teamUp = false)
        assertEquals(1, rules.tokensToWin)
        assertTrue(rules.mustCaptureToEnterHome)
        assertFalse(rules.teamPlay)
        assertEquals(OfflineVariation.QUICK, rules.detectVariation())

        val engine = GameEngine(rules)
        // Token 0 at rel 50 (one step before home column), 0 captures -> cannot enter home column
        val blockedState = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B")).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "A", listOf(50, Board.YARD, Board.YARD, Board.YARD), captures = 0),
                PlayerState(PlayerColor.YELLOW, "B", listOf(0, Board.YARD, Board.YARD, Board.YARD), captures = 0),
            ),
        )
        assertNull(engine.target(blockedState, owner = 0, token = 0, dice = 2))

        // After 1 capture, bringing 1 token to Board.FINISH (56) immediately wins the Quick match!
        val readyToWin = blockedState.copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "A", listOf(54, Board.YARD, Board.YARD, Board.YARD), captures = 1),
                PlayerState(PlayerColor.YELLOW, "B", listOf(0, Board.YARD, Board.YARD, Board.YARD), captures = 0),
            ),
        )
        val rolled = engine.roll(readyToWin, 2)
        val won = engine.move(rolled, MoveChoice(0, 0))
        assertEquals(Phase.OVER, won.phase)
        assertEquals(listOf(0, 1), won.ranking)
    }

    @Test
    fun rushModeAccumulatesScoreAndFinishesByHighestScore() {
        val rules = RuleSet.forOfflineVariation(OfflineVariation.RUSH, teamUp = false)
        assertEquals(300, rules.rushDurationSeconds)
        assertEquals(3, rules.maxMissedTurns)
        assertFalse(rules.teamPlay)
        assertEquals(OfflineVariation.RUSH, rules.detectVariation())

        val engine = GameEngine(rules)
        val base = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))
        // RED moves token 0 (starts at 0) by 4 steps -> +4 pts
        val r1 = engine.roll(base, 4)
        val afterMove = engine.move(r1, MoveChoice(0, 0))
        assertEquals(4, afterMove.players[0].score)
        assertEquals(0, afterMove.players[1].score)

        // When Rush 5-minute clock expires, RED (4 pts) beats YELLOW (0 pts)
        val finished = engine.finishByRushScore(afterMove)
        assertEquals(Phase.OVER, finished.phase)
        assertEquals(listOf(0, 1), finished.ranking)
    }

    @Test
    fun threeLifeMissedTurnRuleTriggersAtThreeMisses() {
        val rules = RuleSet.standardLudo(turnTimerSeconds = 30)
        assertEquals(3, rules.maxMissedTurns)
        val engine = GameEngine(rules)
        var s = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))

        val (s1, e1) = engine.recordMissedTurn(s, 0)
        assertFalse(e1)
        assertEquals(1, s1.players[0].missedTurns)

        val (s2, e2) = engine.recordMissedTurn(s1, 0)
        assertFalse(e2)
        assertEquals(2, s2.players[0].missedTurns)

        val (s3, e3) = engine.recordMissedTurn(s2, 0)
        assertTrue(e3)
        assertEquals(3, s3.players[0].missedTurns)
    }

    @Test
    fun standardCommercialModesNeverLeakTeamPlayOrRegionalRules() {
        for (v in OfflineVariation.entries) {
            val r = RuleSet.forOfflineVariation(v, teamUp = false, turnTimerSeconds = 30)
            assertFalse("Variation $v must not enable teamPlay", r.teamPlay)
            assertTrue("Variation $v must not include regional custom rules", r.customRules.isEmpty())
        }
    }

    @Test
    fun skipTurnForfeitsTurnAndAdvancesToNextPlayer() {
        val rules = RuleSet.standardLudo(turnTimerSeconds = 30)
        val engine = GameEngine(rules)
        val start = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))
        assertEquals(0, start.current)
        assertEquals(Phase.ROLL, start.phase)

        // Player 0 times out in ROLL phase -> turn skipped directly to Player 1
        val skippedFromRoll = engine.skipTurn(start)
        assertEquals(1, skippedFromRoll.current)
        assertEquals(Phase.ROLL, skippedFromRoll.phase)
        assertEquals(0, skippedFromRoll.consecutiveSixes)

        // Player 1 rolls 6 (enters MOVE phase) then times out -> turn skipped directly back to Player 0
        val rolled = engine.roll(skippedFromRoll, 6)
        assertEquals(Phase.MOVE, rolled.phase)
        val skippedFromMove = engine.skipTurn(rolled)
        assertEquals(0, skippedFromMove.current)
        assertEquals(Phase.ROLL, skippedFromMove.phase)
        assertTrue(skippedFromMove.movable.isEmpty())
    }

    @Test
    fun standardTeamUpAllowsPartnerMoveOnlyAfterOwnFourFinished() {
        val standard2v2 = RuleSet.forOfflineVariation(OfflineVariation.CLASSIC, teamUp = true)
        assertTrue(standard2v2.teamPlay)
        assertFalse(standard2v2.partnerSharedControl)

        val engine = GameEngine(standard2v2)
        val midMatch = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("R", "G", "Y", "B"),
        ).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "R", listOf(5, Board.YARD, Board.YARD, Board.YARD)),
                PlayerState(PlayerColor.GREEN, "G", List(4) { Board.YARD }),
                PlayerState(PlayerColor.YELLOW, "Y", listOf(10, Board.YARD, Board.YARD, Board.YARD)),
                PlayerState(PlayerColor.BLUE, "B", List(4) { Board.YARD }),
            ),
        )
        // Before RED finishes all 4 own tokens, RED can ONLY control RED (index 0), NOT partner YELLOW (index 2)
        assertEquals(listOf(0), engine.controllableOwners(midMatch, roller = 0))

        // Once all 4 of RED's own tokens are Home (Board.FINISH), RED controls partner YELLOW (index 2)!
        val redFinished = midMatch.copy(
            players = midMatch.players.toMutableList().also {
                it[0] = it[0].copy(tokens = List(4) { Board.FINISH })
            },
        )
        assertEquals(listOf(2), engine.controllableOwners(redFinished, roller = 0))
    }

    @Test
    fun rollingSixWithNoLegalMovePassesTurnImmediately() {
        val engine = GameEngine(RuleSet.standardLudo())
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN),
            listOf("Red", "Green"),
        )
        // Red has 3 tokens already finished and 1 token needing exactly 3 to finish (Board.FINISH - 3).
        val endgame = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(Board.FINISH, Board.FINISH, Board.FINISH, Board.FINISH - 3))
            },
        )
        val afterSix = engine.roll(endgame, 6)
        assertEquals(EventType.NO_MOVE, afterSix.lastEvent.type)
        assertEquals(Phase.ROLL, afterSix.phase)
        assertEquals(1, afterSix.current) // Turn must pass immediately to Green (no extra turn on unusable 6)
    }

    @Test
    fun customTeamLuduStackedDiceQueuesSixThenTwoAndThreeSixesForfeit() {
        val rules = RuleSet.customTeamLuduDefault()
        val engine = GameEngine(rules)
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Red", "Green", "Yellow", "Blue"),
        )
        // Roll 6 -> stays in Phase.ROLL with pendingDice = [6]
        val r1 = engine.roll(base, 6)
        assertEquals(Phase.ROLL, r1.phase)
        assertEquals(0, r1.current)
        assertEquals(listOf(6), r1.pendingDice)

        // Roll 2 -> enters Phase.MOVE with pendingDice = [6, 2], active die = 6
        val r2 = engine.roll(r1, 2)
        assertEquals(Phase.MOVE, r2.phase)
        assertEquals(0, r2.current)
        assertEquals(listOf(6, 2), r2.pendingDice)
        assertEquals(6, r2.dice)

        // Move with 6 (release token 0) -> stays in Phase.MOVE with pendingDice = [2], active die = 2
        val m1 = engine.move(r2, MoveChoice(0, 0))
        assertEquals(Phase.MOVE, m1.phase)
        assertEquals(0, m1.current)
        assertEquals(listOf(2), m1.pendingDice)
        assertEquals(2, m1.dice)

        // Move with 2 -> queue empty, turn passes to Green (player 1)
        val m2 = engine.move(m1, MoveChoice(0, 0))
        assertEquals(Phase.ROLL, m2.phase)
        assertEquals(1, m2.current)
        assertTrue(m2.pendingDice.isEmpty())

        // Three consecutive 6s forfeit all accumulated dice
        val s1 = engine.roll(base, 6)
        val s2 = engine.roll(s1, 6)
        val s3 = engine.roll(s2, 6)
        assertEquals(EventType.THREE_SIXES, s3.lastEvent.type)
        assertEquals(1, s3.current)
        assertTrue(s3.pendingDice.isEmpty())
    }

    @Test
    fun customTeamLuduSecondaryStarNotSafeAndTeamPairProtected() {
        val rules = RuleSet.customTeamLuduDefault()
        assertFalse(rules.starSquaresSafe)
        assertTrue(rules.doubleIsSafe)
        val engine = GameEngine(rules)
        // Secondary hollow star (start + 8) is NOT safe, while primary colored start square IS safe
        assertFalse(engine.isSafe((PlayerColor.RED.startIndex + 8) % Board.TRACK_LENGTH))
        assertTrue(engine.isSafe(PlayerColor.RED.startIndex))

        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Red", "Green", "Yellow", "Blue"),
        )
        // Put 1 Green token on Red's secondary star (rel 8 for Red -> abs 8 -> rel 47 for Green since Green starts at 13: (13+47)%52 = 8)
        val greenRelAtAbs8 = (8 - PlayerColor.GREEN.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val singleOppState = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(5, Board.YARD, Board.YARD, Board.YARD))
                it[1] = it[1].copy(tokens = listOf(greenRelAtAbs8, Board.YARD, Board.YARD, Board.YARD))
            },
        )
        val afterCutOnStar = engine.move(engine.roll(singleOppState, 3), MoveChoice(0, 0))
        assertEquals(EventType.CAPTURED, afterCutOnStar.lastEvent.type)
        assertEquals(Board.YARD, afterCutOnStar.players[1].tokens[0])

        // Now put a Green+Blue same-team pair on abs 8 -> Red CANNOT cut them!
        val blueRelAtAbs8 = (8 - PlayerColor.BLUE.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val teamPairState = singleOppState.copy(
            players = singleOppState.players.toMutableList().also {
                it[3] = it[3].copy(tokens = listOf(blueRelAtAbs8, Board.YARD, Board.YARD, Board.YARD))
            },
        )
        val afterLandingOnTeamPair = engine.move(engine.roll(teamPairState, 3), MoveChoice(0, 0))
        assertEquals(EventType.MOVED, afterLandingOnTeamPair.lastEvent.type)
        assertEquals(greenRelAtAbs8, afterLandingOnTeamPair.players[1].tokens[0])
        assertEquals(blueRelAtAbs8, afterLandingOnTeamPair.players[3].tokens[0])
    }

    @Test
    fun customTeamLuduLastTokenCannotCaptureWhenBonusUnusable() {
        val rules = RuleSet.customTeamLuduDefault()
        val engine = GameEngine(rules)
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Red", "Green", "Yellow", "Blue"),
        )
        // Red & Yellow team has ONLY 1 unfinished token left (Red token 0 at rel 47, all other 7 tokens at FINISH).
        // Green has a token at abs 49 (rel 36 for Green: (13+36)%52 = 49).
        // Red rolls [6, 2]: if Red uses 2 to land on 49 (where Green sits), spending the remaining 6 puts Red at 55 (inside home column > FINISH-6),
        // so bonus roll cannot be guaranteed usable -> capture must be blocked!
        val greenRelAtAbs49 = (49 - PlayerColor.GREEN.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val endgame = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(47, Board.FINISH, Board.FINISH, Board.FINISH))
                it[2] = it[2].copy(tokens = List(4) { Board.FINISH })
                it[1] = it[1].copy(tokens = listOf(greenRelAtAbs49, Board.YARD, Board.YARD, Board.YARD))
            },
        )
        val r1 = engine.roll(endgame, 6)
        val r2 = engine.roll(r1, 2)
        // Select the '2' die (index 1) to move 47 -> 49 where Green is sitting
        val selectedTwo = engine.selectPendingDie(r2, 1)
        val afterMove = engine.move(selectedTwo, MoveChoice(0, 0))
        assertEquals(EventType.MOVED, afterMove.lastEvent.type)
        assertEquals(greenRelAtAbs49, afterMove.players[1].tokens[0]) // Green NOT cut!
    }

    @Test
    fun finishRemainingByProgressEndsMatchImmediatelyWithFairBotOrder() {
        val engine = GameEngine(RuleSet.standardLudo())
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Human", "Bot 1", "Bot 2", "Bot 3"),
        )
        // Human (0) has 3 tokens at FINISH and 1 at 54; Bot 2 has 2 tokens at FINISH; Bot 1 has 1 at FINISH; Bot 3 is still in YARD.
        val stateBeforeHumanWin = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(54, Board.FINISH, Board.FINISH, Board.FINISH))
                it[1] = it[1].copy(tokens = listOf(Board.FINISH, 10, Board.YARD, Board.YARD))
                it[2] = it[2].copy(tokens = listOf(Board.FINISH, Board.FINISH, 25, Board.YARD))
                it[3] = it[3].copy(tokens = List(4) { Board.YARD })
            },
        )
        val humanJustFinished = engine.move(engine.roll(stateBeforeHumanWin, 2), MoveChoice(0, 0))
        assertEquals(listOf(0), humanJustFinished.ranking)
        val concluded = engine.finishRemainingByProgress(humanJustFinished)
        assertEquals(Phase.OVER, concluded.phase)
        assertEquals(EventType.GAME_OVER, concluded.lastEvent.type)
        assertEquals(listOf(0, 2, 1, 3), concluded.ranking)
    }

    @Test
    fun hardAiRescuesThreatenedRunnerIntoHomeColumnOverInnerHomeNudge() {
        val engine = GameEngine(RuleSet.standardLudo())
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN),
            listOf("Red AI", "Green Human"),
        )
        // Red AI (0) has token 0 already safe inside Home Column at 51, and token 1 exposed at 48 (abs 48)
        // with Green Human sitting 3 steps behind at abs 45 (rel 32 for Green: (13+32)%52 = 45).
        // On a roll of 4: token 0 would nudge 51->55 (pointless inner nudge), while token 1 escapes 48->52 (safe Home Column!).
        val greenRelAtAbs45 = (45 - PlayerColor.GREEN.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val tacticalState = engine.roll(
            base.copy(
                players = base.players.toMutableList().also {
                    it[0] = it[0].copy(tokens = listOf(51, 48, Board.YARD, Board.YARD))
                    it[1] = it[1].copy(tokens = listOf(greenRelAtAbs45, Board.YARD, Board.YARD, Board.YARD))
                },
            ),
            4,
        )
        val chosen = Ai.chooseMove(engine, tacticalState, AiDifficulty.HARD)
        assertEquals(MoveChoice(0, 1), chosen)
    }
}

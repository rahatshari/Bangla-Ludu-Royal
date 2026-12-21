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
}

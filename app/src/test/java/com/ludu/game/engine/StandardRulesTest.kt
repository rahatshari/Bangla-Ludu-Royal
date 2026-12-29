package com.ludu.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StandardRulesTest {
    @Test
    fun standardLudoHasNoRegionalOrTeamRules() {
        val r = RuleSet.standardLudo()
        assertFalse(r.teamPlay)
        assertFalse(r.partnerSharedControl)
        assertEquals(setOf("pair_cuts_pair"), r.customRules)
        assertFalse(r.blockadeEnabled)
        assertTrue(r.doubleIsSafe)
        assertFalse(r.mustCaptureToEnterHome)
        assertFalse(r.arrowMode)
        assertEquals(setOf(6), r.releaseValues)
        assertTrue(r.sixGivesExtraTurn)
        assertEquals(3, r.maxConsecutiveSixes)
    }

    @Test
    fun standardLudoKeepsTurnTimer() {
        assertEquals(30, RuleSet.standardLudo(30).turnTimerSeconds)
    }

    @Test
    fun offlineVariationsConfigureExpectedRules() {
        val classic = RuleSet.forOfflineVariation(OfflineVariation.CLASSIC)
        assertFalse(classic.arrowMode)
        assertFalse(classic.quickMode)
        assertFalse(classic.mustCaptureToEnterHome)
        assertFalse(classic.teamPlay)

        val arrow = RuleSet.forOfflineVariation(OfflineVariation.ARROW)
        assertTrue(arrow.arrowMode)

        val blitz = RuleSet.forOfflineVariation(OfflineVariation.BLITZ)
        assertTrue(blitz.quickMode)
        assertTrue(blitz.startWithOneOut)

        val master = RuleSet.forOfflineVariation(OfflineVariation.MASTER)
        assertTrue(master.mustCaptureToEnterHome)
        assertTrue(master.blockadeEnabled)
        assertTrue(master.doubleIsSafe)

        val teamBlitz = RuleSet.forOfflineVariation(OfflineVariation.BLITZ, teamUp = true)
        assertTrue(teamBlitz.teamPlay)
        assertFalse(teamBlitz.partnerSharedControl)
        assertTrue(teamBlitz.quickMode)
    }

    @Test
    fun arrowVariationBoostsTokenWhenLandingOnArrowSquare() {
        val engine = GameEngine(RuleSet.forOfflineVariation(OfflineVariation.ARROW))
        val base = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("P1", "P2"))
        // Put Red's token 0 at rel=0 (start square); rolling 4 lands on abs=4 (an arrow square) -> boosts +4 to rel=8.
        val withOut = base.copy(
            players = base.players.mapIndexed { idx, p ->
                if (idx == 0) p.copy(tokens = listOf(0, Board.YARD, Board.YARD, Board.YARD)) else p
            },
        )
        assertEquals(4 + Board.ARROW_BOOST, engine.target(withOut, owner = 0, token = 0, dice = 4))
        // Rolling 3 lands on rel=3 (not an arrow square) -> stays at 3.
        assertEquals(3, engine.target(withOut, owner = 0, token = 0, dice = 3))
    }
}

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
        assertTrue(r.customRules.isEmpty())
        assertFalse(r.blockadeEnabled)
        assertFalse(r.doubleIsSafe)
        assertFalse(r.mustCaptureToEnterHome)
        assertEquals(setOf(6), r.releaseValues)
        assertTrue(r.sixGivesExtraTurn)
        assertEquals(3, r.maxConsecutiveSixes)
    }

    @Test
    fun standardLudoKeepsTurnTimer() {
        assertEquals(30, RuleSet.standardLudo(30).turnTimerSeconds)
    }
}

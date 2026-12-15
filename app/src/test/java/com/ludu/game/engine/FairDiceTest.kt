package com.ludu.game.engine

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class FairDiceTest {

    @Test
    fun fourPlayersReceiveTightlyBalancedAveragesOverMatch() {
        val rules = RuleSet.standardLudo()
        val dice = FairDiceEngine(Random(20261215))
        val engine = GameEngine(rules, fairDice = dice)
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("P1", "P2", "P3", "P4"),
        )
        // Put 1 token out for each player so normal gameplay rolls are tested
        val activeState = base.copy(
            players = base.players.map { it.copy(tokens = listOf(0, Board.YARD, Board.YARD, Board.YARD)) },
        )

        val sums = IntArray(4)
        val rollsPerPlayer = 120
        for (r in 0 until rollsPerPlayer) {
            for (p in 0..3) {
                val v = dice.roll(activeState.copy(current = p), rules)
                assertTrue("Roll must be 1..6, got $v", v in 1..6)
                sums[p] += v
            }
        }
        val averages = sums.map { it.toDouble() / rollsPerPlayer }
        for (avg in averages) {
            assertTrue("Expected player average near 3.5, got $avg", abs(avg - 3.5) < 0.25)
        }
        val spread = averages.max() - averages.min()
        assertTrue("Expected cross-player spread < 0.30, got $spread ($averages)", spread < 0.30)
    }

    @Test
    fun stuckInYardPlayerGetsReleaseValueWithinSixRolls() {
        val rules = RuleSet.standardLudo()
        // Test across 50 different random seeds
        for (seed in 1..50) {
            val dice = FairDiceEngine(Random(seed * 97))
            val engine = GameEngine(rules, fairDice = dice)
            val state = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("P1", "P2"))

            var gotSix = false
            for (attempt in 1..6) {
                val v = dice.roll(state.copy(current = 0), rules)
                if (v == 6) {
                    gotSix = true
                    break
                }
            }
            assertTrue("Seed $seed: player stuck in yard should get a 6 within 6 rolls", gotSix)
        }
    }

    @Test
    fun neverProducesFourConsecutiveExtremeLowOrHighRolls() {
        val rules = RuleSet.standardLudo()
        val dice = FairDiceEngine(Random(42))
        val engine = GameEngine(rules, fairDice = dice)
        val state = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("P1", "P2")).let { s ->
            s.copy(players = s.players.map { it.copy(tokens = listOf(5, Board.YARD, Board.YARD, Board.YARD)) })
        }

        var lowRun = 0
        var highRun = 0
        repeat(500) {
            val v = dice.roll(state.copy(current = 0), rules)
            lowRun = if (v <= 2) lowRun + 1 else 0
            highRun = if (v >= 5) highRun + 1 else 0
            assertTrue("Unexpected 4+ consecutive low rolls", lowRun < 4)
            assertTrue("Unexpected 4+ consecutive high rolls", highRun < 4)
        }
    }
}

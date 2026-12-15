package com.ludu.game.engine

import java.security.SecureRandom
import kotlin.random.Random

/**
 * Modern Fair Dice Engine (Balanced Shuffled-Bag + Yard-Escape Pity + Streak Smoothing).
 *
 * Raw independent RNG (`1..6`) naturally produces frustrating clusters where one player stays
 * stuck in the yard for 10+ turns or rolls repeated 1s/2s while another player strings together
 * 5s and 6s. This engine keeps every roll unpredictable while guaranteeing long-run fairness
 * across all seats (human and AI alike):
 *
 *  1. Per-player 12-roll shuffled bag (`2 × {1..6}`), topped up when ≤ 2 items remain so the
 *     next roll can never be deduced by card counting.
 *  2. Yard-escape pity: if a player has no active token on the board (all remaining tokens in
 *     yard), after 4 misses the 5th roll has a boosted release chance and the 6th roll guarantees
 *     a release value from the bag.
 *  3. Cold/Hot streak smoothing: prevents 4+ consecutive low rolls (`≤ 2`) or 4+ consecutive
 *     high rolls (`≥ 5`) by pulling a balancing value from the player's own bag.
 */
class FairDiceEngine(
    private val nextIntFn: (Int) -> Int = { bound -> defaultSecureRandom.nextInt(bound) },
) {
    constructor(random: Random) : this({ bound -> random.nextInt(bound) })

    private class PlayerDiceState {
        val bag = ArrayDeque<Int>(14)
        var stuckInYardStreak = 0
        var lowStreak = 0
        var highStreak = 0
    }

    private val perPlayer = mutableMapOf<Int, PlayerDiceState>()

    fun reset() {
        perPlayer.clear()
    }

    fun roll(state: GameState, rules: RuleSet): Int {
        val playerIdx = state.current
        val pState = perPlayer.getOrPut(playerIdx) { PlayerDiceState() }
        ensureBag(pState)

        val player = state.players.getOrNull(playerIdx)
        val allRemainingInYard = player != null &&
            player.tokens.any { it == Board.YARD } &&
            player.tokens.none { it in 0 until Board.FINISH }

        val releaseValues = rules.releaseValues.ifEmpty { setOf(6) }

        val picked: Int = when {
            // 1. Yard-escape pity: guarantee a release value by the 6th stuck roll (boosted on 5th)
            allRemainingInYard && pState.stuckInYardStreak >= 5 ->
                drawMatching(pState) { it in releaseValues } ?: drawFront(pState)

            allRemainingInYard && pState.stuckInYardStreak == 4 && nextIntFn(100) < 65 ->
                drawMatching(pState) { it in releaseValues } ?: drawFront(pState)

            // 2. Cold-streak relief: never 4 consecutive low rolls (<= 2)
            pState.lowStreak >= 3 ->
                drawMatching(pState) { it in 4..6 } ?: drawFront(pState)

            // 3. Hot-streak smoothing: never 4 consecutive high rolls (>= 5)
            pState.highStreak >= 3 ->
                drawMatching(pState) { it in 1..4 } ?: drawFront(pState)

            else -> drawFront(pState)
        }

        // Update streaks for this player
        if (allRemainingInYard) {
            if (picked in releaseValues) pState.stuckInYardStreak = 0
            else pState.stuckInYardStreak++
        } else {
            pState.stuckInYardStreak = 0
        }

        if (picked <= 2) {
            pState.lowStreak++
            pState.highStreak = 0
        } else if (picked >= 5) {
            pState.highStreak++
            pState.lowStreak = 0
        } else {
            pState.lowStreak = 0
            pState.highStreak = 0
        }

        return picked
    }

    private fun ensureBag(pState: PlayerDiceState) {
        if (pState.bag.size > 2) return
        val fresh = MutableList(12) { (it % 6) + 1 }
        // Fisher-Yates shuffle using SecureRandom / injected RNG
        for (i in fresh.lastIndex downTo 1) {
            val j = nextIntFn(i + 1)
            val tmp = fresh[i]
            fresh[i] = fresh[j]
            fresh[j] = tmp
        }
        pState.bag.addAll(fresh)
    }

    private fun drawFront(pState: PlayerDiceState): Int {
        ensureBag(pState)
        return pState.bag.removeFirst()
    }

    private fun drawMatching(pState: PlayerDiceState, predicate: (Int) -> Boolean): Int? {
        ensureBag(pState)
        val idx = pState.bag.indexOfFirst(predicate)
        if (idx < 0) return null
        val value = pState.bag.removeAt(idx)
        return value
    }

    companion object {
        private val defaultSecureRandom = SecureRandom()
    }
}

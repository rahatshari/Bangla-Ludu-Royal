package com.ludu.game.engine

import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
enum class AiDifficulty { EASY, MEDIUM, HARD }

/** Heuristic computer player (team-aware when [RuleSet.teamPlay] is enabled, with selectable difficulty). */
object Ai {
    fun chooseMove(
        engine: GameEngine,
        state: GameState,
        difficulty: AiDifficulty = AiDifficulty.HARD,
        random: Random = Random.Default,
    ): MoveChoice {
        if (state.movable.size <= 1) return state.movable.first()
        if (difficulty == AiDifficulty.EASY && random.nextFloat() < 0.42f) {
            return state.movable.random(random)
        }
        val roller = state.current
        return state.movable.maxByOrNull { choice ->
            val owner = choice.player
            val from = state.players[owner].tokens[choice.token]
            val to = engine.target(state, owner, choice.token, state.dice, roller) ?: return@maxByOrNull Int.MIN_VALUE
            val base = score(engine, state, roller, owner, from, to, difficulty)
            val jitter = if (difficulty == AiDifficulty.MEDIUM) random.nextInt(-12, 13) else 0
            base + jitter
        } ?: state.movable.first()
    }

    private fun score(
        engine: GameEngine,
        state: GameState,
        roller: Int,
        owner: Int,
        from: Int,
        to: Int,
        difficulty: AiDifficulty,
    ): Int {
        val color = state.players[owner].color
        var s = 0
        val absTo = Board.absolute(color, to)
        val absFrom = Board.absolute(color, from)
        val needCaptureUrgently = engine.rules.mustCaptureToEnterHome && engine.sideCaptures(state, owner) == 0

        // 1. Cutting opponent tokens (extra valuable if opponent is far along or we need a capture to unlock home!)
        if (absTo != null && !engine.isSafe(absTo)) {
            var victims = 0
            var maxVictimProgress = 0
            for (q in state.players.indices) {
                if (engine.areTeammates(state, owner, q)) continue
                val opp = state.players[q]
                val hit = opp.tokens.filter { Board.absolute(opp.color, it) == absTo }
                if (hit.isEmpty()) continue
                if (engine.rules.doubleIsSafe && engine.sideTokensAt(state, q, absTo) >= 2) {
                    // Only cuttable if PairCutsPair is active and we already have a friendly token there!
                    val pairCuts = "pair_cuts_pair" in engine.rules.customRules && engine.sideTokensAt(state, owner, absTo) >= 1
                    if (!pairCuts) continue
                }
                victims += hit.size
                maxVictimProgress = maxOf(maxVictimProgress, hit.maxOrNull() ?: 0)
            }
            if (victims > 0) {
                s += 115 + (victims - 1) * 35
                if (difficulty == AiDifficulty.HARD) {
                    s += maxVictimProgress / 2
                    if (needCaptureUrgently) s += 65
                }
            }
        }

        // 2. Reaching Home (FINISH)
        if (to == Board.FINISH) {
            s += 90
            if (difficulty == AiDifficulty.HARD) {
                val remainingForOwner = state.players[owner].tokens.count { it != Board.FINISH }
                if (remainingForOwner == 1) s += 25
            }
        }

        // 3. Releasing from Yard
        if (from == Board.YARD) {
            s += 55
            val activeOnTrack = state.players[owner].tokens.count { it in 0..Board.LAST_TRACK }
            if (activeOnTrack == 0) s += 18
            if (engine.rules.teamPlay && owner != roller && activeOnTrack == 0) s += 10
        }

        // 4. Entering safe Home Column
        if (from <= Board.LAST_TRACK && to > Board.LAST_TRACK) s += 48

        // 5. Landing on Safe Square or forming a Safe Pair / Blockade
        if (absTo != null) {
            if (engine.isSafe(absTo)) {
                s += 24
            } else if ((engine.rules.doubleIsSafe || engine.rules.blockadeEnabled) &&
                engine.sideTokensAt(state, owner, absTo) >= 1
            ) {
                s += if (difficulty == AiDifficulty.HARD) 28 else 16
            }
        }

        // 6. Avoid breaking an existing safe pair when threatened
        if (difficulty == AiDifficulty.HARD && absFrom != null && !engine.isSafe(absFrom)) {
            if (engine.rules.doubleIsSafe && engine.sideTokensAt(state, owner, absFrom) == 2 &&
                threatened(engine, state, owner, absFrom)
            ) {
                s -= 22
            }
        }

        // 7. Danger awareness: opponents within 6 squares behind destination / escaping current danger
        if (absTo != null && !engine.isSafe(absTo) && threatened(engine, state, owner, absTo)) {
            val safeByPair = engine.rules.doubleIsSafe && engine.sideTokensAt(state, owner, absTo) >= 1
            if (!safeByPair) s -= if (difficulty == AiDifficulty.HARD) 36 else 24
        }
        if (absFrom != null && !engine.isSafe(absFrom) && threatened(engine, state, owner, absFrom)) {
            s += if (difficulty == AiDifficulty.HARD) 32 else 22
        }

        // 8. Forward progress bonus (or stalking bonus if mustCaptureToEnterHome and near home entry without capture)
        if (needCaptureUrgently && from in 44..Board.LAST_TRACK && to <= Board.LAST_TRACK) {
            s -= 10 // avoid getting stuck right at the locked home entrance if another token can hunt
        } else {
            s += to.coerceAtLeast(0) / 3
        }

        return s
    }

    private fun threatened(engine: GameEngine, state: GameState, owner: Int, abs: Int): Boolean =
        state.players.indices.any { q ->
            if (engine.areTeammates(state, owner, q)) return@any false
            val opp = state.players[q]
            opp.tokens.any { rel ->
                val a = Board.absolute(opp.color, rel) ?: return@any false
                val dist = (abs - a + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
                dist in 1..6 && rel + dist <= Board.LAST_TRACK
            }
        }
}

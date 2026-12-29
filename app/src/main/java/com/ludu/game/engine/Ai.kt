package com.ludu.game.engine

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.random.Random

@Serializable
enum class AiDifficulty { EASY, MEDIUM, HARD }

/**
 * Human-like tactical Ludo AI engine using exact post-move simulation, probabilistic threat/rescue
 * expected-value calculus, safe-star ambush stalking, home-column conservation, 2v2 team pair synergy,
 * and 2-ply stacked-dice combo lookahead.
 */
object Ai {

    /**
     * In stacked-dice mode ([GameState.pendingDice] size > 1), selects which queued die index
     * produces the strongest tactical sequence (e.g. cutting first to earn a bonus roll, or setting up a 2-die combo).
     */
    fun chooseBestDieIndex(
        engine: GameEngine,
        state: GameState,
        difficulty: AiDifficulty = AiDifficulty.HARD,
    ): Int {
        if (state.phase != Phase.MOVE || state.pendingDice.size <= 1) return state.activeDieIndex
        if (difficulty == AiDifficulty.EASY) return state.activeDieIndex

        var bestIdx = state.activeDieIndex
        var bestScore = Int.MIN_VALUE
        val seenDiceValues = HashSet<Int>(4)

        for (idx in state.pendingDice.indices) {
            val dieVal = state.pendingDice[idx]
            if (!seenDiceValues.add(dieVal)) continue
            val probed = if (idx == state.activeDieIndex && state.dice == dieVal) {
                state
            } else {
                engine.selectPendingDie(state, idx)
            }
            if (probed.movable.isEmpty() || probed.activeDieIndex != idx) continue
            val topMoveScore = probed.movable.maxOfOrNull { choice ->
                evaluateChoice(engine, probed, choice, difficulty, allowTwoPly = true)
            } ?: Int.MIN_VALUE
            if (topMoveScore > bestScore) {
                bestScore = topMoveScore
                bestIdx = idx
            }
        }
        return bestIdx
    }

    fun chooseMove(
        engine: GameEngine,
        state: GameState,
        difficulty: AiDifficulty = AiDifficulty.HARD,
        random: Random = Random.Default,
    ): MoveChoice {
        if (state.movable.size <= 1) return state.movable.first()
        if (difficulty == AiDifficulty.EASY && random.nextFloat() < 0.34f) {
            return state.movable.random(random)
        }

        // Deduplicate identical (owner, fromPos) tokens (e.g. 3 yard tokens) so evaluation work stays minimal
        val uniqueChoices = ArrayList<MoveChoice>(state.movable.size)
        val seenOwnerPos = HashSet<Int>(8)
        for (c in state.movable) {
            val pos = state.players[c.player].tokens[c.token]
            val key = (c.player shl 8) or (pos + 2)
            if (seenOwnerPos.add(key)) {
                uniqueChoices.add(c)
            }
        }
        if (uniqueChoices.size <= 1) return uniqueChoices.first()

        return uniqueChoices.maxByOrNull { choice ->
            val tactical = evaluateChoice(
                engine = engine,
                state = state,
                choice = choice,
                difficulty = difficulty,
                allowTwoPly = difficulty == AiDifficulty.HARD,
            )
            val humanJitter = when (difficulty) {
                AiDifficulty.HARD -> random.nextInt(0, 4) // subtle human tie-breaking among equal moves
                AiDifficulty.MEDIUM -> random.nextInt(-22, 23)
                AiDifficulty.EASY -> random.nextInt(-48, 49)
            }
            tactical + humanJitter
        } ?: state.movable.first()
    }

    private fun evaluateChoice(
        engine: GameEngine,
        state: GameState,
        choice: MoveChoice,
        difficulty: AiDifficulty,
        allowTwoPly: Boolean,
    ): Int {
        val roller = state.current
        val owner = choice.player
        val from = state.players[owner].tokens[choice.token]
        val to = engine.target(state, owner, choice.token, state.dice, roller) ?: return Int.MIN_VALUE / 2

        val after = runCatching { engine.move(state, choice) }.getOrNull() ?: return Int.MIN_VALUE / 2
        var total = scoreSimulatedMove(engine, state, after, roller, owner, choice.token, from, to, difficulty)

        // 2-ply lookahead when stacked dice queue continues in Phase.MOVE for the same roller!
        if (allowTwoPly && after.phase == Phase.MOVE && after.current == roller && after.movable.isNotEmpty()) {
            val bestFollowUp = after.movable.maxOfOrNull { nextChoice ->
                val nextOwner = nextChoice.player
                val nextFrom = after.players[nextOwner].tokens[nextChoice.token]
                val nextTo = engine.target(after, nextOwner, nextChoice.token, after.dice, roller)
                    ?: return@maxOfOrNull Int.MIN_VALUE / 4
                val after2 = runCatching { engine.move(after, nextChoice) }.getOrNull()
                    ?: return@maxOfOrNull Int.MIN_VALUE / 4
                scoreSimulatedMove(engine, after, after2, roller, nextOwner, nextChoice.token, nextFrom, nextTo, difficulty)
            } ?: 0
            total += (bestFollowUp * 0.85).roundToInt()
        }

        return total
    }

    private fun scoreSimulatedMove(
        engine: GameEngine,
        before: GameState,
        after: GameState,
        roller: Int,
        owner: Int,
        tokenIdx: Int,
        from: Int,
        to: Int,
        difficulty: AiDifficulty,
    ): Int {
        // 0. Winning / finishing the match or side immediately is supreme
        if (after.phase == Phase.OVER && after.ranking.firstOrNull()?.let { engine.areTeammates(before, roller, it) } == true) {
            return 2500
        }
        if (owner !in before.ranking && owner in after.ranking) {
            return 1900
        }

        val rules = engine.rules
        val color = before.players[owner].color
        val absFrom = Board.absolute(color, from)
        val absTo = Board.absolute(color, to)
        val isHard = difficulty == AiDifficulty.HARD
        val needCaptureUrgently = rules.mustCaptureToEnterHome && engine.sideCaptures(before, owner) == 0
        var s = 0.0

        // 1. Exact Verified Captures (weighted by victim's board progress & leader threat!)
        val cutTokens = after.lastEvent.capturedTokens
        if (cutTokens.isNotEmpty() || after.lastEvent.type == EventType.CAPTURED) {
            var cutCount = 0
            var cutProgressSum = 0
            var leaderThreatBonus = 0
            for (victimChoice in cutTokens) {
                val vPlayer = before.players.getOrNull(victimChoice.player) ?: continue
                if (engine.areTeammates(before, owner, victimChoice.player)) continue
                val vRel = vPlayer.tokens.getOrNull(victimChoice.token)?.coerceAtLeast(0) ?: 0
                cutCount++
                cutProgressSum += vRel
                val victimFinishedCount = vPlayer.tokens.count { it == Board.FINISH }
                if (victimFinishedCount >= 2 || vRel >= 38) {
                    leaderThreatBonus += 52 // Stop opponent who is close to winning!
                }
            }
            if (cutCount > 0) {
                s += 235.0 * cutCount + cutProgressSum * (if (isHard) 3.8 else 2.4) + leaderThreatBonus
                if (needCaptureUrgently) s += 185.0
            }
        }

        // Bonus roll earned (from capture, home reach, or 6)
        if (after.current == roller && after.phase == Phase.ROLL && before.phase == Phase.MOVE) {
            s += 76.0
        }

        // 2. Reaching Home (FINISH) & Home-Column Entry vs Inner Home-Column Conservation
        when {
            to == Board.FINISH -> {
                s += 165.0
                val remaining = before.players[owner].tokens.count { it != Board.FINISH }
                if (remaining <= 2) s += 38.0
            }
            from <= Board.LAST_TRACK && to >= Board.HOME_COLUMN_START -> {
                // Crossing from vulnerable main track into 100%-safe Home Column!
                s += 108.0
            }
            from >= Board.HOME_COLUMN_START && to < Board.FINISH -> {
                // Already safe inside Home Column (51..54 -> 52..55): real humans conserve small dice & prioritize track tokens!
                s -= if (isHard) 22.0 else 10.0
                if (to == Board.FINISH - 1) {
                    // Leaving a token at 55 needing an exact 1 when not finishing is awkward unless other moves are dangerous
                    s -= if (isHard) 14.0 else 6.0
                }
            }
        }

        // 3. Smart Yard Release & Active Token Spread (2-3 active tokens = human safe-valve control)
        if (from == Board.YARD) {
            val controllable = engine.controllableOwners(before, roller)
            val ownerActiveOnTrack = before.players[owner].tokens.count { it in 0..Board.LAST_TRACK }
            val sideActiveOnTrack = controllable.sumOf { o -> before.players[o].tokens.count { it in 0..Board.LAST_TRACK } }
            s += when {
                ownerActiveOnTrack == 0 -> 152.0
                ownerActiveOnTrack == 1 -> 108.0
                sideActiveOnTrack <= 2 -> 92.0
                else -> 68.0
            }
            if (rules.teamPlay && owner != roller && ownerActiveOnTrack == 0) {
                s += 24.0 // Help partner get onto the board!
            }
        }

        // 4. Probabilistic Capture Risk Delta (Rescue threatened runners, avoid stepping off safe stars into ambushes!)
        val riskWeight = when (difficulty) {
            AiDifficulty.HARD -> 1.0
            AiDifficulty.MEDIUM -> 0.72
            AiDifficulty.EASY -> 0.40
        }
        val riskBefore = if (from in 0..Board.LAST_TRACK) expectedTokenLoss(engine, before, owner, from) else 0.0
        val riskAfter = if (to in 0..Board.LAST_TRACK) expectedTokenLoss(engine, after, owner, to) else 0.0
        s += (riskBefore - riskAfter) * riskWeight

        // Extra penalty for breaking an existing 2-token safe pair while opponents lurk behind absFrom
        if (isHard && absFrom != null && !engine.isSafe(absFrom) && rules.doubleIsSafe) {
            if (engine.sideTokensAt(before, owner, absFrom) == 2 && rawHitProbability(engine, before, owner, absFrom) > 0.12) {
                s -= 54.0
            }
        }

        // 5. Safe Anchor Landing & Teammate Rescue-Pairing
        if (absTo != null) {
            if (engine.isSafe(absTo)) {
                // Safe star / start anchor is extra valuable in mid-to-late track
                s += 32.0 + (to.coerceAtLeast(0) * 0.42)
            } else if ((rules.doubleIsSafe || rules.blockadeEnabled) && engine.sideTokensAt(after, owner, absTo) >= 2) {
                // Forming a safe pair — extra huge if the teammate/own token already sitting there was in danger!
                val allyWasInDanger = rawHitProbability(engine, before, owner, absTo) > 0.12
                s += if (allyWasInDanger) 64.0 else 34.0
            }
        }

        // 6. Predatory Ambush & Stalking (positioning 1..6 steps behind exposed high-value opponents!)
        if (isHard && absTo != null && riskAfter < 28.0) {
            val stalkBonus = computeStalkingPressure(engine, after, owner, absTo, onSafeAnchor = engine.isSafe(absTo))
            s += stalkBonus
        }

        // 7. Strategic Progression & Runner Sprint
        if (from != Board.YARD && to <= Board.LAST_TRACK) {
            val stepGain = if (to >= from) to - from else (Board.LAST_TRACK - from) + 1 + to
            if (needCaptureUrgently && from in 43..Board.LAST_TRACK) {
                // Keep tokens hunting opponents rather than stalling before unlocking Home
                s -= 8.0
            } else {
                // Accelerate leading runner when close to Home Column (36..50)
                val sprintMultiplier = if (to >= 38) 1.55 else 0.95
                s += stepGain * 2.2 * sprintMultiplier + to * 0.35
            }
        }

        // Slight preference for advancing own tokens first in standard non-shared team play when scores are otherwise tied
        if (rules.teamPlay && owner == roller && tokenIdx >= 0) {
            s += 2.0
        }

        return s.roundToInt()
    }

    /**
     * Computes expected progress loss (`hitProbability * valueAtRisk`) if token at [rel] of [owner] is cut on opponents' upcoming turns.
     */
    private fun expectedTokenLoss(
        engine: GameEngine,
        state: GameState,
        owner: Int,
        rel: Int,
    ): Double {
        if (rel !in 0..Board.LAST_TRACK) return 0.0
        val color = state.players[owner].color
        val abs = Board.absolute(color, rel) ?: return 0.0
        if (engine.isSafe(abs)) return 0.0
        if (engine.rules.doubleIsSafe && engine.sideTokensAt(state, owner, abs) >= 2) {
            val oppCanPairCut = "pair_cuts_pair" in engine.rules.customRules &&
                hasOpponentPairCutThreat(engine, state, owner, abs)
            if (!oppCanPairCut) return 0.0
        }

        val hitProb = rawHitProbability(engine, state, owner, abs)
        if (hitProb <= 0.0) return 0.0

        // Value at risk grows non-linearly as the token nears the Home Column (losing step 48 hurts ~6x more than step 3!)
        val tokenImportance = (rel + 10.0) * (if (rel >= 36) 7.4 else 6.1)
        return hitProb * tokenImportance
    }

    /**
     * Estimates probability (`0.0 .. 0.95`) that at least one opponent cuts an exposed token at [abs] within 1 turn.
     */
    private fun rawHitProbability(
        engine: GameEngine,
        state: GameState,
        owner: Int,
        abs: Int,
    ): Double {
        var surviveProb = 1.0
        for (q in state.players.indices) {
            if (engine.areTeammates(state, owner, q)) continue
            val opp = state.players[q]
            var threatenedDiceMask = 0
            var sixComboChasers = 0

            for (oppRel in opp.tokens) {
                if (oppRel == Board.YARD) {
                    // Fresh release lands on opp.color.startIndex; in stacked/extra-turn 6, opponent can release on 6 then move 1..6!
                    if (engine.rules.sixGivesExtraTurn && 6 in engine.rules.releaseValues) {
                        val distFromOppStart = (abs - opp.color.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
                        if (distFromOppStart in 1..6) {
                            sixComboChasers++
                        }
                    }
                    continue
                }
                val oppAbs = Board.absolute(opp.color, oppRel) ?: continue
                val oppMustLoop = engine.rules.mustCaptureToEnterHome && engine.sideCaptures(state, q) == 0
                val dist = (abs - oppAbs + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
                if (dist in 1..6 && (oppRel + dist <= Board.LAST_TRACK || oppMustLoop)) {
                    threatenedDiceMask = threatenedDiceMask or (1 shl dist)
                } else if (engine.rules.sixGivesExtraTurn && dist in 7..12 && (oppRel + dist <= Board.LAST_TRACK || oppMustLoop)) {
                    sixComboChasers++
                }
            }

            val directHitFaces = Integer.bitCount(threatenedDiceMask)
            // Extra weight if distance 6 threatens us (rolling 6 cuts AND gives opponent another roll)
            val sixBonusRisk = if ((threatenedDiceMask and (1 shl 6)) != 0) 0.035 else 0.0
            val pOpp = (directHitFaces / 6.0 + sixBonusRisk + sixComboChasers * (1.0 / 36.0)).coerceAtMost(0.85)
            surviveProb *= (1.0 - pOpp)
        }
        return (1.0 - surviveProb).coerceIn(0.0, 0.95)
    }

    private fun hasOpponentPairCutThreat(
        engine: GameEngine,
        state: GameState,
        owner: Int,
        abs: Int,
    ): Boolean = state.players.indices.any { q ->
        if (engine.areTeammates(state, owner, q)) return@any false
        engine.sideTokensAt(state, q, abs) >= 1 && rawHitProbability(engine, state, owner, abs) > 0.0
    }

    /**
     * Rewards positioning 1..6 squares behind vulnerable opponent tokens (especially from a safe star square!)
     * to create authentic human hunting pressure.
     */
    private fun computeStalkingPressure(
        engine: GameEngine,
        state: GameState,
        owner: Int,
        myAbs: Int,
        onSafeAnchor: Boolean,
    ): Double {
        var bestTargetScore = 0.0
        for (q in state.players.indices) {
            if (engine.areTeammates(state, owner, q)) continue
            val opp = state.players[q]
            for (oppRel in opp.tokens) {
                val oppAbs = Board.absolute(opp.color, oppRel) ?: continue
                if (engine.isSafe(oppAbs)) continue
                if (engine.rules.doubleIsSafe && engine.sideTokensAt(state, q, oppAbs) >= 2) continue
                val distAhead = (oppAbs - myAbs + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
                if (distAhead in 1..6) {
                    val targetValue = 16.0 + oppRel * 0.55 + if (onSafeAnchor) 16.0 else 0.0
                    if (targetValue > bestTargetScore) {
                        bestTargetScore = targetValue
                    }
                }
            }
        }
        return bestTargetScore
    }
}

package com.ludu.game.engine

import kotlin.random.Random

/**
 * Pure, deterministic Ludo rules engine. It never rolls dice itself: callers pass the
 * dice value in, which keeps it testable and lets the network host be the only source
 * of randomness.
 */
class GameEngine(
    val rules: RuleSet,
    private val hooks: List<RuleHook> = RegionalRules.hooksFor(rules),
    private val fairDice: FairDiceEngine = FairDiceEngine(),
) {

    fun newGame(colors: List<PlayerColor>, names: List<String>): GameState {
        require(colors.size in 2..4) { "2-4 players required" }
        fairDice.reset()
        val initialTokens = buildList {
            add(if (rules.startWithOneOut) 0 else Board.YARD)
            add(Board.YARD)
            add(if (rules.quickMode) Board.FINISH else Board.YARD)
            add(if (rules.quickMode) Board.FINISH else Board.YARD)
        }
        val players = colors.mapIndexed { i, c ->
            PlayerState(color = c, name = names.getOrElse(i) { c.name }, tokens = initialTokens)
        }
        return GameState(players = players)
    }

    fun rollDice(random: Random = Random.Default): Int = random.nextInt(1, 7)

    /** Modern balanced roll using [FairDiceEngine] (per-player shuffled bag + pity + streak smoothing). */
    fun rollDice(state: GameState): Int = fairDice.roll(state, rules)

    // ------------------------------------------------------------------ team & board queries

    fun areTeammates(state: GameState, a: Int, b: Int): Boolean =
        a == b || (rules.teamPlay && state.players[a].color.teamId == state.players[b].color.teamId)

    fun partnerOf(state: GameState, player: Int): Int? =
        if (!rules.teamPlay) null
        else state.players.indices.firstOrNull { it != player && areTeammates(state, player, it) }

    /**
     * Player indices whose tokens [roller] is allowed to move on [roller]'s turn.
     *
     * With [RuleSet.teamPlay] and [RuleSet.partnerSharedControl] enabled (the regional rule),
     * [roller] may freely move either their own tokens or their partner's tokens on any roll.
     */
    /** Whether [player] has reached the required number of Home tokens for this [RuleSet] (4 in Classic, 1 in Ludo King Quick Mode). */
    fun isPlayerFinished(player: PlayerState): Boolean =
        player.tokens.count { it == Board.FINISH } >= rules.tokensToWin.coerceIn(1, 4)

    fun controllableOwners(state: GameState, roller: Int = state.current): List<Int> {
        if (!rules.teamPlay) return listOf(roller)
        val partner = partnerOf(state, roller)
        return when {
            rules.partnerSharedControl -> listOfNotNull(roller, partner)
            isPlayerFinished(state.players[roller]) -> listOfNotNull(partner)
            else -> listOf(roller)
        }
    }

    fun isSafe(abs: Int): Boolean =
        rules.safeSquares && (abs in Board.startSquares || (rules.starSquaresSafe && abs in Board.starSquares))

    /** Number of tokens of [player] standing on absolute track square [abs]. */
    fun tokensAt(state: GameState, player: Int, abs: Int): Int {
        val p = state.players[player]
        return p.tokens.count { Board.absolute(p.color, it) == abs }
    }

    /** Number of tokens belonging to [player]'s side (player + partner in team play) at [abs]. */
    fun sideTokensAt(state: GameState, player: Int, abs: Int): Int =
        state.players.indices.filter { areTeammates(state, player, it) }.sumOf { tokensAt(state, it, abs) }

    private fun opponentBlockAt(state: GameState, owner: Int, abs: Int): Boolean =
        state.players.indices.any { q -> !areTeammates(state, owner, q) && sideTokensAt(state, q, abs) >= 2 }

    fun sideCaptures(state: GameState, owner: Int): Int =
        state.players.indices.filter { areTeammates(state, owner, it) }.sumOf { state.players[it].captures }

    /**
     * Whether [owner] is allowed to bring a token out of [Board.YARD] onto their start square (`0`).
     * When start squares are safe ([isSafe]), opponent tokens resting on [owner]'s start square
     * share the sanctuary peacefully and cannot deadlock [owner] inside their yard.
     */
    fun canReleaseFromYard(state: GameState, owner: Int): Boolean {
        val startAbs = Board.absolute(state.players[owner].color, 0)!!
        if (rules.blockadeEnabled && !isSafe(startAbs) && opponentBlockAt(state, owner, startAbs)) {
            return false
        }
        return true
    }

    /** Destination of [token] of [owner] with [dice] when rolled by [roller], or null if illegal. */
    fun target(state: GameState, owner: Int, token: Int, dice: Int, roller: Int = state.current): Int? {
        val p = state.players[owner]
        val from = p.tokens[token]
        if (from == Board.FINISH) return null

        val to: Int
        if (from == Board.YARD) {
            if (dice !in rules.releaseValues) return null
            if (!canReleaseFromYard(state, owner)) return null
            to = 0
        } else {
            val mustLoopTrack = rules.mustCaptureToEnterHome &&
                from <= Board.LAST_TRACK &&
                from + dice > Board.LAST_TRACK &&
                sideCaptures(state, owner) == 0
            var t = if (mustLoopTrack) {
                (from + dice) % (Board.LAST_TRACK + 1)
            } else {
                from + dice
            }
            if (!mustLoopTrack && t > Board.FINISH) {
                if (rules.exactRollToFinish) return null
                t = Board.FINISH
            }
            if (rules.blockadeEnabled) {
                val trackSteps = if (mustLoopTrack) dice else minOf(t, Board.LAST_TRACK) - from
                for (step in 1..trackSteps) {
                    val r = (from + step) % (Board.LAST_TRACK + 1)
                    if (opponentBlockAt(state, owner, Board.absolute(p.color, r)!!)) return null
                }
            }
            if (rules.arrowMode && t in 0..Board.LAST_TRACK) {
                val absLand = Board.absolute(p.color, t)
                if (absLand != null && absLand in Board.arrowSquares && t + Board.ARROW_BOOST <= Board.LAST_TRACK) {
                    t += Board.ARROW_BOOST
                }
            }
            to = t
        }
        if (hooks.any { !it.allowMove(this, state, roller, owner, token, from, to, dice) }) return null
        return to
    }

    fun legalMoves(state: GameState, roller: Int = state.current, dice: Int = state.dice): List<MoveChoice> {
        if (dice !in 1..6) return emptyList()
        val owners = controllableOwners(state, roller)
        return buildList {
            for (owner in owners) {
                for (token in state.players[owner].tokens.indices) {
                    if (target(state, owner, token, dice, roller) != null) {
                        add(MoveChoice(owner, token))
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ actions

    fun roll(state: GameState, dice: Int): GameState {
        require(state.phase == Phase.ROLL) { "Not in roll phase" }
        require(dice in 1..6)
        val sixes = if (dice == 6) state.consecutiveSixes + 1 else 0
        val updatedPlayers = if (dice == 6) {
            state.players.toMutableList().also { list ->
                val cur = list[state.current]
                list[state.current] = cur.copy(sixes = cur.sixes + 1)
            }
        } else {
            state.players
        }
        val history = (state.diceHistory + dice).takeLast(8)
        val rolled = state.copy(
            players = updatedPlayers,
            dice = dice,
            consecutiveSixes = sixes,
            version = state.version + 1,
            rollId = state.rollId + 1,
            diceHistory = history,
            turnCount = state.turnCount + 1,
            lastEvent = GameEvent(EventType.ROLLED, state.current, dice = dice),
        )

        if (dice == 6 && rules.maxConsecutiveSixes > 0 && sixes >= rules.maxConsecutiveSixes) {
            return nextTurn(
                rolled.copy(pendingDice = emptyList(), activeDieIndex = 0),
                extraTurn = false,
                event = GameEvent(EventType.THREE_SIXES, state.current, dice = dice),
            )
        }

        val afterHooks = hooks.fold(rolled) { s, h -> h.afterRoll(this, s) }
        if (rules.stackedDiceRoll) {
            val newQueue = state.pendingDice + dice
            val rollsAgain = dice == 6 && rules.sixGivesExtraTurn
            if (rollsAgain) {
                return afterHooks.copy(
                    phase = Phase.ROLL,
                    pendingDice = newQueue,
                    activeDieIndex = 0,
                    movable = emptyList(),
                )
            }
            return enterMoveWithQueue(afterHooks, newQueue, fallbackEvent = GameEvent(EventType.NO_MOVE, state.current, dice = dice))
        }

        val moves = legalMoves(afterHooks)
        return if (moves.isEmpty()) {
            // No legal move available (e.g., last token needs < 6 to reach Home): rolling a 6 does NOT grant an extra turn.
            nextTurn(afterHooks, extraTurn = false, event = GameEvent(EventType.NO_MOVE, state.current, dice = dice))
        } else {
            afterHooks.copy(phase = Phase.MOVE, movable = moves)
        }
    }

    /** Returns the indices in [GameState.pendingDice] that currently have at least one legal move. */
    fun playablePendingDieIndices(state: GameState): Set<Int> {
        if (state.phase != Phase.MOVE || state.pendingDice.isEmpty()) return emptySet()
        val playableValues = HashMap<Int, Boolean>(4)
        return buildSet {
            state.pendingDice.forEachIndexed { idx, die ->
                val ok = playableValues.getOrPut(die) {
                    legalMoves(state.copy(dice = die, activeDieIndex = idx)).isNotEmpty()
                }
                if (ok) add(idx)
            }
        }
    }

    /** Switches which queued die in [GameState.pendingDice] will be played next (stackedDiceRoll mode). */
    fun selectPendingDie(state: GameState, index: Int): GameState {
        if (state.phase != Phase.MOVE || index !in state.pendingDice.indices) return state
        if (index == state.activeDieIndex && state.dice == state.pendingDice[index]) return state
        val chosenDie = state.pendingDice[index]
        val probe = state.copy(dice = chosenDie, activeDieIndex = index)
        val moves = legalMoves(probe)
        if (moves.isEmpty()) return state
        // Emit EventType.NONE so UI never replays the previous token hop animation/SFX or locks touches!
        return probe.copy(
            movable = moves,
            version = state.version + 1,
            lastEvent = GameEvent(EventType.NONE, player = state.current, dice = chosenDie),
        )
    }

    private fun enterMoveWithQueue(
        state: GameState,
        queue: List<Int>,
        fallbackEvent: GameEvent,
    ): GameState {
        for (idx in queue.indices) {
            val die = queue[idx]
            val probe = state.copy(dice = die, pendingDice = queue, activeDieIndex = idx)
            val moves = legalMoves(probe)
            if (moves.isNotEmpty()) {
                return probe.copy(phase = Phase.MOVE, movable = moves)
            }
        }
        return nextTurn(
            state.copy(pendingDice = emptyList(), activeDieIndex = 0),
            extraTurn = false,
            event = fallbackEvent,
        )
    }

    /**
     * Checks whether the last remaining token of the controllable side can legally capture an opponent
     * under [RuleSet.lastTokenCaptureNeedsBonus]:
     * if only 1 unfinished token remains (zero in yard, zero other tokens on track), the token cannot capture
     * if remaining queued dice + capture bonus roll cannot all be used.
     */
    private fun canLastTokenCapture(
        stateBeforeMove: GameState,
        roller: Int,
        to: Int,
        remainingDice: List<Int>,
    ): Boolean {
        if (!rules.lastTokenCaptureNeedsBonus) return true
        val owners = controllableOwners(stateBeforeMove, roller)
        val totalUnfinished = owners.sumOf { o -> stateBeforeMove.players[o].tokens.count { it != Board.FINISH } }
        if (totalUnfinished > 1) return true
        // Only 1 unfinished token left on this side (none in yard to release on bonus roll).
        // Simulate remaining queued dice on this single token:
        var pos = to
        for (d in remainingDice) {
            val nextPos = pos + d
            if (nextPos > Board.FINISH) return false
            pos = nextPos
        }
        // After spending remaining dice, the token must still be able to use a full capture bonus roll (1..6).
        // If pos >= Board.FINISH or pos > Board.FINISH - 6 (i.e. inside home column 51..55), a bonus roll cannot be guaranteed usable.
        return pos <= Board.FINISH - 6
    }

    /** Convenience overload for moving one of the current player's own tokens. */
    fun move(state: GameState, token: Int): GameState = move(state, MoveChoice(state.current, token))

    fun move(state: GameState, choice: MoveChoice): GameState {
        require(state.phase == Phase.MOVE) { "Not in move phase" }
        val roller = state.current
        require(choice.player in controllableOwners(state, roller)) { "Cannot control player ${choice.player}" }
        val owner = choice.player
        val token = choice.token
        val dice = state.dice
        val to = target(state, owner, token, dice, roller) ?: throw IllegalArgumentException("Illegal move")
        val ownerState = state.players[owner]
        val from = ownerState.tokens[token]

        val remainingDice = if (rules.stackedDiceRoll && state.pendingDice.isNotEmpty()) {
            val removeIdx = state.activeDieIndex.coerceIn(0, state.pendingDice.lastIndex)
            state.pendingDice.filterIndexed { i, _ -> i != removeIdx }
        } else {
            emptyList()
        }

        var players = state.players.toMutableList()
        players[owner] = ownerState.copy(tokens = ownerState.tokens.toMutableList().also { it[token] = to })

        var captured = 0
        var victim = -1
        val capturedList = mutableListOf<MoveChoice>()
        val abs = Board.absolute(ownerState.color, to)
        val allowCaptureHere = canLastTokenCapture(state, roller, to, remainingDice)
        if (abs != null && !isSafe(abs) && allowCaptureHere) {
            val tempState = state.copy(players = players)
            for (q in players.indices) {
                // Teammates never cut each other.
                if (areTeammates(tempState, owner, q)) continue
                val opp = players[q]
                val hitIndices = opp.tokens.indices.filter { Board.absolute(opp.color, opp.tokens[it]) == abs }
                if (hitIndices.isEmpty()) continue
                if (rules.doubleIsSafe && sideTokensAt(tempState, q, abs) >= 2) continue
                val lostStepPoints = hitIndices.sumOf { idx ->
                    val rel = opp.tokens[idx].coerceAtLeast(0)
                    // Token 0 started on square 0 with 0 release points when startWithOneOut is enabled; other tokens earned +1 on release.
                    if (idx == 0 && rules.startWithOneOut) rel else rel + 1
                }
                players[q] = opp.copy(
                    tokens = opp.tokens.mapIndexed { idx, rel -> if (idx in hitIndices) Board.YARD else rel },
                    score = (opp.score - lostStepPoints).coerceAtLeast(0),
                )
                captured += hitIndices.size
                victim = q
                hitIndices.forEach { idx -> capturedList += MoveChoice(q, idx) }
            }
        }
        val stepPoints = when {
            from == Board.YARD -> 1
            to >= from -> to - from
            else -> (Board.LAST_TRACK - from) + 1 + to
        }
        val reachedHome = to == Board.FINISH
        val gainedScore = stepPoints + captured * RUSH_CAPTURE_BONUS + if (reachedHome) RUSH_HOME_BONUS else 0
        players[roller] = players[roller].copy(
            captures = players[roller].captures + captured,
            moves = players[roller].moves + 1,
            score = players[roller].score + gainedScore,
        )

        val eventType = when {
            captured > 0 -> EventType.CAPTURED
            reachedHome -> EventType.REACHED_HOME
            from == Board.YARD -> EventType.RELEASED
            else -> EventType.MOVED
        }

        var after = state.copy(
            players = players,
            version = state.version + 1,
            lastEvent = GameEvent(
                type = eventType,
                player = roller,
                victim = victim,
                dice = dice,
                movedOwner = owner,
                movedToken = token,
                fromPos = from,
                toPos = to,
                capturedTokens = capturedList,
            ),
        )
        after = hooks.fold(after) { s, h -> h.afterMove(this, state, s, roller, choice) }
        players = after.players.toMutableList()
        val finalCaptured = after.lastEvent.type == EventType.CAPTURED || captured > 0

        var ranking = after.ranking
        if (rules.teamPlay) {
            val teamMembers = players.indices.filter { players[it].color.teamId == players[owner].color.teamId }
            if (teamMembers.all { isPlayerFinished(players[it]) }) {
                val orderedTeam = listOf(roller) + teamMembers.filter { it != roller }
                val newlyRanked = orderedTeam.filter { it !in ranking }
                if (newlyRanked.isNotEmpty()) {
                    ranking = ranking + newlyRanked
                    after = after.copy(ranking = ranking, lastEvent = after.lastEvent.copy(type = EventType.PLAYER_FINISHED))
                }
            }
        } else if (isPlayerFinished(players[owner]) && owner !in ranking) {
            ranking = ranking + owner
            after = after.copy(ranking = ranking, lastEvent = after.lastEvent.copy(type = EventType.PLAYER_FINISHED))
        }

        if (rules.stackedDiceRoll) {
            // Check if match is already over before continuing stacked dice queue
            val unfinished = after.players.indices.filter { it !in after.ranking }
            val gameDone = if (rules.teamPlay) {
                val totalTeams = after.players.map { it.color.teamId }.distinct().size
                val remainingTeams = unfinished.map { after.players[it].color.teamId }.distinct().size
                unfinished.isEmpty() || (totalTeams >= 2 && remainingTeams <= 1)
            } else {
                unfinished.size <= 1
            }
            if (gameDone) {
                return nextTurn(after.copy(pendingDice = emptyList(), activeDieIndex = 0), extraTurn = false, event = after.lastEvent)
            }
            val bonusRollEarned = (finalCaptured && rules.captureGivesExtraTurn) || (reachedHome && rules.homeGivesExtraTurn)
            if (bonusRollEarned && roller !in after.ranking) {
                return after.copy(
                    phase = Phase.ROLL,
                    consecutiveSixes = 0,
                    pendingDice = remainingDice,
                    activeDieIndex = 0,
                    movable = emptyList(),
                )
            }
            if (remainingDice.isNotEmpty() && roller !in after.ranking) {
                return enterMoveWithQueue(after, remainingDice, fallbackEvent = after.lastEvent)
            }
            return nextTurn(after.copy(pendingDice = emptyList(), activeDieIndex = 0), extraTurn = false, event = after.lastEvent)
        }

        val defaultExtra = (dice == 6 && rules.sixGivesExtraTurn) ||
            (finalCaptured && rules.captureGivesExtraTurn) ||
            (reachedHome && rules.homeGivesExtraTurn)
        val extra = hooks.firstNotNullOfOrNull { it.extraTurn(this, after, roller, dice, captured > 0, reachedHome) }
            ?: defaultExtra

        return nextTurn(after, extraTurn = extra, event = after.lastEvent)
    }

    /** Concludes a Ludo King Rush Mode match when the 5-minute timer expires, ranking remaining players by score. */
    fun finishByRushScore(state: GameState): GameState {
        if (state.phase == Phase.OVER) return state
        val unfinished = state.players.indices.filter { it !in state.ranking }
        val sortedRemaining = unfinished.sortedWith(
            compareByDescending<Int> { state.players[it].score }
                .thenByDescending { state.players[it].captures }
                .thenByDescending { state.players[it].tokens.count { pos -> pos == Board.FINISH } },
        )
        val finalRanking = state.ranking + sortedRemaining
        return state.copy(
            phase = Phase.OVER,
            ranking = finalRanking,
            movable = emptyList(),
            pendingDice = emptyList(),
            activeDieIndex = 0,
            version = state.version + 1,
            lastEvent = GameEvent(
                type = EventType.GAME_OVER,
                player = finalRanking.firstOrNull() ?: state.current,
            ),
        )
    }

    /**
     * Immediately concludes a match once all human seats have finished (leaving only AI bots),
     * ranking the remaining AI seats fairly by finished tokens, board progress, captures, and score,
     * while preserving [GameState.lastEvent] move metadata so the winning hop animation plays smoothly.
     */
    fun finishRemainingByProgress(state: GameState): GameState {
        if (state.phase == Phase.OVER) return state
        val unfinished = state.players.indices.filter { it !in state.ranking }
        val sortedRemaining = unfinished.sortedWith(
            compareByDescending<Int> { idx -> state.players[idx].tokens.count { it == Board.FINISH } }
                .thenByDescending { idx -> state.players[idx].tokens.sumOf { if (it == Board.YARD) 0 else it + 1 } }
                .thenByDescending { idx -> state.players[idx].captures }
                .thenByDescending { idx -> state.players[idx].score },
        )
        val finalRanking = state.ranking + sortedRemaining
        return state.copy(
            phase = Phase.OVER,
            ranking = finalRanking,
            movable = emptyList(),
            pendingDice = emptyList(),
            activeDieIndex = 0,
            version = state.version + 1,
            lastEvent = state.lastEvent.copy(
                type = EventType.GAME_OVER,
                player = finalRanking.firstOrNull() ?: state.current,
            ),
        )
    }

    /**
     * Records a timed-out turn for [playerIdx] under Ludo King's 3-Life rule.
     * Returns `(updatedState, exceededLimit)` where `exceededLimit == true` once [RuleSet.maxMissedTurns] is reached.
     */
    fun recordMissedTurn(state: GameState, playerIdx: Int): Pair<GameState, Boolean> {
        if (playerIdx !in state.players.indices) return state to false
        val updatedPlayers = state.players.toMutableList()
        val target = updatedPlayers[playerIdx]
        val nextMissed = target.missedTurns + 1
        updatedPlayers[playerIdx] = target.copy(missedTurns = nextMissed)
        val updatedState = state.copy(players = updatedPlayers, version = state.version + 1)
        val exceeded = rules.maxMissedTurns > 0 && nextMissed >= rules.maxMissedTurns
        return updatedState to exceeded
    }

    /**
     * Forfeits/skips the current player's turn (e.g. when they do not respond within 30s)
     * and immediately starts the next unfinished player's turn in [Phase.ROLL].
     * Emits `EventType.NO_MOVE` with `dice = 0` so all peers distinguish a timeout skip from
     * an actual no-move dice roll (`dice in 1..6`) while remaining 100% compatible with protocol v6.
     */
    fun skipTurn(state: GameState): GameState {
        if (state.phase == Phase.OVER) return state
        val skippedPlayer = state.current
        val bumped = state.copy(
            version = state.version + 1,
            turnCount = state.turnCount + 1,
        )
        return nextTurn(
            state = bumped,
            extraTurn = false,
            event = GameEvent(EventType.NO_MOVE, player = skippedPlayer, dice = 0),
        )
    }

    // ------------------------------------------------------------------ turn handling

    private fun nextTurn(state: GameState, extraTurn: Boolean, event: GameEvent): GameState {
        val unfinished = state.players.indices.filter { it !in state.ranking }
        val gameDone = if (rules.teamPlay) {
            val totalTeams = state.players.map { it.color.teamId }.distinct().size
            val remainingTeams = unfinished.map { state.players[it].color.teamId }.distinct().size
            unfinished.isEmpty() || (totalTeams >= 2 && remainingTeams <= 1)
        } else {
            unfinished.size <= 1
        }
        if (gameDone) {
            return state.copy(
                phase = Phase.OVER,
                ranking = state.ranking + unfinished,
                movable = emptyList(),
                pendingDice = emptyList(),
                activeDieIndex = 0,
                lastEvent = event.copy(type = EventType.GAME_OVER),
            )
        }
        if (extraTurn && state.current !in state.ranking) {
            return state.copy(phase = Phase.ROLL, movable = emptyList(), lastEvent = event)
        }
        var next = state.current
        do {
            next = (next + 1) % state.players.size
        } while (next in state.ranking)
        return state.copy(
            current = next,
            phase = Phase.ROLL,
            consecutiveSixes = 0,
            movable = emptyList(),
            pendingDice = emptyList(),
            activeDieIndex = 0,
            lastEvent = event,
        )
    }

    companion object {
        const val RUSH_CAPTURE_BONUS = 15
        const val RUSH_HOME_BONUS = 56
    }
}

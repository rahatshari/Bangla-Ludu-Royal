package com.ludu.game.engine

/**
 * Extension point for additional regional rules that need custom code beyond [RuleSet].
 *
 * Each method has a neutral default so a hook only overrides what it needs.
 */
interface RuleHook {
    /** Unique id stored in [RuleSet.customRules]. */
    val id: String

    /** Names shown on the Rules screen. */
    val nameBn: String get() = id
    val nameEn: String get() = id

    /** Return false to forbid [roller] from moving [token] of [owner] from [from] to [to] using [dice]. */
    fun allowMove(
        engine: GameEngine,
        state: GameState,
        roller: Int,
        owner: Int,
        token: Int,
        from: Int,
        to: Int,
        dice: Int,
    ): Boolean = true

    /** Called after a roll has been applied. May modify the state. */
    fun afterRoll(engine: GameEngine, state: GameState): GameState = state

    /** Called after a move has been applied (before the turn passes). May modify the state. */
    fun afterMove(engine: GameEngine, before: GameState, after: GameState, roller: Int, choice: MoveChoice): GameState = after

    /** Return true / false to force an extra turn decision, or null to keep the default. */
    fun extraTurn(engine: GameEngine, state: GameState, roller: Int, dice: Int, captured: Boolean, reachedHome: Boolean): Boolean? = null
}

/**
 * Registry of additional custom Bangladeshi / South Asian regional rule hooks.
 */
object RegionalRules {
    /**
     * 1. মাঠে গুটি না থাকলে ঘর থেকে নামানো বাধ্যতামূলক:
     * If the controllable side currently has zero tokens on the main track (0..LAST_TRACK) and
     * rolls a release value while a yard token can legally come out, moving inside the home column is forbidden.
     */
    val MustReleaseWhenTrackEmpty = object : RuleHook {
        override val id = "must_release_empty"
        override val nameBn = "মাঠে সচল গুটি না থাকলে ঘর থেকে গুটি নামানো বাধ্যতামূলক"
        override val nameEn = "Must release a token from house when none are on the main track"

        override fun allowMove(
            engine: GameEngine,
            state: GameState,
            roller: Int,
            owner: Int,
            token: Int,
            from: Int,
            to: Int,
            dice: Int,
        ): Boolean {
            if (from == Board.YARD) return true
            if (dice !in engine.rules.releaseValues) return true
            val owners = engine.controllableOwners(state, roller)
            val anyOnTrack = owners.any { o -> state.players[o].tokens.any { it in 0..Board.LAST_TRACK } }
            if (anyOnTrack) return true
            // Check whether any yard token can legally come out without invoking this hook recursively.
            val canReleaseAny = owners.any { o ->
                val p = state.players[o]
                p.tokens.any { pos -> pos == Board.YARD } && engine.canReleaseFromYard(state, o)
            }
            return !canReleaseAny
        }
    }

    /**
     * 2. জোড়ায়ে জোড়া কাটা (Pair Cuts Pair):
     * When [RuleSet.doubleIsSafe] protects pairs from single tokens, landing a second friendly token
     * onto an unsafe square to form your own pair cuts an opponent's pair on that square!
     */
    val PairCutsPair = object : RuleHook {
        override val id = "pair_cuts_pair"
        override val nameBn = "জোড়ায়ে জোড়া কাটা (নিজের জোড়া বানিয়ে প্রতিপক্ষের জোড়া কাটা)"
        override val nameEn = "Pair cuts pair (forming a friendly pair cuts an opponent pair)"

        override fun afterMove(
            engine: GameEngine,
            before: GameState,
            after: GameState,
            roller: Int,
            choice: MoveChoice,
        ): GameState {
            if (!engine.rules.doubleIsSafe) return after
            val owner = choice.player
            val to = after.players[owner].tokens[choice.token]
            val abs = Board.absolute(after.players[owner].color, to) ?: return after
            if (engine.isSafe(abs)) return after
            // Did we form a pair (2+ friendly side tokens) at destination?
            if (engine.sideTokensAt(after, owner, abs) < 2) return after

            val players = after.players.toMutableList()
            var newlyCut = 0
            var victim = after.lastEvent.victim
            val cutChoices = after.lastEvent.capturedTokens.toMutableList()

            for (q in players.indices) {
                if (engine.areTeammates(after, owner, q)) continue
                val opp = players[q]
                val hitIndices = opp.tokens.indices.filter { Board.absolute(opp.color, opp.tokens[it]) == abs }
                if (hitIndices.isEmpty()) continue
                val lostStepPoints = hitIndices.sumOf { idx ->
                    val rel = opp.tokens[idx].coerceAtLeast(0)
                    if (idx == 0 && engine.rules.startWithOneOut) rel else rel + 1
                }
                players[q] = opp.copy(
                    tokens = opp.tokens.mapIndexed { idx, rel -> if (idx in hitIndices) Board.YARD else rel },
                    score = (opp.score - lostStepPoints).coerceAtLeast(0),
                )
                newlyCut += hitIndices.size
                victim = q
                hitIndices.forEach { idx -> cutChoices += MoveChoice(q, idx) }
            }
            if (newlyCut == 0) return after

            players[roller] = players[roller].copy(
                captures = players[roller].captures + newlyCut,
                score = players[roller].score + newlyCut * GameEngine.RUSH_CAPTURE_BONUS,
            )
            return after.copy(
                players = players,
                lastEvent = after.lastEvent.copy(
                    type = EventType.CAPTURED,
                    victim = victim,
                    capturedTokens = cutChoices,
                ),
            )
        }

        override fun extraTurn(
            engine: GameEngine,
            state: GameState,
            roller: Int,
            dice: Int,
            captured: Boolean,
            reachedHome: Boolean,
        ): Boolean? {
            if (!captured && state.lastEvent.type == EventType.CAPTURED && engine.rules.captureGivesExtraTurn) {
                return true
            }
            return null
        }
    }

    /**
     * 3. ১ (পুট) উঠলেও আবার দান:
     * Traditional Bangla "ছক্কা-পুট" rule where rolling a 1 also awards an extra roll.
     */
    val BonusTurnOnOne = object : RuleHook {
        override val id = "bonus_on_one"
        override val nameBn = "১ (পুট) উঠলেও আবার দান পাওয়া যাবে"
        override val nameEn = "Rolling 1 (Put) also grants a bonus roll"

        override fun extraTurn(
            engine: GameEngine,
            state: GameState,
            roller: Int,
            dice: Int,
            captured: Boolean,
            reachedHome: Boolean,
        ): Boolean? = if (dice == 1) true else null
    }

    /**
     * 4. নিজের অন্তত ১টি গুটি ঘরে উঠলে পার্টনারের গুটি চালানো:
     * Optional team rule variant: when [RuleSet.partnerSharedControl] is on, restricts moving
     * partner's tokens until at least 1 of the roller's own tokens has reached FINISH (unless roller has no own move).
     */
    val PartnerAfterFirstHome = object : RuleHook {
        override val id = "partner_after_one_home"
        override val nameBn = "নিজের অন্তত ১টি গুটি ঘরে ওঠার পর পার্টনারের গুটি চালানো"
        override val nameEn = "Control partner tokens after at least 1 own token reaches home"

        override fun allowMove(
            engine: GameEngine,
            state: GameState,
            roller: Int,
            owner: Int,
            token: Int,
            from: Int,
            to: Int,
            dice: Int,
        ): Boolean {
            if (!engine.rules.teamPlay || owner == roller) return true
            val ownHasHome = state.players[roller].tokens.any { it == Board.FINISH }
            if (ownHasHome) return true
            // Still allow moving partner if roller has no legal move of their own on this roll
            val rollerHasOwnMove = state.players[roller].tokens.indices.any { t ->
                engine.target(state, roller, t, dice, roller) != null
            }
            return !rollerHasOwnMove
        }
    }

    val all: List<RuleHook> = listOf(
        MustReleaseWhenTrackEmpty,
        PairCutsPair,
        BonusTurnOnOne,
        PartnerAfterFirstHome,
    )

    fun hooksFor(rules: RuleSet): List<RuleHook> = all.filter { it.id in rules.customRules }
}

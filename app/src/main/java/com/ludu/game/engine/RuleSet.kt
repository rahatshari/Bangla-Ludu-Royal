package com.ludu.game.engine

import kotlinx.serialization.Serializable

/**
 * Curated rule presets matching popular Bangladeshi & modern Ludo modes.
 */
enum class RulePreset {
    /** Default Bangla partnership Ludo: 2v2 opposite corners, free partner control from turn 1. */
    BANGLA_TEAM,
    /** Classic individual 2–4 player Ludo. */
    CLASSIC_SOLO,
    /** Modern fast-paced 2-token Rush Ludo with 1 token already on start square. */
    QUICK_RUSH,
    /** Traditional hardcore regional Ludo: release on 1 & 6, pair safe, blockade, must cut to enter home. */
    HARDCORE_REGIONAL;

    fun toRuleSet(): RuleSet = when (this) {
        BANGLA_TEAM -> RuleSet()
        CLASSIC_SOLO -> RuleSet(
            teamPlay = false,
            partnerSharedControl = false,
        )
        QUICK_RUSH -> RuleSet(
            teamPlay = false,
            partnerSharedControl = false,
            quickMode = true,
            startWithOneOut = true,
        )
        HARDCORE_REGIONAL -> RuleSet(
            teamPlay = true,
            partnerSharedControl = true,
            releaseValues = setOf(1, 6),
            blockadeEnabled = true,
            doubleIsSafe = true,
            mustCaptureToEnterHome = true,
            customRules = setOf("pair_cuts_pair"),
        )
    }
}

/**
 * All configurable game rules.
 *
 * Every regional ("আঞ্চলিক") and modern variation that can be expressed as a switch or parameter
 * lives here, so it can be toggled from the Rules / Lobby screen and is sent from the
 * host to every connected phone when a network game starts.
 */
@Serializable
data class RuleSet(
    /**
     * Team / Partnership mode (দলগত খেলা):
     * Opposite colours play as a team (Red + Yellow vs Green + Blue).
     * Teammates never cut each other, and a team wins when all 8 of its tokens reach home.
     */
    val teamPlay: Boolean = true,
    /**
     * Regional partner rule: on your turn, with any dice value, you may freely bring out
     * or move either your own token or your partner's token with no prior requirement.
     * (When false in [teamPlay], you can only move your partner's tokens after your own 4 are home.)
     */
    val partnerSharedControl: Boolean = true,
    /** Dice values that let a token leave the yard. Classic: only 6. Some regions also allow 1. */
    val releaseValues: Set<Int> = setOf(6),
    /** Rolling a 6 gives another roll. */
    val sixGivesExtraTurn: Boolean = true,
    /** Rolling this many sixes in a row forfeits the turn (0 = no limit). */
    val maxConsecutiveSixes: Int = 3,
    /** Capturing (cutting / "কাটা") an opponent token gives another roll. */
    val captureGivesExtraTurn: Boolean = true,
    /** Bringing a token home gives another roll. */
    val homeGivesExtraTurn: Boolean = true,
    /** Start squares are safe (tokens there cannot be captured). */
    val safeSquares: Boolean = true,
    /** Star squares are safe as well (needs [safeSquares]). */
    val starSquaresSafe: Boolean = true,
    /** Two or more tokens of the same side on one square form a block opponents cannot pass or land on. */
    val blockadeEnabled: Boolean = false,
    /** Two or more tokens of the same side on one square ("জোড়া") cannot be captured. */
    val doubleIsSafe: Boolean = false,
    /** A player/team must capture at least one opponent token before entering the home column. */
    val mustCaptureToEnterHome: Boolean = false,
    /** An exact roll is required to reach home. If false, an overshoot just lands on home. */
    val exactRollToFinish: Boolean = true,
    /** Modern Quick Ludo mode: 2 active tokens per player (2 already home) for fast 5-minute matches. */
    val quickMode: Boolean = false,
    /** Start the match with 1 token per player already placed on their starting square. */
    val startWithOneOut: Boolean = false,
    /** Per-turn countdown timer in seconds (0 = unlimited, or 15 / 30 / 45). */
    val turnTimerSeconds: Int = 0,
    /** Arrow variation: landing on one of the 4 arrow squares boosts the pawn forward by [Board.ARROW_BOOST] cells. */
    val arrowMode: Boolean = false,
    /** Number of tokens required in Home to win (Classic: 4; Ludo King Quick Mode: 1). */
    val tokensToWin: Int = 4,
    /** Match countdown duration in seconds for Ludo King Rush Mode (0 = unlimited, 300 = 5-minute Rush). */
    val rushDurationSeconds: Int = 0,
    /** Ludo King 3-Life rule: max missed turns before auto AI takeover (0 = disabled, 3 = standard timed). */
    val maxMissedTurns: Int = 0,
    /** Bangla Team Ludo: roll all consecutive 6s + final die first (e.g. 6 then 2), then play all queued dice together. */
    val stackedDiceRoll: Boolean = false,
    /** Bangla Team Ludo: when only 1 unfinished token remains (none in yard), it cannot capture if the bonus roll cannot be used. */
    val lastTokenCaptureNeedsBonus: Boolean = false,
    /** IDs of extra custom regional rules (see [RegionalRules]) that are switched on. */
    val customRules: Set<String> = emptySet(),
) {
    /** Infers which standard variation this [RuleSet] corresponds to (for multiplayer lobby sync). */
    fun detectVariation(): OfflineVariation = when {
        rushDurationSeconds > 0 -> OfflineVariation.RUSH
        tokensToWin == 1 -> OfflineVariation.QUICK
        arrowMode -> OfflineVariation.ARROW
        quickMode -> OfflineVariation.BLITZ
        mustCaptureToEnterHome -> OfflineVariation.MASTER
        else -> OfflineVariation.CLASSIC
    }

    /**
     * Distinguishes Exclusive Custom Team Ludo (2v2 — "আমার নিয়ম") from Standard Ludo King Team Up (2v2).
     * Standard 2v2 uses standard Ludo rules with `partnerSharedControl = false`; Custom Team Ludo enables
     * regional partnership rules such as free partner control, stacked dice, unsafe stars, or custom hooks.
     */
    fun isCustomTeamLudu(): Boolean = teamPlay && (
        partnerSharedControl ||
            stackedDiceRoll ||
            lastTokenCaptureNeedsBonus ||
            !starSquaresSafe ||
            (customRules - "pair_cuts_pair").isNotEmpty() ||
            releaseValues != setOf(6)
        )

    companion object {
        /**
         * User's exclusive Custom Team Ludo (2v2) default rules:
         * - 30s turn timer
         * - Stacked Dice Roll (roll 6 + next die first, then play all queued dice; 3 sixes forfeit)
         * - Last token cannot capture if capture bonus roll cannot be used
         * - Secondary hollow star squares are NOT safe (tokens can be cut there)
         * - Same-team pairs cannot be cut (doubleIsSafe = true)
         */
        fun customTeamLuduDefault(): RuleSet = RuleSet(
            teamPlay = true,
            partnerSharedControl = true,
            turnTimerSeconds = 30,
            starSquaresSafe = false,
            doubleIsSafe = true,
            stackedDiceRoll = true,
            lastTokenCaptureNeedsBonus = true,
        )

        /**
         * Pure standard commercial Ludo rules (Ludo King / Ludo Club standard) used across all
         * non-Team-2v2 modes (Online, Vs Computer, Pass & Play, Wi-Fi, and Bluetooth).
         * Includes Safe Pair (`doubleIsSafe = true`) + Pair Cuts Pair (`pair_cuts_pair`).
         */
        fun standardLudo(turnTimerSeconds: Int = 0): RuleSet = RuleSet(
            teamPlay = false,
            partnerSharedControl = false,
            releaseValues = setOf(6),
            sixGivesExtraTurn = true,
            maxConsecutiveSixes = 3,
            captureGivesExtraTurn = true,
            homeGivesExtraTurn = true,
            safeSquares = true,
            starSquaresSafe = true,
            blockadeEnabled = false,
            doubleIsSafe = true,
            mustCaptureToEnterHome = false,
            exactRollToFinish = true,
            quickMode = false,
            startWithOneOut = false,
            turnTimerSeconds = turnTimerSeconds,
            arrowMode = false,
            tokensToWin = 4,
            rushDurationSeconds = 0,
            maxMissedTurns = if (turnTimerSeconds > 0) 3 else 0,
            stackedDiceRoll = false,
            lastTokenCaptureNeedsBonus = false,
            customRules = setOf("pair_cuts_pair"),
        )

        /** Builds rules for commercial Ludo King variations (Classic, Quick, Rush, Arrow, Blitz, Master). */
        fun forOfflineVariation(
            variation: OfflineVariation,
            teamUp: Boolean = false,
            turnTimerSeconds: Int = 0,
        ): RuleSet {
            val base = when (variation) {
                OfflineVariation.CLASSIC -> standardLudo(turnTimerSeconds)
                OfflineVariation.QUICK -> standardLudo(turnTimerSeconds).copy(
                    tokensToWin = 1,
                    mustCaptureToEnterHome = true,
                    startWithOneOut = true,
                )
                OfflineVariation.RUSH -> standardLudo(turnTimerSeconds.coerceAtLeast(15)).copy(
                    rushDurationSeconds = 300,
                    startWithOneOut = true,
                    maxMissedTurns = 3,
                )
                OfflineVariation.ARROW -> standardLudo(turnTimerSeconds).copy(arrowMode = true)
                OfflineVariation.BLITZ -> standardLudo(turnTimerSeconds).copy(
                    quickMode = true,
                    startWithOneOut = true,
                )
                OfflineVariation.MASTER -> standardLudo(turnTimerSeconds).copy(
                    mustCaptureToEnterHome = true,
                    blockadeEnabled = true,
                    doubleIsSafe = true,
                )
            }
            // Standard commercial 2v2 (Ludo King / Ludo Club): own 4 tokens first, then help partner!
            // Custom regional partner rules live exclusively inside the separate Team Ludo (2v2) mode.
            return if (teamUp) base.copy(teamPlay = true, partnerSharedControl = false) else base
        }
    }
}

enum class OfflineVariation {
    CLASSIC,
    QUICK,
    RUSH,
    ARROW,
    BLITZ,
    MASTER,
}

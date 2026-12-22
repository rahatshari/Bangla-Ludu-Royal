package com.ludu.game.data

import android.content.Context
import com.ludu.game.engine.AiDifficulty
import com.ludu.game.engine.GameState
import com.ludu.game.engine.RuleSet
import com.ludu.game.net.Seat
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class BoardSkin { ROYAL_CLASSIC, MIDNIGHT_ARENA, WOODEN_HERITAGE }

@Serializable
data class PlayerStats(
    val gamesPlayed: Int = 0,
    val wins: Int = 0,
    val teamWins: Int = 0,
    val totalCaptures: Int = 0,
    val totalSixes: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val xp: Int = 0,
) {
    val level: Int get() = (xp / 150) + 1
    val xpInLevel: Int get() = xp % 150
    val winRatePercent: Int get() = if (gamesPlayed == 0) 0 else ((wins * 100) / gamesPlayed)
}

@Serializable
data class SavedLocalMatch(
    val seats: List<Seat>,
    val rules: RuleSet,
    val state: GameState,
)

/** Persistent store for player profile, modern preferences, lifetime stats, and saved local game. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("ludu", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    var playerName: String
        get() = sp.getString("name", null) ?: ""
        set(v) = sp.edit().putString("name", v).apply()

    /** True only after the player has entered and saved their mandatory name on first launch. */
    var hasCompletedProfileSetup: Boolean
        get() = sp.getBoolean("profileSetupDone", false) || !sp.getString("name", null).isNullOrBlank()
        set(v) = sp.edit().putBoolean("profileSetupDone", v).apply()

    var playerAvatar: String
        get() = sp.getString("avatar", null) ?: "👑"
        set(v) = sp.edit().putString("avatar", v).apply()

    /** Stable unique player ID generated once per install for online friend presence & invites. */
    val playerUid: String
        get() {
            val existing = sp.getString("playerUid", null)
            if (!existing.isNullOrBlank()) return existing
            val fresh = "u_" + java.util.UUID.randomUUID().toString().replace("-", "").take(12)
            sp.edit().putString("playerUid", fresh).apply()
            return fresh
        }

    var autoMove: Boolean
        get() = sp.getBoolean("autoMove", true)
        set(v) = sp.edit().putBoolean("autoMove", v).apply()

    var soundEnabled: Boolean
        get() = sp.getBoolean("soundEnabled", true)
        set(v) = sp.edit().putBoolean("soundEnabled", v).apply()

    var hapticsEnabled: Boolean
        get() = sp.getBoolean("hapticsEnabled", true)
        set(v) = sp.edit().putBoolean("hapticsEnabled", v).apply()

    var autoUpdateEnabled: Boolean
        get() = sp.getBoolean("autoUpdateEnabled", true)
        set(v) = sp.edit().putBoolean("autoUpdateEnabled", v).apply()

    /** App language tag; defaults to Bangla ("bn") on fresh install per Phase 2.1 requirement. */
    var languageTag: String
        get() = sp.getString("languageTag", "bn") ?: "bn"
        set(v) = sp.edit().putString("languageTag", v).apply()

    var boardSkin: BoardSkin
        get() = sp.getString("boardSkin", null)?.let {
            runCatching { BoardSkin.valueOf(it) }.getOrNull()
        } ?: BoardSkin.ROYAL_CLASSIC
        set(v) = sp.edit().putString("boardSkin", v.name).apply()

    var aiDifficulty: AiDifficulty
        get() = sp.getString("aiDifficulty", null)?.let {
            runCatching { AiDifficulty.valueOf(it) }.getOrNull()
        } ?: AiDifficulty.HARD
        set(v) = sp.edit().putString("aiDifficulty", v.name).apply()

    var standardTurnTimerSeconds: Int
        get() = sp.getInt("standardTurnTimerSeconds", 30)
        set(v) = sp.edit().putInt("standardTurnTimerSeconds", v).apply()

    /** Regional rules strictly scoped to Team Ludo (2v2) only — never applied to standard modes. */
    var teamRules: RuleSet
        get() {
            val saved = sp.getString("teamRules", null)?.let {
                try { json.decodeFromString(RuleSet.serializer(), it) } catch (_: Exception) { null }
            }?.copy(teamPlay = true)
            if (saved == null) {
                return RuleSet.customTeamLuduDefault()
            }
            if (!sp.getBoolean("teamRegionalV312Migrated", false)) {
                val upgraded = saved.copy(
                    teamPlay = true,
                    turnTimerSeconds = if (saved.turnTimerSeconds <= 0) 30 else saved.turnTimerSeconds,
                    starSquaresSafe = false,
                    doubleIsSafe = true,
                    stackedDiceRoll = true,
                    lastTokenCaptureNeedsBonus = true,
                )
                sp.edit()
                    .putString("teamRules", json.encodeToString(RuleSet.serializer(), upgraded))
                    .putBoolean("teamRegionalV312Migrated", true)
                    .apply()
                return upgraded
            }
            return saved
        }
        set(v) = sp.edit()
            .putString("teamRules", json.encodeToString(RuleSet.serializer(), v.copy(teamPlay = true)))
            .putBoolean("teamRegionalV312Migrated", true)
            .apply()

    var rules: RuleSet
        get() = sp.getString("rules", null)?.let {
            try { json.decodeFromString(RuleSet.serializer(), it) } catch (e: Exception) { null }
        } ?: RuleSet.standardLudo()
        set(v) = sp.edit().putString("rules", json.encodeToString(RuleSet.serializer(), v)).apply()

    var stats: PlayerStats
        get() = sp.getString("stats", null)?.let {
            try { json.decodeFromString(PlayerStats.serializer(), it) } catch (e: Exception) { null }
        } ?: PlayerStats()
        set(v) = sp.edit().putString("stats", json.encodeToString(PlayerStats.serializer(), v)).apply()

    var savedMatch: SavedLocalMatch?
        get() = sp.getString("savedMatch", null)?.let {
            try { json.decodeFromString(SavedLocalMatch.serializer(), it) } catch (e: Exception) { null }
        }
        set(v) {
            if (v == null) sp.edit().remove("savedMatch").apply()
            else sp.edit().putString("savedMatch", json.encodeToString(SavedLocalMatch.serializer(), v)).apply()
        }

    /** Clears saved local match snapshot while keeping user profile & settings intact. */
    fun clearSavedMatchData() {
        sp.edit().remove("savedMatch").apply()
    }

    /** Wipes all stored local preferences, stats, rules, and saved match data on user request. */
    fun clearAll() {
        sp.edit().clear().apply()
    }

    companion object {
        val AVATARS = listOf("👑", "🦁", "🐯", "🦅", "⚡", "🔥", "🎯", "🌟", "🎮", "💎", "🚀", "🛡️")
    }
}

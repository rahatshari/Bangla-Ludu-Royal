package com.ludu.game.engine

import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import com.ludu.game.ui.Mode
import com.ludu.game.ui.TeamCoopAuth
import com.ludu.game.ui.hopStepsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LudoKingRulesTest {

    @Test
    fun quickModeLoopsAroundTrackUntilCaptureThenUnlocksHomeAndWinsOnFirstToken() {
        val rules = RuleSet.forOfflineVariation(OfflineVariation.QUICK, teamUp = false)
        assertEquals(1, rules.tokensToWin)
        assertTrue(rules.mustCaptureToEnterHome)
        assertFalse(rules.teamPlay)
        assertEquals(OfflineVariation.QUICK, rules.detectVariation())

        val engine = GameEngine(rules)
        // Token 0 at rel 50 (one step before home column), 0 captures -> CANNOT enter home column,
        // loops smoothly around the main track (50 + 2 -> rel 1) instead of deadlocking!
        val lockedState = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B")).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "A", listOf(50, Board.YARD, Board.YARD, Board.YARD), captures = 0),
                PlayerState(PlayerColor.YELLOW, "B", listOf(0, Board.YARD, Board.YARD, Board.YARD), captures = 0),
            ),
        )
        assertEquals(1, engine.target(lockedState, owner = 0, token = 0, dice = 2))
        assertEquals(0, engine.target(lockedState, owner = 0, token = 0, dice = 1))
        val looped = engine.move(engine.roll(lockedState, 2), MoveChoice(0, 0))
        assertEquals(1, looped.players[0].tokens[0])
        assertEquals(2, hopStepsFor(looped.lastEvent))

        // Once 1 capture is achieved, home column unlocks cleanly (50 + 2 -> 52 inside home column)
        val unlockedState = lockedState.copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "A", listOf(50, Board.YARD, Board.YARD, Board.YARD), captures = 1),
                PlayerState(PlayerColor.YELLOW, "B", listOf(0, Board.YARD, Board.YARD, Board.YARD), captures = 0),
            ),
        )
        assertEquals(52, engine.target(unlockedState, owner = 0, token = 0, dice = 2))

        // After 1 capture, bringing 1 token to Board.FINISH (56) immediately wins the Quick match!
        val readyToWin = lockedState.copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "A", listOf(54, Board.YARD, Board.YARD, Board.YARD), captures = 1),
                PlayerState(PlayerColor.YELLOW, "B", listOf(0, Board.YARD, Board.YARD, Board.YARD), captures = 0),
            ),
        )
        val rolled = engine.roll(readyToWin, 2)
        val won = engine.move(rolled, MoveChoice(0, 0))
        assertEquals(Phase.OVER, won.phase)
        assertEquals(listOf(0, 1), won.ranking)
    }

    @Test
    fun rushModeAccumulatesScoreDeductsCapturedStepsAndFinishesByHighestScore() {
        val rules = RuleSet.forOfflineVariation(OfflineVariation.RUSH, teamUp = false)
        assertEquals(300, rules.rushDurationSeconds)
        assertEquals(3, rules.maxMissedTurns)
        assertFalse(rules.teamPlay)
        assertEquals(OfflineVariation.RUSH, rules.detectVariation())

        val engine = GameEngine(rules)
        val base = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))
        // RED moves token 0 (starts at 0) by 4 steps -> +4 pts
        val r1 = engine.roll(base, 4)
        val afterMove = engine.move(r1, MoveChoice(0, 0))
        assertEquals(4, afterMove.players[0].score)
        assertEquals(0, afterMove.players[1].score)

        // When Rush 5-minute clock expires, RED (4 pts) beats YELLOW (0 pts)
        val finished = engine.finishByRushScore(afterMove)
        assertEquals(Phase.OVER, finished.phase)
        assertEquals(listOf(0, 1), finished.ranking)

        // Verify Rush capture deducts the victim's lost step points (preventing infinite point farming)
        // Put YELLOW token 0 (started on 0) at YELLOW rel 10 -> abs (26+10)%52 = 36, with score = 10.
        // Put RED token 0 at RED rel 33 -> abs 33; RED rolls 3 -> lands on abs 36, cutting YELLOW!
        val beforeCut = base.copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "A", listOf(33, Board.YARD, Board.YARD, Board.YARD), score = 33),
                PlayerState(PlayerColor.YELLOW, "B", listOf(10, Board.YARD, Board.YARD, Board.YARD), score = 10),
            ),
        )
        val afterCut = engine.move(engine.roll(beforeCut, 3), MoveChoice(0, 0))
        assertEquals(EventType.CAPTURED, afterCut.lastEvent.type)
        assertEquals(Board.YARD, afterCut.players[1].tokens[0])
        assertEquals(33 + 3 + GameEngine.RUSH_CAPTURE_BONUS, afterCut.players[0].score)
        assertEquals(0, afterCut.players[1].score) // Lost all 10 step points of the captured token!
    }

    @Test
    fun threeLifeMissedTurnRuleTriggersAtThreeMisses() {
        val rules = RuleSet.standardLudo(turnTimerSeconds = 30)
        assertEquals(3, rules.maxMissedTurns)
        val engine = GameEngine(rules)
        var s = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))

        val (s1, e1) = engine.recordMissedTurn(s, 0)
        assertFalse(e1)
        assertEquals(1, s1.players[0].missedTurns)

        val (s2, e2) = engine.recordMissedTurn(s1, 0)
        assertFalse(e2)
        assertEquals(2, s2.players[0].missedTurns)

        val (s3, e3) = engine.recordMissedTurn(s2, 0)
        assertTrue(e3)
        assertEquals(3, s3.players[0].missedTurns)
    }

    @Test
    fun standardCommercialModesNeverLeakTeamPlayOrRegionalRules() {
        for (v in OfflineVariation.entries) {
            val r = RuleSet.forOfflineVariation(v, teamUp = false, turnTimerSeconds = 30)
            assertFalse("Variation $v must not enable teamPlay", r.teamPlay)
            assertFalse("Variation $v must not be classified as Custom Team Ludo", r.isCustomTeamLudu())
            assertTrue("Variation $v must enable Safe Pair", r.doubleIsSafe)
            assertEquals("Variation $v must only include standard pair_cuts_pair", setOf("pair_cuts_pair"), r.customRules)

            val rTeamUp = RuleSet.forOfflineVariation(v, teamUp = true, turnTimerSeconds = 30)
            assertTrue("TeamUp $v must enable teamPlay", rTeamUp.teamPlay)
            assertFalse("Standard TeamUp $v must NEVER be classified as Custom Team Ludo", rTeamUp.isCustomTeamLudu())
        }
        assertTrue(RuleSet.customTeamLuduDefault().isCustomTeamLudu())
    }

    @Test
    fun standardLudoProtectsPairFromSingleTokenAndPairCutsPairWithRushScoring() {
        val rules = RuleSet.forOfflineVariation(OfflineVariation.RUSH, teamUp = false)
        val engine = GameEngine(rules)
        // GREEN has a Safe Pair (2 tokens) at GREEN rel 2 -> abs (13 + 2) % 52 = 15 (unsafe square).
        // RED has token 0 at rel 13 and token 1 at rel 12.
        val base = engine.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("Red", "Green")).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "Red", listOf(13, 12, Board.YARD, Board.YARD), score = 26),
                PlayerState(PlayerColor.GREEN, "Green", listOf(2, 2, Board.YARD, Board.YARD), score = 5),
            ),
        )
        // Step 1: RED moves single token 0 onto abs 15 (rolls 2) -> CANNOT cut GREEN's Safe Pair!
        val afterSingle = engine.move(engine.roll(base, 2), MoveChoice(0, 0))
        assertEquals(EventType.MOVED, afterSingle.lastEvent.type)
        assertEquals(listOf(2, 2, Board.YARD, Board.YARD), afterSingle.players[1].tokens)
        assertEquals(0, afterSingle.players[0].captures)
        assertEquals(1, afterSingle.current) // No capture bonus turn

        // Step 2: RED's turn again — moves 2nd token (token 1, rel 12 + 3 -> 15) to form RED's own Pair -> CUTS GREEN's Pair!
        val redTurnAgain = afterSingle.copy(current = 0, phase = Phase.ROLL)
        val afterPairCut = engine.move(engine.roll(redTurnAgain, 3), MoveChoice(0, 1))
        assertEquals(EventType.CAPTURED, afterPairCut.lastEvent.type)
        assertEquals(listOf(Board.YARD, Board.YARD, Board.YARD, Board.YARD), afterPairCut.players[1].tokens)
        assertEquals(2, afterPairCut.players[0].captures)
        assertEquals(0, afterPairCut.current) // Bonus roll earned from Pair Cuts Pair!
        // Rush score check: RED gained +2 (step 1) + 3 (step 2) + 2*15 (pair cut bonus) = 26 + 35 = 61; GREEN lost 2 + 3 = 5 -> 0!
        assertEquals(26 + 2 + 3 + 2 * GameEngine.RUSH_CAPTURE_BONUS, afterPairCut.players[0].score)
        assertEquals(0, afterPairCut.players[1].score)
    }

    @Test
    fun skipTurnForfeitsTurnAndEmitsZeroDiceTimeoutEventDistinctFromNoMoveRoll() {
        val rules = RuleSet.standardLudo(turnTimerSeconds = 30)
        val engine = GameEngine(rules)
        val start = engine.newGame(listOf(PlayerColor.RED, PlayerColor.YELLOW), listOf("A", "B"))
        assertEquals(0, start.current)
        assertEquals(Phase.ROLL, start.phase)

        // Player 0 times out in ROLL phase -> turn skipped directly to Player 1 with dice = 0
        val skippedFromRoll = engine.skipTurn(start)
        assertEquals(1, skippedFromRoll.current)
        assertEquals(Phase.ROLL, skippedFromRoll.phase)
        assertEquals(0, skippedFromRoll.consecutiveSixes)
        assertEquals(EventType.NO_MOVE, skippedFromRoll.lastEvent.type)
        assertEquals(0, skippedFromRoll.lastEvent.dice)

        // Player 1 rolls 6 (enters MOVE phase) then times out -> turn skipped directly back to Player 0 with dice = 0
        val rolled = engine.roll(skippedFromRoll, 6)
        assertEquals(Phase.MOVE, rolled.phase)
        val skippedFromMove = engine.skipTurn(rolled)
        assertEquals(0, skippedFromMove.current)
        assertEquals(Phase.ROLL, skippedFromMove.phase)
        assertTrue(skippedFromMove.movable.isEmpty())
        assertEquals(EventType.NO_MOVE, skippedFromMove.lastEvent.type)
        assertEquals(0, skippedFromMove.lastEvent.dice)
    }

    @Test
    fun masterModeRespectsBlockadeAcrossLoopAroundTrack() {
        val rules = RuleSet.forOfflineVariation(OfflineVariation.MASTER, teamUp = false)
        val engine = GameEngine(rules)
        // RED at rel 49 (captures=0), GREEN blockade at abs 1 -> GREEN rel = (1 - 13 + 52) % 52 = 40.
        // RED rolling 4 would pass rel 50 -> 0 -> 1 (blocked!) -> 2, so move must be rejected.
        val greenRelAtAbs1 = (1 - PlayerColor.GREEN.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val state = engine.newGame(listOf(PlayerColor.RED, PlayerColor.GREEN), listOf("R", "G")).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "R", listOf(49, Board.YARD, Board.YARD, Board.YARD), captures = 0),
                PlayerState(PlayerColor.GREEN, "G", listOf(greenRelAtAbs1, greenRelAtAbs1, Board.YARD, Board.YARD), captures = 0),
            ),
        )
        assertNull(engine.target(state, owner = 0, token = 0, dice = 4))
        // Rolling 2 lands on rel 0 (before abs 1 blockade) -> allowed!
        assertEquals(0, engine.target(state, owner = 0, token = 0, dice = 2))
    }

    @Test
    fun standardTeamUpAllowsPartnerMoveOnlyAfterOwnFourFinished() {
        val standard2v2 = RuleSet.forOfflineVariation(OfflineVariation.CLASSIC, teamUp = true)
        assertTrue(standard2v2.teamPlay)
        assertFalse(standard2v2.partnerSharedControl)

        val engine = GameEngine(standard2v2)
        val midMatch = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("R", "G", "Y", "B"),
        ).copy(
            players = listOf(
                PlayerState(PlayerColor.RED, "R", listOf(5, Board.YARD, Board.YARD, Board.YARD)),
                PlayerState(PlayerColor.GREEN, "G", List(4) { Board.YARD }),
                PlayerState(PlayerColor.YELLOW, "Y", listOf(10, Board.YARD, Board.YARD, Board.YARD)),
                PlayerState(PlayerColor.BLUE, "B", List(4) { Board.YARD }),
            ),
        )
        // Before RED finishes all 4 own tokens, RED can ONLY control RED (index 0), NOT partner YELLOW (index 2)
        assertEquals(listOf(0), engine.controllableOwners(midMatch, roller = 0))

        // Once all 4 of RED's own tokens are Home (Board.FINISH), RED controls partner YELLOW (index 2)!
        val redFinished = midMatch.copy(
            players = midMatch.players.toMutableList().also {
                it[0] = it[0].copy(tokens = List(4) { Board.FINISH })
            },
        )
        assertEquals(listOf(2), engine.controllableOwners(redFinished, roller = 0))
    }

    @Test
    fun rollingSixWithNoLegalMovePassesTurnImmediately() {
        val engine = GameEngine(RuleSet.standardLudo())
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN),
            listOf("Red", "Green"),
        )
        // Red has 3 tokens already finished and 1 token needing exactly 3 to finish (Board.FINISH - 3).
        val endgame = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(Board.FINISH, Board.FINISH, Board.FINISH, Board.FINISH - 3))
            },
        )
        val afterSix = engine.roll(endgame, 6)
        assertEquals(EventType.NO_MOVE, afterSix.lastEvent.type)
        assertEquals(6, afterSix.lastEvent.dice)
        assertEquals(Phase.ROLL, afterSix.phase)
        assertEquals(1, afterSix.current) // Turn must pass immediately to Green (no extra turn on unusable 6)
    }

    @Test
    fun customTeamLuduStackedDiceQueuesSixThenTwoAndThreeSixesForfeit() {
        val rules = RuleSet.customTeamLuduDefault()
        val engine = GameEngine(rules)
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Red", "Green", "Yellow", "Blue"),
        )
        // Roll 6 -> stays in Phase.ROLL with pendingDice = [6]
        val r1 = engine.roll(base, 6)
        assertEquals(Phase.ROLL, r1.phase)
        assertEquals(0, r1.current)
        assertEquals(listOf(6), r1.pendingDice)

        // Roll 2 -> enters Phase.MOVE with pendingDice = [6, 2], active die = 6
        val r2 = engine.roll(r1, 2)
        assertEquals(Phase.MOVE, r2.phase)
        assertEquals(0, r2.current)
        assertEquals(listOf(6, 2), r2.pendingDice)
        assertEquals(6, r2.dice)

        // Move with 6 (release token 0) -> stays in Phase.MOVE with pendingDice = [2], active die = 2
        val m1 = engine.move(r2, MoveChoice(0, 0))
        assertEquals(Phase.MOVE, m1.phase)
        assertEquals(0, m1.current)
        assertEquals(listOf(2), m1.pendingDice)
        assertEquals(2, m1.dice)

        // Move with 2 -> queue empty, turn passes to Green (player 1)
        val m2 = engine.move(m1, MoveChoice(0, 0))
        assertEquals(Phase.ROLL, m2.phase)
        assertEquals(1, m2.current)
        assertTrue(m2.pendingDice.isEmpty())

        // Three consecutive 6s forfeit all accumulated dice
        val s1 = engine.roll(base, 6)
        val s2 = engine.roll(s1, 6)
        val s3 = engine.roll(s2, 6)
        assertEquals(EventType.THREE_SIXES, s3.lastEvent.type)
        assertEquals(1, s3.current)
        assertTrue(s3.pendingDice.isEmpty())
    }

    @Test
    fun customTeamLuduSecondaryStarNotSafeAndTeamPairProtected() {
        val rules = RuleSet.customTeamLuduDefault()
        assertFalse(rules.starSquaresSafe)
        assertTrue(rules.doubleIsSafe)
        val engine = GameEngine(rules)
        // Secondary hollow star (start + 8) is NOT safe, while primary colored start square IS safe
        assertFalse(engine.isSafe((PlayerColor.RED.startIndex + 8) % Board.TRACK_LENGTH))
        assertTrue(engine.isSafe(PlayerColor.RED.startIndex))

        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Red", "Green", "Yellow", "Blue"),
        )
        // Put 1 Green token on Red's secondary star (rel 8 for Red -> abs 8 -> rel 47 for Green since Green starts at 13: (13+47)%52 = 8)
        val greenRelAtAbs8 = (8 - PlayerColor.GREEN.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val singleOppState = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(5, Board.YARD, Board.YARD, Board.YARD))
                it[1] = it[1].copy(tokens = listOf(greenRelAtAbs8, Board.YARD, Board.YARD, Board.YARD))
            },
        )
        val afterCutOnStar = engine.move(engine.roll(singleOppState, 3), MoveChoice(0, 0))
        assertEquals(EventType.CAPTURED, afterCutOnStar.lastEvent.type)
        assertEquals(Board.YARD, afterCutOnStar.players[1].tokens[0])

        // Now put a Green+Blue same-team pair on abs 8 -> Red CANNOT cut them!
        val blueRelAtAbs8 = (8 - PlayerColor.BLUE.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val teamPairState = singleOppState.copy(
            players = singleOppState.players.toMutableList().also {
                it[3] = it[3].copy(tokens = listOf(blueRelAtAbs8, Board.YARD, Board.YARD, Board.YARD))
            },
        )
        val afterLandingOnTeamPair = engine.move(engine.roll(teamPairState, 3), MoveChoice(0, 0))
        assertEquals(EventType.MOVED, afterLandingOnTeamPair.lastEvent.type)
        assertEquals(greenRelAtAbs8, afterLandingOnTeamPair.players[1].tokens[0])
        assertEquals(blueRelAtAbs8, afterLandingOnTeamPair.players[3].tokens[0])
    }

    @Test
    fun customTeamLuduLastTokenCannotCaptureWhenBonusUnusable() {
        val rules = RuleSet.customTeamLuduDefault()
        val engine = GameEngine(rules)
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Red", "Green", "Yellow", "Blue"),
        )
        // Red & Yellow team has ONLY 1 unfinished token left (Red token 0 at rel 47, all other 7 tokens at FINISH).
        // Green has a token at abs 49 (rel 36 for Green: (13+36)%52 = 49).
        // Red rolls [6, 2]: if Red uses 2 to land on 49 (where Green sits), spending the remaining 6 puts Red at 55 (inside home column > FINISH-6),
        // so bonus roll cannot be guaranteed usable -> capture must be blocked!
        val greenRelAtAbs49 = (49 - PlayerColor.GREEN.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val endgame = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(47, Board.FINISH, Board.FINISH, Board.FINISH))
                it[2] = it[2].copy(tokens = List(4) { Board.FINISH })
                it[1] = it[1].copy(tokens = listOf(greenRelAtAbs49, Board.YARD, Board.YARD, Board.YARD))
            },
        )
        val r1 = engine.roll(endgame, 6)
        val r2 = engine.roll(r1, 2)
        // Select the '2' die (index 1) to move 47 -> 49 where Green is sitting
        val selectedTwo = engine.selectPendingDie(r2, 1)
        val afterMove = engine.move(selectedTwo, MoveChoice(0, 0))
        assertEquals(EventType.MOVED, afterMove.lastEvent.type)
        assertEquals(greenRelAtAbs49, afterMove.players[1].tokens[0]) // Green NOT cut!
    }

    @Test
    fun finishRemainingByProgressEndsMatchImmediatelyWithFairBotOrder() {
        val engine = GameEngine(RuleSet.standardLudo())
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Human", "Bot 1", "Bot 2", "Bot 3"),
        )
        // Human (0) has 3 tokens at FINISH and 1 at 54; Bot 2 has 2 tokens at FINISH; Bot 1 has 1 at FINISH; Bot 3 is still in YARD.
        val stateBeforeHumanWin = base.copy(
            players = base.players.toMutableList().also {
                it[0] = it[0].copy(tokens = listOf(54, Board.FINISH, Board.FINISH, Board.FINISH))
                it[1] = it[1].copy(tokens = listOf(Board.FINISH, 10, Board.YARD, Board.YARD))
                it[2] = it[2].copy(tokens = listOf(Board.FINISH, Board.FINISH, 25, Board.YARD))
                it[3] = it[3].copy(tokens = List(4) { Board.YARD })
            },
        )
        val humanJustFinished = engine.move(engine.roll(stateBeforeHumanWin, 2), MoveChoice(0, 0))
        assertEquals(listOf(0), humanJustFinished.ranking)
        val concluded = engine.finishRemainingByProgress(humanJustFinished)
        assertEquals(Phase.OVER, concluded.phase)
        assertEquals(EventType.GAME_OVER, concluded.lastEvent.type)
        assertEquals(listOf(0, 2, 1, 3), concluded.ranking)
    }

    @Test
    fun hardAiRescuesThreatenedRunnerIntoHomeColumnOverInnerHomeNudge() {
        val engine = GameEngine(RuleSet.standardLudo())
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN),
            listOf("Red AI", "Green Human"),
        )
        // Red AI (0) has token 0 already safe inside Home Column at 51, and token 1 exposed at 48 (abs 48)
        // with Green Human sitting 3 steps behind at abs 45 (rel 32 for Green: (13+32)%52 = 45).
        // On a roll of 4: token 0 would nudge 51->55 (pointless inner nudge), while token 1 escapes 48->52 (safe Home Column!).
        val greenRelAtAbs45 = (45 - PlayerColor.GREEN.startIndex + Board.TRACK_LENGTH) % Board.TRACK_LENGTH
        val tacticalState = engine.roll(
            base.copy(
                players = base.players.toMutableList().also {
                    it[0] = it[0].copy(tokens = listOf(51, 48, Board.YARD, Board.YARD))
                    it[1] = it[1].copy(tokens = listOf(greenRelAtAbs45, Board.YARD, Board.YARD, Board.YARD))
                },
            ),
            4,
        )
        val chosen = Ai.chooseMove(engine, tacticalState, AiDifficulty.HARD)
        assertEquals(MoveChoice(0, 1), chosen)
    }

    @Test
    fun twoSixesSelectPendingDieEmitsNoneAndPlayableIndicesMatchBoardState() {
        val rules = RuleSet.customTeamLuduDefault()
        val engine = GameEngine(rules)
        val base = engine.newGame(
            listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE),
            listOf("Red", "Green", "Yellow", "Blue"),
        )
        // Roll 6, 6, 3 with all tokens still in Yard -> pendingDice = [6, 6, 3]
        val r1 = engine.roll(base, 6)
        val r2 = engine.roll(r1, 6)
        val r3 = engine.roll(r2, 3)
        assertEquals(Phase.MOVE, r3.phase)
        assertEquals(listOf(6, 6, 3), r3.pendingDice)
        assertEquals(6, r3.dice)
        // With all tokens in Yard, only indices 0 and 1 (the two 6s) are playable; index 2 (die 3) is unplayable
        assertEquals(setOf(0, 1), engine.playablePendingDieIndices(r3))
        // Tapping unplayable die 3 returns unchanged state
        assertEquals(r3, engine.selectPendingDie(r3, 2))

        // Play first 6 to release Red token 0 onto square 0 -> remaining queue [6, 3]
        val afterFirstSix = engine.move(r3, MoveChoice(0, 0))
        assertEquals(Phase.MOVE, afterFirstSix.phase)
        assertEquals(listOf(6, 3), afterFirstSix.pendingDice)
        assertEquals(EventType.RELEASED, afterFirstSix.lastEvent.type)
        assertEquals(1, hopStepsFor(afterFirstSix.lastEvent))
        // Now BOTH remaining dice (6 at index 0, 3 at index 1) are playable!
        assertEquals(setOf(0, 1), engine.playablePendingDieIndices(afterFirstSix))

        // Switch active die from 6 -> 3: must emit EventType.NONE with 0 hop steps so BoardView never replays hop or locks touches!
        val selectedThree = engine.selectPendingDie(afterFirstSix, 1)
        assertEquals(1, selectedThree.activeDieIndex)
        assertEquals(3, selectedThree.dice)
        assertEquals(EventType.NONE, selectedThree.lastEvent.type)
        assertEquals(0, hopStepsFor(selectedThree.lastEvent))
        assertEquals(listOf(MoveChoice(0, 0)), selectedThree.movable)

        // Move token 0 by 3 -> lands cleanly on square 3 with remaining queue [6]
        val afterThree = engine.move(selectedThree, MoveChoice(0, 0))
        assertEquals(3, afterThree.players[0].tokens[0])
        assertEquals(listOf(6), afterThree.pendingDice)
        assertEquals(6, afterThree.dice)
    }

    @Test
    fun teamCoopAuthAllowsLiveHumanPartnerIn2v2AndBlocksOpponentsAndAi() {
        // Team 0: Red (Host LOCAL) + Yellow (Client c1 REMOTE)
        // Team 1: Green (Client c2 REMOTE) + Blue (Client c3 REMOTE)
        val seats = listOf(
            Seat(PlayerColor.RED, "Host", SeatType.LOCAL, owner = "host"),
            Seat(PlayerColor.GREEN, "Opp1", SeatType.REMOTE, owner = "c2"),
            Seat(PlayerColor.YELLOW, "Partner", SeatType.REMOTE, owner = "c1"),
            Seat(PlayerColor.BLUE, "Opp2", SeatType.REMOTE, owner = "c3"),
        )
        val custom2v2 = RuleSet.customTeamLuduDefault()
        val standard2v2 = RuleSet.forOfflineVariation(OfflineVariation.CLASSIC, teamUp = true)
        val soloRules = RuleSet.standardLudo()

        // Red's turn (index 0, Host): Yellow partner c1 CAN act on Host's move in both Custom 2v2 and Standard 2v2!
        assertTrue(TeamCoopAuth.canClientActOnMove(custom2v2, seats, currentPlayerIndex = 0, clientId = "c1"))
        assertTrue(TeamCoopAuth.canClientActOnMove(standard2v2, seats, currentPlayerIndex = 0, clientId = "c1"))
        assertTrue(TeamCoopAuth.canDeviceActOnMove(Mode.CLIENT, custom2v2, seats, currentPlayerIndex = 0, myClientId = "c1"))

        // Opponents c2 & c3 are strictly blocked on Red's turn
        assertFalse(TeamCoopAuth.canClientActOnMove(custom2v2, seats, currentPlayerIndex = 0, clientId = "c2"))
        assertFalse(TeamCoopAuth.canClientActOnMove(custom2v2, seats, currentPlayerIndex = 0, clientId = "c3"))
        assertFalse(TeamCoopAuth.canDeviceActOnMove(Mode.CLIENT, custom2v2, seats, currentPlayerIndex = 0, myClientId = "c2"))

        // Yellow's turn (index 2, c1): Host (Red) CAN assist Yellow; Green's turn (index 1, c2): Host CANNOT assist Green, Blue (c3) CAN!
        assertTrue(TeamCoopAuth.canDeviceActOnMove(Mode.HOST, custom2v2, seats, currentPlayerIndex = 2, myClientId = "host"))
        assertFalse(TeamCoopAuth.canDeviceActOnMove(Mode.HOST, custom2v2, seats, currentPlayerIndex = 1, myClientId = "host"))
        assertTrue(TeamCoopAuth.canClientActOnMove(custom2v2, seats, currentPlayerIndex = 1, clientId = "c3"))

        // Solo mode (teamPlay = false): partner cannot act on someone else's turn
        assertFalse(TeamCoopAuth.canClientActOnMove(soloRules, seats, currentPlayerIndex = 0, clientId = "c1"))
        assertFalse(TeamCoopAuth.canDeviceActOnMove(Mode.HOST, soloRules, seats, currentPlayerIndex = 2, myClientId = "host"))

        // If Yellow went offline and became AI, Host does not fight AI's turn automation
        val seatsWithAiPartner = seats.mapIndexed { i, s -> if (i == 2) s.copy(type = SeatType.AI) else s }
        assertFalse(TeamCoopAuth.canDeviceActOnMove(Mode.HOST, custom2v2, seatsWithAiPartner, currentPlayerIndex = 2, myClientId = "host"))
    }
}

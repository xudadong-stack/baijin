package com.baijin.game.core

import com.baijin.game.core.content.CombatArtRequirement
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.CombatEffect
import com.baijin.game.core.content.CombatMoveDefinition
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.FormalDefenseLevels
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.MartialArtDefinition
import com.baijin.game.core.content.QuestDefinition
import com.baijin.game.core.content.QuestObjective
import com.baijin.game.core.content.QuestReward
import com.baijin.game.core.content.SectMoveStyle
import com.baijin.game.core.content.SectStudyCourse
import com.baijin.game.core.content.SectStudyDefinition
import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.SparringDefenseDefinition
import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreeRingsCombatTest {
    private val move = CombatMoveDefinition(
        id = "three_rings", name = "三环套月", innerPowerCost = 120, showOpening = true, weapon = WeaponType.SWORD,
        lines = listOf("引出一圈剑光，恰似月晕初生", "圈起一道银弧，弧外又泛起微光", "袖底荡开一轮月色，剑鸣随之而起"),
        requirements = listOf(
            CombatArtRequirement("basic_sword", 200, CombatArtSlot.BASIC),
            CombatArtRequirement("taiji_sword", 200, CombatArtSlot.WEAPON),
            CombatArtRequirement("basic_inner", 200, CombatArtSlot.BASIC),
            CombatArtRequirement("taiji_divine_inner", 200, CombatArtSlot.INNER),
        ),
        sectMoveStyle = SectMoveStyle.THREE_RINGS,
    )
    private val levels = FormalDefenseLevels(120, 60)
    private val luck = 50
    private val sample = loadBundledSample()

    @Test
    fun realDispatchChecksQualificationsBeforeAnyCostAndExposesTheFourFormalRates() {
        val config = fixture()
        val (engine, ready) = start(config)
        val rates = engine.combatOptions(ready.state, checkNotNull(ready.sparring), Force.NONE).moves.filter { it.name == "三环套月" }
        assertEquals(listOf(120, 140, 160, 200), rates.map { it.cost })
        assertTrue(rates.all { it.requirement == null })
        val missing = start(config, innerPower = 199)
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatInnerPowerMissing(1)),
            act(missing.first, missing.second, Force.FORMAL_STRONG))
        assertEquals(199, missing.second.state.character.innerPower)
        assertTrue(checkNotNull(missing.second.sparring).fight.rounds.isEmpty())
        assertEquals(ActionResult.Blocked(ActionRequirement.MoveUnavailable), act(engine, ready, Force.STRONG))

        val untouched = listOf(
            start(fixture(formalDefense = null)),
            start(config, mastery = false),
        )
        for ((rules, opened) in untouched) {
            assertEquals(ActionResult.Blocked(ActionRequirement.MoveUnavailable), act(rules, opened))
            assertEquals(200, opened.state.character.innerPower)
            assertTrue(checkNotNull(opened.sparring).fight.rounds.isEmpty())
        }
        val mismatched = start(config, applyInner = false)
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatArtNotApplied("太极神功")), act(mismatched.first, mismatched.second))
        val unaffiliated = ready.state.copy(martialTraining = ready.state.martialTraining.copy(formalMembership = null))
        val combat = CombatActions(config, Inventory(config), MartialTraining(config))
        assertEquals(ActionRequirement.MoveUnavailable, combat.block(unaffiliated, checkNotNull(ready.sparring).fight,
            CombatAction.Move(move.id)))
    }

    @Test
    fun realDispatchPaysOnceAndItsContinuationUsesTheSavedRoundAndSeed() {
        val (engine, ready) = start(fixture(), innerPower = 400)
        val result = act(engine, ready, Force.FORMAL_STRONG) as ActionResult.Changed
        val saved = checkNotNull(result.sparring)
        assertEquals(200, result.state.character.innerPower)
        assertEquals(1, saved.fight.rounds.size)
        val round = saved.fight.rounds.single()
        val strikes = round.strikes.filter { it.attacker == SparringSide.PLAYER }
        assertEquals(listOf(1, 2, 3), strikes.map { it.hitIndex })
        assertEquals(200, strikes.first().opening?.innerPower)
        assertEquals(1, round.strikes.count { it.attacker == SparringSide.OPPONENT })
        assertEquals(1, strikes.count { it.opening != null })
        assertTrue(strikes.any { it.damage > 0 })
        // Permanent strength 20, effective sword 300 and equipped sword power 2 give W=87.
        for (hit in strikes.filter { it.damage > 0 }) {
            val power = 87 + if (hit.hitIndex == 1) 14 else 13
            val ordinary = (power - power / 20 - 25)..(power + power / 20 - 25)
            val expected = if (hit.outcome == StrikeOutcome.CRITICAL) ordinary.map { (it * 3 + 1) / 2 } else ordinary.toList()
            assertTrue(hit.damage in expected)
        }
        assertEquals(ready.state.gameTime, result.state.gameTime)
        val raw = Json.encodeToString(saved)
        val restored = engine.restoreSavedGame(result.state, Json.decodeFromString<SavedSparring>(raw)) as ActionResult.Display
        assertEquals(saved, restored.sparring)
        val resumed = ActionResult.Changed(restored.state, restored.exploration, restored.sparring)
        val next = act(engine, result) as ActionResult.Changed
        assertEquals("你圈起一道银弧，弧外又泛起微光。", next.completedSparringRound?.strikes?.first()?.opening?.text)
        assertEquals(next, act(engine, resumed))
    }

    @Test
    fun twoHitsCanFinishTheBoutWithoutThrowingAnExtraDieOrResponding() {
        val state = battle(160, effect = ActiveCombatEffect("守势", CombatEffect(parry = 1), 1))
        val draws = listOf(0, 50, 0, 9999, 0, 50, 0, 9999).iterator()
        val result = state.settleRound(2, CombatAction.Move(move.id, Force.FORMAL_LIGHT), move,
            formalAttack = attack()) { range ->
            draws.next().also { assertTrue(it in range) }
        }
        assertFalse(draws.hasNext())
        assertEquals(60, result.player.innerPower)
        assertEquals(0, result.opponent.health)
        assertEquals(SparringOutcome.VICTORY, result.outcome)
        val round = result.rounds.single()
        assertEquals(listOf(87, 86), round.strikes.map { it.damage })
        assertEquals(listOf(1, 2), round.strikes.map { it.hitIndex })
        assertEquals(listOf(73, 0), round.strikes.map { it.defenderHealth })
        assertEquals(listOf("校场陪练的守势结束。"), round.afterPlayer)
        assertEquals("第 2 击　校场陪练中招，受到 86 点伤害。", round.paragraphs().last().text)
        assertEquals(listOf("校场陪练的守势结束。", "校场陪练气血耗尽，你赢下这场交战。"),
            round.paragraphs().last().following)
    }

    @Test
    fun dodgeAndParrySkipOnlyThatHitAndTheResponseAndCoverageAreOncePerAction() {
        val state = battle(200, effect = ActiveCombatEffect("守势", CombatEffect(parry = 1), 2))
        val values = listOf(99, 0, 9, 0, 50, 0, 9999, 99).iterator()
        val result = state.settleRound(2, CombatAction.Move(move.id, Force.FORMAL_STRONG), move,
            formalAttack = attack()) { range ->
            values.next().also { assertTrue(it in range) }
        }
        assertFalse(values.hasNext())
        val round = result.rounds.single()
        assertEquals(listOf(StrikeOutcome.DODGED, StrikeOutcome.PARRIED, StrikeOutcome.HIT, StrikeOutcome.DODGED),
            round.strikes.map { it.outcome })
        assertEquals(listOf(0, 0, 96, 0), round.strikes.map { it.damage })
        assertEquals(listOf(1, 2, 3, null), round.strikes.map { it.hitIndex })
        assertEquals(0, result.player.innerPower)
        assertEquals(1, result.opponent.effects.getValue("guard").remainingActions)
        assertTrue(round.afterPlayer.isEmpty())
        assertNull(round.resultText)
    }

    @Test
    fun formalMinimumHitAndFullProtectionNeverRollACriticalOrSkipTheRemainingHits() {
        val state = battle(200, ActiveCombatEffect("守势", CombatEffect(parry = 1))).let {
            it.copy(opponent = it.opponent.copy(agility = 200, defense = it.opponent.defense.copy(protection = 200)))
        }
        // The effective-level and agility terms give 3%, clamped to 10%, before the first draw.
        val values = listOf(10, 0, 30, 0, 0, 30, 0, 99).iterator()
        val result = state.settleRound(2, CombatAction.Move(move.id), move, formalAttack = attack()) { range ->
            assertFalse(range == 0..9999)
            values.next().also { assertTrue(it in range) }
        }
        assertFalse(values.hasNext())
        val strikes = result.rounds.single().strikes
        assertEquals(listOf(StrikeOutcome.DODGED, StrikeOutcome.BLOCKED_BY_PROTECTION,
            StrikeOutcome.BLOCKED_BY_PROTECTION, StrikeOutcome.DODGED), strikes.map { it.outcome })
        assertEquals(80, result.player.innerPower)
        assertEquals(200, result.opponent.health)
    }

    @Test
    fun contentValidationRequiresTheFormalGateAndRejectsGivingThisMoveToAnNpc() {
        val config = fixture()
        fun load(value: GameContent) = ContentLoader.load(Json.encodeToString(value))
        assertTrue(load(config) is ContentLoadResult.Loaded)
        val underlevel = move.copy(requirements = move.requirements.map { it.copy(level = 199) })
        val invalid = load(config.copy(combatMoves = config.combatMoves.map {
            if (it.id == move.id) underlevel else it
        })) as ContentLoadResult.Invalid
        assertTrue(invalid.issues.any { it.path.endsWith(".requirements") })
        val assigned = config.formalBattles.map {
            if (it.id == "formal_battle_sample") it.copy(opponent = it.opponent.copy(move = move.copy(requirements = emptyList())))
            else it
        }
        val npcMove = load(config.copy(formalBattles = assigned)) as ContentLoadResult.Invalid
        assertTrue(npcMove.issues.any { it.path.endsWith(".opponent.move.sectMoveStyle") })
    }

    private fun fixture(formalDefense: FormalDefenseLevels? = levels): GameContent {
        val encounter = sample.formalBattles.single { it.id == "formal_battle_sample" }
        val opponent = encounter.opponent.copy(maxHealth = 500, maxInnerPower = 60, move = null,
            defense = SparringDefenseDefinition(5, protection = 25, formalLevels = formalDefense))
        val mentor = sample.npcs.single { it.id == "sample_master" }
        // Test-only facts establish the core rank. The live school does not supply these exams.
        val exams = listOf("test_taiji_advanced", "test_taiji_core").map { id ->
            QuestDefinition(id, "师承验收夹具", mentor.id, mentor.id, QuestReward(0, 0, 0, emptyList(), emptyList()),
                objectives = listOf(QuestObjective("confirm", "核验", "核验", locationId = mentor.locationId,
                    completionText = "完成。")))
        }
        val taiji = SectStudyDefinition("taiji", "太极门", "sample_master", listOf(
            SectStudyCourse("taiji_sword", SectStudyTier.ADVANCED),
            SectStudyCourse("taiji_divine_inner"),
        ), examQuestIds = exams.map { it.id })
        return sample.copy(
            study = checkNotNull(sample.study).copy(sects = listOf(taiji)),
            quests = sample.quests + exams,
            formalBattles = sample.formalBattles.map {
                if (it.id == encounter.id) encounter.copy(opponent = opponent, requiresIntroduction = false) else it
            },
            martialArts = sample.martialArts.filterNot { it.id in setOf("taiji_sword", "taiji_divine_inner") } + listOf(
                MartialArtDefinition("taiji_sword", "太极剑", 300, combatSlot = CombatArtSlot.WEAPON,
                    weaponType = WeaponType.SWORD, sectId = "taiji"),
                MartialArtDefinition("taiji_divine_inner", "太极神功", 300, combatSlot = CombatArtSlot.INNER, sectId = "taiji"),
            ),
            combatMoves = sample.combatMoves.filterNot { it.id == move.id } + move,
        )
    }

    private fun start(
        config: GameContent, innerPower: Int = 200, mastery: Boolean = true,
        applyInner: Boolean = true,
    ): Pair<GameEngine, ActionResult.Changed> {
        val engine = GameEngine(config) { 44 }
        val encounter = config.formalBattles.single { it.id == "formal_battle_sample" }
        val actor = config.npcs.single { it.id == encounter.npcId }
        val location = config.locations.single { it.id == actor.locationId }
        val created = engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
            as ActionResult.Changed
        val public = checkNotNull(config.publicTrial)
        val known = move.requirements.associate { it.artId to it.level } + (public.basicArtId to public.minimumLevel)
        val trained = created.state.copy(
            position = WorldPosition(location.sceneId, location.tile),
            character = created.state.character.copy(health = 200, maxHealth = 200, effectiveMaxHealth = 200,
                innerPower = innerPower, maxInnerPower = innerPower),
            inventory = mapOf("bamboo_training_sword" to 1),
            equipped = mapOf(EquipmentSlot.WEAPON to "bamboo_training_sword"),
            publicTrialPrepared = true,
            questRounds = checkNotNull(config.study).sects.single().examQuestIds.associateWith {
                QuestRound(1, "confirm", QuestStage.TURNED_IN)
            },
            martialTraining = MartialTrainingState(levels = known, studiedArts = known.keys,
                appliedWeaponArts = mapOf(WeaponType.SWORD to "taiji_sword"),
                appliedInnerArtId = "taiji_divine_inner".takeIf { applyInner },
                formalMembership = FormalSectMembership("taiji"), masteredSectMoves = if (mastery) setOf(move.id) else emptySet()),
        )
        return engine to (engine.dispatch(trained, GameAction.BeginFormalBattle(encounter.id, 853L)) as ActionResult.Changed)
    }

    private fun act(engine: GameEngine, current: ActionResult.Changed, force: Force = Force.NONE): ActionResult {
        val saved = checkNotNull(current.sparring)
        return engine.dispatch(current.state, GameAction.ActInBattle(saved.boutId, saved.fight.rounds.size + 1,
            CombatAction.Move(move.id, force)), saved)
    }

    private fun battle(opponentHealth: Int, effect: ActiveCombatEffect): SparringState {
        val player = SparringFighter(20, 20, luck, 180, 200, 200, 200, 200,
            UnarmedAttack(33, 0, 0), SparringDefenseDefinition(5), weaponType = WeaponType.SWORD)
        val opponent = player.copy(health = opponentHealth, innerPower = 60, maxInnerPower = 100, weaponType = null,
            defense = SparringDefenseDefinition(5, 25, formalLevels = levels), effects = mapOf("guard" to effect))
        return SparringState("test_tri", "test_npc", "校场陪练", player = player, opponent = opponent,
            damageVariance = 1, nextRoundSeed = 0L, formal = true)
    }

    private fun attack() = FormalMultiHitAttack(3, 108L, 300, 39, 20, 0, levels)
}

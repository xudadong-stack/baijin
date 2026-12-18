package com.baijin.game.core

import com.baijin.game.core.content.SparringDefenseDefinition
import com.baijin.game.core.content.loadBundledSample
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CombatActionsTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 50 }
    private val encounter = content.formalBattles.single { it.id == "formal_battle_sample" }
    private val npc = content.npcs.single { it.id == encounter.npcId }
    private val location = content.locations.single { it.id == npc.locationId }
    private val base = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state.copy(position = WorldPosition(location.sceneId, location.tile))

    @Test
    fun npcViewAndChallengeUseTheSameEncounterAndKeepItsRequirements() {
        val conditional = content.pursuit?.candidateNpcIds.orEmpty() + listOfNotNull(content.herbDispute?.carrierId)
        for (person in content.npcs.filterNot { it.id in conditional }) {
            val place = content.locations.single { it.id == person.locationId }
            val state = base.copy(position = WorldPosition(place.sceneId, place.tile))
            val view = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display
            val challenge = checkNotNull(view.exploration.npcChallenge)
            assertEquals(person.challengeEncounterId, challenge.id)
            assertEquals(person.id, challenge.npcId)
            assertEquals(state, view.state)
            val action = GameAction.BeginFormalBattle(challenge.id, 853)
            if (challenge.requiresIntroduction || challenge.demonstration != null) {
                assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(state, action))
            } else {
                val started = engine.dispatch(state, action) as ActionResult.Changed
                val battle = checkNotNull(started.sparring)
                assertEquals(person.name, battle.fight.opponentName)
                assertEquals(challenge.opponent.maxHealth, battle.fight.opponent.health)
                assertEquals(state.questRounds, started.state.questRounds)
                val resumed = engine.dispatch(started.state, GameAction.InspectLocation, battle) as ActionResult.Display
                assertEquals(battle, resumed.sparring)
            }
        }
    }

    @Test
    fun introductionUnlocksForceAndBreathAndOnlyFormalBattlesPermitFleeing() {
        val initial = begin(base, formal = false)
        assertEquals(ActionResult.Blocked(ActionRequirement.InnerPowerActionsLocked),
            act(initial, CombatAction.Attack(Force.LIGHT)))
        assertEquals(ActionResult.Blocked(ActionRequirement.InnerPowerActionsLocked), act(initial, CombatAction.Breath))
        assertEquals(ActionResult.Blocked(ActionRequirement.FleeUnavailable), act(initial, CombatAction.Flee))
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
            engine.dispatch(base, GameAction.BeginFormalBattle(encounter.id, 853)))

        val injured = prepared().let { it.copy(character = it.character.copy(health = 31, effectiveMaxHealth = 35)) }
        val dry = begin(injured.copy(character = injured.character.copy(innerPower = 3)))
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatInnerPowerMissing(1)), act(dry, CombatAction.Breath))
        val ready = begin(injured.copy(character = injured.character.copy(innerPower = 4)))
        assertEquals(4, engine.combatOptions(ready.state, checkNotNull(ready.sparring), Force.NONE).breath.recovery)
        val recovered = act(ready, CombatAction.Breath) as ActionResult.Changed
        val round = checkNotNull(recovered.completedSparringRound)
        assertEquals(35, round.playerAction?.health)
        assertEquals(0, round.playerAction?.innerPower)
        assertEquals(SparringSide.OPPONENT, round.strikes.single().attacker)
        assertEquals(ready.state.gameTime, recovered.state.gameTime)
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatHealthFull),
            act(begin(injured.copy(character = injured.character.copy(health = 35))), CombatAction.Breath))
    }

    @Test
    fun moveChecksWeaponAndAppliedArtBeforeChargingCombinedCostEvenOnDodge() {
        val trained = prepared()
        val boosted = CombatAction.Move("yafeng_saber", Force.STRONG)
        val noSaber = trained.copy(equipped = emptyMap())
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatWeaponRequired(WeaponType.SABER)),
            act(begin(noSaber), boosted))
        val noInner = trained.copy(martialTraining = trained.martialTraining.copy(appliedInnerArtId = null))
        val notApplied = begin(noInner)
        assertTrue(engine.combatOptions(notApplied.state, checkNotNull(notApplied.sparring), Force.STRONG)
            .moves.single { it.name == "压锋斩" }.requirement is ActionRequirement.CombatArtNotApplied)
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatArtNotApplied("守息功")), act(notApplied, boosted))
        val short = begin(trained.copy(character = trained.character.copy(innerPower = 11)))
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatInnerPowerMissing(1)), act(short, boosted))

        val dodgeSeed = (0L..99L).first { seed ->
            Random(seed).let { it.nextLong(); it.nextInt(100) >= 95 }
        }
        val exact = begin(trained.copy(character = trained.character.copy(innerPower = 12)), seed = dodgeSeed)
        val paid = act(exact, boosted) as ActionResult.Changed
        val strike = checkNotNull(paid.completedSparringRound).strikes.first()
        assertEquals(StrikeOutcome.DODGED, strike.outcome)
        assertEquals(0, strike.opening?.innerPower)
        assertEquals(0, paid.state.character.innerPower)

        val fight = checkNotNull(exact.sparring).fight
        val move = content.combatMoves.single { it.id == boosted.moveId }
        fun damage(force: Force) = fight.settleRound(0, CombatAction.Move(move.id, force), move) { range ->
            when (range) {
                0..9999 -> 9999
                0..99 -> 50
                else -> 0
            }
        }.rounds.single().strikes.first().damage
        assertTrue(damage(Force.NONE) > 0)
        assertEquals(damage(Force.NONE) + 4, damage(Force.STRONG))
    }

    @Test
    fun defensiveEffectAppliesToBothRepliesThenExpires() {
        val seed = 853L
        val started = begin(prepared(), seed = seed)
        val fight = checkNotNull(started.sparring).fight
        val guard = content.combatMoves.single { it.id == "guard_stance" }
        val choice = CombatAction.Move(guard.id)
        val first = fight.settleRound(seed, choice, guard, draw = { 10 })
        assertEquals(StrikeOutcome.PARRIED, first.rounds.single().strikes.single().outcome)
        assertEquals(1, first.player.effects.getValue(guard.id).remainingActions)
        assertEquals(fight.player.innerPower - 5, first.player.innerPower)
        val saved = act(started, choice) as ActionResult.Changed
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatEffectActive("守势", 1)), act(saved, choice))

        val next = first.settleRound(seed) { range -> if (range == -1..1) 0 else 10 }
        assertEquals(StrikeOutcome.PARRIED, next.rounds.last().strikes.last().outcome)
        assertEquals(listOf("你的守势结束。"), next.rounds.last().afterOpponent)
        assertTrue(next.player.effects.isEmpty())
    }

    @Test
    fun boatStepAddsEvasionForExactlyTwoOpponentActions() {
        val state = prepared().copy(martialTraining = MartialTrainingState(
            sectId = "duchuan",
            levels = mapOf("basic_unarmed" to 1, "huichao_fist" to 1, "sample_basic_staff" to 1,
                "sample_training_staff" to 1, "basic_lightness" to 2, "hengdu_step" to 2, "xingzhou_inner" to 1),
            appliedUnarmedArtId = "huichao_fist",
            appliedStaffArtId = "sample_training_staff",
            appliedLightnessArtId = "hengdu_step",
            appliedInnerArtId = "xingzhou_inner",
        ))
        val started = begin(state)
        val battle = checkNotNull(started.sparring)
        val move = content.combatMoves.single { it.id == "boat_step" }
        val action = CombatAction.Move(move.id)
        val options = engine.combatOptions(state, battle, Force.STRONG)
        assertEquals(55, options.fleePercent)
        assertNull(options.moves.single { it.action == action }.requirement)
        val draw: (IntRange) -> Int = { if (it == 0..99) 63 else it.last }
        val guarded = battle.fight.settleRound(0, action, move, draw = draw)
        assertEquals(StrikeOutcome.DODGED, guarded.rounds.single().strikes.single().outcome)
        assertEquals(1, guarded.player.effects.getValue(move.id).remainingActions)
        val next = guarded.settleRound(1, draw = draw)
        assertEquals(StrikeOutcome.DODGED, next.rounds.last().strikes.last().outcome)
        assertEquals(listOf("你的移舟结束。"), next.rounds.last().afterOpponent)
        assertEquals(StrikeOutcome.HIT, next.settleRound(2, draw = draw).rounds.last().strikes.last().outcome)
    }

    @Test
    fun woundsApplyBeforeDamageAndOnlyWhenProtectionAndParryAllowDamage() {
        val fight = checkNotNull(begin(prepared()).sparring).fight.let {
            it.copy(player = it.player.copy(attack = UnarmedAttack(5, 0, 0)), opponent = it.opponent.copy(
                maxHealth = 50, effectiveMaxHealth = 50, defense = SparringDefenseDefinition(0),
            ))
        }
        val move = content.combatMoves.first().copy(power = 0, variance = 0, wound = 10)
        val action = CombatAction.Move(move.id)
        for ((health, after) in listOf(50 to 35, 30 to 25, 3 to 0)) {
            val next = fight.copy(opponent = fight.opponent.copy(health = health))
                .settleRound(0, action, move) { range -> if (range == 0..9999) 9999 else range.first }
            assertEquals(after, next.opponent.health)
            assertEquals(40, next.opponent.effectiveMaxHealth)
        }
        val critical = fight.copy(opponent = fight.opponent.copy(health = 50))
            .settleRound(0, action, move) { it.first }
        assertEquals(8, critical.rounds.single().strikes.first().damage)
        assertEquals(32, critical.opponent.health)
        for (defense in listOf(SparringDefenseDefinition(50), SparringDefenseDefinition(0, protection = 5))) {
            val blocked = fight.copy(opponent = fight.opponent.copy(health = 50, defense = defense))
                .settleRound(0, action, move) { it.first }
            assertEquals(50, blocked.opponent.health)
            assertEquals(50, blocked.opponent.effectiveMaxHealth)
            assertNull(blocked.rounds.single().strikes.first().defenderEffectiveMaxHealth)
        }
    }

    @Test
    fun escapeUsesLightnessOnlyAndTheExactProbabilityBoundary() {
        val fight = checkNotNull(begin(prepared()).sparring).fight.let {
            it.copy(player = it.player.copy(agility = it.opponent.agility + 3, lightnessBonus = 4,
                defense = it.player.defense.copy(evasionBonus = 70)))
        }
        assertEquals(63, fight.fleePercent())
        assertEquals(90, fight.copy(player = fight.player.copy(agility = 100)).fleePercent())
        assertEquals(10, fight.copy(opponent = fight.opponent.copy(agility = 100)).fleePercent())
        val escaped = fight.settleRound(0, CombatAction.Flee) { 62 }
        assertEquals(SparringOutcome.ESCAPED, escaped.outcome)
        assertTrue(escaped.rounds.single().strikes.isEmpty())
        val failed = fight.settleRound(0, CombatAction.Flee) { range -> if (range == 0..99) 63 else range.first }
        assertEquals(SparringOutcome.IN_PROGRESS, failed.outcome)
        assertEquals(SparringSide.OPPONENT, failed.rounds.single().strikes.single().attacker)
    }

    @Test
    fun woundMedicineRepairsOnlyTheEffectiveLimitAndCanOnlyBeUsedInExploration() {
        val state = prepared().let { it.copy(character = it.character.copy(health = 20, effectiveMaxHealth = 26)) }
        val action = GameAction.UseMedicine("trauma_powder")
        val treated = (engine.dispatch(state, action) as ActionResult.Changed).state
        assertEquals(state.character.copy(effectiveMaxHealth = 31), treated.character)
        assertEquals(state.inventory - "trauma_powder", treated.inventory)
        assertEquals(state.gameTime, treated.gameTime)
        val nearFull = state.copy(character = state.character.copy(effectiveMaxHealth = state.character.maxHealth - 2))
        val capped = (engine.dispatch(nearFull, action) as ActionResult.Changed).state
        assertEquals(state.character.maxHealth, capped.character.effectiveMaxHealth)
        assertEquals(ActionResult.Blocked(ActionRequirement.NoWound),
            engine.dispatch(capped.copy(inventory = state.inventory), action))
        val battle = begin(state)
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemNotHealing),
            act(battle, CombatAction.Medicine("trauma_powder")))
    }

    @Test
    fun bookMovesCheckMasteryAndActualWeaponBeforeChargingAnAttack() {
        val student = prepared()
        val art = student.martialTraining
        val qualified = student.copy(martialTraining = art.copy(
            levels = art.levels + mapOf("basic_lightness" to 60, "basic_saber" to 80),
            studiedArts = setOf("basic_lightness", "basic_saber"),
        ))
        val seek = CombatAction.Move("seek_opening", Force.LIGHT)
        val edge = CombatAction.Move("return_edge", Force.STRONG)
        assertEquals(ActionResult.Blocked(ActionRequirement.MoveUnavailable), act(begin(qualified), seek))
        val mastered = qualified.copy(martialTraining = qualified.martialTraining.copy(
            masteredBookMoves = setOf(seek.moveId, edge.moveId)))
        val emptyHand = mastered.copy(equipped = emptyMap())
        assertEquals(ActionResult.Blocked(ActionRequirement.SwordOrSaberRequired), act(begin(emptyHand), edge))
        val sword = mastered.copy(inventory = mastered.inventory + ("bamboo_training_sword" to 1),
            equipped = mapOf(EquipmentSlot.WEAPON to "bamboo_training_sword"))
        assertEquals(ActionResult.Blocked(ActionRequirement.MartialLevelRequired("基本剑术", 80)), act(begin(sword), edge))

        val battle = begin(mastered)
        val fight = checkNotNull(battle.sparring).fight
        val combat = CombatActions(content, Inventory(content), MartialTraining(content))
        assertEquals(11, combat.move(mastered, fight, seek)?.hit) // E attack = 80/2 + 2; lightness is a prerequisite.
        assertEquals(10, combat.move(emptyHand, checkNotNull(begin(emptyHand).sparring).fight, seek)?.hit)
        assertEquals(fight.player.attack.power * 3 / 10, combat.move(mastered, fight, edge)?.power)
        assertEquals(fight.damageVariance, combat.move(mastered, fight, edge)?.variance)
        val insufficient = mastered.copy(character = mastered.character.copy(innerPower = 45))
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatInnerPowerMissing(1)), act(begin(insufficient), edge))
        val result = act(battle, edge) as ActionResult.Changed
        assertEquals(mastered.character.innerPower - 46, result.state.character.innerPower)
        val hit = checkNotNull(result.completedSparringRound?.strikes?.single { it.attacker == SparringSide.PLAYER })
        assertEquals(edge.moveId, hit.moveId)
        val definition = content.combatMoves.single { it.id == edge.moveId }
        val actionText = "你${definition.lines.first().trimEnd('。')}。"
        assertNull(hit.opening)
        assertTrue(hit.text.startsWith("【回锋】$actionText"))
        assertEquals(mastered.character.innerPower - 46, hit.attackerInnerPower)
    }

    @Test
    fun d07InlineSeekOpeningChargesOnceAndKeepsRotatingThroughParry() {
        val move = content.combatMoves.single { it.id == "seek_opening" }.copy(
            showOpening = false,
            lines = listOf("脚下换了半步，觑准空隙出手", "循着对手的步子，忽从旁侧攻来", "踏出一道弧线，趁隙发招"),
        )
        val source = checkNotNull(begin(prepared()).sparring).fight
        var fight = source.copy(player = source.player.copy(innerPower = 80))
        for ((index, power) in listOf(60, 40, 20, 0).withIndex()) {
            val rolls = if (index == 1) ArrayDeque(listOf(50, 0, 99)) else ArrayDeque(listOf(99, 99))
            fight = fight.settleRound(index.toLong(), CombatAction.Move(move.id), move) { rolls.removeFirst() }
            assertTrue(rolls.isEmpty())
            val round = fight.rounds.last()
            assertEquals(2, round.paragraphs().size)
            val paragraph = round.paragraphs().first()
            assertNull(paragraph.moveName)
            val result = if (index == 1) "校场陪练抬手招架，挡住来招（0 点伤害）。" else "校场陪练侧身避过，未受伤（0 点伤害）。"
            assertEquals("【移步寻隙】你${move.lines[index % 3]}。$result", paragraph.text)
            assertEquals(power, paragraph.actorInnerPower)
            assertEquals(power, fight.player.innerPower)
        }
    }

    @Test
    fun aLegacyBattleKeepsItsCapacityUntilReturningToExploration() {
        val legacy = prepared().let { it.copy(character = it.character.copy(innerPower = 7, maxInnerPower = 22)) }
        val pending = begin(legacy)
        val restored = engine.restoreSavedGame(legacy, pending.sparring) as ActionResult.Display
        assertEquals(22, restored.state.character.maxInnerPower)
        val continued = act(pending, CombatAction.Attack()) as ActionResult.Changed
        assertEquals(22, continued.state.character.maxInnerPower)
    }

    private fun prepared() = base.copy(
        character = base.character.copy(innerPower = 120, maxInnerPower = 120, maxHealth = 130, effectiveMaxHealth = 130),
        inventory = mapOf("plain_wood_saber" to 1, "trauma_powder" to 1, "wound_balm" to 1),
        equipped = mapOf(EquipmentSlot.WEAPON to "plain_wood_saber"),
        questRounds = mapOf("sample_sect_introduction" to QuestRound(1, "confirm_trial", QuestStage.TURNED_IN)),
        martialTraining = MartialTrainingState(
            sectId = "qingheng",
            levels = mapOf("basic_unarmed" to 1, "shouxian_palm" to 1, "sample_basic_staff" to 1,
                "sample_training_staff" to 1, "basic_parry" to 2, "basic_saber" to 2,
                "zheshi_saber" to 2, "shouxi_inner" to 2),
            appliedUnarmedArtId = "shouxian_palm",
            appliedStaffArtId = "sample_training_staff",
            appliedWeaponArts = mapOf(WeaponType.SABER to "zheshi_saber"),
            appliedInnerArtId = "shouxi_inner",
        ),
    )

    private fun begin(state: GameState, formal: Boolean = true, seed: Long = 853): ActionResult.Changed {
        val action = if (formal) GameAction.BeginFormalBattle(encounter.id, seed) else GameAction.BeginSparring(npc.id, seed)
        return engine.dispatch(state, action) as ActionResult.Changed
    }

    private fun act(saved: ActionResult.Changed, action: CombatAction): ActionResult {
        val battle = checkNotNull(saved.sparring)
        return engine.dispatch(saved.state, GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1, action), battle)
    }
}

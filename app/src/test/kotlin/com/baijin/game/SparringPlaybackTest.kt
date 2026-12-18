package com.baijin.game

import com.baijin.game.core.ActionResult
import com.baijin.game.core.CombatAction
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.Force
import com.baijin.game.core.GameAction
import com.baijin.game.core.GameEngine
import com.baijin.game.core.Gender
import com.baijin.game.core.MartialTrainingState
import com.baijin.game.core.QuestRound
import com.baijin.game.core.QuestStage
import com.baijin.game.core.SparringActionLog
import com.baijin.game.core.SparringOpening
import com.baijin.game.core.SparringRound
import com.baijin.game.core.SparringSide
import com.baijin.game.core.SparringStrike
import com.baijin.game.core.StrikeOutcome
import com.baijin.game.core.WeaponType
import com.baijin.game.core.WorldPosition
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SparringPlaybackTest {
    private val content = (ContentLoader.load(
        javaClass.getResource("/content/sample.json")!!.readText(),
    ) as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { 50 }

    private fun start(): ActionResult.Changed {
        val encounter = content.formalBattles.single { it.id == "formal_battle_sample" }
        val npc = content.npcs.single { it.id == encounter.npcId }
        val location = content.locations.single { it.id == npc.locationId }
        val created = engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
            as ActionResult.Changed
        val state = created.state.copy(
            position = WorldPosition(location.sceneId, location.tile),
            character = created.state.character.copy(health = 51, effectiveMaxHealth = 51, maxHealth = 51, innerPower = 22, maxInnerPower = 22),
            inventory = mapOf("plain_wood_saber" to 1),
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
        // Five landed hits with zero variance. Only the last reply is critical.
        return engine.dispatch(state, GameAction.BeginFormalBattle(encounter.id, 45415L)) as ActionResult.Changed
    }

    @Test
    fun aPlatinumReplyKeepsItsBasicAttackLabelAndOnlyShowsTheSavedProse() {
        val text = "清虚道长回身拧腰，右手虚抱，一招「拨云瞻日」，长剑中宫直进，中正平和地刺向你。你中招，受到 31 点伤害。"
        val strike = SparringStrike(SparringSide.OPPONENT, StrikeOutcome.HIT, 31, 50, text, moveId = "nc2000_30_20")
        val round = SparringRound(1, listOf(strike))
        val restored = Json.decodeFromString<SparringRound>(Json.encodeToString(round))
        val row = restored.reportRows().single()
        assertEquals(true, row.basicAttack)
        assertEquals(text, row.paragraph.text)
        assertEquals(text, restored.logLines().single().displayText)
        assertEquals(false, round.copy(strikes = listOf(strike.copy(moveId = "special_move")))
            .reportRows().single().basicAttack)
    }

    @Test
    fun threeSavedRoundsKeepCostsWoundsExpirationAndTheLethalReplyInOrder() {
        var current = start()
        fun play(action: CombatAction): List<SparringCue> {
            val battle = checkNotNull(current.sparring)
            val fight = battle.fight
            val command = GameAction.ActInBattle(battle.boutId, fight.rounds.size + 1, action)
            val changed = engine.dispatch(current.state, command, battle) as ActionResult.Changed
            val round = checkNotNull(changed.completedSparringRound)
            val cues = verifyPlayback(round, SparringReadings(fight.player, fight.opponent))
            val restored = SaveSnapshot.restore(SaveSnapshot.encode(changed.state, changed.sparring), engine)
                as ActionResult.Display
            assertEquals(changed.sparring, restored.sparring)
            restored.sparring?.fight?.let { saved ->
                assertEquals(cues.flatMap { it.lines }, saved.rounds.last().logLines())
                assertEquals(saved.player.health, cues.last().readings.player.health)
                assertEquals(saved.player.innerPower, cues.last().readings.player.innerPower)
                assertEquals(saved.opponent.health, cues.last().readings.opponent.health)
                assertEquals(saved.opponent.innerPower, cues.last().readings.opponent.innerPower)
            }
            current = ActionResult.Changed(restored.state, restored.exploration, restored.sparring)
            return cues
        }

        val first = play(CombatAction.Move("yafeng_saber", Force.STRONG))
        assertEquals(listOf(300L, 1000L, 300L, 0L), first.map { it.delayAfterMillis })
        assertEquals(listOf(
            "压锋斩　你沉肩压刃，刀锋直落。",
            "校场陪练中招，受到 24 点伤害。",
            "错肩击　校场陪练递拳向前，直取肩侧。",
            "你中招，受到 14 点伤害。你的有效气血上限下降 5 点。",
        ), first.map { it.lines.single().displayText })
        assertEquals(listOf(3, 0, 3, 0), first.map { it.lines.single().boldLength })
        assertReadings(first[0], 51, 51, 10, 48, 18)
        assertReadings(first[1], 51, 51, 10, 24, 18)
        assertReadings(first[2], 51, 51, 10, 24, 12)
        assertReadings(first[3], 32, 46, 10, 24, 12)

        val second = play(CombatAction.Move("guard_stance"))
        assertEquals(listOf(1000L, 300L, 0L), second.map { it.delayAfterMillis })
        assertEquals("守势　你收肘稳住门户。守势生效，接下来两次对手行动中招架修正提高 6 个百分点。",
            second[0].lines.single().displayText)
        assertEquals(2, second[0].lines.single().boldLength)
        assertEquals("错肩击　校场陪练错开身位，一拳压向肩头。", second[1].lines.single().displayText)
        assertReadings(second[0], 32, 46, 5, 24, 12)
        assertReadings(second[1], 32, 46, 5, 24, 6)
        assertReadings(second[2], 18, 41, 5, 24, 6)
        val resumed = checkNotNull(current.sparring).fight
        assertEquals(1, resumed.player.effects.getValue("guard_stance").remainingActions)

        val third = play(CombatAction.Attack())
        assertEquals(listOf(1000L, 300L, 750L), third.map { it.delayAfterMillis })
        assertEquals("你${resumed.player.attackLines.first()}。校场陪练中招，受到 15 点伤害。", third[0].lines.single().text)
        assertEquals("错肩击　校场陪练踏进半步，侧身出拳。", third[1].lines.single().displayText)
        assertEquals(listOf(
            "你中招，受到 21 点暴击伤害。你的有效气血上限下降 5 点。",
            "你的守势结束。",
            "你气血耗尽，校场陪练赢下这场交战。",
        ), third[2].lines.map { it.displayText })
        assertReadings(third[0], 18, 41, 5, 9, 6)
        assertReadings(third[1], 18, 41, 5, 9, 0)
        assertReadings(third[2], 0, 36, 5, 9, 0)
        assertNull(current.sparring)
        assertEquals(1, current.state.character.health)
        assertEquals(105, current.state.character.maxHealth)
        assertEquals(90, current.state.character.effectiveMaxHealth)
        assertEquals(5, current.state.character.innerPower)
        assertEquals(22, current.state.character.maxInnerPower)
        assertEquals("校场陪练收手，放过了你。", current.state.lastSparring?.sparedNotice)
    }

    @Test
    fun recordedComboStopsOnTheActualLastHitAndOnlyNaturalExpiryIsAnnounced() {
        val fight = checkNotNull(start().sparring).fight
        val before = SparringReadings(
            fight.player.copy(health = 180, maxHealth = 200, effectiveMaxHealth = 200, innerPower = 200, maxInnerPower = 200,
                weaponType = WeaponType.SWORD, attack = fight.player.attack.copy(power = 108)),
            fight.opponent.copy(health = 160, maxHealth = 200, effectiveMaxHealth = 200, innerPower = 60, maxInnerPower = 100,
                defense = fight.opponent.defense.copy(protection = 25)),
        )
        // D07 supplies already settled strikes. No move, extra hit or NPC response is added to the game.
        val opening = SparringOpening("三环套月", "你引出一圈剑光，恰似月晕初生。", before.player.innerPower - 120 - 20)
        val first = SparringStrike(SparringSide.PLAYER, StrikeOutcome.HIT, 87, 73,
            "校场陪练中招，受到 87 点伤害。", opening, moveId = "test_three_rings")
        val last = first.copy(damage = 86, defenderHealth = 0, text = "校场陪练中招，受到 86 点伤害。", opening = null)
        val parried = first.copy(outcome = StrikeOutcome.PARRIED, damage = 0, defenderHealth = 160,
            text = "校场陪练抬手招架，挡住来招（0 点伤害）。")
        val victory = "校场陪练气血耗尽，你赢下这场交战。"
        val expiry = "校场陪练的冰心诀结束。"
        for (blocked in listOf(false, true)) {
            val hits = if (blocked) listOf(parried, last.copy(defenderHealth = 74), last) else listOf(first, last)
            for (expires in listOf(false, true)) {
                val tail = if (expires) listOf(expiry) else emptyList()
                val round = SparringRound(1, hits, victory, afterPlayer = tail)
                val cues = verifyPlayback(round, before)
                val damage = before.player.attack.power - before.opponent.defense.protection
                assertEquals(if (blocked) listOf(0, damage + 3, damage + 3) else listOf(damage + 4, damage + 3),
                    round.strikes.map { it.damage })
                assertEquals(listOf("三环套月　你引出一圈剑光，恰似月晕初生。") +
                    hits.mapIndexed { index, hit -> "第 ${index + 1} 击　${hit.text}" } + tail + victory,
                    cues.flatMap { it.lines }.map { it.displayText })
                assertEquals(listOf(4) + List(hits.size) { 0 }, cues.map { it.lines.first().boldLength })
                assertEquals(List(hits.size) { 300L } + 750L, cues.map { it.delayAfterMillis })
                assertEquals(if (blocked) listOf(160, 160, 74, 0) else listOf(160, 73, 0),
                    cues.map { it.readings.opponent.health })
                assertEquals(tail + victory, cues.last().lines.drop(1).map { it.text })
                for (cue in cues) {
                    assertEquals(60, cue.readings.player.innerPower)
                    assertEquals(60, cue.readings.opponent.innerPower)
                    assertEquals(180, cue.readings.player.health)
                }
            }
        }
    }

    @Test
    fun comboThatEndsOnTheFirstHitKeepsItsNumberAndUpdatesReadingsAtTheRecordedCue() {
        val fight = checkNotNull(start().sparring).fight
        val before = SparringReadings(fight.player.copy(innerPower = 120, maxInnerPower = 120), fight.opponent)
        val hit = SparringStrike(SparringSide.PLAYER, StrikeOutcome.HIT, 60, 0,
            "校场陪练中招，受到 60 点伤害。",
            opening = SparringOpening("三环套月", "你引出一圈剑光，恰似月晕初生。", 0),
            moveId = "three_rings", hitIndex = 1)
        val cues = verifyPlayback(SparringRound(1, listOf(hit), "校场陪练气血耗尽，你赢下这场交战。"), before)
        assertEquals(listOf(300L, 750L), cues.map { it.delayAfterMillis })
        assertEquals(listOf(
            "三环套月　你引出一圈剑光，恰似月晕初生。",
            "第 1 击　校场陪练中招，受到 60 点伤害。",
            "校场陪练气血耗尽，你赢下这场交战。",
        ), cues.flatMap { it.lines }.map { it.displayText })
        assertEquals(listOf(48, 0), cues.map { it.readings.opponent.health })
        assertEquals(listOf(0, 0), cues.map { it.readings.player.innerPower })
    }

    @Test
    fun nonDamageResultChangesBothInnerPowerReadingsTogetherBeforeTheActualResponse() {
        val fight = checkNotNull(start().sparring).fight
        val before = SparringReadings(fight.player.copy(innerPower = 100, maxInnerPower = 200),
            fight.opponent.copy(innerPower = 200, maxInnerPower = 200))
        for (absorbed in listOf(false, true)) {
            val result = if (absorbed) "你从校场陪练身上吸取了 60 点内力。" else "校场陪练招架住了。未能吸取内力。"
            val action = SparringActionLog(result, before.player.health, if (absorbed) 130 else 70,
                moveId = "test_absorb", opening = SparringOpening("北冥纳元", "你凝神静气，身前仿佛现出一泓深水。", 70),
                targetInnerPower = if (absorbed) 140 else null)
            val reply = SparringStrike(SparringSide.OPPONENT, StrikeOutcome.DODGED, 0, before.player.health,
                "校场陪练踏前半步，递出一拳。你侧身避过，未受伤（0 点伤害）。")
            val cues = verifyPlayback(SparringRound(1, listOf(reply), playerAction = action), before)
            assertEquals(listOf(300L, 1000L, 0L), cues.map { it.delayAfterMillis })
            assertEquals("北冥纳元　你凝神静气，身前仿佛现出一泓深水。", cues.first().lines.single().displayText)
            assertEquals(result, cues[1].lines.single().displayText)
            assertEquals(if (absorbed) listOf(70, 130, 130) else listOf(70, 70, 70), cues.map { it.readings.player.innerPower })
            assertEquals(if (absorbed) listOf(200, 140, 140) else listOf(200, 200, 200), cues.map { it.readings.opponent.innerPower })
            assertEquals(listOf(51, 51, 51), cues.map { it.readings.player.health })
            assertEquals(listOf(48, 48, 48), cues.map { it.readings.opponent.health })
        }
    }

    private fun verifyPlayback(round: SparringRound, before: SparringReadings): List<SparringCue> {
        val cues = round.playback(before)
        val saved = Json.decodeFromString<SparringRound>(Json.encodeToString(round))
        val report = saved.reportRows()
        assertEquals(saved.strikes.map { it.damage }, report.mapNotNull { it.damage })
        assertEquals(saved.paragraphs(), report.map { it.paragraph })
        assertEquals(cues.size, report.size)
        assertEquals(saved.logLines(), cues.flatMap { it.lines })
        assertEquals(cues, saved.playback(before))
        for (next in cues.indices) {
            val remainder = checkNotNull(cues.remainingCue(next))
            assertEquals(saved.logLines(), cues.take(next).flatMap { it.lines } + remainder.lines)
            assertEquals(cues.last().readings, remainder.readings)
            assertEquals(0L, remainder.delayAfterMillis)
        }
        assertNull(cues.remainingCue(cues.size))
        return cues
    }

    private fun assertReadings(cue: SparringCue, hp: Int, limit: Int, mp: Int, otherHp: Int, otherMp: Int) {
        val (player, opponent) = cue.readings
        assertEquals(listOf(hp, limit, 51, mp, 22),
            listOf(player.health, player.effectiveMaxHealth, player.maxHealth, player.innerPower, player.maxInnerPower))
        assertEquals(listOf(otherHp, 48, 48, otherMp, 18),
            listOf(opponent.health, opponent.effectiveMaxHealth, opponent.maxHealth, opponent.innerPower, opponent.maxInnerPower))
    }
}

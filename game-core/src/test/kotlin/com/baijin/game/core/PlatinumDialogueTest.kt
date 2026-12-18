package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlatinumDialogueTest {
    private val content = PlatinumContent.create(loadBundledSample())
    private val town = PlatinumTown(content)
    private val hero = batchHero().copy(contentVersion = content.contentVersion)
    private val npcs = content.npcs.associateBy { checkNotNull(platinumNumber(it.id)) }
    private val locations = content.locations.associateBy { it.id }

    private fun meet(number: Int, state: GameState = hero): GameState {
        val place = locations.getValue(npcs.getValue(number).locationId)
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun talk(number: Int, state: GameState = hero, vararg draws: Int) =
        town.talk(meet(number, state), number, BatchDraws(*draws))

    private fun good(number: Int) = checkNotNull(PlatinumGoods.byOriginalNumber(number))

    @Test
    fun doctorRefusesTheRighteousAndNamesTheVictimUntilTheKillIsReported() {
        val refused = talk(26)
        assertEquals("最讨厌伪君子了，马上从我面前消失！", refused.text)
        assertNull(refused.proposed)
        assertEquals(2, town.sales(meet(26), 26).size)
        val issued = talk(26, hero.copy(platinum = hero.platinum.copy(morality = 127)), 1, 2)
        assertEquals("老夫夜观天象，小顽童阳寿已尽，你去解决他！", issued.text)
        val active = checkNotNull(issued.proposed)
        assertTrue(town.journal(active).single().text.contains("击杀小顽童。放过不算完成。"))
        assertEquals(PlatinumTownReply("老夫不是让你解决小顽童吗？"), talk(26, active))
        val effects = PlatinumPursuit.killEffects(active.platinum.commissions, null, active.platinum.kills, 2, null)
        val reported = talk(26, active.copy(platinum = active.platinum.copy(commissions = effects.commissions)))
        assertEquals("你完成了任务，去顾炎武处领赏吧！", reported.text)
        val waiting = checkNotNull(reported.proposed)
        assertEquals(PlatinumCommissionStage.AWAITING_REWARD, waiting.platinum.commissions.kill.stage)
        for (issuer in listOf(6, 10, 26)) {
            assertEquals(PlatinumTownReply("看你红光满面，还是先去顾炎武处领赏吧！"), talk(issuer, waiting))
        }
    }

    @Test
    fun mayorAndVisitorSpeakOnceAndScholarKeepsTheDrawEvenOnExpiry() {
        val issued = talk(6, hero, 1, 2)
        assertEquals("请速去拜见小顽童！", issued.text)
        val active = checkNotNull(issued.proposed)
        assertEquals(PlatinumTownReply("老夫不是说过请去拜见小顽童吗！"), talk(6, active))
        val visited = talk(2, active.copy(inventory = mapOf(good(6).id to 2)))
        assertEquals("我知道了，多谢来访！", visited.text)
        assertNull(visited.confirmation)
        val done = checkNotNull(visited.proposed)
        assertTrue(town.journal(done).single().text.contains("回去找村长复命"))
        assertEquals(PlatinumTownConfirmation.Exchange(2), talk(2, done, 0).confirmation)
        val reported = talk(6, done)
        assertEquals("你完成了任务，去顾炎武处领赏吧！", reported.text)
        val waiting = checkNotNull(reported.proposed)
        val paid = talk(31, waiting, 69)
        assertEquals("你被奖励了：9 点实战经验", paid.text)
        assertEquals("你被奖励了：4 点潜能", talk(31, waiting, 70).text)
        val expired = waiting.copy(playedMillis = waiting.playedMillis + 1_201_000)
        assertEquals("你被奖励了：0 点实战经验", talk(31, expired, 69).text)
        val zero = talk(31, expired, 70)
        assertEquals("你被奖励了：0 点潜能", zero.text)
        for (state in listOf(hero, active, done, checkNotNull(paid.proposed), checkNotNull(zero.proposed))) {
            assertEquals(PlatinumTownReply("努力吧，干活去吧！"), talk(31, state))
        }
    }

    @Test
    fun missingItemAndDeliveryConfirmationUseTheSavedItemAndDoNotConsumeUntilConfirmed() {
        val issued = talk(10, hero, 1, 2)
        assertEquals("今天妾身正准备请人去找烤鸡腿，能否帮个忙？", issued.text)
        val active = checkNotNull(issued.proposed)
        assertEquals(PlatinumTownReply("妾身还盼着您的烤鸡腿呢！"), talk(10, active))
        val ready = active.copy(inventory = mapOf(good(1).id to 1))
        val offer = talk(10, ready)
        assertEquals("使用烤鸡腿完成任务吗？", offer.text)
        assertNull(offer.proposed)
        val request = checkNotNull(offer.confirmation)
        val result = town.confirm(ready, request)
        assertEquals("你完成了任务，去顾炎武处领赏吧！", result.text)
        val waiting = checkNotNull(result.proposed)
        assertEquals(PlatinumCommissionStage.AWAITING_REWARD, waiting.platinum.commissions.find.stage)
        assertTrue(waiting.inventory.isEmpty())
        assertNull(town.confirm(waiting, request).proposed)
    }

    @Test
    fun constableNamesTheActualSceneAndOnlyRepeatsTheNameWhileActive() {
        val refused = talk(3, hero.copy(platinum = hero.platinum.copy(morality = 127)))
        assertEquals(PlatinumTownReply("你不是通缉犯吗？来人，给我拿下！"), refused)
        val issued = town.talk(meet(3), 3, Random(218))
        val state = checkNotNull(issued.proposed)
        val round = checkNotNull(state.platinum.pursuit)
        val scene = content.scenes.single { it.id == round.sceneId(locations) }
        assertEquals("近有恶人『${round.name}』在${scene.name}为非作歹，请速去为民除害！", issued.text)
        assertEquals("通缉目标：${round.name}\n出没地点：${scene.name}", town.journal(state).single().text)
        assertEquals(PlatinumTownReply("在下不是请你去收服${round.name}吗？"), talk(3, state))
        val target = state.copy(position = WorldPosition(scene.id, round.spot.approach))
        assertEquals(PlatinumTownReply("小兔崽子儿，我看你是不想活了。"), town.talk(target, 125, BatchDraws(0)))
        val closed = state.copy(platinum = state.platinum.copy(pursuit = round.copy(completed = true)))
        assertEquals(PlatinumTownReply("多谢，奸邪暂时已经除尽了，先歇息一下吧！"), talk(3, closed))
    }

    @Test
    fun grannyMentionsTheJobOnlyWhenAssigningAndLeavesDirectionsInTheJournal() {
        for (job in PlatinumChore.entries) {
            val assigned = talk(25, hero.copy(experience = 4_999), job.ordinal)
            assertEquals("老身年事已高，有好心人帮帮我『${job.label}』吗？", assigned.text)
            val state = checkNotNull(assigned.proposed)
            assertEquals(PlatinumTownReply("老身吩咐你的事做完了么？"), talk(25, state))
            assertTrue(town.journal(state).single().text.contains("需 ${job.healthCost} 气血"))
        }
        assertEquals(PlatinumTownReply("唉！你在江湖上也小有名气了，老身使唤不动你了！"),
            talk(25, hero.copy(experience = 5_000)))
    }

    @Test
    fun allSlotsAreReachableExceptTheDoctorsTaskOverride() {
        val topics = PlatinumDialogue.topics
        assertEquals(listOf("终日在江湖上混，身边总要备些伤药吧。"), topics.getValue(26))
        assertEquals("顾先生真有学问，光毛笔就一大堆，我昨天还捡了一支。", topics.getValue(28)[1])
        assertEquals("我一顿能吃10个包子，是不是该申请急你死记录？", topics.getValue(90)[1])
        assertEquals("我们四姐妹从小就跟随尊主，一直行影不离。", topics.getValue(65)[1])
        assertEquals("&\$\$^&^^(^(", topics.getValue(124).single())
        val reachable = topics - 26 - 125
        assertEquals(42, reachable.values.sumOf { it.size })
        for ((number, lines) in reachable) {
            lines.forEachIndexed { slot, text ->
                assertEquals("NPC $number, slot $slot", PlatinumTownReply(text), talk(number, hero, slot))
            }
        }
        for (speaker in listOf(7, 16)) {
            PlatinumDialogue.common.forEachIndexed { slot, template ->
                val text = template.replace("{name}", npcs.getValue(speaker).name)
                assertEquals(PlatinumTownReply(text), talk(speaker, hero, slot))
            }
        }
    }

    @Test
    fun allTenExchangesKeepTheOpeningQuestionReceiptAndThanksSeparate() {
        val recipes = PlatinumExchangeCatalog.recipes
        assertEquals(recipes.keys, PlatinumDialogue.exchanges.keys)
        assertEquals(10, recipes.size)
        for ((number, recipe) in recipes) {
            val material = good(recipe.material)
            val reward = good(recipe.reward)
            fun holding(count: Int) = meet(number, hero.copy(inventory = mapOf(material.id to count)))
            val topic = PlatinumDialogue.topics.getValue(number).first()
            val lines = PlatinumDialogue.exchanges.getValue(number)
            assertEquals(PlatinumTownReply(topic), talk(number, holding(recipe.quantity - 1), 0))
            val ready = holding(recipe.quantity)
            val offer = talk(number, ready, 0)
            val detail = "交出 ${material.name} ×${recipe.quantity}，换取 ${reward.name} ×1"
            assertEquals("$topic\n\n${lines.question}\n$detail", offer.text)
            assertNull(offer.proposed)
            val swapped = town.confirm(ready, checkNotNull(offer.confirmation))
            assertEquals(lines.thanks, swapped.text)
            assertEquals(mapOf(reward.id to 1), checkNotNull(swapped.proposed).inventory)
        }
    }

    @Test
    fun viewingEveryResidentUsesTheNewBiographiesAndNoRetiredJobs() {
        val engine = GameEngine(content) { it.first }
        assertEquals((1..124).toSet(), npcs.keys)
        val obsolete = listOf("匀些口粮", "练具", "认泊位", "公开考校", "清点备剑", "站桩", "巡视西坡", "凭证",
            "试艺", "巡桥", "平一指", "和仲阳", "陈美娜", "潘小莲", "张屠夫")
        for ((number, npc) in npcs) {
            val text = engine.platinumInspection(meet(number), number)
            assertTrue(npc.name, text.endsWith(npc.description))
            assertFalse(npc.name, obsolete.any { it in text })
        }
        assertTrue("分授鞭法" in npcs.getValue(58).description)
        assertTrue("柳叶刀法" in npcs.getValue(67).description)
        assertFalse("花团鞭法" in npcs.getValue(67).description)
        assertTrue("核心弟子" in npcs.getValue(111).description)
        val items = content.items.associateBy { it.id }
        assertTrue("胡屠户" in items.getValue(good(5).id).description.orEmpty())
        for (id in listOf("ordinary_cloth", "crucian_carp", "dried_herbs", "roadwork_stone", "trial_token")) {
            assertNull(items.getValue(id).description)
        }
    }
}

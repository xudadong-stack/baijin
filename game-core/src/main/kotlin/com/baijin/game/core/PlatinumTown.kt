package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.LandmarkKind
import com.baijin.game.core.content.spots
import kotlin.random.Random

data class PlatinumTownReply(
    val text: String = "",
    val proposed: GameState? = null,
    val requirement: ActionRequirement? = null,
    val confirmation: PlatinumTownConfirmation? = null,
    val closeShop: Boolean = false,
)

sealed interface PlatinumTownConfirmation {
    val npc: Int

    data class Exchange(override val npc: Int) : PlatinumTownConfirmation
    data class Deliver(val slot: PlatinumCommissionSlot) : PlatinumTownConfirmation {
        override val npc get() = PlatinumCommissionKind.FIND.issuer
    }
}

data class PlatinumTownSale(
    val itemId: String,
    val name: String,
    val price: Int,
    val quantity: Int,
    val available: Int,
    val worn: Boolean = false,
    val details: String? = null,
)

data class PlatinumJournalEntry(val title: String, val text: String)

/** Version 6 exploration transactions. Replies propose one complete state for the host to save. */
class PlatinumTown(private val content: GameContent) {
    private val items = content.items.associateBy { it.id }
    private val original = PlatinumGoods.all.associateBy { it.originalNumber }
    private val originalIds = original.mapValues { it.value.id }
    private val profiles = PlatinumNpcProfiles.all.associateBy { it.originalNumber }
    private val npcs = content.npcs.associateBy { it.id }
    private val locations = content.locations.associateBy { it.id }
    private val sceneNames = content.scenes.associate { it.id to it.name }
    private val growth = PermanentGrowth(content)
    private val vitals = VitalRules(content, growth, content.time.unitsPerYear?.let(::AgeRules))
    private val bag = object : PlatinumBag {
        override fun available(state: GameState, itemId: String) = BagCapacity.available(
            state.inventory[itemId] ?: 0, if (itemId in state.equipped.values) 1 else 0,
        )

        override fun add(state: GameState, itemId: String): GameState? {
            if (itemId !in items) return null
            val receipt = BagCapacity.receive(state.inventory, itemId, 1) { id ->
                PlatinumGoods.byStableId(id)?.occupiesSlotPerUnit ?: (items[id]?.equipment != null)
            }
            if (!receipt.canAcceptAll) return null
            return state.copy(inventory = state.inventory + (itemId to (state.inventory[itemId] ?: 0) + 1))
        }
    }
    private val trade = PlatinumTrade(originalIds, original.mapValues { it.value.faceValue }, bag)
    private val exchanges = PlatinumExchanges(originalIds, bag)
    private val fishing = PlatinumFishing(originalIds, bag)
    private val commissions = PlatinumCommissions(originalIds, bag,
        profiles.values.mapNotNull { p -> p.visitRequiredExperience?.let { p.originalNumber to it } }.toMap(),
        PlatinumGoods.commissionsInOriginalOrder.associate { it.originalNumber to checkNotNull(it.commissionExperience) })
    private val chaseSpots by lazy {
        val config = content.pursuit ?: return@lazy emptyMap()
        val legacyLocations = config.candidateNpcIds.mapNotNull { npcs[it]?.locationId }.toSet()
        config.spawnAreas.groupBy { it.locationId }.mapValues { (_, areas) ->
            areas.flatMap { area ->
                val doorTiles = locations[area.locationId]?.let { location ->
                    content.scenes.firstOrNull { it.id == location.sceneId }?.exits?.map { it.tile }
                }.orEmpty()
                area.spots(content, legacyLocations).filter { spot ->
                    doorTiles.none { door -> spot.occupied.isAdjacentTo(door) }
                }
            }.distinct()
        }
    }

    fun npcName(state: GameState, number: Int): String =
        if (number == PlatinumPursuit.TARGET) state.platinum.pursuit?.name ?: "通缉目标"
        else profiles[number]?.let { npcs[it.id]?.name ?: it.name } ?: "镇民"

    fun isAvailable(state: GameState): Boolean = content.contentVersion == 6 && state.contentVersion == 6

    fun canReach(state: GameState, number: Int): Boolean {
        if (!isAvailable(state)) return false
        if (number == PlatinumPursuit.TARGET) {
            val round = PlatinumPursuit.activeTarget(state.platinum.pursuit) ?: return false
            return reaches(state, round.locationId, round.spot.occupied)
        }
        val npc = presentNpc(state, number) ?: return false
        return reaches(state, npc.locationId)
    }

    fun talk(state: GameState, number: Int, random: Random): PlatinumTownReply {
        if (!canReach(state, number)) return unavailable()
        val progress = state.platinum
        if (number == PlatinumHousework.ISSUER) return assignChore(state, random)
        if (number == PlatinumPursuit.ISSUER) return assignPursuit(state, random)
        if (number == 31) {
            val paid = commissions.collectReward(state, progress.commissions, number, state.playedMillis / 1_000L, random)
                ?: return PlatinumTownReply("你目前没有可以领取的奖赏。")
            val amount = if (paid.experienceGranted > 0) "实战经验 +${paid.experienceGranted}"
                else if (paid.potentialGranted > 0) "潜能 +${paid.potentialGranted}" else "这次可计入的报酬为 0。"
            return PlatinumTownReply(amount, paid.state.copy(platinum = progress.copy(commissions = paid.progress)))
        }

        val kind = PlatinumCommissionKind.entries.firstOrNull { it.issuer == number }
        if (kind != null) return commissionTalk(state, kind, random)
        commissions.visitTalk(progress.commissions, number)?.let {
            return PlatinumTownReply("多谢你专程来看我。回去替我向村长问好。",
                state.copy(platinum = progress.copy(commissions = it)))
        }
        val story = if (number == 20) fishing.hearHexiStory(progress.fishing, number) else null
        val topic = PlatinumDialogue.opening(number, npcName(state, number), random)
        val opening = if (story == null) topic else
            "$topic\n\n我也在这片水边拾过一柄青锋剑。那是旧渔具铺的物件，后来店关了，剑还留着。"
        val proposed = story?.let { state.copy(platinum = progress.copy(fishing = it)) }
        val recipe = exchanges.offer(state, number) ?: return PlatinumTownReply(opening, proposed)
        val lines = PlatinumDialogue.exchanges.getValue(number)
        return PlatinumTownReply("$opening\n\n${lines.question}\n交出 ${originalName(recipe.material)} ×${recipe.quantity}，换取 ${originalName(recipe.reward)} ×1",
            proposed = proposed, confirmation = PlatinumTownConfirmation.Exchange(number))
    }

    fun confirm(state: GameState, request: PlatinumTownConfirmation): PlatinumTownReply {
        if (!canReach(state, request.npc)) return unavailable()
        return when (request) {
            is PlatinumTownConfirmation.Exchange -> {
                val recipe = PlatinumExchangeCatalog.recipes[request.npc] ?: return unavailable()
                val swapped = exchanges.confirm(state, request.npc, recipe)
                    ?: return PlatinumTownReply("手头没有足够的材料。")
                val thanks = PlatinumDialogue.exchanges.getValue(request.npc).thanks
                val message = if (swapped.rewardAdded) thanks else "$thanks\n背包已满，${originalName(recipe.reward)}未入包。"
                PlatinumTownReply(message, swapped.state)
            }
            is PlatinumTownConfirmation.Deliver -> {
                val delivered = commissions.confirmItem(state, state.platinum.commissions, request.npc, request.slot,
                    state.playedMillis / 1_000L) ?: return PlatinumTownReply("现在没有可交付的物品。")
                PlatinumTownReply("收到了。去镇公所找顾炎武领赏吧。",
                    delivered.state.copy(platinum = state.platinum.copy(commissions = delivered.progress)))
            }
        }
    }

    fun sales(state: GameState, seller: Int): List<PlatinumTownSale> {
        if (!canReach(state, seller)) return emptyList()
        if (seller == PlatinumShopCatalog.PAWNBROKER) return trade.pawnLines(state).map { row ->
            PlatinumTownSale(row.itemId, itemName(row.itemId), row.price, row.quantity, row.available,
                worn = row.itemId in state.equipped.values)
        }
        return PlatinumShopCatalog.shops[seller].orEmpty().mapNotNull { row ->
            val id = originalIds.getValue(row.itemNumber)
            val item = items[id] ?: return@mapNotNull null
            PlatinumTownSale(id, item.name, row.price, state.inventory[id] ?: 0, bag.available(state, id),
                details = offerDetails(item))
        }
    }

    fun buy(state: GameState, seller: Int, itemId: String): PlatinumTownReply {
        val good = PlatinumGoods.byStableId(itemId) ?: return unavailable()
        if (!canReach(state, seller) || itemId !in items) return unavailable()
        return tradeReply(trade.buy(state, seller, seller, good.originalNumber), "购得${good.name} ×1")
    }

    fun pawn(state: GameState, itemId: String, selectedWorn: Boolean): PlatinumTownReply {
        val seller = PlatinumShopCatalog.PAWNBROKER
        if (!canReach(state, seller)) return unavailable()
        return tradeReply(trade.pawn(state, seller, itemId, selectedWorn), "已典当${itemName(itemId)} ×1")
    }

    fun fish(state: GameState, random: Random): PlatinumTownReply {
        if (!isAvailable(state)) return unavailable()
        val atSite = content.locations.any { it.kind == LandmarkKind.FISHING && reaches(state, it.id) }
        return when (val cast = fishing.cast(state, state.platinum.fishing, atSite, random)) {
            is FishingCastResult.Blocked -> PlatinumTownReply(requirement = cast.requirement)
            is FishingCastResult.Cast -> {
                val change = cast.change
                val caught = when (change.catch) {
                    FishingCatch.ESCAPED -> "鱼篓不在身边，鲤鱼挣脱了。"
                    FishingCatch.EMPTY -> "这一竿空了。"
                    FishingCatch.NO_ROOM -> "背包放不下渔获。"
                    else -> "钓到了${itemName(change.granted.single())}。"
                }
                PlatinumTownReply(caught, change.state.copy(gameTime = state.gameTime + change.duration,
                    platinum = state.platinum.copy(fishing = change.fishing)))
            }
        }
    }

    fun itemAction(itemId: String): String? {
        val good = PlatinumGoods.byStableId(itemId)
        return when {
            itemId in containers -> "打开"
            good?.originalNumber == PlatinumShopCatalog.BUTTER_TEA -> "饮用"
            good != null && good.originalNumber in 8..10 -> "服用"
            good?.kind == PlatinumGoodKind.FOOD || itemId in fishingFood -> "食用"
            else -> null
        }
    }

    fun useItem(state: GameState, itemId: String, random: Random): PlatinumTownReply? {
        if (!isAvailable(state)) return null
        val good = PlatinumGoods.byStableId(itemId)
        if (good?.kind == PlatinumGoodKind.FOOD || itemId in fishingFood) {
            return useFood(state, itemId, good)
        }
        when (val number = good?.originalNumber) {
            8, 9 -> return repairWound(state, itemId, number)
            10 -> return useElixir(state, itemId)
        }
        if (itemId !in containers) return null
        if (bag.available(state, itemId) < 1) return PlatinumTownReply(requirement = ActionRequirement.ItemMissing)
        val clues = PlatinumExchangeCatalog.recipes.keys.filterTo(mutableSetOf()) {
            presentNpc(state, it) != null && exchanges.offer(state, it) != null
        }
        val opened = fishing.open(state, state.platinum.fishing, itemId, random, clues)
            ?: return PlatinumTownReply(requirement = ActionRequirement.InventoryFull)
        val lines = opened.granted.map { "取得${itemName(it)} ×1" }.toMutableList()
        when (opened.extra) {
            FishingExtra.BRIDGE_MAP -> lines += "残图指向镇东桥亭。戴上老花镜，查看亭座下的刻字。"
            FishingExtra.KILN_MAP -> lines += "残图指向采石场岔道的旧窑木箱。"
            FishingExtra.HEXI_RECEIPT -> lines += "夹层有半张旧渔具铺收据。可以到北市向荷西问起。"
            else -> Unit
        }
        if (itemId == PlatinumFishingItems.BOTTLE) {
            val recipe = PlatinumExchangeCatalog.recipes[opened.exchangeClue]
            lines += if (recipe == null) "字条上说，镇东河埠的水涨了，近来常有渔船经过。"
                else "字条提到${npcName(state, recipe.npcNumber)}会收${originalName(recipe.material)}，可当面问问。"
        }
        return PlatinumTownReply(lines.joinToString("\n"), opened.state.copy(
            platinum = state.platinum.copy(fishing = opened.fishing)))
    }

    fun claimBook(state: GameState, itemId: String): PlatinumTownReply? {
        if (!isAvailable(state)) return null
        val book = FishingBook.entries.firstOrNull { it.itemId == itemId } ?: return null
        val location = content.study?.books?.firstOrNull { it.itemId == itemId }?.locationId
            ?: when (book) {
                FishingBook.BRIDGE -> "pavilion_text"
                FishingBook.KILN -> "kiln_chest"
            }
        if (!reaches(state, location)) return unavailable()
        if (book in state.platinum.fishing.claimedBooks) return PlatinumTownReply("此处的书已经取走。")
        if (book == FishingBook.BRIDGE && state.equipped[EquipmentSlot.HEAD] != originalIds[40]) {
            return PlatinumTownReply("戴上老花镜，才能看清亭座下的刻字。")
        }
        val taken = fishing.claimBook(state, state.platinum.fishing, book)
            ?: return PlatinumTownReply(requirement = ActionRequirement.InventoryFull)
        return PlatinumTownReply("取得《${itemName(itemId)}》。", taken.state.copy(
            platinum = state.platinum.copy(fishing = taken.fishing)))
    }

    fun notice(state: GameState, playerName: String = "你"): PlatinumTownReply {
        if (!isAvailable(state) || state.position.sceneId != "town_hall") return unavailable()
        val listing = PlatinumPursuit.notice(state.platinum.morality, playerName, state.platinum.pursuit)
        return PlatinumTownReply(when (listing.subject) {
            NoticeSubject.NONE -> "本镇治安良好。"
            NoticeSubject.PLAYER -> if (playerName == "你") "官府正在通缉你。" else "官府通缉 ${listing.name}。"
            NoticeSubject.PURSUIT_TARGET -> "官府通缉 ${listing.name}。"
        })
    }

    fun mat(state: GameState): PlatinumTownReply {
        if (!isAvailable(state) || state.position.sceneId != "player_home") return unavailable()
        val rope = originalIds.getValue(19)
        if (bag.available(state, rope) > 0) return PlatinumTownReply("草席下没有别的东西。")
        val found = commissions.searchMat(state, true)
            ?: return PlatinumTownReply(requirement = ActionRequirement.InventoryFull)
        return PlatinumTownReply("你在草席下找到了麻绳。", found)
    }

    fun chore(state: GameState, chore: PlatinumChore): PlatinumTownReply? {
        if (!isAvailable(state) || !reaches(state, chore.siteId)) return null
        val (transition, contact) = PlatinumHousework.touch(state, state.platinum.housework, chore)
        if (contact == HouseworkContact.UNRELATED) return null
        val updated = transition.state.copy(platinum = state.platinum.copy(housework = transition.work))
        val message = if (contact == HouseworkContact.INSUFFICIENT_HEALTH) {
            "气血不足，做不了${chore.label}。这一轮差事已结束。"
        } else ""
        return PlatinumTownReply(message, updated)
    }

    fun advanceWork(state: GameState, expected: PlatinumHouseworkState): PlatinumTownReply? {
        if (!isAvailable(state)) return null
        val next = PlatinumHousework.advance(state, state.platinum.housework, expected) ?: return null
        val finish = if (next.work.working == null) "收工。获得 50 铜钱、10 潜能、20 实战经验。" else ""
        return PlatinumTownReply(finish, next.state.copy(platinum = state.platinum.copy(housework = next.work)))
    }

    fun journal(state: GameState): List<PlatinumJournalEntry> {
        if (!isAvailable(state)) return emptyList()
        val progress = state.platinum
        return buildList {
            val work = progress.housework
            (work.working ?: work.assigned)?.let {
                val detail = if (work.working != null) "正在${it.label}，第 ${work.step + 1} 段"
                    else "${it.directions}\n碰触实物开工。需 ${it.healthCost} 气血。"
                add(PlatinumJournalEntry("家务 · ${it.label}", detail))
            }
            for (kind in PlatinumCommissionKind.entries) {
                val slot = progress.commissions[kind]
                if (slot.stage == PlatinumCommissionStage.EMPTY) continue
                val target = if (kind == PlatinumCommissionKind.FIND) originalName(slot.target) else npcName(state, slot.target)
                val detail = when (slot.stage) {
                    PlatinumCommissionStage.ACTIVE -> when (kind) {
                        PlatinumCommissionKind.FIND -> "备齐一件${target}，交给中年妇人。"
                        PlatinumCommissionKind.VISIT -> "去找${target}交谈。${whereNpc(slot.target)}"
                        PlatinumCommissionKind.KILL -> "查杀${target}。${whereNpc(slot.target)}"
                    }
                    PlatinumCommissionStage.ACHIEVED -> "回去找${npcName(state, kind.issuer)}复命。"
                    else -> "到镇公所找顾炎武领赏。"
                }
                add(PlatinumJournalEntry("${kind.label} · $target", detail))
            }
            progress.pursuit?.let { round ->
                val message = if (round.completed) "本轮已结案。" else chaseDescription(round)
                add(PlatinumJournalEntry("追缉 · 第 ${round.tier} 档", message))
            }
            val counts = progress.kills
            if (counts.ordinary > 0 || counts.commissioned > 0 || counts.pursuit > 0) {
                add(PlatinumJournalEntry("战果记录", "普通击杀 ${counts.ordinary} · 查杀命中 ${counts.commissioned} · 官府追缉 ${counts.pursuit}"))
            }
        }
    }

    private fun commissionTalk(state: GameState, kind: PlatinumCommissionKind, random: Random): PlatinumTownReply {
        val now = state.playedMillis / 1_000L
        val progress = state.platinum
        val people = profiles.keys.filterTo(mutableSetOf()) { presentNpc(state, it) != null }
        val response = commissions.issuerTalk(state, progress.commissions, kind.issuer, progress.morality, now,
            progress.commissions[kind].storedSecond, people, growth.value(state, Attribute.INSIGHT), random)
        val slot = response.slot
        val target = slot?.let { if (kind == PlatinumCommissionKind.FIND) originalName(it.target) else npcName(state, it.target) }
        val instruction = when (kind) {
            PlatinumCommissionKind.VISIT -> "劳烦替我去拜访${target}，再回来告诉我。"
            PlatinumCommissionKind.FIND -> "请替我寻一件${target}，找到后带来给我。"
            PlatinumCommissionKind.KILL -> "我要你找${target}。事办成了，再来找我。"
        }
        val message = when (response.reply) {
            CommissionReply.WRONG_MORALITY -> "你是个好人。那件差事，你做不来。"
            CommissionReply.COLLECT_REWARD_FIRST -> "先去镇公所找顾炎武领赏。"
            CommissionReply.NO_TARGET -> "眼下没有合适的差事。"
            CommissionReply.ASSIGNED, CommissionReply.REMINDER -> instruction
            CommissionReply.OFFER_ITEM -> "你找到${target}了，可愿交给我？"
            CommissionReply.REPORTED -> "这桩差事已经办妥，去镇公所找顾炎武领赏吧。"
            CommissionReply.NO_SERVICE -> return unavailable()
        }
        val proposed = state.takeIf { response.progress != progress.commissions }?.copy(
            platinum = progress.copy(commissions = response.progress))
        val confirm = if (response.reply == CommissionReply.OFFER_ITEM) PlatinumTownConfirmation.Deliver(checkNotNull(slot))
            else null
        return PlatinumTownReply(message, proposed, confirmation = confirm)
    }

    private fun assignChore(state: GameState, random: Random): PlatinumTownReply {
        val before = state.platinum.housework
        val (work, reply) = PlatinumHousework.dispatch(before, state.experience, 25, random)
        val line = when (reply) {
            HouseworkDispatch.RETIRED -> "你如今已小有名气，不必来做这些家务了。"
            HouseworkDispatch.WORKING -> "你手头的活还没做完。"
            HouseworkDispatch.REMINDER -> "交代你的${work.assigned?.label}，做完了吗？\n${work.assigned?.directions}"
            HouseworkDispatch.ASSIGNED -> "劳烦你替我${work.assigned?.label}。\n${work.assigned?.directions}"
            HouseworkDispatch.UNAVAILABLE -> "眼下没有新的差事。"
        }
        return PlatinumTownReply(line, state.takeIf { work != before }?.copy(platinum = state.platinum.copy(housework = work)))
    }

    private fun assignPursuit(state: GameState, random: Random): PlatinumTownReply {
        val before = state.platinum.pursuit
        val change = PlatinumPursuit.dispatch(before, 3, state.platinum.morality, state.playedMillis / 1_000L,
            chaseSpots, random)
        val line = when (change.reply) {
            PlatinumPursuitReply.REFUSED -> "这桩官府差事不能派给你。"
            PlatinumPursuitReply.COOLDOWN -> "这轮已经结案，稍后再来。"
            PlatinumPursuitReply.NO_SPAWN -> "眼下没有可追缉的目标。"
            PlatinumPursuitReply.ASSIGNED, PlatinumPursuitReply.REPEAT_TARGET -> chaseDescription(checkNotNull(change.round))
            PlatinumPursuitReply.UNAVAILABLE -> return unavailable()
        }
        return PlatinumTownReply(line, state.takeIf { change.round != before }?.copy(
            platinum = state.platinum.copy(pursuit = change.round)))
    }

    private fun useFood(state: GameState, id: String, good: PlatinumGood?): PlatinumTownReply {
        if (bag.available(state, id) < 1) return PlatinumTownReply(requirement = ActionRequirement.ItemMissing)
        val readings = when (good?.originalNumber) {
            PlatinumShopCatalog.BUTTER_TEA -> PlatinumShopCatalog.butterTeaUse(state)
            else -> InventoryUse(InventoryEffect.FOOD,
                InventoryReading(good?.effect?.amount ?: items[id]?.foodGain ?: return unavailable(), state.food, state.maxFood))
        }
        if (!readings.canUse) return PlatinumTownReply("你现在不饿。")
        val next = state.consumeOne(id).copy(food = readings.primary.after, water = readings.water?.after ?: state.water)
        val water = readings.water?.let { "，饮水 +${it.gain}" }.orEmpty()
        return PlatinumTownReply("食物 +${readings.primary.gain}$water", next)
    }

    private fun repairWound(state: GameState, id: String, number: Int): PlatinumTownReply {
        if (bag.available(state, id) < 1) return PlatinumTownReply(requirement = ActionRequirement.ItemMissing)
        val character = state.character
        val gain = minOf(character.maxHealth - character.effectiveMaxHealth,
            checkNotNull(PlatinumShopCatalog.woundRepair(number, character.maxHealth)))
        if (gain == 0 || character.health == 0) return PlatinumTownReply(requirement = ActionRequirement.NoWound)
        return PlatinumTownReply("有效气血上限 +$gain", state.consumeOne(id).copy(
            character = character.copy(effectiveMaxHealth = character.effectiveMaxHealth + gain)))
    }

    private fun useElixir(state: GameState, id: String): PlatinumTownReply {
        if (bag.available(state, id) < 1) return PlatinumTownReply(requirement = ActionRequirement.ItemMissing)
        val character = state.character
        if (character.maxInnerPower > Int.MAX_VALUE - 5) return PlatinumTownReply(requirement = ActionRequirement.RewardLimit)
        val next = state.consumeOne(id).copy(character = character.copy(maxInnerPower = character.maxInnerPower + 5))
        return PlatinumTownReply("内力上限 +5", vitals.refresh(next))
    }

    private fun tradeReply(trade: PlatinumTradeResult, message: String) = when (trade) {
        is PlatinumTradeResult.Blocked -> PlatinumTownReply(requirement = trade.requirement)
        is PlatinumTradeResult.Completed -> PlatinumTownReply(message, trade.state, closeShop = trade.closeList)
    }

    private fun offerDetails(item: com.baijin.game.core.content.ItemDefinition): String? = buildList {
        item.foodGain?.let { add("食物 +$it") }
        item.waterGain?.let { add("饮水 +$it") }
        item.equipment?.let { gear ->
            if (gear.stats.power != 0) add("伤害 +${gear.stats.power}")
            if (gear.stats.protection != 0) add("防护 +${gear.stats.protection}")
            gear.requiredAttributes.forEach { (attribute, value) ->
                val name = when (attribute) {
                    Attribute.STRENGTH -> "膂力"
                    Attribute.AGILITY -> "敏捷"
                    Attribute.INSIGHT -> "悟性"
                    Attribute.CONSTITUTION -> "根骨"
                }
                add("$name $value")
            }
            gear.requiredArt?.let { required ->
                val name = content.martialArts.firstOrNull { it.id == required.martialArtId }?.name
                if (name != null) add("$name ${required.level} 级")
            }
        }
    }.joinToString(" · ").ifEmpty { null }

    private fun presentNpc(state: GameState, number: Int) = profiles[number]?.takeUnless { it.isFinale }?.id
        ?.takeUnless { it in state.platinum.removed || it in state.story.deaths }?.let(npcs::get)

    private fun reaches(state: GameState, locationId: String, occupied: Tile? = null): Boolean =
        locations[locationId]?.let { place ->
            if (occupied != null) state.position.canReachNpc(place.copy(objectTile = occupied))
            else state.position.canReachNpc(place) || state.position == WorldPosition(place.sceneId, place.tile)
        } == true

    private fun whereNpc(number: Int): String = profiles[number]?.id?.let(npcs::get)?.locationId?.let(locations::get)
        ?.let { "\n地点：${sceneNames[it.sceneId] ?: it.name}" }.orEmpty()

    private fun chaseDescription(round: PlatinumPursuitRound): String =
        "通缉目标：${round.name}\n出没地点：${locations[round.locationId]?.let { sceneNames[it.sceneId] ?: it.name } ?: "镇外"}"

    private fun originalName(number: Int) = original[number]?.let { items[it.id]?.name ?: it.name } ?: "指定物品"
    private fun itemName(id: String) = items[id]?.name ?: PlatinumGoods.byStableId(id)?.name ?: id
    private fun unavailable() = PlatinumTownReply("现在无法办理此事。")

    private companion object {
        val fishingFood = setOf(PlatinumFishingItems.SHRIMP, PlatinumFishingItems.MUSSEL_MEAT)
        val containers = setOf(PlatinumFishingItems.MUSSEL, PlatinumFishingItems.PARCEL,
            PlatinumFishingItems.BOTTLE, PlatinumFishingItems.BOX)
    }
}

private val PlatinumCommissionKind.label get() = when (this) {
    PlatinumCommissionKind.VISIT -> "拜访"
    PlatinumCommissionKind.FIND -> "寻物"
    PlatinumCommissionKind.KILL -> "查杀"
}

val PlatinumChore.label get() = when (this) {
    PlatinumChore.SWEEP -> "扫地"
    PlatinumChore.WATER -> "挑水"
    PlatinumChore.FIREWOOD -> "劈柴"
}

private val PlatinumChore.siteId get() = when (this) {
    PlatinumChore.SWEEP -> "town_granny_yard"
    PlatinumChore.WATER -> "town_well"
    PlatinumChore.FIREWOOD -> "town_firewood"
}

private val PlatinumChore.directions get() = when (this) {
    PlatinumChore.SWEEP -> "垃圾堆在老婆婆家屋内西墙边。"
    PlatinumChore.WATER -> "过桥后到南井，从南侧或东侧碰井。"
    PlatinumChore.FIREWOOD -> "柴堆在老婆婆家门外左侧。"
}

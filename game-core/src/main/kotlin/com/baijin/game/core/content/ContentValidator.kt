package com.baijin.game.core.content

import com.baijin.game.core.WeaponType

import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.Attribute
import com.baijin.game.core.WorldPosition
import kotlin.math.abs

internal class ContentValidator {
    private val issues = mutableListOf<ContentIssue>()

    fun validate(content: GameContent): List<ContentIssue> {
        check(content.contentVersion > 0, "$.contentVersion", "内容版本须为正整数")
        val scenes = table("scenes", content.scenes)
        val locations = table("locations", content.locations)
        val npcs = table("npcs", content.npcs)
        val martialArts = table("martialArts", content.martialArts)
        val items = table("items", content.items)
        val quests = table("quests", content.quests)
        val workTiles = mutableSetOf<WorldPosition>()

        reference("$.startLocationId", content.startLocationId, locations.keys)
        validateWorld(content, scenes)
        val npcLocations = mutableSetOf<String>()
        val npcTiles = mutableSetOf<WorldPosition>()
        val locationTiles = content.locations.mapTo(HashSet()) { WorldPosition(it.sceneId, it.tile) }
        val pursuitEncounters = content.pursuit?.encounters(content).orEmpty()
        val encounters = (content.formalBattles + pursuitEncounters).associateBy(OpeningSparringDefinition::id)
        content.npcs.forEachIndexed { index, npc ->
            val path = "$.npcs[$index]"
            reference("$path.locationId", npc.locationId, locations.keys)
            check(npcLocations.add(npc.locationId), "$path.locationId", "同一交互地点只能配置一位 NPC")
            locations[npc.locationId]?.let { place ->
                val occupied = place.objectTile
                check(occupied != null && occupied != place.tile, "$path.locationId", "NPC 须有独立于交互格的占位格")
                if (occupied != null && occupied != place.tile) {
                    val position = WorldPosition(place.sceneId, occupied)
                    check(npcTiles.add(position), "$path.locationId", "NPC 占位格不能共用")
                    check(position !in locationTiles, "$path.locationId", "NPC 占位格不能堵住交互地点")
                    check(scenes[place.sceneId]?.exits.orEmpty().none { it.tile == occupied || it.returnTile == occupied },
                        "$path.locationId", "NPC 占位格不能堵住出入口或返程格")
                }
            }
            check(npc.description.isNotBlank(), "$path.description", "须配置查看时的人物介绍")
            check(encounters[npc.challengeEncounterId]?.npcId == npc.id,
                "$path.challengeEncounterId", "须引用当前 NPC 的正式交战")
            npc.firstVictory?.let { reward ->
                val field = "$path.firstVictory"
                val battle = content.formalBattles.singleOrNull { it.id == reward.encounterId }
                check(battle != null && battle.npcId == npc.id && battle.defeatDisposition == null &&
                    battle.demonstration == null && battle.id != content.finale?.encounterId &&
                    battle.id != content.publicTrial?.encounterId &&
                    content.sealTrials?.trials.orEmpty().none { it.encounterId == battle.id },
                    "$field.encounterId", "首胜须绑定本人的可结算正式挑战")
                if (reward.personalTrial && battle != null) {
                    check(battle.id != npc.challengeEncounterId && battle.requiresQuestId == null &&
                        !battle.requiresIntroduction, "$field.encounterId", "个人试艺须使用独立于普通挑战和师门考核的场次")
                }
                if (battle != null && battle.id == npc.challengeEncounterId) {
                    check(battle.firstVictoryExperience == 0, "$field.encounterId",
                        "共用普通场不能提前发首胜经验，以免占用试武后的钱物资格")
                }
                check(reward.minimumTokens in 0..content.sealTrials?.trials.orEmpty().size,
                    "$field.minimumTokens", "信物数量超出可领取范围")
                check(reward.coins >= 0 && (reward.coins > 0 || reward.items.isNotEmpty()),
                    "$field.coins", "铜钱不能为负且首胜须有钱物")
                validateLoot("$field.items", reward.items, items.keys)
                reward.items.keys.forEach { id ->
                    check(items[id]?.kind != ItemKind.QUEST && battle?.lootGroups.orEmpty().none { id in it.items } &&
                        battle?.requiredLoot.orEmpty().none { id in it.items },
                        "$field.items.$id", "首胜携带物不能是任务物品或与本场掉落重复")
                }
            }
            check(npc.morality in -100..100, "$path.morality", "善恶值须在 -100 至 100 之间")
            check(npc.initialAffinity in -100..100, "$path.initialAffinity", "初始好感度须在 -100 至 100 之间")
            check(npc.luck in 1..100, "$path.luck", "幸运须在 1 至 100 之间")
            check(npc.services.distinct().size == npc.services.size, "$path.services", "业务入口不能重复")
            npc.localTopic?.let { topic ->
                check(topic.label.isNotBlank() && topic.text.isNotBlank(), "$path.localTopic", "须配置人物专属事项的按钮和说明")
            }
            for (band in AffinityBand.entries) {
                val topics = npc.dialogue[band].orEmpty()
                val group = "$path.dialogue.$band"
                check(topics.size == 4, group, "每档好感须配置四个话题")
                topics.forEachIndexed { topicIndex, topic ->
                    val field = "$group[$topicIndex]"
                    check(topic.title.isNotBlank(), "$field.title", "话题名称不能为空")
                    check(topic.text.isNotBlank(), "$field.text", "对白不能为空")
                    validateAgeVariants(topic.ageVariants, "$field.ageVariants")
                    val maxTier = content.appearance.descriptions.size
                    val min = topic.minAppearanceTier
                    val max = topic.maxAppearanceTier
                    check(min == null || min in 1..maxTier, "$field.minAppearanceTier", "相貌档位超出范围")
                    check(max == null || max in (min ?: 1)..maxTier, "$field.maxAppearanceTier", "相貌档位超出范围")
                    check(topic.service == null || topic.service in npc.services, "$field.service", "须引用该人物的业务入口")
                }
            }
        }
        content.martialArts.forEachIndexed { index, art ->
            check(art.maxLevel > 0, "$.martialArts[$index].maxLevel", "最高等级须为正整数")
            check(art.openingAttackLines.isEmpty() ||
                (art.openingAttackLines.size == 3 && art.openingAttackLines.all { it.isNotBlank() }),
                "$.martialArts[$index].openingAttackLines", "普攻文案须为空或包含三条非空动作")
            art.openingLevels.forEachIndexed { levelIndex, level ->
                val path = "$.martialArts[$index].openingLevels[$levelIndex]"
                check(level.potentialCost > 0, "$path.potentialCost", "请教费用须为正整数")
                check(level.powerBonus >= 0, "$path.powerBonus", "威力加成须为非负整数")
                check(level.hitBonus in -100..100, "$path.hitBonus", "命中修正须在 -100 至 100 个百分点之间")
                check(level.criticalBonusBasisPoints in -10000..10000, "$path.criticalBonusBasisPoints", "暴击修正超出范围")
                check(level.parryBonus in -100..100 && level.evasionBonus in -100..100,
                    path, "招架和闪避修正超出范围")
            }
        }
        content.openingTraining?.let { validateOpeningTraining(it, martialArts) }
        val staff = content.openingTraining?.staff
        staff?.let {
            val path = "$.openingTraining.staff"
            val quest = content.quests.firstOrNull { quest -> quest.id == it.questId }
            check(quest != null && quest.objectives.isNotEmpty() && !quest.repeats,
                "$path.questId", "须引用有目标的一次性接引任务")
        }
        content.items.forEachIndexed { index, item ->
            val path = "$.items[$index]"
            item.faceValue?.let {
                check(it >= 2 && item.kind != ItemKind.QUEST, "$path.faceValue", "可交易物品面值须保证七折回收后至少有一枚铜钱")
            }
            item.description?.let { check(it.isNotBlank(), "$path.description", "物品说明不能为空") }
            item.foodGain?.let {
                check(it > 0 && item.id != content.supplies.foodItemId && item.kind in setOf(ItemKind.GENERAL, ItemKind.MATERIAL) &&
                    item.healthRecovery == null && item.woundRecovery == null && item.equipment == null,
                    "$path.foodGain", "食物补充量须为正数，不能兼作药物或装备，口粮由补给配置提供")
            }
            item.waterGain?.let {
                check(it > 0 && item.foodGain != null, "$path.waterGain", "兼补饮水的食品须配置食物补充量和正数饮水补充量")
            }
            item.healthRecovery?.let {
                check(it > 0 && item.equipment == null && item.id != content.supplies.foodItemId,
                    "$path.healthRecovery", "疗伤物品须有正数恢复量，且不能兼作装备或口粮")
            }
            item.woundRecovery?.let {
                check(it > 0 && item.healthRecovery == null && item.equipment == null && item.id != content.supplies.foodItemId,
                    "$path.woundRecovery", "伤势修复量须为正数，且不能兼作其他消耗或装备")
            }
            item.equipment?.let { equipment ->
                val field = "$path.equipment"
                val weapon = equipment.slot == EquipmentSlot.WEAPON
                check(weapon == (equipment.weaponType != null), "$field.weaponType", "武器位须配置武器类型")
                check(item.id != content.supplies.foodItemId && item.kind == ItemKind.GENERAL, field,
                    "装备须为普通物品，且不能作为口粮")
                val stats = equipment.stats
                check(stats.power in 0..10000 && stats.protection in 0..10000 &&
                    listOf(stats.hit, stats.parry, stats.evasion).all { it in -100..100 },
                    "$field.stats", "装备属性超出范围")
                check(if (weapon) stats.protection == 0 && stats.evasion == 0
                    else stats.power == 0 && stats.hit == 0 && stats.parry == 0,
                    "$field.stats", "武器与护具须使用各自的属性")
                check(equipment.requiredAttributes.values.all { it in 1..content.creation.maxAttribute },
                    "$field.requiredAttributes", "四维门槛须在可分配范围内")
                equipment.requiredArt?.let {
                    reference("$field.requiredArt.martialArtId", it.martialArtId, martialArts.keys)
                    val art = martialArts[it.martialArtId]
                    check(it.level > 0 && (art == null || it.level <= art.maxLevel),
                        "$field.requiredArt.level", "武学门槛须在武学等级范围内")
                }
            }
        }
        validateCombat(content, martialArts, npcs, items.keys)
        validateShops(content, npcs, items)
        validateExplorationActivities(content, locations, npcs, items)
        validatePursuit(content, pursuitEncounters, npcs, martialArts, items)
        content.study?.let { validateStudy(it, npcs, locations, martialArts, items, content.combatMoves, quests) }
        content.publicTrial?.let { trial ->
            reference("$.publicTrial.enrollmentNpcId", trial.enrollmentNpcId, npcs.keys)
            reference("$.publicTrial.basicArtId", trial.basicArtId, martialArts.keys)
            check(content.study?.basicTeacher?.let { it.npcId == trial.enrollmentNpcId && trial.basicArtId in it.artIds &&
                trial.minimumLevel in 1..it.lessonLimit } == true, "$.publicTrial.enrollmentNpcId", "登记须由教授对应基本功的公共教师办理")
            val battle = encounters[trial.encounterId]
            check(battle != null && !battle.requiresIntroduction && battle.requiresQuestId == null &&
                battle.defeatDisposition == null && battle.requiredLoot.isEmpty() &&
                NpcService.TRIAL in npcs[battle.npcId]?.services.orEmpty(),
                "$.publicTrial.encounterId", "公开试武须在北台提供独立交战")
        }
        content.restitution?.let { rule ->
            reference("$.restitution.npcId", rule.npcId, npcs.keys)
            npcs[rule.npcId]?.let { check(NpcService.RESTITUTION in it.services, "$.restitution.npcId", "受理人须提供补偿入口") }
            reference("$.restitution.cost.itemId", rule.cost.itemId, items.keys)
            check(rule.cost.quantity > 0 && items[rule.cost.itemId]?.kind != ItemKind.QUEST,
                "$.restitution.cost", "补偿须为正数且不能扣除关键物品")
        }
        content.herbDispute?.let { rule ->
            reference("$.herbDispute.physicianId", rule.physicianId, npcs.keys)
            reference("$.herbDispute.carrierId", rule.carrierId, npcs.keys)
            reference("$.herbDispute.constableId", rule.constableId, npcs.keys)
            check(setOf(rule.physicianId, rule.carrierId, rule.constableId).size == 3,
                "$.herbDispute", "郎中、货运经手人和捕快须为不同人物")
            listOf(rule.physicianId, rule.constableId).forEach { id ->
                npcs[id]?.let { check(NpcService.HERB_DISPUTE in it.services, "$.herbDispute", "办理人须提供药材纠纷入口") }
            }
            check(encounters[rule.encounterId]?.let { it.npcId == rule.carrierId && it.defeatDisposition != null } == true,
                "$.herbDispute.encounterId", "须配置指定人物的获胜处置场次")
            validateReward("$.herbDispute.reward", rule.reward, items.keys, martialArts)
            check(rule.reward.martialArts.isEmpty(), "$.herbDispute.reward.martialArts", "药材纠纷不授予武学")
        }
        content.sealTrials?.let { rule ->
            reference("$.sealTrials.hostNpcId", rule.hostNpcId, npcs.keys)
            npcs[rule.hostNpcId]?.let { check(NpcService.SEAL_TRIALS in it.services, "$.sealTrials.hostNpcId", "试艺对手须有试艺入口") }
            reference("$.sealTrials.sealLocationId", rule.sealLocationId, locations.keys)
            check(rule.trials.size == 6 && rule.trials.map { it.tokenKey }.toSet() == content.sectTokenItems.keys,
                "$.sealTrials.trials", "每枚登记信物须对应一场试艺，共六场")
            val usedClues = mutableSetOf(rule.sealLocationId)
            val usedEncounters = mutableSetOf<String>()
            rule.trials.forEachIndexed { index, entry ->
                val path = "$.sealTrials.trials[$index]"
                reference("$path.clueLocationId", entry.clueLocationId, locations.keys)
                check(usedClues.add(entry.clueLocationId), "$path.clueLocationId", "每场须配置独立线索地点")
                check(usedEncounters.add(entry.encounterId) && encounters[entry.encounterId]?.npcId == rule.hostNpcId,
                    "$path.encounterId", "每场须配置试艺对手的独立正式交战")
                check(entry.name.isNotBlank() && entry.minimumTokens in 0..4, path, "须填写场次名称及 0 至 4 枚门槛")
                check(encounters[entry.encounterId]?.lootGroups.orEmpty().none { group ->
                    group.items.keys.any { it in content.sectTokenItems.values }
                }, "$path.encounterId", "信物随首次试艺胜利登记到待领结果")
            }
        }
        content.finale?.let { rule ->
            val choice = locations[rule.choiceLocationId]
            val arena = locations[rule.arenaLocationId]
            val gateScene = scenes.values.firstOrNull { scene -> scene.exits.any { it.id == rule.gateExitId } }
            val gate = gateScene?.exits?.firstOrNull { it.id == rule.gateExitId }
            val seal = content.sealTrials
            check(seal != null && locations[seal.sealLocationId]?.sceneId == gateScene?.id,
                "$.finale.gateExitId", "终局入口须和验印处同场景")
            check(choice != null && choice.sceneId == gateScene?.id && choice.id != seal?.sealLocationId,
                "$.finale.choiceLocationId", "门前选择须位于同场景的独立地点")
            check(gate?.destinationExitId != null && !gate.onEntry && arena != null && arena.sceneId != gateScene.id &&
                scenes[arena.sceneId]?.exits?.any { it.id == gate.destinationExitId } == true &&
                arena.objectTile != null && scenes[arena.sceneId]?.isWalkable(arena.objectTile) == false,
                "$.finale.arenaLocationId", "须通过门口进入独立场景，并为终局对手配置对象格")
            val battle = content.formalBattles.firstOrNull { it.id == rule.encounterId }
            check(battle != null && battle.requiresQuestId == null && !battle.requiresIntroduction &&
                battle.defeatDisposition == null && battle.lootGroups.all { it.items.isEmpty() } && battle.requiredLoot.isEmpty() &&
                seal?.trials.orEmpty().none { it.encounterId == rule.encounterId } &&
                rule.encounterId != content.publicTrial?.encounterId && rule.encounterId != content.herbDispute?.encounterId &&
                npcs.values.none { it.challengeEncounterId == rule.encounterId } &&
                content.formalBattles.none { it.npcId == battle.npcId && it.defeatDisposition != null },
                "$.finale.encounterId", "终局须使用独立的普通胜负交战配置")
        }
        val combatExamIds = content.study?.let { study ->
            (study.basicTeacher.examQuestIds + study.sects.flatMap(SectStudyDefinition::examQuestIds)).toSet()
        }.orEmpty()
        content.quests.forEachIndexed { index, quest ->
            val path = "$.quests[$index]"
            reference("$path.giverNpcId", quest.giverNpcId, npcs.keys)
            reference("$path.turnInNpcId", quest.turnInNpcId, npcs.keys)
            quest.turnInAffinity?.let { effect ->
                check(!quest.repeats && !quest.settleOnObjective, "$path.turnInAffinity", "好感只随一次性委托的正式交付发放")
                check(effect.increase in 1..100, "$path.turnInAffinity.increase", "好感增量须为 1 至 100")
                check(effect.reply.isNotBlank(), "$path.turnInAffinity.reply", "须配置成功交付后的回应")
            }
            if (quest.requiresIntroduction) {
                check(staff != null, "$path.requiresIntroduction", "须配置师门接引")
            }
            if (quest.sectDrill) {
                val services = npcs[quest.giverNpcId]?.services.orEmpty()
                check(staff != null && quest.giverNpcId == quest.turnInNpcId &&
                    NpcService.TRAINING in services && NpcService.SECT in services,
                    "$path.giverNpcId", "演练须在师父的师门安排接取和复命")
                check(quest.repeatable && quest.repeatBelowExperience == null && !quest.assignOnDialogue &&
                    !quest.requiresIntroduction && !quest.itemCommission && !quest.settleOnObjective &&
                    quest.turnInItems.isEmpty() && quest.reward.items.isEmpty(),
                    "$path.sectDrill", "演练学齐入门武学后可重复接取，胜利确认后复命，无需交物")
                val target = quest.objectives.singleOrNull()
                val sparring = content.openingSparring
                check(target != null && sparring != null && target.encounterId == sparring.id &&
                    target.npcId == sparring.npcId && !sparring.requiresIntroduction && sparring.requiresQuestId == null,
                    "$path.objectives", "演练须指定入门时可参加的陪练切磋")
            }
            if (quest.itemCommission) {
                val target = quest.objectives.singleOrNull()
                check(quest.giverNpcId == quest.turnInNpcId &&
                    NpcService.COMMISSION in npcs[quest.giverNpcId]?.services.orEmpty(),
                    "$path.giverNpcId", "须由同一人物在委托入口接取和交付")
                check(target != null && target.npcId == quest.turnInNpcId && target.encounterId == null,
                    "$path.objectives", "交物目标须是委托人本人")
                check(!quest.assignOnDialogue && !quest.settleOnObjective && quest.turnInItems.isNotEmpty(),
                    "$path.itemCommission", "须明确接取并确认交物")
            }
            if (quest.dialogueItemDelivery) {
                val target = quest.objectives.singleOrNull()
                check(quest.requiresIntroduction && !quest.repeats && quest.giverNpcId == quest.turnInNpcId &&
                    NpcService.FIND in npcs[quest.giverNpcId]?.services.orEmpty() &&
                    target != null && target.npcId == quest.turnInNpcId && target.encounterId == null,
                    "$path.objectives", "一次性对话寻物须在接引后由同一人物接取和确认交物")
            }
            quest.deliverySceneId?.let { destination ->
                val giver = npcs[quest.giverNpcId]
                val recipient = npcs[quest.turnInNpcId]
                val target = quest.objectives.singleOrNull()
                val load = quest.turnInItems.singleOrNull()
                reference("$path.deliverySceneId", destination, scenes.keys)
                check(giver != null && recipient != null && giver.id != recipient.id &&
                    NpcService.DELIVERY in giver.services && NpcService.DELIVERY in recipient.services &&
                    locations[recipient.locationId]?.sceneId == destination &&
                    locations[giver.locationId]?.sceneId != destination,
                    "$path.deliverySceneId", "搬运须由两处场景的不同管事办理")
                check(target != null && target.npcId == quest.turnInNpcId && target.encounterId == null &&
                    load != null && load.quantity == 1 && items[load.itemId]?.kind == ItemKind.QUEST &&
                    quest.requiresIntroduction && quest.repeatable && quest.repeatBelowExperience == null &&
                    !quest.assignOnDialogue && !quest.settleOnObjective && !quest.itemCommission && !quest.sectDrill,
                    "$path.deliverySceneId", "搬运须明确领一份关键物品，到场后确认交付")
            }
            check(quest.turnInItems.map { it.itemId }.distinct().size == quest.turnInItems.size,
                "$path.turnInItems", "交付物品不能重复")
            quest.turnInItems.forEachIndexed { itemIndex, amount ->
                val field = "$path.turnInItems[$itemIndex]"
                reference("$field.itemId", amount.itemId, items.keys)
                check(amount.quantity > 0, "$field.quantity", "交付数量须为正整数")
            }
            val issuesBeforeReward = issues.size
            validateReward("$path.reward", quest.reward, items.keys, martialArts)
            if (quest.id == staff?.questId && issues.size == issuesBeforeReward) {
                val grants = quest.reward.martialArts.associate { it.martialArtId to it.level }
                check(grants.keys == setOf(staff.basicArtId, staff.appliedArtId) && grants.values.all { it == 1 },
                    "$path.reward.martialArts", "接引须授予两项开局棍法各一级")
            } else if (quest.id != staff?.questId && quest.objectives.isNotEmpty()) {
                check(quest.reward.martialArts.isEmpty(), "$path.reward.martialArts", "开局授艺由接引任务结算")
            }
            quest.repeatBelowExperience?.let {
                check(it > 0 && quest.objectives.isNotEmpty(), "$path.repeatBelowExperience", "重复差事须有目标及正数经验门槛")
            }
            if (quest.repeatable) {
                check(quest.objectives.isNotEmpty(), "$path.objectives", "重复差事须有目标")
            }
            if (quest.assignOnDialogue || quest.settleOnObjective) {
                check(quest.objectives.isNotEmpty(), "$path.objectives", "对话派发或当场结算的委托须有目标")
            }
            val objectiveIds = mutableSetOf<String>()
            quest.objectives.forEachIndexed { objectiveIndex, objective ->
                val field = "$path.objectives[$objectiveIndex]"
                check(ID_PATTERN.matches(objective.id) && objectiveIds.add(objective.id), "$field.id", "目标 ID 无效或重复")
                check(objective.name.isNotBlank(), "$field.name", "目标名称不能为空")
                check(objective.actionLabel.isNotBlank(), "$field.actionLabel", "动作名称不能为空")
                check(objective.completionText.isNotBlank(), "$field.completionText", "完成提示不能为空")
                if (quest.assignOnDialogue) {
                    check(!objective.assignmentText.isNullOrBlank(), "$field.assignmentText", "对话派发须有交代差事的对白")
                }
                check((objective.locationId == null) != (objective.npcId == null), field, "须指定一个地点或 NPC")
                objective.locationId?.let { reference("$field.locationId", it, locations.keys) }
                objective.commissionTarget?.let { target ->
                    check(quest.assignOnDialogue && quest.settleOnObjective && objective.housework == null &&
                        quest.reward.coins == 0 && quest.reward.potential == 0 && quest.reward.experience == 0 &&
                        target.rank in 1..target.size && target.size <= 255 && target.experience > 0,
                        "$field.commissionTarget", "浮动委托须为当场结算，有有效目标名次和经验，不能叠加固定钱、经验或潜能")
                }
                objective.housework?.let { work ->
                    val site = locations[objective.locationId]
                    val tile = site?.objectTile
                    check(quest.assignOnDialogue && quest.settleOnObjective && site != null && tile != null &&
                        site.tile.isAdjacentTo(tile), field, "家务须对话派发、当场结算，并与实物相邻")
                    check(work.healthCost > 0 && work.steps.size == 5 && work.steps.none { it.isBlank() },
                        "$field.housework", "须有正数气血消耗、四段劳动和一段收工提示")
                    if (site != null && tile != null) {
                        val pos = WorldPosition(site.sceneId, tile)
                        check(workTiles.add(pos) && pos !in npcTiles && pos !in locationTiles &&
                            scenes[site.sceneId]?.exits.orEmpty().none { it.tile == tile || it.returnTile == tile },
                            field, "家务实物不能与人物、交互格、门口或其他家务重叠")
                    }
                }
                objective.npcId?.let { reference("$field.npcId", it, npcs.keys) }
                if (!quest.sectDrill) objective.encounterId?.let { encounterId ->
                    val encounter = content.formalBattles.firstOrNull { it.id == encounterId }
                    check(encounter != null && encounter.npcId == objective.npcId,
                        "$field.encounterId", "须引用目标 NPC 的正式交战")
                    if (quest.id in combatExamIds) {
                        check(encounter?.requiresQuestId == quest.id && encounter.defeatDisposition == null,
                            "$field.encounterId", "授艺考核须绑定该委托并以普通胜负结算")
                    } else {
                        check(!quest.settleOnObjective && quest.turnInItems.isNotEmpty(),
                            "$field.encounterId", "试武胜利须确认领取后交付物品")
                    }
                }
            }
        }
        validateAppearance(content.appearance)
        validateCreation(content.creation)
        validateTime(content.time)
        val supplies = content.supplies
        reference("$.supplies.sellerNpcId", supplies.sellerNpcId, npcs.keys)
        reference("$.supplies.foodItemId", supplies.foodItemId, items.keys)
        reference("$.supplies.wellLocationId", supplies.wellLocationId, locations.keys)
        locations[supplies.wellLocationId]?.let {
            check(it.kind == LandmarkKind.WELL, "$.supplies.wellLocationId", "饮水地点须为水井")
        }
        items[supplies.foodItemId]?.let {
            check(it.faceValue != null, "$.supplies.foodItemId", "口粮须有面值")
        }
        check(supplies.initialFood in 1..content.creation.baseAttributes.foodCapacity, "$.supplies.initialFood", "初始食物须在最低先天膂力的容量内")
        check(supplies.initialWater in 1..content.creation.baseAttributes.waterCapacity, "$.supplies.initialWater", "初始饮水须在最低先天膂力的容量内")
        check(supplies.foodGain > 0, "$.supplies.foodGain", "食物补充量须为正整数")
        check(supplies.waterGain > 0, "$.supplies.waterGain", "饮水补充量须为正整数")
        return issues.toList()
    }

    private fun validateFormalSects(
        study: StudyDefinition,
        npcs: Map<String, NpcDefinition>,
        arts: Map<String, MartialArtDefinition>,
        quests: Map<String, QuestDefinition>,
        examIds: MutableSet<String>,
    ) {
        val ids = mutableSetOf<String>()
        val instructors = mutableSetOf<String>()
        for ((index, sect) in study.sects.withIndex()) {
            val path = "$.study.sects[$index]"
            check(ID_PATTERN.matches(sect.id) && ids.add(sect.id), "$path.id", "正式门派 ID 须有效且唯一")
            check(sect.name.isNotBlank(), "$path.name", "正式门派须有名称")
            check(instructors.add(sect.instructorNpcId) && npcs[sect.instructorNpcId]?.services?.contains(NpcService.TRAINING) == true,
                "$path.instructorNpcId", "本门师承须绑定提供拜师与请教的独立人物")
            check(sect.examQuestIds.size <= 2, "$path.examQuestIds", "最多配置进阶和核心两次考核")
            for ((examIndex, id) in sect.examQuestIds.withIndex()) {
                val quest = quests[id]
                check(examIds.add(id) && quest != null && quest.giverNpcId == sect.instructorNpcId &&
                    quest.turnInNpcId == sect.instructorNpcId && !quest.repeats && !quest.requiresIntroduction &&
                    !quest.assignOnDialogue && !quest.settleOnObjective, "$path.examQuestIds[$examIndex]", "本门考核须由对应师父办理和结算一次")
            }
            check(sect.courses.any { it.earliestTier == SectStudyTier.ENTRY }, "$path.courses", "本门须有入门课程")
            val courseIds = mutableSetOf<String>()
            for ((courseIndex, course) in sect.courses.withIndex()) {
                val field = "$path.courses[$courseIndex]"
                val art = arts[course.artId]
                check(courseIds.add(course.artId) && art != null && (art.sectId == null || art.sectId == sect.id) &&
                    art.maxLevel in 1..300 && art.id != study.literacyArtId, "$field.artId", "本门课程须引用本门或公共武学并具有有效上限")
                check(course.initialInsight in 0..60, "$field.initialInsight", "初学永久悟性须在 0 至 60 范围")
                course.initialRequirements.forEach { (id, minimum) ->
                    check(id != course.artId && minimum in 1..(arts[id]?.maxLevel ?: 0), "$field.initialRequirements.$id", "初学前置须引用另一门武学及其有效已学等级")
                }
            }
        }
    }

    private fun validateStudy(
        study: StudyDefinition,
        npcs: Map<String, NpcDefinition>,
        locations: Map<String, LocationDefinition>,
        arts: Map<String, MartialArtDefinition>,
        items: Map<String, ItemDefinition>,
        moves: List<CombatMoveDefinition>,
        quests: Map<String, QuestDefinition>,
    ) {
        check(study.literacyTeacher.artIds == listOf(study.literacyArtId), "$.study.literacyTeacher.artIds", "读书老师仅教授读书识字")
        check(study.basicInnerArtId in study.basicTeacher.artIds && study.literacyArtId !in study.basicTeacher.artIds,
            "$.study.basicTeacher.artIds", "公共基本功须包括基本内功，读书由读书老师教授")
        check(study.basicTeacher.npcId != study.literacyTeacher.npcId, "$.study.literacyTeacher.npcId", "两位公共教师须有独立入口")
        val examIds = mutableSetOf<String>()
        for ((name, teacher) in listOf("basicTeacher" to study.basicTeacher, "literacyTeacher" to study.literacyTeacher)) {
            val path = "$.study.$name"
            reference("$path.npcId", teacher.npcId, npcs.keys)
            npcs[teacher.npcId]?.let { check(NpcService.PUBLIC_STUDY in it.services, "$path.npcId", "教师须提供公共授艺入口") }
            check(teacher.artIds.isNotEmpty() && teacher.artIds.distinct().size == teacher.artIds.size,
                "$path.artIds", "必须配置至少一门武学且无重复")
            teacher.artIds.forEachIndexed { i, id ->
                reference("$path.artIds[$i]", id, arts.keys)
                arts[id]?.let { check(it.sectId == null && it.maxLevel in (teacher.lessonLimit + 100 * teacher.examQuestIds.size)..300,
                    "$path.artIds[$i]", "公共授艺条目须有有效上限且不绑定门派") }
            }
            check(teacher.lessonLimit in 1..300, "$path.lessonLimit", "授艺上限须在 1 至 300 级")
            check(teacher.examQuestIds.isEmpty() || teacher.lessonLimit == 100 && teacher.examQuestIds.size == 2,
                "$path.examQuestIds", "正式公共考核须分别开放 200 和 300 级")
            teacher.examQuestIds.forEachIndexed { index, id ->
                val quest = quests[id]
                val objective = quest?.objectives?.singleOrNull()
                check(examIds.add(id) && quest != null && quest.giverNpcId == teacher.npcId && quest.turnInNpcId == teacher.npcId &&
                    !quest.repeats && !quest.requiresIntroduction && !quest.assignOnDialogue && !quest.settleOnObjective &&
                    quest.turnInItems.isEmpty() && (if (teacher == study.literacyTeacher) objective?.locationId != null else objective?.encounterId != null),
                    "$path.examQuestIds[$index]", "公共考核须由该教师受理，配置对应的一次性校读或试艺")
            }
        }
        validateFormalSects(study, npcs, arts, quests, examIds)
        val bookIds = mutableSetOf<String>()
        val sites = mutableSetOf<String>()
        val taughtMoves = mutableSetOf<String>()
        val publicArts = (study.basicTeacher.artIds + study.literacyTeacher.artIds).toSet()
        study.books.forEachIndexed { i, book ->
            val path = "$.study.books[$i]"
            reference("$path.locationId", book.locationId, locations.keys)
            check(sites.add(book.locationId), "$path.locationId", "每处藏书有独立交互地点")
            check(bookIds.add(book.itemId) && items[book.itemId]?.kind == ItemKind.QUEST, "$path.itemId", "秘笈须为独立关键物品")
            book.neededEquipmentId?.let { id ->
                check(items[id]?.equipment != null, "$path.neededEquipmentId", "取书门槛须引用装备")
            }
            check(book.literacyLevel in 1..(arts[study.literacyArtId]?.maxLevel ?: 300), "$path.literacyLevel", "识字门槛超出范围")
            check(book.artIds.isNotEmpty() && book.artIds.distinct().size == book.artIds.size, "$path.artIds", "书中须配置独立教学条目")
            book.artIds.forEachIndexed { index, id ->
                reference("$path.artIds[$index]", id, publicArts + book.independentArts)
                reference("$path.artIds[$index]", id, arts.keys)
                arts[id]?.let { check(book.lessonLimit in 1..it.maxLevel, "$path.lessonLimit", "秘笈授艺上限超出武学上限") }
            }
            check(book.independentArts.all { id -> id in book.artIds && id !in publicArts && arts[id]?.combatSlot in
                setOf(CombatArtSlot.UNARMED, CombatArtSlot.WEAPON, CombatArtSlot.INNER) && arts[id]?.sectId == null },
                "$path.independentArts", "秘笈的受限功法须有独立条目且初学范围不得套用公共基本功")
            book.move?.let { lesson ->
                val movement = moves.firstOrNull { it.id == lesson.moveId }
                check(taughtMoves.add(lesson.moveId) && movement?.bookMoveStyle != null,
                    "$path.move.moveId", "秘笈须引用仅由本书传授的公共招式")
                check(lesson.potential in 1..9, "$path.move.potential", "参悟招式需配置有效潜能消耗")
            }
        }
    }

    private fun validatePursuit(
        content: GameContent,
        encounters: List<OpeningSparringDefinition>,
        npcs: Map<String, NpcDefinition>,
        arts: Map<String, MartialArtDefinition>,
        items: Map<String, ItemDefinition>,
    ) {
        val pursuit = content.pursuit ?: return
        val issuer = npcs[pursuit.issuerNpcId]
        reference("$.pursuit.issuerNpcId", pursuit.issuerNpcId, npcs.keys)
        check(issuer == null || NpcService.PURSUIT in issuer.services, "$.pursuit.issuerNpcId", "发布人须提供追缉入口")
        check(pursuit.candidateNpcIds.isNotEmpty() && pursuit.candidateNpcIds.size == pursuit.candidateNpcIds.toSet().size,
            "$.pursuit.candidateNpcIds", "须配置至少一位且候选不能重复")
        pursuit.candidateNpcIds.forEachIndexed { i, id ->
            reference("$.pursuit.candidateNpcIds[$i]", id, npcs.keys)
            check(id != pursuit.issuerNpcId, "$.pursuit.candidateNpcIds[$i]", "发布人不能同时为追缉对象")
        }
        val legacyPursuitLocations = pursuit.candidateNpcIds.mapNotNull { npcs[it]?.locationId }.toSet()
        val areaIds = mutableSetOf<String>()
        check(pursuit.spawnAreas.isNotEmpty(), "$.pursuit.spawnAreas", "须配置追缉搜寻区域")
        pursuit.spawnAreas.forEachIndexed { i, area ->
            val path = "$.pursuit.spawnAreas[$i]"
            check(areaIds.add(area.locationId), "$path.locationId", "搜寻区域不能重复")
            check(area.spots(content, legacyPursuitLocations).map { it.occupied }.distinct().size >= 2,
                path, "搜寻区域须有至少两个可达且不挡路的候选占位格")
        }
        check(pursuit.tiers.size == 10, "$.pursuit.tiers", "追缉须配置十档")
        pursuit.tiers.forEachIndexed { index, tier ->
            val path = "$.pursuit.tiers[$index]"
            reference("$path.attackArtId", tier.attackArtId, arts.keys)
            reference("$path.lootTable", tier.lootTable, pursuit.lootTables.keys)
            tier.moveId?.let { reference("$path.moveId", it, content.combatMoves.mapTo(mutableSetOf()) { move -> move.id }) }
            val slots = mutableSetOf<com.baijin.game.core.EquipmentSlot>()
            tier.equipmentIds.forEachIndexed { i, id ->
                val equipment = items[id]?.equipment
                check(equipment != null && slots.add(equipment.slot), "$path.equipmentIds[$i]", "须引用可装备的物品且部位不得重复")
            }
        }
        val ids = (content.formalBattles.map { it.id } + listOfNotNull(content.openingSparring?.id)).toMutableSet()
        encounters.forEach { encounter ->
            val path = "$.pursuit.encounters.${encounter.id}"
            check(ids.add(encounter.id), path, "追缉场次 ID 重复")
            validateEncounter(path, encounter, npcs, items.keys, emptyMap(), arts, formal = true)
        }
    }

    private fun validateExplorationActivities(
        content: GameContent,
        locations: Map<String, LocationDefinition>,
        npcs: Map<String, NpcDefinition>,
        items: Map<String, ItemDefinition>,
    ) {
        val questIds = content.quests.mapTo(mutableSetOf()) { it.id }
        val gatheringIds = mutableSetOf<String>()
        content.gatheringSites.forEachIndexed { index, site ->
            val path = "$.gatheringSites[$index]"
            reference("$path.locationId", site.locationId, locations.keys)
            check(gatheringIds.add(site.locationId), "$path.locationId", "同一地点只能配置一个采集点")
            locations[site.locationId]?.let {
                check(it.kind == LandmarkKind.FISHING || it.kind == LandmarkKind.HERB_RACK,
                    "$path.locationId", "采集须配置在钓鱼或晒药地点")
            }
            reference("$path.reward.itemId", site.reward.itemId, items.keys)
            check(site.reward.quantity > 0, "$path.reward.quantity", "采集产物数量须为正整数")
            check(site.duration > 0, "$path.duration", "采集时间须为正整数")
            check(site.healthCost >= 0, "$path.healthCost", "采集气血消耗不能为负")
            check(site.chancePercent in 1..100, "$path.chancePercent", "取得概率须在 1 至 100 之间")
            check(site.cooldown >= 0, "$path.cooldown", "等待时间须为非负整数")
            check(site.tools.toSet().size == site.tools.size, "$path.tools", "采集工具不能重复")
            site.tools.forEachIndexed { i, id -> reference("$path.tools[$i]", id, items.keys) }
        }
        val exchangeNpcs = mutableSetOf<String>()
        content.exchanges.forEachIndexed { index, exchange ->
            val path = "$.exchanges[$index]"
            reference("$path.npcId", exchange.npcId, npcs.keys)
            check(exchangeNpcs.add(exchange.npcId), "$path.npcId", "同一人物只能配置一条换物规则")
            npcs[exchange.npcId]?.let { check(NpcService.EXCHANGE in it.services, "$path.npcId", "人物须提供换物入口") }
            exchange.requiredCompletedQuestId?.let { reference("$path.requiredCompletedQuestId", it, questIds) }
            reference("$path.reward.itemId", exchange.reward.itemId, items.keys)
            check(exchange.reward.quantity > 0, "$path.reward.quantity", "换得数量须为正整数")
            check(exchange.costs.isNotEmpty(), "$path.costs", "换物须配置所需物品")
            val used = mutableSetOf(exchange.reward.itemId)
            exchange.costs.forEachIndexed { i, cost ->
                val costPath = "$path.costs[$i]"
                reference("$costPath.itemId", cost.itemId, items.keys)
                check(used.add(cost.itemId), "$costPath.itemId", "所需物品不能重复或等同换得物品")
                check(cost.quantity > 0, "$costPath.quantity", "所需数量须为正整数")
                check(items[cost.itemId]?.kind != ItemKind.QUEST, "$costPath.itemId", "换物不能扣除关键物品")
            }
        }
    }

    private fun validateShops(
        content: GameContent,
        npcs: Map<String, NpcDefinition>,
        items: Map<String, ItemDefinition>,
    ) {
        val tokenIds = mutableSetOf<String>()
        content.sectTokenItems.forEach { (sectId, itemId) ->
            val path = "$.sectTokenItems.$sectId"
            check(ID_PATTERN.matches(sectId), path, "信物门派 ID 无效")
            reference(path, itemId, items.keys)
            check(tokenIds.add(itemId), path, "不同门派须配置不同信物")
            items[itemId]?.let { check(it.kind == ItemKind.QUEST, path, "信物须为关键物品") }
        }
        val sellers = mutableSetOf<String>()
        content.shops.forEachIndexed { index, shop ->
            val path = "$.shops[$index]"
            reference("$path.npcId", shop.npcId, npcs.keys)
            check(sellers.add(shop.npcId), "$path.npcId", "同一人物只能配置一份货单")
            npcs[shop.npcId]?.let {
                check(NpcService.SHOP in it.services ||
                    (it.id == content.supplies.sellerNpcId && NpcService.FOOD in it.services),
                    "$path.npcId", "商贩须提供对应交易入口")
            }
            check(shop.stock.isNotEmpty(), "$path.stock", "货单须配置商品或回收项")
            val listed = mutableSetOf<String>()
            shop.stock.forEachIndexed { stockIndex, entry ->
                val row = "$path.stock[$stockIndex]"
                reference("$row.itemId", entry.itemId, items.keys)
                check(listed.add(entry.itemId), "$row.itemId", "同一货单不能重复列出物品")
                items[entry.itemId]?.let {
                    check(it.kind != ItemKind.QUEST && it.faceValue != null, "$row.itemId", "货单只能列出有面值的普通物品")
                }
                check(entry.forSale || entry.buysBack, row, "货单须允许至少一个交易方向")
                check(!entry.forSale || entry.itemId != content.supplies.foodItemId,
                    "$row.forSale", "口粮由补给入口统一上架")
                if (entry.forSale && entry.unlock >= ShopUnlock.TWO_TOKENS) {
                    val needed = if (entry.unlock == ShopUnlock.TWO_TOKENS) 2 else 4
                    check(tokenIds.size >= needed, "$row.unlock", "对应阶段须配置足够的不同门派信物")
                }
            }
        }
        content.npcs.forEachIndexed { index, npc ->
            check(NpcService.SHOP !in npc.services || npc.id in sellers,
                "$.npcs[$index].services", "交易入口须配置货单")
        }
    }

    private fun validateOpeningTraining(
        training: OpeningTrainingDefinition,
        arts: Map<String, MartialArtDefinition>,
    ) {
        val path = "$.openingTraining"
        table("openingTraining.sects", training.sects)
        check(training.sects.isNotEmpty(), "$path.sects", "须配置至少一条开局门派路线")
        val used = mutableSetOf<String>()
        fun validateArt(field: String, id: String) {
            reference(field, id, arts.keys)
            arts[id]?.let { art ->
                check(art.openingLevels.size in 2..art.maxLevel, field, "入门武学须配置 1 和 2 级")
            }
            check(used.add(id), field, "同一武学只能用于一个开局课表位置")
        }
        validateArt("$path.basicUnarmedArtId", training.basicUnarmedArtId)
        training.sects.forEachIndexed { index, sect ->
            validateArt("$path.sects[$index].unarmedArtId", sect.unarmedArtId)
        }
        training.staff?.let { staff ->
            listOf("basicArtId" to staff.basicArtId, "appliedArtId" to staff.appliedArtId).forEach { (key, id) ->
                val field = "$path.staff.$key"
                reference(field, id, arts.keys)
                check(used.add(id), field, "同一武学只能用于一个开局课表位置")
            }
        }
    }

    private fun validateCombat(
        content: GameContent,
        arts: Map<String, MartialArtDefinition>,
        npcs: Map<String, NpcDefinition>,
        itemIds: Set<String>,
    ) {
        val quests = content.quests.associateBy(QuestDefinition::id)
        val gearCatalog = content.items.associateBy(ItemDefinition::id)
        val ids = mutableSetOf<String>()
        val deathEventIds = mutableSetOf<String>()
        content.openingSparring?.let {
            ids.add(it.id)
            validateEncounter("$.openingSparring", it, npcs, itemIds, quests, arts)
        }
        content.formalBattles.forEachIndexed { index, encounter ->
            val path = "$.formalBattles[$index]"
            check(ids.add(encounter.id), "$path.id", "场次 ID 重复")
            validateEncounter(path, encounter, npcs, itemIds, quests, arts, formal = true)
            val opponent = encounter.opponent
            if (opponent.equipmentIds.isNotEmpty()) {
                val gear = opponent.equipmentIds.mapNotNull { gearCatalog[it]?.equipment }
                val usable = gear.size == opponent.equipmentIds.size && gear.distinctBy { it.slot }.size == gear.size
                check(usable && opponent.challenge == null, "$path.opponent.equipmentIds", "须引用互不重复的装备部位")
                if (usable) {
                    val weapon = gear.firstOrNull { it.slot == EquipmentSlot.WEAPON }?.weaponType
                    check(weapon == opponent.weaponType, "$path.opponent.weaponType", "须与首装兵器相符")
                }
            }
            encounter.demonstration?.let {
                check(it.isNotBlank() && encounter.defeatDisposition == null && encounter.firstVictoryExperience == 0 &&
                    encounter.requiredLoot.isEmpty() && encounter.lootGroups.all { group -> group.items.isEmpty() },
                    "$path.demonstration", "练习展示须有正文且不得设战利品、经验或战败处置")
            }
            encounter.opponent.challenge?.let { profile ->
                val stats = encounter.opponent.challengeStats(content.items)
                val opponent = encounter.opponent
                val key = "$path.opponent.challenge"
                check(encounter.defeatDisposition != null && !encounter.requiresIntroduction && encounter.requiresQuestId == null &&
                    opponent.move == null && encounter.firstVictoryExperience == 0 && encounter.requiredLoot.isEmpty() &&
                    encounter.lootGroups.all { it.items.isEmpty() }, key, "初见挑战只结算处置，不要求委托或额外招式")
                check(stats != null, "$key.equipmentIds", "核对装备引用、部位和兵器类型")
                check(profile.insight > 0 && profile.constitution > 0 && profile.baseParryPercent in 0..50 &&
                    profile.inner in 30..300 && profile.unarmed in 1..300 && profile.lightness in 1..300 &&
                    profile.parry in 1..300 && profile.sword in 0..300, key, "核对四维、基本功和加力资格")
                if (stats != null) {
                    check(opponent.strength.toLong() + 4 + opponent.powerBonus == stats.power.toLong() &&
                        stats.hitBonus == opponent.hitBonus && stats.defense == opponent.defense && opponent.lightnessBonus == 0,
                        key, "开场攻防与档案不一致")
                }
            }
            encounter.defeatDisposition?.let { effect ->
                check(ID_PATTERN.matches(effect.deathEventId) && deathEventIds.add(effect.deathEventId),
                    "$path.defeatDisposition.deathEventId", "击杀事件须使用唯一 ID")
                check(effect.reputationLoss > 0, "$path.defeatDisposition.reputationLoss", "声望扣减须为正数")
            }
            if (encounter.requiresIntroduction) {
                check(content.openingTraining?.staff != null, "$path.requiresIntroduction", "须配置师门接引")
            }
        }
        content.basicWeaponArts.forEach { (type, id) -> reference("$.basicWeaponArts.$type", id, arts.keys) }
        content.basicLightnessArtId?.let { reference("$.basicLightnessArtId", it, arts.keys) }
        content.basicParryArtId?.let { reference("$.basicParryArtId", it, arts.keys) }
        table("combatMoves", content.combatMoves)
        content.combatMoves.forEachIndexed { index, move ->
            val path = "$.combatMoves[$index]"
            validateMove(path, move, arts)
            check(move.requirements.isNotEmpty(), "$path.requirements", "玩家招式须配置习得条件")
            if (move.sectMoveStyle == SectMoveStyle.THREE_RINGS) {
                val sword = content.basicWeaponArts[WeaponType.SWORD]
                val inner = content.study?.basicInnerArtId
                val expected = setOf(
                    CombatArtRequirement(sword.orEmpty(), 200, CombatArtSlot.BASIC),
                    CombatArtRequirement("taiji_sword", 200, CombatArtSlot.WEAPON),
                    CombatArtRequirement(inner.orEmpty(), 200, CombatArtSlot.BASIC),
                    CombatArtRequirement("taiji_divine_inner", 200, CombatArtSlot.INNER),
                )
                check(sword != null && inner != null && move.requirements.size == expected.size &&
                    move.requirements.toSet() == expected &&
                    arts["taiji_sword"]?.sectId == SectMoveStyle.THREE_RINGS.sectId &&
                    arts["taiji_divine_inner"]?.sectId == SectMoveStyle.THREE_RINGS.sectId,
                    "$path.requirements", "三环套月须核对本门两项运用及四项武学均已学 200 级")
                check(move.name == "三环套月" && move.weapon == WeaponType.SWORD && move.showOpening &&
                    move.innerPowerCost == 120 && move.effect == null && move.bookMoveStyle == null &&
                    move.power == 0 && move.hit == 0 && move.criticalBasisPoints == 0 && move.wound == 0,
                    "$path.sectMoveStyle", "三环套月须用剑、一次起手及固定费用，逐击沿正式共用攻防底座")
            }
            move.bookMoveStyle?.let { style ->
                val expected = when (style) {
                    BookMoveStyle.SEEK_OPENING -> listOfNotNull(content.basicLightnessArtId)
                    BookMoveStyle.RETURN_EDGE -> listOfNotNull(content.basicWeaponArts[WeaponType.SWORD], content.basicWeaponArts[WeaponType.SABER])
                }
                val expectedCount = if (style == BookMoveStyle.SEEK_OPENING) 1 else 2
                check(expected.size == expectedCount && move.requirements.map { it.artId }.sorted() == expected.sorted() &&
                    move.requirements.all { it.slot == CombatArtSlot.BASIC } && move.requirements.map { it.level }.distinct().size == 1,
                    "$path.requirements", "公共招式须读取对应基本功的已学等级")
                check(content.study?.books.orEmpty().any { it.move?.moveId == move.id } && move.weapon == null && !move.unarmed &&
                    move.effect == null && move.power == 0 && move.hit == 0 && move.criticalBasisPoints == 0 && move.wound == 0,
                    "$path.bookMoveStyle", "公共招式须有秘笈来源并按当次普攻计算")
            }
        }
    }

    private fun validateMove(path: String, move: CombatMoveDefinition, arts: Map<String, MartialArtDefinition>) {
        check(ID_PATTERN.matches(move.id) && move.name.isNotBlank(), path, "须填写有效招式 ID 与名称")
        check(move.innerPowerCost in 1..10000, "$path.innerPowerCost", "招式内力消耗超出范围")
        check(move.lines.size == 3 && move.lines.all { it.isNotBlank() }, "$path.lines", "招式须有三句动作")
        check(move.weapon == null || !move.unarmed, "$path.weapon", "只能指定一种武器条件")
        check(move.power in 0..10000 && move.hit in -100..100 && move.criticalBasisPoints in -10000..10000 &&
            move.variance in 0..10000 && move.wound in 0..10000, path, "招式数值超出范围")
        move.effect?.let {
            check(it.parry in 0..100 && it.evasion in 0..100 && it != CombatEffect() && move.wound == 0,
                "$path.effect", "防御招式须配置正的状态加成")
        }
        move.requirements.forEachIndexed { index, requirement ->
            val field = "$path.requirements[$index]"
            reference("$field.artId", requirement.artId, arts.keys)
            val art = arts[requirement.artId]
            check(requirement.level > 0 && (art == null || requirement.level <= art.maxLevel),
                "$field.level", "招式所需等级超出范围")
            if (art != null && requirement.slot != CombatArtSlot.PARRY) {
                check(art.combatSlot == requirement.slot &&
                    (requirement.slot != CombatArtSlot.WEAPON || art.weaponType == move.weapon),
                    "$field.slot", "须引用对应运用类别的武学")
            }
        }
    }

    private fun validateEncounter(
        path: String,
        sparring: OpeningSparringDefinition,
        npcs: Map<String, NpcDefinition>,
        itemIds: Set<String>,
        quests: Map<String, QuestDefinition>,
        arts: Map<String, MartialArtDefinition>,
        formal: Boolean = false,
    ) {
        val opponent = sparring.opponent
        check(ID_PATTERN.matches(sparring.id), "$path.id", "场次 ID 无效")
        check(sparring.firstVictoryExperience >= 0, "$path.firstVictoryExperience", "首胜经验须为非负整数")
        sparring.requiresQuestId?.let { reference("$path.requiresQuestId", it, quests.keys) }
        reference("$path.npcId", sparring.npcId, npcs.keys)
        npcs[sparring.npcId]?.takeUnless { formal }?.let {
            check(NpcService.SPAR in it.services, "$path.npcId", "对手须提供切磋入口")
        }
        check(sparring.damageVariance >= 0, "$path.damageVariance", "浮动幅度须为非负整数")
        check(opponent.strength > 0, "$path.opponent.strength", "膂力须为正整数")
        check(opponent.agility > 0, "$path.opponent.agility", "敏捷须为正整数")
        check(opponent.maxHealth > 0, "$path.opponent.maxHealth", "气血上限须为正整数")
        check(opponent.maxInnerPower > 0, "$path.opponent.maxInnerPower", "内力上限须为正整数")
        check(opponent.lightnessBonus in -100..100 && opponent.powerBonus in 0..10000,
            "$path.opponent", "对手轻功或威力修正超出范围")
        check(opponent.defense.formalLevels == null || opponent.lightnessBonus == 0, "$path.opponent.lightnessBonus",
            "配置正式有效轻功后，原样例轻功闪避加成不得重复计入")
        opponent.move?.let { move ->
            validateMove("$path.opponent.move", move, arts)
            check(move.bookMoveStyle == null, "$path.opponent.move.bookMoveStyle", "秘笈招式需读取玩家掌握记录")
            check(move.sectMoveStyle == null, "$path.opponent.move.sectMoveStyle", "三环套月尚未配置 NPC 出招")
            check(move.requirements.isEmpty() && (move.weapon == null || move.weapon == opponent.weaponType) &&
                (!move.unarmed || opponent.weaponType == null),
                "$path.opponent.move", "对手招式须与其武器适配，由场次直接授予")
        }
        validateSparringDefense("$path.playerDefense", sparring.playerDefense)
        validateSparringDefense("$path.opponent.defense", opponent.defense)
        check(sparring.lootGroups.sumOf { it.weight.toLong() } > 0, "$path.lootGroups", "总权重须为正整数")
        sparring.lootGroups.forEachIndexed { index, group ->
            val groupPath = "$path.lootGroups[$index]"
            check(group.weight >= 0, "$groupPath.weight", "权重须为非负整数")
            validateLoot("$groupPath.items", group.items, itemIds)
        }
        sparring.requiredLoot.forEachIndexed { index, drop ->
            val dropPath = "$path.requiredLoot[$index]"
            val objectives = quests[drop.questId]?.objectives.orEmpty()
            check(objectives.isNotEmpty(), "$dropPath.questId", "须引用有进度的任务")
            check(drop.objectiveId == null || objectives.any { it.id == drop.objectiveId },
                "$dropPath.objectiveId", "须引用该任务的目标")
            check(drop.items.isNotEmpty(), "$dropPath.items", "必掉组须包含物品")
            validateLoot("$dropPath.items", drop.items, itemIds)
        }
    }

    private fun validateLoot(path: String, items: Map<String, Int>, itemIds: Set<String>) {
        items.forEach { (id, quantity) ->
            reference("$path.$id", id, itemIds)
            check(quantity > 0, "$path.$id", "数量须为正整数")
        }
    }

    private fun validateSparringDefense(path: String, defense: SparringDefenseDefinition) {
        check(defense.baseParryPercent in 0..100, "$path.baseParryPercent", "基础招架率须在 0 至 100 之间")
        check(defense.protection >= 0, "$path.protection", "防护须为非负整数")
        check(defense.evasionBonus in -100..100, "$path.evasionBonus", "闪避修正须在 -100 至 100 个百分点之间")
        defense.formalLevels?.let { levels ->
            check(levels.effectiveLightness in 0..450, "$path.formalLevels.effectiveLightness", "有效轻功须在 0 至 450 级之间")
            check(levels.effectiveParry in 0..450, "$path.formalLevels.effectiveParry", "有效招架须在 0 至 450 级之间")
        }
    }

    private fun <T : ContentEntry> table(name: String, entries: List<T>): Map<String, T> {
        val entriesById = mutableMapOf<String, T>()
        entries.forEachIndexed { index, entry ->
            val path = "$.$name[$index]"
            check(ID_PATTERN.matches(entry.id), "$path.id", "ID 需使用小写字母、数字和下划线，并以字母开头")
            check(entriesById.putIfAbsent(entry.id, entry) == null, "$path.id", "重复 ID：${entry.id}")
            check(entry.name.isNotBlank(), "$path.name", "名称不能为空")
        }
        return entriesById
    }

    private fun validateWorld(content: GameContent, scenes: Map<String, SceneDefinition>) {
        val questIds = content.quests.mapTo(mutableSetOf()) { it.id }
        val tokenCount = content.sectTokenItems.values.toSet().size
        val occupiedTiles = mutableSetOf<WorldPosition>()
        content.locations.forEachIndexed { index, location ->
            val path = "$.locations[$index]"
            reference("$path.sceneId", location.sceneId, scenes.keys)
            val scene = scenes[location.sceneId] ?: return@forEachIndexed
            check(scene.isWalkable(location.tile), "$path.tile", "地点须位于可通行格")
            check(occupiedTiles.add(WorldPosition(scene.id, location.tile)), "$path.tile", "同一格已配置地点")
            location.objectTile?.let { tile ->
                check(
                    scene.contains(tile) && scene.contains(location.tile) &&
                        abs(tile.x - location.tile.x) + abs(tile.y - location.tile.y) <= 1,
                    "$path.objectTile",
                    "对象格须在格图内，与地点同格或正交相邻",
                )
            }
        }
        val exits = content.scenes.flatMap { scene -> scene.exits.map { it.id to (scene.id to it) } }.toMap()
        val exitIds = mutableSetOf<String>()
        content.scenes.forEachIndexed { index, scene ->
            val path = "$.scenes[$index]"
            check(scene.width > 0, "$path.tiles", "格图须有至少一行且行宽为正")
            scene.tiles.forEachIndexed { row, tiles ->
                check(tiles.length == scene.width, "$path.tiles[$row]", "格图行宽须一致")
                check(tiles.all { it == '.' || it == '#' }, "$path.tiles[$row]", "格图只接受通行格 . 与阻挡格 #")
            }
            if (scene.terrain.isNotEmpty()) {
                check(scene.terrain.size == scene.height, "$path.terrain", "地面行数须与通行格一致")
                scene.terrain.forEachIndexed { y, row ->
                    check(row.length == scene.width, "$path.terrain[$y]", "地面行宽须与通行格一致")
                    check(row.all { it in ".rwvhf" }, "$path.terrain[$y]", "未知地面类型")
                    row.forEachIndexed { x, terrain ->
                        if (terrain == 'w') check(!scene.isWalkable(com.baijin.game.core.Tile(x, y)),
                            "$path.terrain[$y][$x]", "水道不能作为通行格")
                        if (terrain == 'h' || terrain == 'v') check(scene.isWalkable(com.baijin.game.core.Tile(x, y)),
                            "$path.terrain[$y][$x]", "桥梁须可通行")
                    }
                }
            }
            scene.scenery.forEachIndexed { propIndex, prop ->
                val propPath = "$path.scenery[$propIndex]"
                check(prop.x.isFinite() && prop.x in 0f..scene.width.toFloat(), "$propPath.x", "景物横坐标须在场景内")
                check(prop.y.isFinite() && prop.y in 0f..scene.height.toFloat(), "$propPath.y", "景物落脚点须在场景内")
                check(prop.width.isFinite() && prop.width > 0, "$propPath.width", "景物宽度须为正数")
                prop.height?.let { check(it.isFinite() && it > 0, "$propPath.height", "景物高度须为正数") }
                prop.footprint.forEachIndexed { tileIndex, tile ->
                    check(scene.contains(tile) && !scene.isWalkable(tile), "$propPath.footprint[$tileIndex]", "景物占地须在阻挡格内")
                }
            }
            scene.exits.forEachIndexed { exitIndex, exit ->
                val exitPath = "$path.exits[$exitIndex]"
                check(ID_PATTERN.matches(exit.id), "$exitPath.id", "出口 ID 格式无效")
                check(exitIds.add(exit.id), "$exitPath.id", "重复出口 ID：${exit.id}")
                check(exit.name.isNotBlank(), "$exitPath.name", "名称不能为空")
                check(scene.isWalkable(exit.tile), "$exitPath.tile", "出口须位于可通行格")
                check(occupiedTiles.add(WorldPosition(scene.id, exit.tile)), "$exitPath.tile", "同一格已配置地点或出口")
                val beyond = exit.tile.step(exit.direction)
                val destinationId = exit.destinationExitId
                check(!exit.onEntry || destinationId != null, "$exitPath.onEntry", "踩格切换须有目标出入口")
                check(!exit.requiresIntroduction || (destinationId != null && content.openingTraining?.staff != null),
                    "$exitPath.requiresIntroduction", "受接引限制的出口须有目标并配置师门接引")
                check(!exit.permitsPublicTrial || (exit.requiresIntroduction && content.publicTrial != null),
                    "$exitPath.permitsPublicTrial", "公开试武替代条件须对应受限通路和已配置的公开试武")
                exit.requiredCompletedQuestId?.let {
                    reference("$exitPath.requiredCompletedQuestId", it, questIds)
                    check(destinationId != null, "$exitPath.destinationExitId", "任务门槛须有目标出口")
                }
                check(!exit.requiresTrialCompletion || destinationId != null,
                    "$exitPath.requiresTrialCompletion", "试武门槛须有目标出口")
                check(exit.minimumSectTokens in 0..tokenCount && (exit.minimumSectTokens == 0 || destinationId != null),
                    "$exitPath.minimumSectTokens", "信物门槛须有对应目标及足够的不同信物")
                if (destinationId == null) {
                    check(!scene.contains(beyond), "$exitPath.direction", "出口须朝向格图外")
                } else {
                    check(!scene.isWalkable(beyond), "$exitPath.direction", "场景出入口须朝向门后的阻挡格或格图外")
                    val destinationPath = "$exitPath.destinationExitId"
                    reference(destinationPath, destinationId, exits.keys)
                    exits[destinationId]?.let { (otherSceneId, otherExit) ->
                        check(otherSceneId != scene.id && otherExit.destinationExitId == exit.id, destinationPath, "出入口须与另一场景的出入口互相指向")
                    }
                }
                val inside = exit.tile.step(exit.direction.opposite)
                check(
                    exit.returnTile == inside && scene.isWalkable(exit.returnTile),
                    "$exitPath.returnTile",
                    "返程格须是出口内侧相邻的可通行格",
                )
            }
        }
    }

    private fun validateReward(
        path: String,
        reward: QuestReward,
        itemIds: Set<String>,
        martialArts: Map<String, MartialArtDefinition>,
    ) {
        check(reward.coins >= 0, "$path.coins", "铜钱须为非负整数")
        check(reward.potential >= 0, "$path.potential", "潜能须为非负整数")
        check(reward.experience >= 0, "$path.experience", "实战经验须为非负整数")

        val rewardedItems = mutableSetOf<String>()
        reward.items.forEachIndexed { index, item ->
            val itemPath = "$path.items[$index]"
            reference("$itemPath.itemId", item.itemId, itemIds)
            check(rewardedItems.add(item.itemId), "$itemPath.itemId", "同一奖励的物品 ID 重复")
            check(item.quantity > 0, "$itemPath.quantity", "物品数量须为正整数")
        }

        val rewardedArts = mutableSetOf<String>()
        reward.martialArts.forEachIndexed { index, grant ->
            val artPath = "$path.martialArts[$index]"
            reference("$artPath.martialArtId", grant.martialArtId, martialArts.keys)
            check(rewardedArts.add(grant.martialArtId), "$artPath.martialArtId", "同一奖励的武学 ID 重复")
            val maxLevel = martialArts[grant.martialArtId]?.maxLevel
            check(grant.level > 0, "$artPath.level", "授艺等级须为正整数")
            if (maxLevel != null) {
                check(grant.level <= maxLevel, "$artPath.level", "授艺等级不能超过 $maxLevel")
            }
        }
    }

    private fun validateAgeVariants(variants: List<DialogueAgeVariant>, path: String) {
        if (variants.isEmpty()) return
        var lastEnd = -1L
        for ((index, variant) in variants.withIndex().sortedBy { it.value.ages.first }) {
            val field = "$path[$index]"
            val ages = variant.ages
            check(variant.text.isNotBlank(), "$field.text", "年龄变体正文不能为空")
            val bounded = variant.minAge != null || variant.maxAge != null
            check(bounded, field, "年龄变体须指定至少一端")
            check(ages.first >= 0, "$field.minAge", "年龄下限须为非负整数")
            check(!ages.isEmpty(), "$field.maxAge", "年龄上限须为非负整数且不低于下限")
            if (!bounded || ages.first < 0 || ages.isEmpty()) continue
            check(ages.first > lastEnd, field, "同一条对白的年龄变体不能重叠")
            lastEnd = maxOf(lastEnd, ages.last)
        }
    }

    private fun validateAppearance(appearance: AppearanceDefinition) {
        val weights = appearance.weights
        check(weights.strength > 0, "$.appearance.weights.strength", "膂力权重须为正整数")
        check(weights.agility > 0, "$.appearance.weights.agility", "敏捷权重须为正整数")
        check(weights.insight > 0, "$.appearance.weights.insight", "悟性权重须为正整数")
        check(weights.constitution > 0, "$.appearance.weights.constitution", "根骨权重须为正整数")

        val thresholds = appearance.thresholds
        check(thresholds.size == 6, "$.appearance.thresholds", "须配置六个分档下限")
        thresholds.zipWithNext().forEachIndexed { index, (lower, higher) ->
            check(higher > lower, "$.appearance.thresholds[${index + 1}]", "分档下限须严格递增")
        }
        check(appearance.descriptions.size == 7, "$.appearance.descriptions", "须配置七档描述")
        appearance.descriptions.forEachIndexed { index, description ->
            val path = "$.appearance.descriptions[$index]"
            check(description.male.isNotBlank(), "$path.male", "男角描述不能为空")
            check(description.female.isNotBlank(), "$path.female", "女角描述不能为空")
        }
    }

    private fun validateCreation(creation: CharacterCreationDefinition) {
        val path = "$.creation"
        val attributeSpan = creation.maxAttribute.toLong() - creation.minAttribute
        check(creation.minAttribute > 0, "$path.minAttribute", "四维初值须为正整数")
        check(attributeSpan >= 0, "$path.maxAttribute", "四维上限不能低于初值")
        check(
            creation.attributePoints.toLong() in 0..(Attribute.entries.size * attributeSpan),
            "$path.attributePoints",
            "配点须在四维可分配范围内",
        )
        val maxLuckBonus = minOf(creation.attributePoints.toLong(), 2 * attributeSpan) / 2
        check(
            creation.maxLuckDraw in 1..100 && creation.maxLuckDraw + maxLuckBonus <= 100,
            "$path.maxLuckDraw",
            "抽值和悟性、根骨加成后的幸运须在 1 至 100 之间",
        )
        check(creation.healthBase > 0, "$path.healthBase", "基础气血须为正整数")
        check(creation.innerPowerBase >= 0, "$path.innerPowerBase", "基础内力不能为负")
        check(
            creation.healthPerConstitution >= 0 &&
                creation.healthBase + creation.healthPerConstitution.toLong() * creation.maxAttribute <= Int.MAX_VALUE,
            "$path.healthPerConstitution",
            "气血根骨系数须为非负整数，且总上限须在整数范围内",
        )
        check(
            creation.innerPowerPerConstitution >= 0 &&
                creation.innerPowerBase + creation.innerPowerPerConstitution.toLong() * creation.maxAttribute <= Int.MAX_VALUE,
            "$path.innerPowerPerConstitution",
            "内力根骨系数须为非负整数，且总上限须在整数范围内",
        )
        check(creation.initialCoins >= 0, "$path.initialCoins", "初始铜钱须为非负整数")
    }

    private fun validateTime(time: GameTimeDefinition) {
        check(time.unitsPerYear == null || time.unitsPerYear > 0, "$.time.unitsPerYear", "每岁游戏时间须为正整数")
        check(time.recoverySeconds in 1..Int.MAX_VALUE / 1000, "$.time.recoverySeconds", "自然恢复间隔须为有效正秒数")
        check(time.meditationDuration > 0, "$.time.meditationDuration", "打坐时长须为正整数")
        check(time.meditationRecovery >= 0, "$.time.meditationRecovery", "打坐恢复量须为非负整数")
    }

    private fun reference(path: String, id: String, knownIds: Set<String>) {
        check(id in knownIds, path, "找不到 ID：$id")
    }

    private fun check(valid: Boolean, path: String, message: String) {
        if (!valid) issues.add(ContentIssue(path, message))
    }

    private companion object {
        val ID_PATTERN = Regex("[a-z][a-z0-9]*(?:_[a-z0-9]+)*")
    }
}

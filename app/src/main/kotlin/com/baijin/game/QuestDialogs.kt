package com.baijin.game

import android.app.AlertDialog
import android.content.Context
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Exploration
import com.baijin.game.core.GameAction
import com.baijin.game.core.MartialTrainingView
import com.baijin.game.core.QuestStage
import com.baijin.game.core.QuestView
import com.baijin.game.core.ShopOffer
import com.baijin.game.core.content.DialogueTopic
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.ItemKind
import com.baijin.game.core.content.OpeningSectDefinition

internal class QuestDialogs(private val context: Context, private val session: GameSession) {
    private sealed interface Page {
        data object Menu : Page
        data object Log : Page
        data object MartialArts : Page
        data class Topic(val topic: DialogueTopic) : Page
        data class Service(val service: NpcService) : Page
        data class Shop(val selling: Boolean = false) : Page
        data class ShopItem(val selling: Boolean, val itemId: String, val stockOffset: Int) : Page
        data class ConfirmSect(val sect: OpeningSectDefinition) : Page
    }

    private var dialog: AlertDialog? = null
    private var scroll: ScrollView? = null
    private var page: Page = Page.Menu
    private var npcId: String? = null
    private var notice: String? = null

    fun talk(game: SaveSlot.ReadResult.Available) {
        val npc = game.exploration.dialogue?.npc ?: return
        open(npc.name, Page.Menu, npc.id, game)
        session.play(GameAction.TalkToNpc(npc.id))
    }

    fun log(game: SaveSlot.ReadResult.Available) = open(context.getString(R.string.quests), Page.Log, null, game)

    fun martialArts(game: SaveSlot.ReadResult.Available) =
        open(context.getString(R.string.martial_arts), Page.MartialArts, null, game)

    private fun open(title: String, start: Page, npc: String?, game: SaveSlot.ReadResult.Available) {
        dismiss()
        page = start
        npcId = npc
        val scroller = ScrollView(context)
        scroll = scroller
        dialog = AlertDialog.Builder(context).setTitle(title).setView(scroller)
            .setNegativeButton(R.string.close, null).show()
        render(game, locked = false, message = null)
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
        scroll = null
        notice = null
    }

    fun render(game: SaveSlot.ReadResult.Available, locked: Boolean, message: String?) {
        if (dialog?.isShowing != true) return
        if (npcId != null && game.exploration.dialogue?.npc?.id != npcId) {
            dismiss()
            return
        }
        notice = message
        draw(game, locked)
    }

    private fun draw(game: SaveSlot.ReadResult.Available, locked: Boolean, scrollOffset: Int? = null) {
        val scroller = scroll ?: return
        val y = scrollOffset ?: scroller.scrollY
        val body = context.column().apply {
            setPadding(context.dp(24), context.dp(4), context.dp(24), context.dp(12))
        }
        fun changePage(next: Page, offset: Int = 0) {
            page = next
            notice = null
            draw(game, locked = false, scrollOffset = offset)
        }
        when (val current = page) {
            Page.MartialArts -> body.showMartialArts(game)
            Page.Log -> game.exploration.quests.forEach { view ->
                body.line(view.quest.name, 17f)
                view.round?.let { body.line(context.getString(R.string.quest_round, it.number)) }
                body.questStatus(view)
            }
            Page.Menu -> {
                val dialogue = game.exploration.dialogue ?: return
                game.exploration.quests.filter { it.quest.assignOnDialogue && it.quest.giverNpcId == npcId }
                    .forEach { view ->
                        val block = view.acceptanceBlock
                        if (view.round?.stage == QuestStage.IN_PROGRESS) {
                            view.objective?.assignmentText?.let { body.line(it) }
                        } else if (block is ActionRequirement.HouseworkRetired) {
                            body.line(context.requirementText(block))
                        }
                    }
                val columns = LinearLayout(context)
                val services = context.column()
                val topics = context.column()
                columns.addView(services, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(12)
                })
                columns.addView(topics, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.25f))
                body.addView(columns)
                services.line(context.getString(R.string.npc_services))
                topics.line(context.getString(R.string.dialogue_topics))
                dialogue.npc.services.forEach { service ->
                    services.button(context.getString(service.label()), locked) { changePage(service.page()) }
                }
                dialogue.topics.forEach { topic ->
                    topics.button(topic.title, locked) { changePage(Page.Topic(topic)) }
                }
            }
            is Page.Topic -> {
                body.line(current.topic.title, 17f)
                body.line(current.topic.text)
                current.topic.service?.let { service ->
                    body.button(context.getString(service.label()), locked, primary = true) {
                        changePage(service.page())
                    }
                }
            }
            is Page.Service -> {
                body.line(context.getString(current.service.label()), 17f)
                notice?.let { body.line(it) }
                body.service(current.service, game, locked) { sect -> changePage(Page.ConfirmSect(sect)) }
            }
            is Page.Shop -> {
                body.shopHeader(game, current.selling, locked,
                    switch = { changePage(Page.Shop(!current.selling)) },
                    back = { changePage(Page.Menu) })
                body.shopStock(game, current.selling, locked) {
                    changePage(Page.ShopItem(current.selling, it, scroller.scrollY))
                }
            }
            is Page.ShopItem -> {
                body.line(context.getString(R.string.coins, game.state.coins))
                notice?.let { body.line(it) }
                body.shopItem(game, current, locked)
                body.button(context.getString(R.string.shop_back_to_stock), locked) {
                    changePage(Page.Shop(current.selling), current.stockOffset)
                }
            }
            is Page.ConfirmSect -> {
                body.line(context.getString(R.string.sect_choice_once))
                body.button(context.getString(R.string.confirm_join_sect, current.sect.name), locked, primary = true) {
                    val trainer = checkNotNull(npcId)
                    page = Page.Service(NpcService.TRAINING)
                    session.play(GameAction.JoinSect(trainer, current.sect.id))
                }
                body.button(context.getString(R.string.return_to_training), locked) {
                    changePage(Page.Service(NpcService.TRAINING))
                }
            }
        }
        if (page is Page.Topic || page is Page.Service) {
            body.button(context.getString(R.string.return_to_dialogue), locked) { changePage(Page.Menu) }
        }
        scroller.removeAllViews()
        scroller.addView(body)
        scroller.post { scroller.scrollTo(0, y) }
    }

    private fun LinearLayout.service(
        service: NpcService,
        game: SaveSlot.ReadResult.Available,
        locked: Boolean,
        chooseSect: (OpeningSectDefinition) -> Unit,
    ) {
        val exploration = game.exploration
        when (service) {
            NpcService.HOUSEWORK, NpcService.MESSAGE -> exploration.quests.filter {
                (it.quest.giverNpcId == npcId || it.quest.turnInNpcId == npcId) &&
                    it.quest.id != exploration.sectPreparation?.questId && !it.quest.requiresIntroduction &&
                    !it.quest.itemCommission && !it.quest.sectDrill
            }.forEach { questOffer(it, locked) }
            NpcService.COMMISSION -> exploration.quests.filter {
                it.quest.itemCommission && it.quest.giverNpcId == npcId
            }.forEach {
                line(it.quest.name, 17f)
                questOffer(it, locked)
            }
            NpcService.MESSAGE_HINT -> messageHint(exploration, locked)
            NpcService.FOOD, NpcService.SHOP -> error("Trade services open the shop page")
            NpcService.SECT -> sectArrangements(exploration, locked)
            NpcService.TRAINING -> training(game, locked, chooseSect)
            NpcService.TRIAL -> {
                val trial = exploration.quests.firstOrNull { view -> view.quest.objectives.any { it.npcId == npcId && it.encounterId != null } }
                trial?.let { questStatus(it) }
                line(context.getString(R.string.trial_preparation))
                val encounter = trial?.quest?.objectives?.singleOrNull()?.encounterId
                if (encounter in exploration.formalBattleIds) {
                    button(context.getString(R.string.trial_begin), locked, primary = true) {
                        if (session.play(GameAction.BeginFormalBattle(checkNotNull(encounter)))) dismiss()
                    }
                }
            }
            NpcService.SPAR -> {
                button(context.getString(R.string.sparring_begin), locked, primary = true) {
                    if (session.play(GameAction.BeginSparring(checkNotNull(npcId)))) dismiss()
                }
                val sampleBattle = "formal_battle_sample"
                if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
                    sampleBattle in exploration.formalBattleIds
                ) {
                    button(context.getString(R.string.combat_sample_begin), locked) {
                        if (session.play(GameAction.BeginFormalBattle(sampleBattle))) dismiss()
                    }
                }
            }
            NpcService.FIND, NpcService.HERBS -> line(context.getString(R.string.service_unavailable))
        }
    }

    private fun LinearLayout.sectArrangements(exploration: Exploration, locked: Boolean) {
        val preparation = exploration.sectPreparation
        val introduction = exploration.quests.firstOrNull { it.quest.id == preparation?.questId }
        if (preparation == null || introduction == null) {
            line(context.getString(R.string.sect_arrangements_hint))
            return
        }
        if (preparation.stage == QuestStage.READY) {
            introduction.objective?.completionText?.takeUnless { it == notice }?.let { line(it) }
        }
        questOffer(introduction, locked)
        if (preparation.unlocked) line(context.getString(R.string.sect_preparation_guidance))
        exploration.quests.filter { it.quest.requiresIntroduction && !it.quest.itemCommission && it.quest.giverNpcId == npcId }
            .forEach { questOffer(it, locked) }
        exploration.quests.filter { it.quest.sectDrill && it.quest.giverNpcId == npcId }.forEach { view ->
            line(view.quest.name, 17f)
            view.round?.let { line(context.getString(R.string.quest_round, it.number)) }
            questOffer(view, locked)
        }
    }

    private fun NpcService.page(): Page = when (this) {
        NpcService.FOOD, NpcService.SHOP -> Page.Shop()
        else -> Page.Service(this)
    }

    private fun LinearLayout.shopHeader(
        game: SaveSlot.ReadResult.Available, selling: Boolean, locked: Boolean, switch: () -> Unit, back: () -> Unit,
    ) {
        val title = context.getString(if (selling) R.string.shop_sell else R.string.shop_buy)
        line(context.getString(R.string.shop_heading, title, game.state.coins), 17f)
        addView(LinearLayout(context).apply {
            addView(context.column().apply {
                button(context.getString(if (selling) R.string.shop_buy else R.string.shop_sell), locked, click = switch)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = context.dp(8) })
            addView(context.column().apply {
                button(context.getString(R.string.return_to_dialogue), locked, click = back)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        })
    }

    private fun LinearLayout.shopStock(
        game: SaveSlot.ReadResult.Available, selling: Boolean, locked: Boolean, select: (String) -> Unit,
    ) {
        val shop = game.exploration.shop ?: return
        val offers = if (selling) shop.sell else shop.buy
        val progress = if (selling) shop.sellBlock else shop.nextUnlock
        progress?.let {
            line(if (selling && it == ActionRequirement.EquipmentLocked) context.getString(R.string.shop_recycle_gate)
                else context.requirementText(it))
        }
        if (offers.isEmpty() && progress == null) {
            line(context.getString(if (selling) R.string.shop_no_sell else R.string.shop_no_buy))
        }
        val columns = LinearLayout(context)
        val cells = List(2) {
            context.column().also { column ->
                columns.addView(column, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(8)
                })
            }
        }
        offers.forEachIndexed { index, offer ->
            val label = context.getString(R.string.shop_offer, offer.item.name, offer.price)
            cells[index % cells.size].button(label, locked) { select(offer.item.id) }
        }
        addView(columns)
        if (selling) {
            val questItems = game.exploration.inventory.stacks.filter { it.item.kind == ItemKind.QUEST }
            if (questItems.isNotEmpty()) {
                line(questItems.joinToString("、") { it.item.name })
                line(context.requirementText(ActionRequirement.ItemQuestBound))
            }
        }
    }

    private fun LinearLayout.shopItem(game: SaveSlot.ReadResult.Available, page: Page.ShopItem, locked: Boolean) {
        val shop = game.exploration.shop ?: return
        val stock = if (page.selling) shop.sell else shop.buy
        val offer = stock.firstOrNull { it.item.id == page.itemId } ?: return
        val item = offer.item
        val stack = game.exploration.inventory.stacks.firstOrNull { it.item.id == item.id }
        line(context.getString(R.string.shop_offer, item.name, offer.price), 17f)
        line(if (stack?.worn == true) {
            context.getString(R.string.inventory_worn_count, stack.quantity, stack.available)
        } else context.getString(R.string.inventory_owned, stack?.quantity ?: 0))
        if (item.id == game.exploration.supplies.foodItemId) {
            line(context.getString(R.string.inventory_food_description, game.exploration.supplies.hungerReduction))
        }
        item.healthRecovery?.let { line(context.getString(R.string.inventory_heal_description, it)) }
        item.description?.let { line(it) }
        gearDetails(offer)
        offer.block?.let { line(context.requirementText(it)) }
        button(context.getString(if (page.selling) R.string.shop_confirm_sell else R.string.shop_confirm_buy),
            locked || offer.block != null, primary = true) {
            val npc = checkNotNull(npcId)
            session.play(if (page.selling) GameAction.SellItem(npc, item.id) else GameAction.BuyItem(npc, item.id))
        }
    }

    private fun LinearLayout.gearDetails(offer: ShopOffer) {
        val equipment = offer.item.equipment ?: return
        val stats = equipment.stats
        line(if (equipment.weaponType == null) {
            context.getString(R.string.shop_armour_stats, stats.protection, stats.evasion)
        } else context.getString(R.string.shop_weapon_stats, stats.power, stats.hit, stats.parry))
        val requirements = equipment.requiredAttributes.map { (attribute, level) ->
            context.getString(R.string.shop_attribute_gate, context.getString(attribute.label()), level)
        } + listOfNotNull(equipment.requiredArt?.let {
            context.getString(R.string.shop_art_gate, offer.requiredArtName ?: return@let null, it.level)
        })
        line(if (requirements.isEmpty()) context.getString(R.string.shop_no_gear_gate)
            else context.getString(R.string.shop_gear_gate, requirements.joinToString(" · ")))
    }

    private fun LinearLayout.training(
        game: SaveSlot.ReadResult.Available,
        locked: Boolean,
        chooseSect: (OpeningSectDefinition) -> Unit,
    ) {
        val training = game.exploration.martialTraining
        trainingStatus(training, game.state.potential)
        if (training.sectChoices.isNotEmpty()) {
            val choices = LinearLayout(context)
            training.sectChoices.forEach { sect ->
                choices.addView(context.gameButton(R.string.close).apply {
                    text = context.getString(R.string.choose_sect, sect.name)
                    isEnabled = !locked
                    setOnClickListener { chooseSect(sect) }
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = context.dp(6) })
            }
            addView(choices, row())
        }
        val lessons = LinearLayout(context)
        training.lessons.forEachIndexed { index, lesson ->
            val lessonColumn = context.column().apply {
                line(context.getString(R.string.martial_art_level, lesson.art.name, lesson.level), 17f)
                lesson.nextCost?.let { cost ->
                    val target = lesson.level + 1
                    val label = context.getString(R.string.learn_martial_art, lesson.art.name, target, cost)
                    button(label, locked || lesson.requirement != null, primary = true) {
                        session.play(GameAction.LearnMartialArt(checkNotNull(npcId), lesson.art.id, target))
                    }
                }
                lesson.requirement?.let { line(context.requirementText(it)) }
            }
            lessons.addView(lessonColumn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                if (index < training.lessons.lastIndex) marginEnd = context.dp(12)
            })
        }
        addView(lessons, row())
    }

    private fun LinearLayout.showMartialArts(game: SaveSlot.ReadResult.Available) {
        val training = game.exploration.martialTraining
        trainingStatus(training, game.state.potential)
        val learned = training.lessons.filter { it.level > 0 }
        if (learned.isEmpty()) line(context.getString(R.string.no_martial_arts))
        learned.forEach { lesson ->
            line(context.getString(R.string.martial_art_level, lesson.art.name, lesson.level))
        }
        training.staffTraining.forEach { (art, level) -> line(context.getString(R.string.martial_art_level, art.name, level)) }
        training.appliedStaffArt?.let { line(context.getString(R.string.applied_staff_art, it.name)) }
        line(context.getString(R.string.unarmed_power, training.unarmedAttack.power))
    }

    private fun LinearLayout.trainingStatus(training: MartialTrainingView, potential: Int) {
        val sect = training.sect?.name ?: context.getString(R.string.no_sect)
        val applied = training.appliedUnarmedArt?.name ?: context.getString(R.string.no_applied_unarmed_art)
        line(context.getString(R.string.martial_training_status, sect, potential))
        line(context.getString(R.string.applied_unarmed_art, applied))
    }

    private fun LinearLayout.questOffer(view: QuestView, locked: Boolean) {
        val quest = view.quest
        val round = view.round
        if (!quest.assignOnDialogue && view.acceptanceBlock == null && quest.giverNpcId == npcId) {
            if (quest.sectDrill) {
                if (round != null) line(context.getString(R.string.drill_settled))
                line(quest.objectives.single().name)
            }
            if (quest.itemCommission) line(quest.objectives.single().name)
            else line(context.getString(R.string.quest_reward, quest.reward.coins, quest.reward.potential, quest.reward.experience))
            quest.objectives.forEach { objective ->
                val label = if (quest.objectives.size == 1) quest.name else objective.name
                button(context.getString(R.string.accept_quest, label), locked, primary = true) {
                    session.play(GameAction.AcceptQuest(quest.id, objective.id, round?.number ?: 0))
                }
            }
            return
        }
        questStatus(view)
        if (round != null && view.canCompleteHere && view.objective?.npcId == npcId) {
            val objective = checkNotNull(view.objective)
            button(objective.actionLabel, locked, primary = true) {
                session.play(GameAction.CompleteQuestObjective(quest.id, objective.id, round.number))
            }
        }
        if (round != null && view.awaitsTurnIn && quest.turnInNpcId == npcId) {
            val label = when {
                quest.itemCommission -> checkNotNull(view.objective).actionLabel
                quest.sectDrill -> context.getString(R.string.drill_report)
                else -> context.getString(R.string.turn_in_quest, quest.name)
            }
            button(label, locked || view.turnInBlock != null, primary = true) {
                val submitted = session.play(GameAction.TurnInQuest(quest.id, round.number))
                // A second tap must not hit the next round's offer in the same position.
                if (submitted && quest.sectDrill) dismiss()
            }
        }
    }

    private fun LinearLayout.messageHint(exploration: Exploration, locked: Boolean) {
        val view = exploration.quests.firstOrNull { view ->
            view.quest.objectives.any { it.npcId == npcId && it.encounterId == null }
        }
        val round = view?.round
        val objective = view?.objective
        if (view != null && round != null && objective != null && view.canCompleteHere) {
            line(context.getString(R.string.confirm_message_hint))
            button(objective.actionLabel, locked, primary = true) {
                session.play(GameAction.CompleteQuestObjective(view.quest.id, objective.id, round.number))
            }
        } else if (view != null) {
            questStatus(view)
        }
    }

    private fun LinearLayout.questStatus(view: QuestView) {
        if (view.quest.sectDrill) {
            line(context.drillStatus(view))
            return
        }
        if (view.quest.itemCommission) {
            when (view.round?.stage) {
                null -> line(view.acceptanceBlock?.let(context::requirementText)
                    ?: context.getString(R.string.commission_not_started, view.giverPlace))
                QuestStage.TURNED_IN -> line(context.getString(R.string.quest_turned_in))
                else -> {
                    line(checkNotNull(view.objective).name)
                    line(view.turnInBlock?.let(context::requirementText)
                        ?: context.getString(R.string.commission_ready, view.turnInPlace))
                    if (page == Page.Log && view.turnInBlock != null) {
                        line(context.getString(R.string.quest_turn_in_place, view.turnInPlace))
                    }
                }
            }
            return
        }
        view.objective?.takeIf { it.encounterId != null }?.let { line(it.name) }
        view.objective?.takeIf { it.npcId == null }?.let {
            line(context.getString(R.string.quest_selected_objective, it.name))
        }
        val status = when (view.round?.stage) {
            QuestStage.IN_PROGRESS -> context.getString(R.string.quest_in_progress, view.objective?.actionLabel, view.objectivePlace)
            QuestStage.READY -> context.getString(R.string.quest_ready, view.turnInPlace)
            QuestStage.TURNED_IN -> context.getString(
                if (view.quest.settleOnObjective) R.string.quest_complete else R.string.quest_turned_in,
            )
            null -> view.acceptanceBlock?.let(context::requirementText)
                ?: context.getString(
                    if (view.quest.assignOnDialogue) R.string.quest_start_by_talking else R.string.quest_not_started,
                    view.giverPlace,
                )
        }
        line(status)
        if (view.round?.stage == QuestStage.IN_PROGRESS && !view.quest.settleOnObjective) {
            line(context.getString(R.string.quest_turn_in_place, view.turnInPlace))
        }
        if (view.round?.stage == QuestStage.TURNED_IN) {
            view.acceptanceBlock?.takeUnless { it == ActionRequirement.QuestAlreadyTurnedIn }
                ?.let { line(context.requirementText(it)) }
            if (view.acceptanceBlock == null) line(context.getString(R.string.quest_another_round, view.giverPlace))
        }
    }

    private fun LinearLayout.line(value: String, size: Float = 15f) {
        addView(context.gameText(size).apply { text = value }, row())
    }

    private fun LinearLayout.button(label: String, locked: Boolean, primary: Boolean = false, click: () -> Unit) {
        addView(context.gameButton(R.string.close, primary).apply {
            text = label
            isEnabled = !locked
            setOnClickListener { click() }
        }, row())
    }

    private fun row() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(5) }
}

internal fun Context.drillStatus(view: QuestView): String = when (view.round?.stage) {
    null -> view.acceptanceBlock?.let(::requirementText) ?: getString(R.string.drill_available, view.giverPlace)
    QuestStage.IN_PROGRESS -> if (view.awaitsConfirmation) getString(R.string.drill_pending)
        else getString(R.string.drill_target, checkNotNull(view.objective).name)
    QuestStage.READY -> getString(R.string.drill_ready, checkNotNull(view.objective).completionText)
    QuestStage.TURNED_IN -> getString(R.string.drill_settled) + " " +
        (view.acceptanceBlock?.let(::requirementText) ?: getString(R.string.drill_repeat))
}

private fun NpcService.label(): Int = when (this) {
    NpcService.HOUSEWORK -> R.string.housework
    NpcService.FOOD -> R.string.view_food
    NpcService.SHOP -> R.string.view_shop
    NpcService.MESSAGE -> R.string.training_message
    NpcService.COMMISSION -> R.string.commission
    NpcService.MESSAGE_HINT -> R.string.view_message_hint
    NpcService.SECT -> R.string.sect_arrangements
    NpcService.TRAINING -> R.string.view_training
    NpcService.SPAR -> R.string.view_sparring
    NpcService.FIND -> R.string.view_find
    NpcService.HERBS -> R.string.view_herbs
    NpcService.TRIAL -> R.string.view_trial
}

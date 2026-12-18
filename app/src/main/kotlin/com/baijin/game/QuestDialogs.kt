package com.baijin.game

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.WindowCompat
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Exploration
import com.baijin.game.core.FormalSectTrainingView
import com.baijin.game.core.GameAction
import com.baijin.game.core.MartialTrainingView
import com.baijin.game.core.NpcOpening
import com.baijin.game.core.QuestStage
import com.baijin.game.core.QuestView
import com.baijin.game.core.ShopOffer
import com.baijin.game.core.challengeImpact
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.PursuitStatus
import com.baijin.game.core.PursuitView
import com.baijin.game.core.HerbDisputeChoice
import com.baijin.game.core.HerbDisputeStage
import com.baijin.game.core.content.ItemKind
import com.baijin.game.core.content.OpeningSectDefinition
import com.baijin.game.core.content.SectStudyTier

internal class QuestDialogs(
    private val context: Context,
    private val session: GameSession,
    private val map: TownMapView,
    private val joystick: View,
) {
    private sealed interface Page {
        data object Interaction : Page
        data object Conversation : Page
        data object InspectNpc : Page
        data object ChallengeNpc : Page
        data object Log : Page
        data object MartialArts : Page
        data class Service(val service: NpcService) : Page
        data class Shop(val selling: Boolean = false) : Page
        data class ShopItem(val selling: Boolean, val itemId: String, val stockOffset: Int) : Page
        data class ConfirmSect(val sect: OpeningSectDefinition) : Page
    }

    private var dialog: Dialog? = null
    private var scroll: ScrollView? = null
    private var page: Page = Page.Conversation
    private var serviceParent: Page = Page.Interaction
    private var npcId: String? = null
    private var opening: NpcOpening? = null
    private var notice: String? = null

    fun interact(game: SaveSlot.ReadResult.Available) {
        val npc = game.exploration.dialogue?.npc ?: return
        open(npc.name, Page.Interaction, npc.id, game)
    }

    private fun startConversation() {
        val active = session.screen as? GameSession.Screen.Exploring ?: return
        val npc = active.game.exploration.dialogue?.npc ?: return
        if (page != Page.Interaction || npc.id != npcId) return
        page = Page.Conversation
        serviceParent = Page.Conversation
        session.play(GameAction.TalkToNpc(npc.id))
    }

    fun log(game: SaveSlot.ReadResult.Available) = open(context.getString(R.string.quests), Page.Log, null, game)

    fun martialArts(game: SaveSlot.ReadResult.Available) =
        open(context.getString(R.string.martial_arts), Page.MartialArts, null, game)

    private fun open(title: String, start: Page, npc: String?, game: SaveSlot.ReadResult.Available) {
        dismiss()
        page = start
        serviceParent = Page.Interaction
        npcId = npc
        val scroller = ScrollView(context)
        scroll = scroller
        if (npc == null) {
            dialog = AlertDialog.Builder(context).setTitle(title).setView(scroller)
                .setNegativeButton(R.string.close, null).show()
        } else {
            dialog = openConversationWindow(scroller)
        }
        render(game, locked = false, message = null)
    }

    private fun openConversationWindow(scroller: ScrollView): Dialog = Dialog(context).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(scroller)
        setCanceledOnTouchOutside(true)
        setOnKeyListener { _, keyCode, event ->
            val enter = keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (!enter && keyCode != KeyEvent.KEYCODE_ESCAPE) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                when {
                    !enter -> returnFromConversationPage()
                    page == Page.Interaction || page == Page.ChallengeNpc -> {
                        val focusedAction = currentFocus as? Button
                        if (focusedAction?.isEnabled == true) focusedAction.performClick()
                        else if (page == Page.Interaction) startConversation()
                    }
                    page == Page.InspectNpc -> returnFromConversationPage()
                    else -> this@QuestDialogs.dismiss()
                }
            }
            true
        }
        show()
        window?.apply {
            WindowCompat.setDecorFitsSystemWindows(this, true)
            setBackgroundDrawable(ColorDrawable(context.getColor(R.color.paper)))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
    }

    private fun returnFromConversationPage() {
        val active = session.screen as? GameSession.Screen.Exploring
        val current = page
        if (current == Page.Interaction || current == Page.Conversation || active == null) {
            dismiss()
            return
        }
        page = when (current) {
            is Page.ShopItem -> Page.Shop(current.selling)
            is Page.ConfirmSect -> Page.Service(NpcService.TRAINING)
            else -> serviceParent
        }
        notice = null
        val offset = (current as? Page.ShopItem)?.stockOffset ?: 0
        draw(active.game, locked = false, scrollOffset = offset)
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
        scroll = null
        opening = null
        notice = null
    }

    fun render(game: SaveSlot.ReadResult.Available, locked: Boolean, message: String?) {
        if (dialog?.isShowing != true) return
        if (npcId != null) {
            val dialogue = game.exploration.dialogue
            if (dialogue?.npc?.id != npcId) {
                dismiss()
                return
            }
            if (!locked && serviceParent == Page.Conversation && opening == null) opening = dialogue?.opening
        }
        notice = message
        draw(game, locked)
    }

    private fun draw(game: SaveSlot.ReadResult.Available, locked: Boolean, scrollOffset: Int? = null) {
        val scroller = scroll ?: return
        val y = scrollOffset ?: scroller.scrollY
        val compact = page == Page.Interaction
        val body = context.column().apply {
            val sidePadding = context.dp(if (compact) 8 else 24)
            setPadding(sidePadding, context.dp(4), sidePadding, context.dp(if (compact) 8 else 12))
            if (npcId != null) game.exploration.dialogue?.npc?.let { line(it.name, if (compact) 15f else 17f) }
        }
        fun changePage(next: Page, offset: Int = 0) {
            page = next
            notice = null
            draw(game, locked = false, scrollOffset = offset)
        }
        when (val current = page) {
            Page.Interaction -> body.interactionChoices(game.exploration, locked) { changePage(it) }
            Page.InspectNpc -> body.inspectNpc(game.exploration)
            Page.ChallengeNpc -> body.challengeNpc(game, locked)
            Page.MartialArts -> body.showMartialArts(game, locked)
            Page.Log -> {
                game.exploration.finale?.progress?.let(context::endingText)?.let { body.line(it) }
                game.exploration.pursuit?.takeIf { it.round != null }?.let {
                    body.line(context.getString(R.string.pursuit), 17f)
                    body.pursuitDetails(it)
                }
                if (game.exploration.herbDispute?.stage != null) {
                    body.line(context.getString(R.string.herb_dispute), 17f)
                    body.herbDisputeDetails(game.exploration, locked, actions = false)
                }
                if (game.exploration.sealTrials?.opened == true) {
                    body.line(context.getString(R.string.seal_trials), 17f)
                    body.sealTrialDetails(game.exploration, locked, actions = false)
                }
                game.exploration.quests.forEach { view ->
                    body.line(view.quest.name, 17f)
                    view.round?.let { body.line(context.getString(R.string.quest_round, it.number)) }
                    body.questStatus(view)
                }
            }
            Page.Conversation -> body.conversation(game.exploration, locked) { changePage(it.page()) }
            is Page.Service -> {
                body.line(context.getString(current.service.label()), 17f)
                notice?.let { body.line(it) }
                body.service(current.service, game, locked) { sect -> changePage(Page.ConfirmSect(sect)) }
            }
            is Page.Shop -> {
                body.shopHeader(game, current.selling, locked,
                    switch = { changePage(Page.Shop(!current.selling)) },
                    back = { changePage(serviceParent) })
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
        if (page is Page.Service) {
            body.button(context.getString(serviceBackLabel()), locked) { changePage(serviceParent) }
        } else if (page == Page.InspectNpc || page == Page.ChallengeNpc) {
            body.button(context.getString(R.string.return_to_interaction), locked) { changePage(Page.Interaction) }
        }
        scroller.removeAllViews()
        scroller.addView(body)
        npcId?.let { id -> dialog?.window?.placeNpcPanel(body, id, compact) }
        scroller.post { scroller.scrollTo(0, y) }
    }

    private fun Window.placeNpcPanel(body: LinearLayout, id: String, compact: Boolean) {
        val layout = attributes
        layout.x = 0
        layout.y = 0
        if (compact) {
            val frame = Rect().also(map::getWindowVisibleDisplayFrame)
            val safe = map.screenBounds().apply { if (!intersect(frame)) set(frame) }
            val gap = context.dp(8)
            safe.inset(gap, gap)
            body.measure(MeasureSpec.makeMeasureSpec(safe.width(), MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
            layout.width = body.measuredWidth
            layout.height = body.measuredHeight.coerceAtMost(safe.height())
            val anchor = map.npcAnchor(id)
            if (anchor == null) {
                layout.gravity = Gravity.CENTER
            } else {
                val panel = interactionBounds(anchor, safe, layout.width, layout.height, gap)
                layout.gravity = Gravity.TOP or Gravity.LEFT
                layout.x = panel.left - frame.left
                layout.y = panel.top - frame.top
            }
        } else {
            layout.gravity = Gravity.BOTTOM
            layout.width = MATCH_PARENT
            layout.height = WRAP_CONTENT
        }
        attributes = layout
    }

    private fun interactionBounds(anchor: TownMapView.NpcAnchor, safe: Rect, width: Int, height: Int, gap: Int): Rect {
        val sprite = anchor.bounds
        val stick = joystick.screenBounds()
        val x = (sprite.centerX() - width / 2).coerceIn(safe.left, safe.right - width)
        val y = (sprite.centerY() - height / 2).coerceIn(safe.top, safe.bottom - height)
        fun panelAt(left: Int, top: Int) = Rect(left, top, left + width, top + height)
        val right = panelAt(sprite.right + gap, y)
        val left = panelAt(sprite.left - gap - width, y)
        val sides = if (anchor.playerX > sprite.centerX() + gap) listOf(left, right) else listOf(right, left)
        return (sides + listOf(panelAt(x, sprite.top - gap - height), panelAt(x, sprite.bottom + gap)))
            .firstOrNull { safe.contains(it) && !Rect.intersects(it, stick) }
            ?: panelAt((stick.right + gap).coerceIn(safe.left, safe.right - width), y)
    }

    private fun View.screenBounds(): Rect {
        val origin = IntArray(2).also(::getLocationOnScreen)
        return Rect(origin[0], origin[1], origin[0] + width, origin[1] + height)
    }

    private fun LinearLayout.interactionChoices(
        exploration: Exploration,
        locked: Boolean,
        openPage: (Page) -> Unit,
    ) {
        button(context.getString(R.string.talk), locked, primary = true, click = ::startConversation)
        button(context.getString(R.string.npc_inspect), locked) { openPage(Page.InspectNpc) }
        button(context.getString(R.string.npc_challenge), locked) { openPage(Page.ChallengeNpc) }
        exploration.dialogue?.npc?.services.orEmpty().forEach { service ->
            val implemented = when (service) {
                NpcService.FIND -> exploration.quests.any { it.quest.dialogueItemDelivery && it.quest.giverNpcId == npcId }
                NpcService.HERBS -> false
                NpcService.EXCHANGE -> exploration.exchange != null
                NpcService.RESTITUTION -> exploration.restitution.isNotEmpty()
                NpcService.HERB_DISPUTE -> exploration.herbDispute?.let {
                    it.physicianHere || (it.constableHere && it.stage == HerbDisputeStage.REPORT)
                } == true
                else -> true
            }
            if (implemented) {
                button(context.getString(service.label()), locked) { openPage(service.page()) }
            }
        }
    }

    private fun LinearLayout.inspectNpc(exploration: Exploration) {
        exploration.dialogue?.npc?.description?.let { line(it) }
        val profile = exploration.npcChallenge?.opponent ?: return
        val stats = profile.challengeStats(exploration.items)
        if (stats != null) {
            line("武艺第 ${stats.martialTier} 档 · 出手第 ${stats.attackTier} 档", 17f)
        }
        line(context.getString(R.string.npc_vitals, profile.maxHealth, profile.maxInnerPower))
        if (stats != null) {
            line("膂力 ${profile.strength} · 敏捷 ${profile.agility} · 悟性 ${stats.profile.insight} · 根骨 ${stats.profile.constitution}")
            line("普攻威力 ${stats.power} · 招架 ${stats.defense.baseParryPercent}% · 防护 ${stats.defense.protection}")
            val equipment = stats.equipmentNames.joinToString("、")
            line(if (stats.hasSword) equipment else "${context.getString(R.string.npc_unarmed)} · $equipment")
            return
        }
        line(context.getString(R.string.npc_combat_stats,
            profile.strength, profile.agility, profile.defense.baseParryPercent, profile.defense.protection))
        val weapon = profile.weaponType?.label() ?: R.string.npc_unarmed
        line(context.getString(R.string.npc_weapon, context.getString(weapon)))
        profile.move?.let { line(context.getString(R.string.npc_move, it.name)) }
    }

    private fun LinearLayout.challengeNpc(game: SaveSlot.ReadResult.Available, locked: Boolean) {
        val exploration = game.exploration
        val challenge = exploration.npcChallenge ?: return
        val npc = exploration.dialogue?.npc ?: return
        val requiredQuest = exploration.quests.firstOrNull { it.quest.id == challenge.requiresQuestId }
        val restriction = when {
            challenge.requiresIntroduction && exploration.sectPreparation?.unlocked != true ->
                context.getString(R.string.npc_challenge_introduction_required)
            requiredQuest != null && requiredQuest.round == null ->
                context.getString(R.string.npc_challenge_quest_required, requiredQuest.quest.name)
            challenge.id !in exploration.formalBattleIds -> context.getString(R.string.sparring_unavailable)
            game.state.character.health <= 0 -> context.getString(R.string.npc_challenge_no_health)
            else -> null
        }
        if (restriction != null) {
            line(restriction)
            return
        }
        line(context.getString(R.string.npc_challenge_confirm, npc.name))
        exploration.challengeImpact()?.let { impact ->
            line("胜后可放过或击杀。放过后仍可往来。本场没有经验或战利品。")
            line(context.getString(R.string.disposition_impact, npc.name, checkNotNull(challenge.defeatDisposition).reputationLoss))
            line(impact)
        }
        notice?.let { line(it) }
        button(context.getString(R.string.npc_challenge_begin), locked, primary = true) {
            if (session.play(GameAction.BeginFormalBattle(challenge.id))) dismiss()
        }
    }

    private fun LinearLayout.conversation(exploration: Exploration, locked: Boolean, openService: (NpcService) -> Unit) {
        val dialogue = exploration.dialogue ?: return
        val reply = opening
        val priorityQuest = (reply as? NpcOpening.Task)?.questId
        notice?.let { line(it) }
        when (reply) {
            is NpcOpening.SmallTalk -> if (notice == null) {
                line(reply.topic?.text ?: context.getString(R.string.no_dialogue_topic))
            }
            NpcOpening.PursuitAssignment -> exploration.pursuit?.let { pursuitDetails(it) }
            NpcOpening.HerbCarrierStatement -> line(context.getString(R.string.herb_carrier_statement))
            is NpcOpening.Task -> exploration.quests.firstOrNull { it.quest.id == reply.questId }?.let { view ->
                val assignment = view.objective?.assignmentText?.takeIf {
                    view.quest.assignOnDialogue && view.quest.giverNpcId == npcId &&
                        view.round?.stage == QuestStage.IN_PROGRESS
                }
                if (assignment != null) {
                    if (assignment != notice) line(assignment)
                } else {
                    line(view.quest.name, 17f)
                    questOffer(view, locked)
                }
            }
            null -> Unit
        }
        exploration.quests.filter { it.quest.giverNpcId == npcId }.forEach { view ->
            val block = view.acceptanceBlock
            if (block is ActionRequirement.HouseworkRetired) line(context.requirementText(block))
        }
        exploration.quests.filter {
            it.quest.id != priorityQuest && it.quest.settleOnObjective && it.canCompleteHere &&
                it.objective?.npcId == npcId
        }.forEach { questOffer(it, locked) }

        val continuation = (reply as? NpcOpening.SmallTalk)?.topic?.service
        val services = dialogue.npc.services.filter { service ->
            when (service) {
                NpcService.RESTITUTION -> exploration.restitution.isNotEmpty()
                NpcService.HERB_DISPUTE -> exploration.herbDispute?.let {
                    it.physicianHere || (it.constableHere && it.stage == HerbDisputeStage.REPORT)
                } == true
                else -> true
            }
        }
        if (services.isNotEmpty()) {
            val actions = LinearLayout(context)
            for (service in services.sortedBy { it != continuation }) {
                actions.addView(context.gameButton(service.label(), primary = service == continuation).apply {
                    isEnabled = !locked
                    setOnClickListener { openService(service) }
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    if (actions.childCount > 0) marginStart = context.dp(8)
                })
            }
            addView(actions, row())
        }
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
            NpcService.DELIVERY -> exploration.quests.filter {
                it.quest.deliverySceneId != null && (it.quest.giverNpcId == npcId || it.quest.turnInNpcId == npcId)
            }.forEach { view ->
                line(view.quest.name, 17f)
                view.round?.let { line(context.getString(R.string.quest_round, it.number)) }
                questOffer(view, locked)
            }
            NpcService.FOOD, NpcService.SHOP -> error("Trade services open the shop page")
            NpcService.SECT -> sectArrangements(exploration, locked)
            NpcService.TRAINING -> training(game, locked, chooseSect)
            NpcService.PUBLIC_STUDY -> {
                exploration.studyExamQuestIds.firstNotNullOfOrNull { id ->
                    exploration.quests.firstOrNull { it.quest.id == id && it.round?.stage != QuestStage.TURNED_IN }
                }?.let { exam ->
                    line(exam.quest.name, 17f)
                    questOffer(exam, locked)
                    val encounter = exam.quest.objectives.single().encounterId
                    if (encounter != null && encounter in exploration.formalBattleIds) {
                        button(context.getString(R.string.study_take_exam), locked, primary = true) {
                            if (session.play(GameAction.BeginFormalBattle(encounter))) dismiss()
                        }
                    }
                }
                exploration.publicTrial?.takeIf { it.atEnrollment && !it.prepared && !it.completed }?.let { trial ->
                    trial.enrollmentBlock?.let { line(context.requirementText(it)) }
                    button(context.getString(R.string.public_trial_enroll), locked || trial.enrollmentBlock != null, primary = true) {
                        session.play(GameAction.EnrollPublicTrial)
                    }
                }
                exploration.innerInstruction?.let { innerInstruction(it, locked, session) }
                exploration.publicLessons.forEach { studyOption(it, locked, session) { dialog?.isShowing == true && page == Page.Service(NpcService.PUBLIC_STUDY) } }
            }
            NpcService.TRIAL -> {
                exploration.publicTrial?.takeUnless { it.completed }?.let { public ->
                    if (public.encounterId in exploration.formalBattleIds) {
                        button(context.getString(R.string.public_trial_start), locked, primary = true) {
                            if (session.play(GameAction.BeginFormalBattle(public.encounterId))) dismiss()
                        }
                    } else if (!public.prepared) line(context.getString(R.string.public_trial_enrollment_required))
                }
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
            NpcService.FIND -> exploration.quests.filter {
                it.quest.dialogueItemDelivery && it.quest.giverNpcId == npcId
            }.forEach { questOffer(it, locked) }
            NpcService.HERBS -> line(context.getString(R.string.service_unavailable))
            NpcService.EXCHANGE -> {
                val exchange = exploration.exchange ?: return
                exchange.costs.forEach { line(context.getString(R.string.exchange_cost, it.item.name, it.quantity, it.available)) }
                line(context.getString(R.string.exchange_reward, exchange.reward.item.name, exchange.reward.quantity))
                exchange.block?.let { block ->
                    if (block !is ActionRequirement.ExchangeItemsMissing) line(context.requirementText(block))
                }
                button(context.getString(R.string.exchange_confirm), locked || exchange.block != null, primary = true) {
                    session.play(GameAction.ExchangeItems(checkNotNull(npcId)))
                }
            }
            NpcService.PURSUIT -> exploration.pursuit?.let { pursuitDetails(it) }
            NpcService.RESTITUTION -> {
                if (exploration.restitution.isEmpty()) line(context.getString(R.string.restitution_unavailable))
                exploration.restitution.forEach { fee ->
                    line(context.getString(R.string.restitution_incident, fee.name))
                    line(context.getString(R.string.exchange_cost, fee.cost.item.name, fee.cost.quantity, fee.cost.available))
                    button(context.getString(R.string.restitution_confirm), locked || fee.cost.available < fee.cost.quantity) {
                        session.play(GameAction.PayRestitution(fee.eventId))
                    }
                }
            }
            NpcService.HERB_DISPUTE -> herbDisputeDetails(exploration, locked, actions = true)
            NpcService.SEAL_TRIALS -> sealTrialDetails(exploration, locked, actions = true)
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

    private fun serviceBackLabel(): Int =
        if (serviceParent == Page.Interaction) R.string.return_to_interaction else R.string.return_to_dialogue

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
                button(context.getString(serviceBackLabel()), locked, click = back)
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
        game.exploration.formalSectTraining?.let {
            formalTraining(game, it, locked)
            return
        }
        val training = game.exploration.martialTraining
        trainingStatus(training, game.state.potential)
        game.exploration.innerInstruction?.let { innerInstruction(it, locked, session) }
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

    private fun LinearLayout.formalTraining(game: SaveSlot.ReadResult.Available, training: FormalSectTrainingView, locked: Boolean) {
        val sect = training.sect
        val tier = training.tier
        if (tier == null) {
            training.enrollmentBlock?.let { line(context.requirementText(it)) }
            button(context.getString(R.string.choose_sect, sect.name), locked || training.enrollmentBlock != null, primary = true) {
                AlertDialog.Builder(context)
                    .setTitle(context.getString(R.string.choose_sect, sect.name))
                    .setMessage(R.string.formal_sect_join_confirmation)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.combat_confirm) { _, _ ->
                        session.play(GameAction.JoinFormalSect(sect.instructorNpcId, sect.id))
                    }.show()
            }
            return
        }
        val title = when (tier) {
            SectStudyTier.ENTRY -> R.string.sect_study_entry
            SectStudyTier.ADVANCED -> R.string.sect_study_advanced
            SectStudyTier.CORE -> R.string.sect_study_core
        }
        line(context.getString(title, sect.name, tier.lessonLimit), 17f)
        game.exploration.innerInstruction?.let { innerInstruction(it, locked, session) }
        game.exploration.quests.firstOrNull { it.quest.id == training.nextExamId }?.let { exam ->
            line(exam.quest.name, 17f)
            questOffer(exam, locked)
            val encounter = exam.objective?.encounterId
            if (encounter != null && encounter in game.exploration.formalBattleIds) {
                button(context.getString(R.string.study_take_exam), locked) {
                    if (session.play(GameAction.BeginFormalBattle(encounter))) dismiss()
                }
            }
        }
        game.exploration.sectMoveOptions.forEach { move ->
            val title = context.getString(R.string.sect_move_learn, move.name)
            val cost = context.getString(R.string.study_book_move_cost, move.potential, move.duration)
            if (move.requirement == ActionRequirement.SectMoveAlreadyMastered) {
                line(context.getString(R.string.sect_move_learned, move.name))
            } else {
                line(cost)
                move.requirement?.let { line(context.requirementText(it)) }
                button(title, locked || move.requirement != null || session.runningStudy != null) {
                    AlertDialog.Builder(context)
                        .setTitle(title)
                        .setMessage(cost)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.combat_confirm) { _, _ ->
                            session.play(GameAction.MasterSectMove(move.moveId))
                        }.show()
                }
            }
        }
        game.exploration.sectLessons.forEach {
            studyOption(it, locked, session) { dialog?.isShowing == true && page == Page.Service(NpcService.TRAINING) }
        }
    }

    private fun LinearLayout.showMartialArts(game: SaveSlot.ReadResult.Available, locked: Boolean) {
        val training = game.exploration.martialTraining
        trainingStatus(training, game.state.potential)
        val learned = training.lessons.filter { it.level > 0 }
        if (learned.isEmpty() && game.exploration.selfPractice.isEmpty()) line(context.getString(R.string.no_martial_arts))
        learned.forEach { lesson ->
            line(context.getString(R.string.martial_art_level, lesson.art.name, lesson.level))
        }
        training.staffTraining.forEach { (art, level) -> line(context.getString(R.string.martial_art_level, art.name, level)) }
        line(context.getString(R.string.unarmed_power, training.unarmedAttack.power))
        for (group in training.applications) {
            val label = when (group.slot) {
                CombatArtSlot.UNARMED -> R.string.apply_unarmed
                CombatArtSlot.WEAPON -> checkNotNull(group.weapon).label()
                CombatArtSlot.LIGHTNESS -> R.string.apply_lightness
                CombatArtSlot.INNER -> R.string.apply_inner
                CombatArtSlot.PARRY -> R.string.apply_parry
                CombatArtSlot.BASIC -> continue
            }
            line(context.getString(label), 17f)
            group.choices.forEach { art ->
                if (art.id == group.selectedId) line(context.getString(R.string.art_application_selected, art.name))
                else button(context.getString(R.string.art_application_equip, art.name), locked) {
                    session.play(GameAction.SetArtApplication(group.slot, group.weapon, art.id))
                }
            }
            if (group.selectedId != null) button(context.getString(R.string.art_application_stop), locked) {
                session.play(GameAction.SetArtApplication(group.slot, group.weapon, null))
            }
        }
        if (game.exploration.selfPractice.isNotEmpty()) line(context.getString(R.string.study_practice), 17f)
        game.exploration.selfPractice.forEach { studyOption(it, locked, session) { dialog?.isShowing == true && page == Page.MartialArts } }
    }

    private fun LinearLayout.trainingStatus(training: MartialTrainingView, potential: Int) {
        val sect = training.formalSectName ?: training.sect?.name ?: context.getString(R.string.no_sect)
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
            else if (quest.reward.coins > 0 || quest.reward.potential > 0 || quest.reward.experience > 0) {
                line(context.getString(R.string.quest_reward, quest.reward.coins, quest.reward.potential, quest.reward.experience))
            }
            quest.objectives.forEach { objective ->
                val label = if (quest.objectives.size == 1) quest.name else objective.name
                val acceptLabel = if (quest.deliverySceneId != null) {
                    context.getString(R.string.delivery_accept)
                } else context.getString(R.string.accept_quest, label)
                button(acceptLabel, locked, primary = true) {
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
                quest.itemCommission || quest.dialogueItemDelivery || quest.deliverySceneId != null ->
                    checkNotNull(view.objective).actionLabel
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
        val closed = view.acceptanceBlock as? ActionRequirement.NpcServicesClosed
        if (closed != null && view.round?.stage != QuestStage.TURNED_IN) {
            line(context.requirementText(closed))
            return
        }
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
        view.turnInBlock?.let { line(context.requirementText(it)) }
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

    private fun LinearLayout.pursuitDetails(view: PursuitView) {
        view.round?.let { round ->
            line(context.getString(R.string.pursuit_target, round.tier, view.targetName, view.placeName))
            line(context.getString(R.string.pursuit_rewards, round.experience, round.potential))
        }
        val explanation = when (view.status) {
            PursuitStatus.TRIAL_REQUIRED -> context.getString(R.string.exploration_trial_required)
            PursuitStatus.AVAILABLE -> context.getString(R.string.pursuit_available)
            PursuitStatus.ACTIVE -> context.getString(R.string.pursuit_active, view.remainingTime)
            PursuitStatus.EXPIRED -> context.getString(R.string.pursuit_expired)
            PursuitStatus.COOLDOWN -> context.getString(R.string.pursuit_cooldown, view.remainingTime)
            PursuitStatus.NEXT_AVAILABLE -> context.getString(R.string.pursuit_next_available)
            PursuitStatus.WANTED -> context.getString(R.string.pursuit_wanted)
            PursuitStatus.ISSUER_GONE -> context.getString(R.string.pursuit_issuer_gone)
        }
        line(explanation)
    }

    private fun LinearLayout.herbDisputeDetails(exploration: Exploration, locked: Boolean, actions: Boolean) {
        val view = exploration.herbDispute ?: return
        val stage = when (view.stage) {
            null -> context.getString(R.string.herb_dispute_open)
            HerbDisputeStage.INVESTIGATE -> context.getString(R.string.herb_dispute_investigate, view.carrier, view.place)
            HerbDisputeStage.HEARD -> context.getString(R.string.herb_dispute_heard)
            HerbDisputeStage.HUNT -> context.getString(R.string.herb_dispute_hunt, view.carrier, view.place)
            HerbDisputeStage.REPORT -> context.getString(if (view.constableGone) R.string.herb_dispute_constable_gone
                else if (view.wanted) R.string.herb_dispute_report_suspended else R.string.herb_dispute_report_pending)
            HerbDisputeStage.REPORTED -> context.getString(R.string.herb_dispute_reported)
            HerbDisputeStage.HUNT_DONE -> context.getString(R.string.herb_dispute_hunt_done)
            HerbDisputeStage.TARGET_GONE -> context.getString(R.string.herb_dispute_target_gone)
        }
        line(stage)
        if (!actions) return
        if (view.physicianHere && view.stage == null) button(context.getString(R.string.herb_dispute_begin), locked) {
            session.play(GameAction.ChooseHerbDispute(HerbDisputeChoice.OPEN))
        }
        if (view.physicianHere && view.stage == HerbDisputeStage.HEARD) {
            button(context.getString(R.string.herb_dispute_back), locked) {
                session.play(GameAction.ChooseHerbDispute(HerbDisputeChoice.BACK_PHYSICIAN))
            }
        }
        if (view.physicianHere && view.canReport) {
            if (view.constableGone) line(context.getString(R.string.herb_dispute_constable_gone))
            else button(context.getString(R.string.herb_dispute_report), locked) {
                session.play(GameAction.ChooseHerbDispute(HerbDisputeChoice.REPORT))
            }
        }
        if (view.constableHere && view.stage == HerbDisputeStage.REPORT && !view.wanted) {
            button(context.getString(R.string.herb_dispute_submit_report), locked, primary = true) {
                session.play(GameAction.ChooseHerbDispute(HerbDisputeChoice.SUBMIT_REPORT))
            }
        }
    }

    private fun LinearLayout.sealTrialDetails(exploration: Exploration, locked: Boolean, actions: Boolean) {
        val view = exploration.sealTrials ?: return
        if (!view.ready) {
            line(context.getString(R.string.exploration_trial_required))
            return
        }
        if (!view.opened) {
            if (actions) button(context.getString(R.string.seal_trials_open), locked, primary = true) {
                session.play(GameAction.OpenSealTrials)
            }
            return
        }
        val held = view.trials.count { it.collected }
        line(context.getString(R.string.seal_summary, held, view.trials.size))
        if (view.verified) line(context.getString(R.string.seal_verified))
        for (entry in view.trials) {
            val progress = when {
                entry.collected -> context.getString(R.string.seal_token_collected, entry.token)
                entry.known -> context.getString(R.string.seal_clue_recorded)
                held < entry.minimumTokens -> context.getString(R.string.exploration_tokens_required, held, entry.minimumTokens)
                else -> entry.cluePlace
            }
            line("${entry.name} · $progress")
            if (actions && entry.encounterId in exploration.formalBattleIds) button(entry.name, locked) {
                if (session.play(GameAction.BeginFormalBattle(entry.encounterId))) dismiss()
            }
        }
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
    NpcService.DELIVERY -> R.string.delivery_service
    NpcService.MESSAGE_HINT -> R.string.view_message_hint
    NpcService.SECT -> R.string.sect_arrangements
    NpcService.TRAINING -> R.string.view_training
    NpcService.PUBLIC_STUDY -> R.string.study_public
    NpcService.SPAR -> R.string.view_sparring
    NpcService.FIND -> R.string.view_find
    NpcService.HERBS -> R.string.view_herbs
    NpcService.EXCHANGE -> R.string.exchange
    NpcService.PURSUIT -> R.string.pursuit
    NpcService.RESTITUTION -> R.string.restitution
    NpcService.HERB_DISPUTE -> R.string.herb_dispute
    NpcService.SEAL_TRIALS -> R.string.seal_trials
    NpcService.TRIAL -> R.string.view_trial
}

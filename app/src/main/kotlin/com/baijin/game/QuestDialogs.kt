package com.baijin.game

import com.baijin.game.core.PlatinumContent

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
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.WindowCompat
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Exploration
import com.baijin.game.core.ExchangeItem
import com.baijin.game.core.GameAction
import com.baijin.game.core.MartialTrainingView
import com.baijin.game.core.NpcOpening
import com.baijin.game.core.QuestStage
import com.baijin.game.core.QuestView
import com.baijin.game.core.challengeImpact
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.PursuitStatus
import com.baijin.game.core.PursuitView
import com.baijin.game.core.HerbDisputeChoice
import com.baijin.game.core.HerbDisputeStage
import com.baijin.game.core.content.OpeningSectDefinition

internal class QuestDialogs(
    context: Context,
    private val session: GameSession,
    private val map: TownMapView,
    private val joystick: View,
    private val panels: PlatinumPanels,
) : JadeLayout(context) {
    private sealed interface Page {
        data object Interaction : Page
        data object Conversation : Page
        data object InspectNpc : Page
        data object ChallengeNpc : Page
        data object NpcLocalTopic : Page
        data class Service(val service: NpcService) : Page
        class Shop(val panel: JadeShop) : Page
        data class ConfirmSect(val sect: OpeningSectDefinition) : Page
    }

    private var dialog: Dialog? = null
    private var scroll: NpcScroll? = null
    private var page: Page = Page.Conversation
    private var serviceParent: Page = Page.Interaction
    private var npcId: String? = null
    private var opening: NpcOpening? = null
    private var notice: String? = null
    private var lessons: JadeLessons? = null
    private var serviceScroll: ScrollView? = null

    fun interact(game: SaveSlot.ReadResult.Available) {
        val npc = game.exploration.dialogue?.npc ?: return
        dismiss()
        page = Page.Interaction
        serviceParent = Page.Interaction
        npcId = npc.id
        val scroller = NpcScroll(context)
        scroll = scroller
        dialog = openConversationWindow(scroller)
        render(game, locked = false, message = null)
    }

    private fun startConversation() {
        val active = session.screen as? GameSession.Screen.Exploring ?: return
        val npc = active.game.exploration.dialogue?.npc ?: return
        if (page != Page.Interaction || npc.id != npcId) return
        page = Page.Conversation
        serviceParent = Page.Conversation
        session.play(GameAction.TalkToNpc(npc.id))
    }

    private fun openConversationWindow(scroller: NpcScroll): Dialog = Dialog(context).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(scroller)
        setCanceledOnTouchOutside(true)
        setOnKeyListener { _, keyCode, event ->
            val enter = keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (!enter && keyCode != KeyEvent.KEYCODE_ESCAPE && keyCode != KeyEvent.KEYCODE_BACK) {
                return@setOnKeyListener false
            }
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                when {
                    !enter -> returnFromConversationPage()
                    page == Page.Interaction || page == Page.ChallengeNpc || page is Page.Shop || page is Page.Service || page is Page.ConfirmSect -> {
                        val focusedAction = currentFocus?.takeIf { it.isClickable }
                        if (focusedAction?.isEnabled == true) focusedAction.performClick()
                        else if (page == Page.Interaction) startConversation()
                    }
                    page == Page.InspectNpc || page == Page.NpcLocalTopic -> returnFromConversationPage()
                    else -> this@QuestDialogs.dismiss()
                }
            }
            true
        }
        setOnDismissListener { if (this@QuestDialogs.dialog === this) release() }
        window?.apply {
            WindowCompat.setDecorFitsSystemWindows(this, true)
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        show()
    }

    private fun returnFromConversationPage() {
        val active = session.screen as? GameSession.Screen.Exploring
        val current = page
        if (current == Page.Interaction || current == Page.Conversation || active == null) {
            dismiss()
            return
        }
        page = when (current) {
            is Page.ConfirmSect -> Page.Service(NpcService.TRAINING)
            else -> serviceParent
        }
        notice = null
        draw(active.game, locked = false, scrollOffset = 0)
    }

    fun dismiss() {
        dialog?.dismiss()
        release()
    }

    private fun release() {
        if (lessons != null) session.stopStudySeries()
        lessons = null
        serviceScroll = null
        dialog = null
        scroll = null
        page = Page.Interaction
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
        val y = scrollOffset ?: serviceScroll?.scrollY ?: scroller.scrollY
        serviceScroll = null
        val compact = page == Page.Interaction
        val npc = game.exploration.dialogue?.npc ?: return
        val (width, height) = menuSize(map)
        val shop = (page as? Page.Shop)?.panel
        val service = (page as? Page.Service)?.service
        val publicStudy = service == NpcService.PUBLIC_STUDY
        if (publicStudy || (service == NpcService.TRAINING && game.exploration.formalSectTraining?.tier != null)) {
            val host = dialog
            val panel = lessons ?: JadeLessons(context, session, publicStudy, ::returnFromConversationPage) {
                dialog === host && host?.isShowing == true && page == Page.Service(checkNotNull(service))
            }.also { lessons = it }
            panel.scale = scale
            val single = panel.render(game, locked, notice, serviceBackLabel()) { exam ->
                questOffer(exam, locked)
                val encounter = if (publicStudy) exam.quest.objectives.singleOrNull()?.encounterId else exam.objective?.encounterId
                if (encounter != null && encounter in game.exploration.formalBattleIds) {
                    button(str(R.string.study_take_exam), locked, primary = true) {
                        if (session.play(GameAction.BeginFormalBattle(encounter))) dismiss()
                    }
                }
            }
            showPanel(panel.view, if (single) u(1322) else width, if (single) u(805) else height)
            return
        }
        if (lessons != null) {
            session.stopStudySeries()
            lessons = null
        }
        if (shop != null) {
            shop.scale = scale
            shop.render(game, locked, notice, serviceBackLabel(), ::returnFromConversationPage, ::dismiss)
            showPanel(shop.view, width, height)
            return
        }
        val trials = game.exploration.sealTrials
        if (service == NpcService.SEAL_TRIALS && trials != null && trials.ready && trials.opened) {
            val seals = sealSheet(game.exploration, trials, locked, notice, serviceBackLabel(), ::returnFromConversationPage) {
                if (session.play(GameAction.BeginFormalBattle(it))) dismiss()
            }
            showPanel(seals, minOf(width, u(1630)), height)
            return
        }
        val body = column()
        fun changePage(next: Page) {
            page = next
            notice = null
            draw(game, locked = false, scrollOffset = 0)
        }
        when (val current = page) {
            Page.Interaction -> body.interactionChoices(game.exploration, locked) { changePage(it) }
            Page.InspectNpc -> body.inspectNpc(game.exploration)
            Page.ChallengeNpc -> body.challengeNpc(game, locked)
            Page.NpcLocalTopic -> game.exploration.dialogue?.npc?.localTopic?.let { topic ->
                body.line(topic.label, 17f)
                body.line(topic.text)
                if (topic.beforeChallenge) {
                    body.button(context.getString(R.string.npc_question_challenge), locked) { changePage(Page.ChallengeNpc) }
                }
            }
            Page.Conversation -> body.conversation(game.exploration, locked) { changePage(it.page(game.exploration)) }
            is Page.Service -> {
                notice?.let { body.put(label(it, 34, JADE), top = 10) }
                body.service(current.service, game, locked) { sect -> changePage(Page.ConfirmSect(sect)) }
            }
            is Page.Shop -> return
            is Page.ConfirmSect -> {
                body.put(label(str(R.string.choose_sect, current.sect.name), 58, GOLD, Gravity.CENTER), top = 27)
                val place = game.exploration.locations.firstOrNull { it.id == npc.locationId }?.name
                body.put(label(listOfNotNull(npc.name, place).joinToString(" · "), 37, IVORY, Gravity.CENTER), top = 25)
                body.put(label(str(R.string.sect_choice_once), 36, CORAL, Gravity.CENTER), top = 22)
                body.put(row().apply {
                    share(action(str(R.string.return_to_training), !locked) { changePage(Page.Service(NpcService.TRAINING)) })
                    share(action(str(R.string.confirm_join_sect, current.sect.name), !locked, true) {
                        page = Page.Service(NpcService.TRAINING)
                        session.play(GameAction.JoinSect(npc.id, current.sect.id))
                    }, start = 23)
                }, top = 42)
            }
        }
        if (service != null && service != NpcService.HOUSEWORK && service != NpcService.EXCHANGE) {
            val right = ScrollView(context)
            serviceScroll = right
            val sheet = serviceSheet(game.exploration, service, str(service.label()), body, serviceBackLabel(),
                locked, right, ::returnFromConversationPage)
            val tall = service == NpcService.TRAINING || service == NpcService.SECT || service == NpcService.TRIAL
            showPanel(sheet, minOf(width, u(if (tall) 1450 else 1380)), minOf(height, u(if (tall) 862 else 768)))
            if (y > 0) right.post { right.scrollTo(0, y) }
            return
        }
        if (scroller.parent == null) dialog?.setContentView(scroller)
        val exchange = page == Page.Service(NpcService.EXCHANGE)
        val challenge = page == Page.ChallengeNpc
        if (page is Page.Service || challenge || page == Page.InspectNpc || page == Page.NpcLocalTopic) {
            val back = if (page is Page.Service) serviceBackLabel() else R.string.return_to_interaction
            val destination = if (page is Page.Service) serviceParent else Page.Interaction
            val previous = action(str(back), !locked) { changePage(destination) }
            val primary = body.getChildAt(body.childCount - 1)?.takeIf { it.isClickable && (challenge || exchange) }
            if (primary != null) {
                body.removeView(primary)
                body.put(row().apply {
                    share(previous)
                    share(primary, start = 22)
                }, top = 35)
            } else body.put(previous, top = 24)
        }
        val sheet = column().apply {
            border(R.drawable.jade_sheet)
            setPadding(u(16), u(16), u(16), u(16))
            when (val current = page) {
                Page.Interaction -> {
                    put(floatingTitle(npc.name, ::dismiss))
                    body.setPadding(u(17), u(15), u(17), u(6))
                    put(body)
                }
                Page.Conversation, Page.InspectNpc -> {
                    put(npcCard(npc.id, npc.name, body, current == Page.Conversation, ::returnFromConversationPage))
                }
                else -> {
                    val title = when {
                        current is Page.ConfirmSect -> str(R.string.jade_confirm_join)
                        challenge -> str(R.string.jade_battle_title)
                        exchange -> str(R.string.jade_trade_title, npc.name)
                        current is Page.Service -> npc.name + " · " + str(current.service.label())
                        else -> npc.name
                    }
                    val mark = when {
                        challenge -> R.drawable.jade_challenge
                        exchange -> R.drawable.jade_swap
                        else -> R.drawable.jade_scroll
                    }
                    put(sheetTitle(title, mark, ::returnFromConversationPage))
                    body.setPadding(u(46), u(20), u(46), u(29))
                    put(body)
                }
            }
        }
        scroller.removeAllViews()
        scroller.addView(sheet, MATCH_PARENT, WRAP_CONTENT)
        dialog?.window?.placeNpcPanel(sheet, npc.id, compact, scroller)
        scroller.post { scroller.scrollTo(0, y) }
    }

    private fun showPanel(content: View, width: Int, height: Int) {
        if (content.parent == null) dialog?.setContentView(content)
        dialog?.window?.apply {
            attributes = attributes.apply {
                gravity = Gravity.CENTER
                x = 0
                y = 0
            }
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.60f)
            setLayout(width, height)
        }
    }

    private fun Window.placeNpcPanel(body: LinearLayout, id: String, compact: Boolean, scroller: NpcScroll) {
        val layout = attributes
        val frame = Rect().also(map::getWindowVisibleDisplayFrame)
        val safe = map.screenBounds().apply { if (!intersect(frame)) set(frame) }
        val gap = context.dp(8)
        safe.inset(gap, gap)
        val talk = page == Page.Conversation
        val stick = joystick.screenBounds()
        val start = if (talk) minOf(stick.right + gap, safe.left + safe.width() / 4) else safe.left
        val width = when {
            compact -> maxOf(u(500), 3 * target(126) + u(96))
            talk -> safe.right - start - u(22)
            page is Page.ConfirmSect -> u(1114)
            page == Page.InspectNpc -> u(1330)
            page == Page.ChallengeNpc || page == Page.Service(NpcService.EXCHANGE) -> u(972)
            page == Page.Service(NpcService.HOUSEWORK) -> u(1080)
            else -> u(1450)
        }
        val inset = if (compact) u(24) else 0
        val bodyWidth = minOf(width, safe.width() - inset * 2)
        body.measure(MeasureSpec.makeMeasureSpec(bodyWidth, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        layout.width = bodyWidth + inset * 2
        layout.height = minOf(body.measuredHeight, safe.height())
        val anchor = if (compact) map.npcAnchor(id) else null
        val placement = when {
            anchor != null -> interactionBounds(anchor, safe, layout.width, layout.height, gap)
            talk -> Rect(start, safe.bottom - layout.height, start + layout.width, safe.bottom)
            else -> null
        }
        scroller.pointAt(placement, anchor?.bounds, inset)
        // Map anchors use absolute screen coordinates, even with a right-to-left system locale.
        @Suppress("RtlHardcoded")
        layout.gravity = if (placement == null) Gravity.CENTER else Gravity.TOP or Gravity.LEFT
        layout.x = if (placement == null) 0 else placement.left - frame.left
        layout.y = if (placement == null) 0 else placement.top - frame.top
        if (compact || talk) layout.flags = layout.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
        else {
            layout.flags = layout.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            layout.dimAmount = .51f
        }
        attributes = layout
    }

    private fun interactionBounds(anchor: TownMapView.NpcAnchor, safe: Rect, width: Int, height: Int, gap: Int): Rect {
        val sprite = anchor.bounds
        val stick = joystick.screenBounds()
        val x = (sprite.centerX() - width / 2).coerceIn(safe.left, safe.right - width)
        val top = minOf(safe.top + target(142), safe.bottom - height)
        val y = (sprite.centerY() - height / 2).coerceIn(top, safe.bottom - height)
        fun panelAt(left: Int, top: Int) = Rect(left, top, left + width, top + height)
        val right = panelAt(sprite.right + gap, y)
        val left = panelAt(sprite.left - gap - width, y)
        val preferLeft = anchor.playerX > sprite.centerX() + gap ||
            (kotlin.math.abs(anchor.playerX - sprite.centerX()) <= gap && sprite.centerY() >= safe.centerY() - u(80))
        val sides = if (preferLeft) listOf(left, right) else listOf(right, left)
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
        val npc = exploration.dialogue?.npc
        if (npc != null && session.state?.contentVersion == PlatinumContent.VERSION) {
            val number = com.baijin.game.core.platinumNumber(npc.id) ?: return
            put(commonActions(locked, {
                dismiss()
                panels.town.talk(number)
            }, {
                if (number != 125) dismiss()
                panels.battle.showInspection(npc.name, session.inspection(number))
            }) {
                dismiss()
                panels.battle.confirmChallenge(npc.name) { session.challenge(number) }
            })
            if (NpcService.SHOP in npc.services) {
                put(npcService(if (number == 11) "典当" else "买卖", R.drawable.jade_coin, locked) {
                    dismiss()
                    panels.town.shop(number)
                })
            }
            if (NpcService.TRAINING in npc.services || NpcService.PUBLIC_STUDY in npc.services) {
                put(npcService(panels.lessons.teacherService(number), R.drawable.jade_book, locked) {
                    dismiss()
                    panels.lessons.teacher(number)
                })
            }
            return
        }
        put(commonActions(locked, ::startConversation, { openPage(Page.InspectNpc) }) {
            openPage(if (npc?.localTopic?.beforeChallenge == true) Page.NpcLocalTopic else Page.ChallengeNpc)
        })
        npc?.localTopic?.let { topic ->
            put(npcService(topic.label, R.drawable.jade_scroll, locked) { openPage(Page.NpcLocalTopic) })
        }
        npc?.services.orEmpty().forEach { service ->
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
                val label = if (service == NpcService.SHOP && exploration.shop?.offersPurchases == false)
                    R.string.shop_sell else service.label()
                if (childCount > 1) rule()
                val mark = when (service) {
                    NpcService.FOOD -> R.drawable.jade_bowl
                    NpcService.EXCHANGE -> R.drawable.jade_swap
                    NpcService.SHOP -> R.drawable.jade_coin
                    NpcService.TRAINING, NpcService.PUBLIC_STUDY -> R.drawable.jade_lotus
                    else -> R.drawable.jade_scroll
                }
                put(npcService(str(label), mark, locked) { openPage(service.page(exploration)) })
            }
        }
    }

    private fun LinearLayout.inspectNpc(exploration: Exploration) {
        exploration.dialogue?.npc?.description?.let { put(label(it, 36, display = false)) }
        val profile = exploration.npcChallenge?.opponent ?: return
        val stats = profile.challengeStats(exploration.items)
        rule(GOLD, top = 26)
        fun pair(a: String, v: Int, b: String, w: Int, vitals: Boolean = false, rate: Boolean = false) {
            put(row(67).apply {
                if (vitals) symbol(R.drawable.jade_heart, CORAL, 37)
                share(label(a, 34, MUTED), start = 10)
                put(label(v.toString() + if (rate) "%" else "", 38, if (vitals) CORAL else GOLD), WRAP_CONTENT)
                put(View(context).apply { setBackgroundColor(0x8859726B.toInt()) }, u(2), u(42), start = 34)
                if (vitals) symbol(R.drawable.jade_lotus, JADE, 37, 26)
                share(label(b, 34, MUTED), start = if (vitals) 10 else 36)
                put(label(w.toString(), 38, if (vitals) JADE else GOLD), WRAP_CONTENT)
            })
        }
        pair(str(R.string.jade_health_max), profile.maxHealth, str(R.string.jade_inner_max), profile.maxInnerPower, vitals = true)
        pair(str(R.string.strength), profile.strength, str(R.string.agility), profile.agility)
        val defense = stats?.defense ?: profile.defense
        pair(str(R.string.jade_base_parry), defense.baseParryPercent, str(R.string.equipment_protection), defense.protection, rate = true)
        if (stats != null) {
            pair(str(R.string.insight), stats.profile.insight, str(R.string.constitution), stats.profile.constitution)
            line("武艺第 ${stats.martialTier} 档 · 出手第 ${stats.attackTier} 档 · 普攻威力 ${stats.power}")
            val equipment = stats.equipmentNames.joinToString("、")
            line(if (stats.hasSword) equipment else "${str(R.string.npc_unarmed)} · $equipment")
            return
        }
        val weapon = profile.weaponType?.label() ?: R.string.npc_unarmed
        put(stamp(str(R.string.npc_weapon, str(weapon))), WRAP_CONTENT, top = 12)
        if (profile.equipmentIds.isNotEmpty()) {
            val names = profile.equipmentIds.mapNotNull { id -> exploration.items.firstOrNull { it.id == id }?.name }
            line(context.getString(R.string.npc_gear, names.joinToString("、")))
        }
        profile.move?.let { line(context.getString(R.string.npc_move, it.name)) }
    }

    private fun LinearLayout.challengeNpc(game: SaveSlot.ReadResult.Available, locked: Boolean) {
        val exploration = game.exploration
        val challenge = exploration.npcChallenge ?: return
        val npc = exploration.dialogue?.npc ?: return
        challenge.demonstration?.let { line(it); return }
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
        put(label(str(R.string.npc_challenge_confirm, npc.name), 41, IVORY, Gravity.CENTER).apply {
            minimumHeight = u(124)
        })
        exploration.challengeImpact()?.let { impact ->
            line("胜后可放过或击杀。放过后仍可往来。本场没有经验或战利品。")
            line(context.getString(R.string.disposition_impact, npc.name, checkNotNull(challenge.defeatDisposition).reputationLoss))
            line(impact)
        }
        val first = exploration.npcFirstVictory
        val title = when {
            first?.reward?.personalTrial == true -> "个人试艺"
            first?.separateChallenge == true -> "强敌挑战"
            else -> "正式交战"
        }
        if (first != null) {
            val reward = first.reward
            if (first.granted) {
                line("$title · 首胜奖励已结算，复战不再发放。")
            } else {
                val prizes = buildList {
                    if (reward.coins > 0) add("${reward.coins} 铜钱")
                    if (reward.items.isNotEmpty()) add(reward.items.entries.joinToString("、") { (id, count) ->
                        exploration.items.first { it.id == id }.name + " ×" + count
                    })
                }
                val separator = if (reward.items.size > 1) "\n" else "、"
                line("$title · 首胜可得 " + prizes.joinToString(separator), 17f)
                if (!first.unlocked) {
                    val seals = if (reward.minimumTokens == 0) "" else "并集齐 ${reward.minimumTokens} 枚不同信物"
                    line("完成试武交付${seals}后开放。普通交战不消耗首胜资格。")
                }
            }
        }
        notice?.let { line(it) }
        val extra = first?.takeIf { it.separateChallenge && it.reward.encounterId in exploration.formalBattleIds }
        button(if (first?.separateChallenge == true) "普通挑战" else context.getString(R.string.npc_challenge_begin),
            locked, primary = extra == null) {
            if (session.play(GameAction.BeginFormalBattle(challenge.id))) dismiss()
        }
        if (extra != null) {
            val label = when {
                !extra.granted -> title
                extra.reward.personalTrial -> "再次试艺"
                else -> "再战强敌"
            }
            button(label, locked, primary = true) {
                if (session.play(GameAction.BeginFormalBattle(extra.reward.encounterId))) dismiss()
            }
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
            if (block is ActionRequirement.HouseworkRetired || block is ActionRequirement.HouseworkHealth) {
                line(context.requirementText(block))
            }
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
            val ordered = services.sortedBy { it != continuation }
            ordered.chunked(3).forEach { group ->
                put(row().apply {
                    group.forEachIndexed { index, service ->
                        share(action(str(service.label()), !locked, service == continuation) {
                            openService(service)
                        }, start = if (index == 0) 0 else 18)
                    }
                }, top = 18)
            }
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
            }.forEach { view ->
                val objective = view.objective
                if (service == NpcService.HOUSEWORK && view.round?.stage == QuestStage.IN_PROGRESS &&
                    view.objectivePlace != null && view.acceptanceBlock !is ActionRequirement.NpcServicesClosed &&
                    objective?.housework != null && view.quest.settleOnObjective && !view.canCompleteHere) {
                    put(stamp(str(R.string.jade_in_progress)), WRAP_CONTENT)
                    objective.assignmentText?.let { put(label("「$it」", 37, display = false), top = 18) }
                    put(row(97).apply {
                        symbol(R.drawable.jade_pin, CORAL, 41)
                        share(label(str(R.string.jade_housework_step, view.objectivePlace.orEmpty(), objective.actionLabel,
                            checkNotNull(objective.housework).healthCost), 37, CORAL),
                            start = 20)
                    })
                    rule(GOLD)
                    val reward = view.quest.reward
                    put(row(85).apply {
                        put(label(str(R.string.jade_rewards_short), 34, MUTED), WRAP_CONTENT)
                        share(label(str(R.string.jade_coin_gain, reward.coins), 35, JADE, Gravity.CENTER))
                        share(label(str(R.string.jade_potential_gain, reward.potential), 35, JADE, Gravity.CENTER))
                        share(label(str(R.string.jade_exp_gain, reward.experience), 35, JADE, Gravity.END), 1.35f)
                    })
                    view.turnInBlock?.let { line(context.requirementText(it)) }
                } else questOffer(view, locked)
            }
            NpcService.COMMISSION -> exploration.quests.filter {
                it.quest.itemCommission && it.quest.giverNpcId == npcId
            }.forEach { questOffer(it, locked, exploration) }
            NpcService.MESSAGE_HINT -> messageHint(exploration, locked)
            NpcService.DELIVERY -> exploration.quests.filter {
                it.quest.deliverySceneId != null && (it.quest.giverNpcId == npcId || it.quest.turnInNpcId == npcId)
            }.forEach { questOffer(it, locked, exploration) }
            NpcService.FOOD, NpcService.SHOP -> error("Trade services open the shop page")
            NpcService.SECT -> sectArrangements(exploration, locked)
            NpcService.TRAINING -> training(game, locked, chooseSect)
            NpcService.PUBLIC_STUDY -> error("Public lessons use the course panel")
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
            }.forEach { questOffer(it, locked, exploration) }
            NpcService.HERBS -> line(context.getString(R.string.service_unavailable))
            NpcService.EXCHANGE -> {
                val exchange = exploration.exchange ?: return
                fun trade(item: ExchangeItem, cost: Boolean) {
                    put(row(134).apply {
                        put(label(str(if (cost) R.string.jade_give else R.string.jade_receive), 36, MUTED), WRAP_CONTENT)
                        put(itemImage(item.item), u(96), u(96), start = 39)
                        share(label(item.item.name, 38), start = 12)
                        put(label(str(R.string.inventory_stack_count, item.quantity), 38, if (cost) GOLD else JADE),
                            WRAP_CONTENT, start = 15)
                        if (cost) put(label(str(R.string.jade_available, item.available), 34,
                            if (item.quantity > item.available) CORAL else MUTED), WRAP_CONTENT, start = 44)
                    })
                }
                exchange.costs.forEach { trade(it, true); rule() }
                trade(exchange.reward, false)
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
                    put(serviceHeading(str(R.string.restitution_confirm), str(R.string.jade_fee_pending)))
                    put(label(str(R.string.restitution_incident, fee.name), 36).apply { mark(R.drawable.jade_flag, 41) }, top = 21)
                    val cost = fee.cost
                    put(payment(cost.item, cost.quantity, cost.available))
                    if (cost.available < cost.quantity) {
                        put(label(str(R.string.jade_trade_missing, cost.item.name), 34, CORAL), top = 15)
                    }
                    button(str(R.string.restitution_confirm), locked || cost.available < cost.quantity, primary = true) {
                        session.play(GameAction.PayRestitution(fee.eventId))
                    }
                }
            }
            NpcService.HERB_DISPUTE -> herbDisputeDetails(exploration, locked)
            NpcService.SEAL_TRIALS -> sealTrialDetails(exploration, locked)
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

    private fun NpcService.page(exploration: Exploration): Page = when (this) {
        NpcService.FOOD, NpcService.SHOP -> Page.Shop(JadeShop(context, session, selling = exploration.shop?.offersPurchases == false))
        else -> Page.Service(this)
    }

    private fun serviceBackLabel(): Int =
        if (serviceParent == Page.Interaction) R.string.return_to_interaction else R.string.return_to_dialogue

    private fun LinearLayout.training(
        game: SaveSlot.ReadResult.Available,
        locked: Boolean,
        chooseSect: (OpeningSectDefinition) -> Unit,
    ) {
        game.exploration.formalSectTraining?.let { enrollment ->
            val sect = enrollment.sect
            put(label(sect.name, 50, GOLD), top = 13)
            enrollment.enrollmentBlock?.let { put(label(context.requirementText(it), 36, CORAL), top = 25) }
            button(str(R.string.choose_sect, sect.name), locked || enrollment.enrollmentBlock != null, primary = true) {
                val host = dialog
                with(JadePrompt(context)) {
                    show(str(R.string.jade_confirm_join), positive = str(R.string.confirm_join_sect, sect.name),
                        width = 1114, content = {
                            put(label(str(R.string.choose_sect, sect.name), 58, GOLD, Gravity.CENTER))
                            put(label(str(R.string.formal_sect_join_confirmation), 37, IVORY, Gravity.CENTER), top = 28)
                            put(label(str(R.string.formal_sect_join_limit), 37, CORAL, Gravity.CENTER), top = 16)
                        }) {
                        if (host === dialog && host?.isShowing == true && page == Page.Service(NpcService.TRAINING)) {
                            session.play(GameAction.JoinFormalSect(sect.instructorNpcId, sect.id))
                        }
                    }
                }
            }
            return
        }
        val training = game.exploration.martialTraining
        trainingStatus(training, game.state.potential)
        game.exploration.innerInstruction?.let { put(instruction(it, locked, session), top = 20) }
        if (training.sectChoices.isNotEmpty()) {
            val choices = LinearLayout(context)
            training.sectChoices.forEach { sect ->
                choices.addView(action(str(R.string.choose_sect, sect.name), !locked) {
                    chooseSect(sect)
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = context.dp(6) })
            }
            put(choices, top = 14)
        }
        training.lessons.forEach { lesson ->
            rule(top = 18)
            put(row(128).apply {
                share(label(str(R.string.martial_art_level, lesson.art.name, lesson.level), 38))
                lesson.nextCost?.let { cost ->
                    val target = lesson.level + 1
                    val title = str(R.string.learn_martial_art, target, cost)
                    share(action(title, !locked && lesson.requirement == null, true) {
                        session.play(GameAction.LearnMartialArt(checkNotNull(npcId), lesson.art.id, target))
                    }, 1.38f, start = 13)
                }
            }, top = 12)
            lesson.requirement?.let { put(label(context.requirementText(it), 34, CORAL), top = 8) }
        }
    }

    private fun LinearLayout.trainingStatus(training: MartialTrainingView, potential: Int) {
        val sect = training.formalSectName ?: training.sect?.name ?: context.getString(R.string.no_sect)
        val applied = training.appliedUnarmedArt?.name ?: context.getString(R.string.no_applied_unarmed_art)
        put(serviceHeading(sect, end = str(R.string.jade_potential, potential)))
        put(label(str(R.string.applied_unarmed_art, applied), 35, MUTED), top = 18)
    }

    private fun LinearLayout.questOffer(view: QuestView, locked: Boolean, items: Exploration? = null) {
        val quest = view.quest
        val round = view.round
        val offered = !quest.assignOnDialogue && view.acceptanceBlock == null && quest.giverNpcId == npcId
        if (items != null) put(errand(view, items, offered))
        if (offered) {
            if (quest.sectDrill) {
                if (round != null) line(context.getString(R.string.drill_settled))
                line(quest.objectives.single().name)
            }
            if (items == null && (quest.reward.coins > 0 || quest.reward.potential > 0 || quest.reward.experience > 0)) {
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
        if (items == null || round == null || round.stage == QuestStage.TURNED_IN ||
            view.acceptanceBlock is ActionRequirement.NpcServicesClosed) {
            questStatus(view)
        } else {
            if (quest.dialogueItemDelivery) view.objective?.let { line(it.name) }
            view.turnInBlock?.let { put(label(context.requirementText(it), 34, CORAL), top = 15) }
        }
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
        questDescription(view) { line(it) }
    }

    fun questDescription(view: QuestView, fromJournal: Boolean = false, line: (String) -> Unit) {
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
                    if (fromJournal && view.turnInBlock != null) {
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
            QuestStage.IN_PROGRESS -> view.objective?.housework?.let { task ->
                context.getString(R.string.jade_housework_step, view.objectivePlace, view.objective?.actionLabel, task.healthCost)
            } ?: context.getString(R.string.quest_in_progress, view.objective?.actionLabel, view.objectivePlace)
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
        if (view.round?.stage == QuestStage.IN_PROGRESS && !view.quest.settleOnObjective && view.objectivePlace != view.turnInPlace) {
            line(context.getString(R.string.quest_turn_in_place, view.turnInPlace))
        }
        if (view.round?.stage == QuestStage.TURNED_IN) {
            view.acceptanceBlock?.takeUnless { it == ActionRequirement.QuestAlreadyTurnedIn }
                ?.let { line(context.requirementText(it)) }
            if (view.acceptanceBlock == null) line(context.getString(R.string.quest_another_round, view.giverPlace))
        }
    }

    private fun LinearLayout.line(value: String, size: Float = 15f) {
        val title = size >= 17f
        put(label(value, if (title) 40 else 35, if (title) GOLD else IVORY, display = title).apply {
            setLineSpacing(u(5).toFloat(), 1f)
        }, top = if (childCount == 0) 0 else 15)
    }

    private fun LinearLayout.pursuitDetails(view: PursuitView) {
        if (view.status == PursuitStatus.ACTIVE && view.round != null) put(pursuitCard(view))
        else pursuitDescription(view) { line(it) }
    }

    fun pursuitDescription(view: PursuitView, line: (String) -> Unit) {
        view.round?.let { round ->
            line(context.getString(R.string.pursuit_target, round.tier, view.targetName, view.placeName))
            line(context.getString(R.string.pursuit_rewards, round.experience, round.potential))
            line(context.pursuitCoins(round))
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

    fun herbDescription(exploration: Exploration): String {
        val view = checkNotNull(exploration.herbDispute)
        return when (view.stage) {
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
    }

    private fun LinearLayout.herbDisputeDetails(exploration: Exploration, locked: Boolean) {
        val view = exploration.herbDispute ?: return
        if (view.physicianHere && view.stage == HerbDisputeStage.HEARD && view.canReport && !view.constableGone) {
            put(serviceHeading(str(R.string.jade_herbs_choice)))
            put(label(str(R.string.jade_herbs_evidence, view.carrier), 35, IVORY, display = false).apply {
                setLineSpacing(u(9).toFloat(), 1f)
            }, top = 21)
            put(label(str(R.string.jade_herbs_report_tip), 34, CORAL), top = 25)
            put(row().apply {
                share(action(str(R.string.herb_dispute_back), !locked) {
                    session.play(GameAction.ChooseHerbDispute(HerbDisputeChoice.BACK_PHYSICIAN))
                })
                share(action(str(R.string.herb_dispute_report), !locked) {
                    session.play(GameAction.ChooseHerbDispute(HerbDisputeChoice.REPORT))
                }, start = 14)
            })
            return
        }
        put(serviceHeading(str(R.string.jade_herbs_case)))
        put(label(herbDescription(exploration), 37, IVORY, display = false), top = 24)
        if (view.physicianHere && view.stage == null) button(context.getString(R.string.herb_dispute_begin), locked, primary = true) {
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

    private fun LinearLayout.sealTrialDetails(exploration: Exploration, locked: Boolean) {
        sealDescription(exploration, { line(it) }) { label, action ->
            button(label, locked, primary = action == GameAction.OpenSealTrials) {
                if (session.play(action) && action is GameAction.BeginFormalBattle) dismiss()
            }
        }
    }

    fun sealDescription(exploration: Exploration, line: (String) -> Unit, offer: (String, GameAction) -> Unit = { _, _ -> }) {
        val view = exploration.sealTrials ?: return
        if (!view.ready) {
            line(context.getString(R.string.exploration_trial_required))
            return
        }
        if (!view.opened) {
            offer(context.getString(R.string.seal_trials_open), GameAction.OpenSealTrials)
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
            if (entry.encounterId in exploration.formalBattleIds) {
                offer(entry.name, GameAction.BeginFormalBattle(entry.encounterId))
            }
        }
    }

    private fun LinearLayout.button(label: String, locked: Boolean, primary: Boolean = false, click: () -> Unit) {
        put(action(label, !locked, primary, click), top = 16)
    }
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

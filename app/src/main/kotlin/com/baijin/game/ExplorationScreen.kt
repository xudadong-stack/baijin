package com.baijin.game

import com.baijin.game.core.ExplorationPosture

import com.baijin.game.core.PlatinumContent
import com.baijin.game.core.PlatinumChore

import android.app.Dialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ScrollView
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Direction
import com.baijin.game.core.Ending
import com.baijin.game.core.FinaleProgress
import com.baijin.game.core.FinaleSite
import com.baijin.game.core.FinaleView
import com.baijin.game.core.FishingCatch
import com.baijin.game.core.GameAction
import com.baijin.game.core.GateChoice
import com.baijin.game.core.HouseworkRun
import com.baijin.game.core.QuestStage
import com.baijin.game.core.SealActivity
import com.baijin.game.core.content.LandmarkKind

internal fun Context.gateChoiceText(choice: GateChoice): String = getString(when (choice) {
    GateChoice.PUBLISH_RECORD -> R.string.finale_publish
    GateChoice.SEAL_NAMES -> R.string.finale_seal_names
})

private fun Ending.texts() = when (this) {
    Ending.PUBLIC_RECORD -> R.string.finale_ending_public_name to R.string.finale_ending_public
    Ending.RESTITUTION -> R.string.finale_ending_restitution_name to R.string.finale_ending_restitution
    Ending.GATE_ARCHIVE -> R.string.finale_ending_archive_name to R.string.finale_ending_archive
}

internal fun Context.endingText(progress: FinaleProgress): String? {
    val (name, story) = progress.ending?.texts() ?: return null
    val text = getString(name) + " · " + getString(R.string.finale_completed) + "\n" + getString(story)
    val time = progress.firstWinGameTime ?: return text
    return "$text\n${getString(R.string.finale_first_win_time, time)}"
}

internal class ExplorationScreen(context: Context, private val session: GameSession, root: View) : JadeLayout(context) {
    private val size = fitScreen(root)
    private val wide = size.first > size.second * 2
    val view = FrameLayout(context)
    private val map = TownMapView(context).apply { id = R.id.town_map }
    private val movementHandler = Handler(Looper.getMainLooper())
    private var heldDirection: Direction? = null
    private val stepWhileHeld = object : Runnable {
        override fun run() {
            val direction = heldDirection ?: return
            val delay = when (session.screen) {
                is GameSession.Screen.Exploring -> when {
                    map.isWalking -> ANIMATION_POLL_MS
                    !moveOrInteract(direction) -> return
                    else -> WalkCycle.STEP_INTERVAL_MS
                }
                is GameSession.Screen.Saving -> SAVE_POLL_MS
                else -> return
            }
            if (heldDirection == direction) movementHandler.postDelayed(this, delay)
        }
    }
    private val joystick = VirtualJoystickView(context).apply {
        onDirectionChanged = ::holdDirection
        onStep = { if (!map.isWalking) moveOrInteract(it) }
    }
    private val sceneName = label("", 38)
    private val navigationHint = label("", 33, MUTED, display = false)
    private val homeBag = shortcut(R.string.inventory, R.drawable.jade_pack).apply { id = R.id.open_inventory }
    private val homeQuests = shortcut(R.string.quests, R.drawable.jade_scroll).apply { id = R.id.open_quests }
    private val homeMartialArts = shortcut(R.string.martial_arts, R.drawable.jade_book)
    private val homeCharacter = shortcut(R.string.character, R.drawable.jade_man).apply { id = R.id.open_character }
    private val homeMenu = shortcut(R.string.menu, R.drawable.jade_menu).apply {
        id = R.id.return_to_menu
        setOnClickListener { releaseMovement(); session.returnToMenu() }
    }
    private val shortcuts = listOf(homeBag, homeQuests, homeMartialArts, homeCharacter, homeMenu)
    private val homeActions = row().apply {
        border(R.drawable.jade_toolbar)
        shortcuts.forEachIndexed { index, item ->
            if (index > 0) put(View(context).apply { setBackgroundColor(0xA0BFA771.toInt()) }, maxOf(1, u(2)), u(50))
            share(item, if (item === homeMenu) 1.28f else 1f)
        }
    }
    private var shownBattleId: String? = null
    private var battleReport: Dialog? = null
    private val notice = label("", 35, display = false).apply {
        id = R.id.action_notice
        maxWidth = u(780)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val retry = action(str(R.string.retry_save), true, true) { session.retrySave() }.apply { id = R.id.retry_save }
    private val feedback = row(112).apply {
        border(R.drawable.jade_toolbar)
        setPadding(u(32), u(14), u(32), u(14))
        put(notice, WRAP_CONTENT, weight = 1f)
        put(retry, u(234), start = 20)
    }
    private val work = action("", true, true) {}.apply {
        id = R.id.do_housework
        minimumWidth = u(340)
        setPadding(u(65), u(12), u(65), u(12))
    }
    private val bottomActions = column().apply {
        gravity = Gravity.END
        put(feedback, WRAP_CONTENT)
        put(work, WRAP_CONTENT, top = 20)
    }
    private val labor = row().apply {
        border(R.drawable.jade_toolbar)
        setPadding(u(42), u(20), u(26), u(20))
        isClickable = true
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val well = JadeWell(context, scale) { releaseMovement(); session.drink() }
    private val panels = PlatinumPanels(context, session)
    private val questDialogs = QuestDialogs(context, session, map, joystick, panels)
    private var sceneId: String? = null
    private val menu = JadeMenu(context, session, map, questDialogs, panels)
    private val inventoryDialog = InventoryDialog(context, session, panels)
    private var playingFishing: GameSession.Screen.PlayingFishing? = null
    private var fishingResult: Dialog? = null

    init {
        map.onNpcTap = ::openNpcInteraction
        view.addView(map, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val font = context.resources.configuration.fontScale
        val toolbarWidth = minOf((size.first * .61f).toInt(), (u(if (wide) 949 else 886) * maxOf(1f, font)).toInt())
        val hintWidth = size.first - toolbarWidth - u(112)
        val hint = row().apply {
            border(R.drawable.jade_hint)
            minimumWidth = minOf(hintWidth, u(363))
            minimumHeight = target(112)
            setPadding(u(30), u(8), u(30), u(8))
            symbol(R.drawable.jade_pin, GOLD, 48)
            put(column().apply {
                sceneName.maxWidth = hintWidth - u(132)
                navigationHint.maxWidth = sceneName.maxWidth
                put(sceneName, WRAP_CONTENT)
                put(navigationHint, WRAP_CONTENT, top = 5)
            }, WRAP_CONTENT, start = 22)
        }
        view.addView(hint, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.START).apply {
            marginStart = u(33)
            topMargin = u(26)
        })
        view.addView(homeActions, FrameLayout.LayoutParams(toolbarWidth, WRAP_CONTENT, Gravity.END).apply {
            marginEnd = u(33)
            topMargin = u(26)
        })
        val diameter = context.dp(112)
        view.addView(joystick, FrameLayout.LayoutParams(diameter, diameter, Gravity.BOTTOM or Gravity.START).apply {
            marginStart = context.dp(12)
            bottomMargin = context.dp(12)
        })
        joystick.addOnLayoutChangeListener { _, _, _, right, _, _, _, _, _ ->
            map.stickRight = right
        }
        view.addView(bottomActions, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
            marginStart = context.dp(132)
            marginEnd = u(34)
            bottomMargin = u(35)
        })
        view.addView(well.view, FrameLayout.LayoutParams(well.width, MATCH_PARENT, Gravity.END).apply {
            topMargin = u(167)
            bottomMargin = u(29)
            marginEnd = u(34)
        })
        view.addView(labor, FrameLayout.LayoutParams(minOf(size.first - u(80), u(1220)), WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = u(33) })
        homeActions.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, _ ->
            map.topControlsBottom = bottom
            val params = well.view.layoutParams as FrameLayout.LayoutParams
            val below = maxOf(u(167), bottom + u(16))
            if (params.topMargin != below) {
                params.topMargin = below
                well.view.layoutParams = params
            }
        }
    }

    private fun shortcut(title: Int, image: Int) = label(str(title), 37, align = Gravity.CENTER).apply {
        minimumHeight = target(112)
        minimumWidth = context.dp(48)
        setPadding(u(18), u(4), u(13), u(4))
        mark(image, 42, gap = 9)
        interactive {}
    }

    private fun showWork(run: HouseworkRun?, health: Int) {
        labor.visibility = if (run == null) View.GONE else View.VISIBLE
        if (run == null) return
        releaseMovement()
        map.finishStep()
        labor.removeAllViews()
        val number = run.index + 1
        val total = run.task.steps.size
        with(labor) {
            share(column().apply {
                put(row().apply {
                    share(label(str(R.string.housework_title, run.objective.actionLabel, number, total), 39, GOLD).apply {
                        mark(when (run.objective.id) {
                            "sweep" -> R.drawable.jade_broom
                            "fetch_water" -> R.drawable.jade_pail
                            else -> R.drawable.jade_scroll
                        }, 40)
                    })
                    put(label(str(R.string.housework_health, health, health - run.task.healthCost), 34, MUTED), WRAP_CONTENT)
                })
                put(label(run.cue, 37, display = false), top = 8)
                put(gauge(JADE, number, total), height = u(12), top = 15)
            })
            put(action(str(R.string.housework_stop), true) { session.stopHousework() }.apply {
                id = R.id.stop_housework
            }, u(228), start = 40)
        }
    }

    fun render(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture, locked: Boolean,
               message: String?, canRetry: Boolean) {
        val scene = game.exploration.scene
        if (sceneId != scene.id) {
            if (!BlenderTownArtwork.sharesStreetMap(sceneId, scene.id)) releaseMovement()
            sceneId = scene.id
            sceneName.text = scene.name
        }
        val platinum = game.state.contentVersion == PlatinumContent.VERSION
        val working = platinum && game.state.platinum.housework.working != null
        val run = session.housework
        val nearby = game.exploration.quests.firstOrNull { quest ->
            quest.round?.stage == QuestStage.IN_PROGRESS && quest.objective?.housework != null &&
                game.exploration.locations.any { it.id == quest.objective?.locationId &&
                    it.objectTile?.isAdjacentTo(game.state.position.tile) == true }
        }?.objective
        navigationHint.text = when {
            run != null -> str(R.string.housework_busy, run.objective.actionLabel)
            nearby != null -> str(R.string.housework_contact, nearby.actionLabel, checkNotNull(nearby.housework).healthCost)
            game.exploration.dialogue != null || game.exploration.finale?.site == FinaleSite.ARENA -> str(R.string.npc_touch_hint)
            scene.indoors -> str(R.string.room_exit_hint)
            else -> str(R.string.town_explore_hint)
        }
        val overlay = if (game.exploration.wellHere && run == null) well.width + u(68) else 0
        val params = bottomActions.layoutParams as FrameLayout.LayoutParams
        if (params.marginEnd != overlay + u(34)) {
            params.marginEnd = overlay + u(34)
            bottomActions.layoutParams = params
        }
        map.show(game.state, game.exploration, posture, run?.direction)
        showWork(run, game.state.character.health)
        // Display the complete saved response and item list once, including items that did not fit.
        val receipt = game.state.lastSparring
        val report = message != null && message == game.state.platinum.lastResult &&
            receipt?.sparedNotice == message && !canRetry
        if (report && !locked && shownBattleId != receipt.boutId) {
            shownBattleId = receipt.boutId
            releaseMovement()
            battleReport?.dismiss()
            battleReport = JadePrompt(context).show("战果", message, mark = R.drawable.jade_challenge)
        }
        notice.text = if (canRetry && overlay > 0) str(R.string.jade_retry_message) else message.orEmpty()
        notice.setTextColor(if (canRetry) CORAL else IVORY)
        if (message != null) notice.mark(if (canRetry) R.drawable.jade_alert else R.drawable.jade_scroll,
            44, if (canRetry) CORAL else GOLD)
        feedback.visibility = if (message == null || report) View.GONE else View.VISIBLE
        retry.visibility = if (canRetry) View.VISIBLE else View.GONE
        if (canRetry || working) releaseMovement()
        if (canRetry) panels.town.suspendWork() else if (working && !locked) resumeWork()
        joystick.visibility = if (run == null && !working) View.VISIBLE else View.INVISIBLE
        joystick.available(!canRetry && !working && run == null)
        shortcuts.forEach {
            it.isEnabled = !locked && !working && run == null
            it.alpha = if (canRetry || working || run != null) .52f else 1f
        }
        work.available(!locked)
        work.visibility = View.GONE
        var workIcon = R.drawable.jade_scroll
        var waiting = false
        game.exploration.gathering?.let { gathering ->
            waiting = gathering.remainingTime > 0
            workIcon = when {
                waiting -> R.drawable.jade_clock
                gathering.kind == LandmarkKind.FISHING -> R.drawable.jade_fish
                else -> R.drawable.jade_lotus
            }
            work.text = when {
                gathering.remainingTime > 0 -> context.getString(R.string.gathering_rest, gathering.remainingTime)
                gathering.kind == LandmarkKind.FISHING -> context.getString(R.string.fishing, gathering.healthCost)
                else -> context.getString(R.string.gather_herbs)
            }
            work.visibility = View.VISIBLE
            work.setOnClickListener { releaseMovement(); session.play(GameAction.Gather()) }
        }
        game.exploration.sealTrials?.activity?.let { activity ->
            work.setText(if (activity == SealActivity.VERIFY) R.string.seal_verify else R.string.seal_clue)
            work.visibility = View.VISIBLE
            work.setOnClickListener { releaseMovement(); session.play(GameAction.ActAtSealSite(activity)) }
        }
        game.exploration.hiddenBook?.let { book ->
            if (book.requirement != ActionRequirement.BookAlreadyTaken) {
                work.setText(R.string.study_take_book)
                work.visibility = View.VISIBLE
                work.setOnClickListener {
                    releaseMovement()
                    if (platinum) panels.town.claimBook(book.itemId) else session.play(GameAction.TakeHiddenBook(book.itemId))
                }
            }
        }
        game.exploration.finale?.takeIf { it.site != null }?.let { finale ->
            work.setText(when (finale.site) {
                FinaleSite.CHOICE -> R.string.finale_choice
                else -> if (finale.progress.ending == null) R.string.finale_begin else R.string.finale_ending
            })
            work.visibility = View.VISIBLE
            work.setOnClickListener { releaseMovement(); showFinale(finale) }
        }
        game.exploration.quests.firstOrNull { it.canCompleteHere && it.objective?.locationId != null && it.objective?.housework == null }
            ?.let { quest ->
                val objective = checkNotNull(quest.objective)
                val round = checkNotNull(quest.round)
                workIcon = R.drawable.jade_scroll
                work.text = objective.actionLabel
                work.visibility = View.VISIBLE
                work.setOnClickListener {
                    releaseMovement()
                    session.play(GameAction.CompleteQuestObjective(quest.quest.id, objective.id, round.number))
                }
            }
        if (platinum) panels.site(game.exploration.currentLocation?.id) { name, icon, perform ->
            workIcon = icon
            work.text = name
            work.visibility = View.VISIBLE
            work.setOnClickListener { releaseMovement(); perform() }
        }
        if (work.visibility == View.VISIBLE) {
            val ink = 0xFF213B35.toInt()
            work.mark(workIcon, 46, if (waiting) GOLD else ink)
            work.border(if (waiting) R.drawable.jade_toolbar else R.drawable.jade_primary)
            work.setTextColor(if (waiting) IVORY else ink)
        }
        if (run != null || working) {
            well.view.visibility = View.GONE
            bottomActions.visibility = View.GONE
        } else {
            bottomActions.visibility = View.VISIBLE
            well.render(game, locked)
        }
        homeCharacter.setOnClickListener { releaseMovement(); menu.show(MenuPage.CHARACTER, game, posture) }
        homeBag.setOnClickListener { releaseMovement(); inventoryDialog.show(game, view) }
        homeQuests.setOnClickListener { releaseMovement(); menu.show(MenuPage.QUESTS, game, posture) }
        homeMartialArts.setOnClickListener { releaseMovement(); menu.show(MenuPage.ARTS, game, posture) }
        if (canRetry) {
            menu.dismiss()
            inventoryDialog.dismiss()
            questDialogs.dismiss()
        }
        menu.render(game, posture, locked)
        inventoryDialog.render(game, locked, message)
        questDialogs.render(game, locked, if (!locked || canRetry) message else null)
    }

    fun handleInteractionKey(event: KeyEvent): Boolean {
        if (playingFishing != null && (event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT ||
                event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_ESCAPE)) return true
        if (session.housework != null && event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == KeyEvent.ACTION_UP) session.stopHousework()
            return true
        }
        if (session.housework != null && event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) return true
        if (event.keyCode != KeyEvent.KEYCODE_ENTER && event.keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) return false
        if (!view.hasWindowFocus()) return false
        val game = (session.screen as? GameSession.Screen.Exploring)?.game ?: return false
        if (game.state.contentVersion == PlatinumContent.VERSION && work.isShown) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && work.isEnabled) work.performClick()
            return true
        }
        val sealActivity = game.exploration.sealTrials?.activity
        val book = game.exploration.hiddenBook?.takeUnless { it.requirement == ActionRequirement.BookAlreadyTaken }
        val finale = game.exploration.finale?.takeIf { it.site != null }
        if (game.exploration.dialogue == null && game.exploration.gathering == null && sealActivity == null && book == null && finale == null) return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
            val npcId = game.exploration.dialogue?.npc?.id
            if (npcId != null) {
                openNpcInteraction(npcId)
                return true
            }
            releaseMovement()
            map.finishStep()
            when {
                finale != null -> showFinale(finale)
                sealActivity != null -> session.play(GameAction.ActAtSealSite(sealActivity))
                book != null -> session.play(GameAction.TakeHiddenBook(book.itemId))
                else -> session.play(GameAction.Gather())
            }
        }
        return true
    }

    private fun moveOrInteract(direction: Direction): Boolean {
        if (session.housework != null) return false
        val game = (session.screen as? GameSession.Screen.Exploring)?.game ?: return false
        val target = game.state.position.tile.step(direction)
        if (game.state.contentVersion == PlatinumContent.VERSION) {
            val work = game.state.platinum.housework
            if (work.working != null) return false
            val chore = work.assigned
            if (chore != null) {
                val locationId = when (chore) {
                    PlatinumChore.SWEEP -> "town_granny_yard"
                    PlatinumChore.WATER -> "town_well"
                    PlatinumChore.FIREWOOD -> "town_firewood"
                }
                if (game.exploration.locations.any { it.objectTile == target && it.id == locationId }) {
                    releaseMovement()
                    map.finishStep()
                    panels.town.chore(chore)
                    return false
                }
            }
        }
        val contact = game.exploration.npcMarkers.firstOrNull { it.tile == target }
        if (contact != null) {
            openNpcInteraction(contact.id)
            return false
        }
        return session.move(direction)
    }

    private fun openNpcInteraction(npcId: String) {
        val game = session.inspectNpc(npcId) ?: return
        releaseMovement()
        map.finishStep()
        val finale = game.exploration.finale
        if (finale?.site == FinaleSite.ARENA) showFinale(finale) else questDialogs.interact(game)
    }

    private fun showFinale(finale: FinaleView) {
        when (finale.site) {
            FinaleSite.CHOICE -> with(JadePrompt(context)) {
                val recorded = finale.progress.choice
                val title = str(R.string.finale_choice_title)
                if (recorded != null) {
                    show(title, width = 1210, content = {
                        put(label(str(R.string.jade_recorded), 42, JADE, Gravity.CENTER).apply {
                            centerMark(R.drawable.jade_tick, 44, JADE)
                        }, top = 21)
                        put(label(context.gateChoiceText(recorded), 41, IVORY, Gravity.CENTER), top = 46)
                    })
                } else {
                    var selected: GateChoice? = null
                    show(title, positive = str(R.string.jade_choice_save), width = 1210, content = {
                        put(label(str(R.string.finale_choice_prompt), 40))
                        put(label(str(R.string.finale_choice_tip), 34, CORAL), top = 15)
                        val buttons = mutableMapOf<GateChoice, android.widget.TextView>()
                        fun select(choice: GateChoice) {
                            selected = choice
                            buttons.forEach { (key, view) ->
                                view.isSelected = key == selected
                                view.border(if (view.isSelected) R.drawable.jade_cell_on else R.drawable.jade_cell)
                                view.setTextColor(if (view.isSelected) GOLD else IVORY)
                                view.mark(if (view.isSelected) R.drawable.jade_tick else R.drawable.jade_radio, 49,
                                    if (view.isSelected) GOLD else MUTED, gap = 23)
                            }
                            enableSubmit(true)
                        }
                        GateChoice.entries.forEach { choice ->
                            buttons[choice] = put(action(context.gateChoiceText(choice), true) { select(choice) }.apply {
                                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                                setPadding(u(65), u(18), u(30), u(18))
                                mark(R.drawable.jade_radio, 49, MUTED, gap = 23)
                                border(R.drawable.jade_cell)
                            }, top = 19)
                        }
                    }) { selected?.let { session.play(GameAction.ChooseAtGate(it)) } }
                    enableSubmit(false)
                }
            }
            FinaleSite.ARENA -> {
                val ending = finale.progress.ending
                if (ending == null) {
                    context.jadeConfirm(context.getString(R.string.finale_begin), context.getString(R.string.finale_monk_challenge)) {
                        session.play(GameAction.BeginFormalBattle(finale.encounterId))
                    }
                } else with(JadePrompt(context)) {
                    val (name, story) = ending.texts()
                    show(str(R.string.finale_ending), mark = R.drawable.jade_flag, width = 1292, content = {
                        put(row(128).apply {
                            gravity = Gravity.CENTER
                            put(label(str(name), 71, GOLD), WRAP_CONTENT)
                            put(stamp(str(R.string.finale_completed)), WRAP_CONTENT, start = 21)
                        })
                        rule(GOLD)
                        put(label(str(story), 39, IVORY, Gravity.CENTER, display = false).apply {
                            setLineSpacing(u(15).toFloat(), 1f)
                        }, top = 37)
                        finale.progress.firstWinGameTime?.let { elapsed ->
                            put(label(str(R.string.finale_first_win_time, elapsed), 34, MUTED, Gravity.CENTER).apply {
                                centerMark(R.drawable.jade_clock, 41)
                            }, top = 34)
                        }
                    })
                }
            }
            null -> Unit
        }
    }

    fun resumeWork() {
        if (session.state?.platinum?.housework?.working != null) panels.town.resumeWork()
    }

    fun playFishing(playback: GameSession.Screen.PlayingFishing) {
        if (playingFishing === playback) return
        abandonFishing()
        playingFishing = playback
        render(playback.next.game, ExplorationPosture.STANDING, locked = true, message = null, canRetry = false)
        releaseMovement()
        joystick.available(false)
        joystick.visibility = View.INVISIBLE
        work.visibility = View.GONE
        feedback.visibility = View.GONE

        fun finish() {
            if (playingFishing !== playback) return
            playingFishing = null
            if (session.finishFishingPlayback(playback)) {
                fishingResult?.dismiss()
                fishingResult = JadePrompt(context).show("渔获", playback.next.notice, mark = R.drawable.jade_fish)
            }
        }
        val target = playback.next.game.exploration.currentLocation?.objectTile
        val started = target != null && map.startFishing(target, playback.catch, { phase ->
            navigationHint.setText(when (phase) {
                FishingMotion.Phase.CAST -> R.string.fishing_casting
                FishingMotion.Phase.WAIT -> R.string.fishing_waiting
                FishingMotion.Phase.BITE -> if (playback.catch in setOf(FishingCatch.CARP, FishingCatch.ESCAPED))
                    R.string.fishing_bite else R.string.fishing_tug
                FishingMotion.Phase.REEL, FishingMotion.Phase.FINISHED -> if (playback.catch == FishingCatch.EMPTY)
                    R.string.fishing_reeling_empty else R.string.fishing_reeling
            })
        }, ::finish)
        if (!started) finish()
    }

    fun resumeFishing() = map.resumeFishing()

    fun abandonFishing() {
        playingFishing = null
        map.cancelFishing()
    }

    fun pause() {
        releaseMovement()
        map.pauseFishing()
        panels.pause()
    }

    fun dismissDialog() {
        abandonFishing()
        fishingResult?.dismiss()
        fishingResult = null
        battleReport?.dismiss()
        battleReport = null
        panels.pause()
        menu.dismiss()
        inventoryDialog.dismiss()
        questDialogs.dismiss()
    }

    fun releaseMovement() {
        joystick.release()
        holdDirection(null)
    }

    private fun holdDirection(direction: Direction?) {
        movementHandler.removeCallbacks(stepWhileHeld)
        heldDirection = direction
        if (direction != null) stepWhileHeld.run()
    }

    private companion object {
        const val ANIMATION_POLL_MS = 16L
        const val SAVE_POLL_MS = 45L
    }
}

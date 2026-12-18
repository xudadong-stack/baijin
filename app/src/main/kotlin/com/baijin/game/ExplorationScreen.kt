package com.baijin.game

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Attribute
import com.baijin.game.core.Direction
import com.baijin.game.core.Ending
import com.baijin.game.core.FinaleProgress
import com.baijin.game.core.FinaleSite
import com.baijin.game.core.FinaleView
import com.baijin.game.core.GameAction
import com.baijin.game.core.GateChoice
import com.baijin.game.core.SealActivity
import com.baijin.game.core.content.LandmarkKind

internal fun Context.gateChoiceText(choice: GateChoice): String = getString(when (choice) {
    GateChoice.PUBLISH_RECORD -> R.string.finale_publish
    GateChoice.SEAL_NAMES -> R.string.finale_seal_names
})

internal fun Context.endingText(progress: FinaleProgress): String? {
    val text = getString(when (progress.ending) {
        Ending.PUBLIC_RECORD -> R.string.finale_ending_public
        Ending.RESTITUTION -> R.string.finale_ending_restitution
        Ending.GATE_ARCHIVE -> R.string.finale_ending_archive
        null -> return null
    })
    val time = progress.firstWinGameTime ?: return text
    return "$text\n${getString(R.string.finale_first_win_time, time)}"
}

internal class ExplorationScreen(private val context: Context, private val session: GameSession) {
    val view = FrameLayout(context)
    private val map = TownMapView(context).apply { id = R.id.town_map }
    private val movementHandler = Handler(Looper.getMainLooper())
    private var heldDirection: Direction? = null
    private val stepWhileHeld = object : Runnable {
        override fun run() {
            val direction = heldDirection ?: return
            val delay = when (session.screen) {
                is GameSession.Screen.Exploring -> {
                    if (!session.move(direction)) return
                    STEP_INTERVAL_MS
                }
                is GameSession.Screen.Saving -> SAVE_POLL_MS
                else -> return
            }
            if (heldDirection == direction) movementHandler.postDelayed(this, delay)
        }
    }
    private val joystick = VirtualJoystickView(context).apply {
        onDirectionChanged = ::holdDirection
        onStep = { session.move(it) }
    }
    private val location = context.gameText(23f).apply {
        id = R.id.location_name
        useDisplayTypeface()
    }
    private val health = meter(R.string.health, R.color.health_ink)
    private val innerPower = meter(R.string.inner_power, R.color.action_ink)
    private val hunger = meter(R.string.hunger, R.color.hunger_ink)
    private val thirst = meter(R.string.thirst, R.color.thirst_ink)
    private val time = context.gameText(14f).apply { id = R.id.game_time }
    private val coins = context.gameText(14f)
    private val notice = context.gameText(14f, R.color.paper).apply {
        id = R.id.action_notice
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val retry = context.gameButton(R.string.retry_save).apply {
        id = R.id.retry_save
        setOnClickListener { session.retrySave() }
    }
    private val feedback = feedback()
    private val questDialogs = QuestDialogs(context, session, map, joystick)
    private val work = context.gameButton(R.string.housework, primary = true).apply { id = R.id.do_housework }
    private val drawWater = context.gameButton(R.string.housework, primary = true).apply { id = R.id.draw_water }
    private val drink = context.gameButton(R.string.drink_water, primary = true).apply {
        id = R.id.drink_water
        setOnClickListener { releaseMovement(); session.drink() }
    }
    private val homeTitle = context.gameText(19f).apply { useDisplayTypeface() }
    private val navigationHint = context.gameText(12f)
    private val homeHeader = context.column().apply {
        background = GradientDrawable().apply { setColor(0xEAF1E4CD.toInt()); cornerRadius = context.dp(5).toFloat() }
        setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
        addView(homeTitle)
        addView(navigationHint)
    }
    private val homeCharacter = context.gameButton(R.string.character).apply { id = R.id.open_character }
    private val homeBag = context.gameButton(R.string.inventory).apply { id = R.id.open_inventory }
    private val homeQuests = context.gameButton(R.string.quests).apply { id = R.id.open_quests }
    private val homeMartialArts = context.gameButton(R.string.martial_arts)
    private val homeMenu = context.gameButton(R.string.menu).apply {
        id = R.id.return_to_menu
        setOnClickListener { session.returnToMenu() }
    }
    private val homeActions = LinearLayout(context).apply {
        addView(homeBag, LayoutParams(context.dp(56), WRAP_CONTENT).apply { marginEnd = context.dp(8) })
        addView(homeQuests, LayoutParams(context.dp(56), WRAP_CONTENT).apply { marginEnd = context.dp(8) })
        addView(homeMartialArts, LayoutParams(context.dp(56), WRAP_CONTENT).apply { marginEnd = context.dp(8) })
        addView(homeCharacter, LayoutParams(context.dp(56), WRAP_CONTENT))
        addView(homeMenu, LayoutParams(context.dp(72), WRAP_CONTENT).apply { marginStart = context.dp(8) })
    }
    private val townPanel = sidePanel()
    private var sceneId: String? = null
    private var characterDialog: AlertDialog? = null
    private var updateCharacterDialog: ((SaveSlot.ReadResult.Available, Boolean) -> Unit)? = null
    private val inventoryDialog = InventoryDialog(context, session)

    init {
        val mapPane = FrameLayout(context).apply {
            addView(map, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(homeHeader, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
                marginStart = context.dp(16)
                topMargin = context.dp(10)
            })
            addView(homeActions, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                marginEnd = context.dp(12)
                topMargin = context.dp(10)
            })
            val diameter = context.dp(112)
            addView(joystick, FrameLayout.LayoutParams(diameter, diameter, Gravity.BOTTOM or Gravity.START).apply {
                marginStart = context.dp(12)
                bottomMargin = context.dp(12)
            })
            addView(work, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = context.dp(12)
                bottomMargin = context.dp(68)
            })
            addView(feedback, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginStart = context.dp(132)
                marginEnd = context.dp(12)
                bottomMargin = context.dp(12)
            })
        }
        view.addView(mapPane, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        view.addView(townPanel, FrameLayout.LayoutParams(context.dp(WELL_PANEL_WIDTH), MATCH_PARENT, Gravity.END).apply {
            topMargin = context.dp(72)
            bottomMargin = context.dp(12)
            marginEnd = context.dp(12)
        })
    }

    fun render(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture, locked: Boolean,
               message: String?, canRetry: Boolean) {
        val scene = game.exploration.scene
        if (sceneId != scene.id) {
            releaseMovement()
            sceneId = scene.id
            val atHome = scene.indoors
            val joystickSize = context.dp(if (atHome) 96 else 112)
            joystick.layoutParams = joystick.layoutParams.apply {
                width = joystickSize
                height = joystickSize
            }

        }
        homeTitle.text = game.exploration.locationName
        navigationHint.setText(if (scene.indoors) R.string.room_exit_hint else R.string.town_explore_hint)
        townPanel.visibility = if (game.exploration.wellHere) View.VISIBLE else View.GONE
        val feedbackMargin = context.dp(if (game.exploration.wellHere) WELL_PANEL_WIDTH + 24 else 12)
        (feedback.layoutParams as FrameLayout.LayoutParams).let {
            if (it.marginEnd != feedbackMargin) {
                it.marginEnd = feedbackMargin
                feedback.layoutParams = it
            }
        }
        map.show(game.state, game.exploration, posture)
        location.text = game.exploration.locationName
        val state = game.state
        val player = state.character
        val healthText = if (player.effectiveMaxHealth < player.maxHealth) {
            context.getString(R.string.injured_health, player.health, player.effectiveMaxHealth, player.maxHealth)
        } else null
        health.show(player.health, player.effectiveMaxHealth, healthText)
        innerPower.show(player.innerPower, player.maxInnerPower)
        hunger.show(state.hunger, game.exploration.timeRules.maxHunger)
        thirst.show(state.thirst, game.exploration.timeRules.maxThirst)
        time.text = context.getString(R.string.game_time, state.gameTime)
        coins.text = context.getString(R.string.coins, state.coins)
        notice.text = message.orEmpty()
        feedback.visibility = if (message == null) View.GONE else View.VISIBLE
        retry.visibility = if (canRetry) View.VISIBLE else View.GONE
        if (canRetry) releaseMovement()
        joystick.isEnabled = !canRetry
        homeCharacter.isEnabled = !locked
        homeMenu.isEnabled = !locked
        listOf(homeBag, homeQuests, homeMartialArts, work, drink, drawWater).forEach { it.isEnabled = !locked }
        work.visibility = View.GONE
        drawWater.visibility = View.GONE
        game.exploration.gathering?.let { gathering ->
            work.text = when {
                gathering.remainingTime > 0 -> context.getString(R.string.gathering_rest, gathering.remainingTime)
                gathering.kind == LandmarkKind.FISHING -> context.getString(R.string.fishing)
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
                work.setOnClickListener { releaseMovement(); session.play(GameAction.TakeHiddenBook(book.itemId)) }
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
        game.exploration.quests.firstOrNull { it.canCompleteHere && it.objective?.locationId != null }
            ?.let { quest ->
                val objective = checkNotNull(quest.objective)
                val round = checkNotNull(quest.round)
                val button = if (game.exploration.wellHere) drawWater else work
                button.text = objective.actionLabel
                button.visibility = View.VISIBLE
                button.setOnClickListener {
                    releaseMovement()
                    session.play(GameAction.CompleteQuestObjective(quest.quest.id, objective.id, round.number))
                }
            }
        drink.visibility = if (game.exploration.wellHere && state.thirst > 0) View.VISIBLE else View.GONE
        val waterGap = if (drink.visibility == View.VISIBLE) context.dp(8) else 0
        (drawWater.layoutParams as LayoutParams).let {
            if (it.marginEnd != waterGap) {
                it.marginEnd = waterGap
                drawWater.layoutParams = it
            }
        }
        homeCharacter.setOnClickListener { showCharacter(game, posture) }
        homeBag.setOnClickListener { releaseMovement(); inventoryDialog.show(game, view) }
        homeQuests.setOnClickListener { releaseMovement(); questDialogs.log(game) }
        homeMartialArts.setOnClickListener { releaseMovement(); questDialogs.martialArts(game) }
        if (canRetry) {
            characterDialog?.dismiss()
            inventoryDialog.dismiss()
            questDialogs.dismiss()
        }
        updateCharacterDialog?.invoke(game, locked)
        inventoryDialog.render(game, locked, message)
        questDialogs.render(game, locked, if (!locked || canRetry) message else null)
    }

    fun handleInteractionKey(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_ENTER && event.keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) return false
        if (!view.hasWindowFocus()) return false
        val game = (session.screen as? GameSession.Screen.Exploring)?.game ?: return false
        val sealActivity = game.exploration.sealTrials?.activity
        val book = game.exploration.hiddenBook?.takeUnless { it.requirement == ActionRequirement.BookAlreadyTaken }
        val finale = game.exploration.finale?.takeIf { it.site != null }
        if (game.exploration.dialogue == null && game.exploration.gathering == null && sealActivity == null && book == null && finale == null) return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
            releaseMovement()
            map.finishStep()
            when {
                game.exploration.dialogue != null -> questDialogs.interact(game)
                finale != null -> showFinale(finale)
                sealActivity != null -> session.play(GameAction.ActAtSealSite(sealActivity))
                book != null -> session.play(GameAction.TakeHiddenBook(book.itemId))
                else -> session.play(GameAction.Gather())
            }
        }
        return true
    }

    private fun showFinale(finale: FinaleView) {
        when (finale.site) {
            FinaleSite.CHOICE -> {
                val recorded = finale.progress.choice
                val builder = AlertDialog.Builder(context).setTitle(R.string.finale_choice_title)
                if (recorded != null) {
                    builder.setMessage(context.getString(R.string.finale_choice_recorded, context.gateChoiceText(recorded)))
                        .setPositiveButton(R.string.close, null).show()
                    return
                }
                val options = GateChoice.entries
                var checked = -1
                val dialog = builder.setTitle(R.string.finale_choice_prompt)
                    .setSingleChoiceItems(options.map(context::gateChoiceText).toTypedArray(), checked) { dialog, which ->
                        checked = which
                        (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.combat_confirm) { _, _ ->
                        options.getOrNull(checked)?.let { session.play(GameAction.ChooseAtGate(it)) }
                    }.show()
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            }
            FinaleSite.ARENA -> {
                val ending = context.endingText(finale.progress)
                val builder = AlertDialog.Builder(context)
                if (ending != null) {
                    builder.setTitle(R.string.finale_ending).setMessage(ending)
                        .setPositiveButton(R.string.close, null).show()
                } else {
                    builder.setTitle(R.string.finale_begin).setMessage(R.string.finale_monk_challenge)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.combat_confirm) { _, _ ->
                            session.play(GameAction.BeginFormalBattle(finale.encounterId))
                        }.show()
                }
            }
            null -> Unit
        }
    }

    fun dismissDialog() {
        characterDialog?.dismiss()
        characterDialog = null
        updateCharacterDialog = null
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

    private fun feedback(): View = context.column().apply {
        background = GradientDrawable().apply {
            setColor(0xE43B4B46.toInt())
            cornerRadius = context.dp(5).toFloat()
        }
        setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
        addView(notice, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(retry, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
    }

    private fun sidePanel(): View {
        val readings = context.column().apply {
            addView(location, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(View(context).apply { setBackgroundColor(context.getColor(R.color.paper_line)) },
                LayoutParams(MATCH_PARENT, context.dp(1)).apply { topMargin = context.dp(8) })
            listOf(health, innerPower, hunger, thirst).forEach {
                addView(it.layout, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(8) })
            }
            addView(time, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(12) })
            addView(coins, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(2) })
        }
        val scroller = ScrollView(context).apply { addView(readings) }
        return context.column().apply {
            background = GradientDrawable().apply {
                setColor(0xF3F1E4CD.toInt())
                setStroke(context.dp(1), context.getColor(R.color.paper_line))
                cornerRadius = context.dp(6).toFloat()
            }
            setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
            addView(scroller, LayoutParams(MATCH_PARENT, 0, 1f))
            addView(LinearLayout(context).apply {
                addView(drawWater, LayoutParams(0, WRAP_CONTENT, 1f))
                addView(drink, LayoutParams(0, WRAP_CONTENT, 1f))
            }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(8) })
        }
    }

    private fun meter(label: Int, color: Int): Meter {
        val value = context.gameText(14f).apply { gravity = Gravity.END }
        val line = LinearLayout(context).apply {
            addView(context.gameText(15f).apply { setText(label) }, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(value, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(context.getColor(color))
            progressBackgroundTintList = ColorStateList.valueOf(context.getColor(R.color.paper_line))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val section = context.column().apply {
            addView(line, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(progress, LayoutParams(MATCH_PARENT, context.dp(6)))
        }
        return Meter(section, value, progress)
    }

    private fun showCharacter(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture) {
        if (characterDialog?.isShowing == true) return
        releaseMovement()
        val player = game.state.character
        val vitals = context.gameText(14f)
        val needs = context.gameText(14f)
        val progress = context.gameText(14f)
        val meditationText = context.gameText(14f, R.color.muted_ink)
        val ageText = context.gameText(15f)
        val attributeTexts = Attribute.entries.associateWith { context.gameText(16f) }
        val appearanceTitle = context.gameText(16f).apply { setText(R.string.appearance) }
        val appearanceText = context.gameText(16f)
        val seniorText = context.gameText(14f).apply { setText(R.string.character_senior_appearance) }
        val heal = context.gameButton(R.string.inner_healing).apply {
            setOnClickListener {
                val active = session.screen as? GameSession.Screen.Exploring ?: return@setOnClickListener
                val view = active.game.exploration.innerHealing ?: return@setOnClickListener
                val dialog = AlertDialog.Builder(context).setTitle(R.string.inner_healing)
                    .setNegativeButton(R.string.cancel, null)
                val requirement = view.requirement
                if (requirement != null) {
                    dialog.setMessage(context.requirementText(requirement))
                } else {
                    dialog.setMessage(context.getString(R.string.inner_healing_preview,
                        view.innerPowerCost, view.duration, view.repair,
                        view.effectiveMaxHealthBefore, view.effectiveMaxHealthBefore + view.repair))
                    dialog.setPositiveButton(R.string.combat_confirm) { _, _ ->
                        session.play(GameAction.HealWounds)
                        characterDialog?.dismiss()
                    }
                }
                dialog.show()
            }
        }
        val recover = context.gameButton(R.string.meditation_recover_series).apply {
            setOnClickListener { session.startMeditationSeries(cultivate = false) { characterDialog?.isShowing == true } }
        }
        val cultivate = context.gameButton(R.string.meditation_cultivate_series).apply {
            setOnClickListener { session.startMeditationSeries(cultivate = true) { characterDialog?.isShowing == true } }
        }
        val stop = context.gameButton(R.string.study_stop_series).apply {
            setOnClickListener { session.stopStudySeries(redraw = true) }
        }
        val page = context.column().apply {
            setPadding(context.dp(24), context.dp(8), context.dp(24), context.dp(12))
            addView(vitals)
            addView(heal)
            addView(meditationText, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dp(10) })
            addView(context.gameText(15f).apply {
                text = context.getString(R.string.sex_value, context.getString(player.gender.label()))
            })
            addView(ageText)
            Attribute.entries.chunked(2).forEach { attributes ->
                val row = LinearLayout(context)
                attributes.forEach { attribute ->
                    row.addView(attributeTexts.getValue(attribute), LayoutParams(0, WRAP_CONTENT, 1f))
                }
                addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(5) })
            }
            addView(appearanceTitle,
                LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(12) })
            addView(appearanceText)
            addView(seniorText)
            addView(needs, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(12) })
            addView(progress)
            run {
                val state = game.state
                addView(context.gameText(14f).apply {
                    text = context.getString(R.string.character_training_progress, state.potential, state.experience)
                })
            }
            addView(recover)
            addView(cultivate)
            addView(stop)
        }
        val scroll = ScrollView(context).apply { addView(page) }
        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.character)
            .setView(scroll)
            .setNegativeButton(R.string.close, null)
            .setNeutralButton(if (posture == ExplorationPosture.CROSS_LEGGED) R.string.stand_up else R.string.sit_cross_legged) { _, _ ->
                session.toggleSitting()
            }
            .setPositiveButton(R.string.meditate) { _, _ -> session.meditate() }
            .show()
        characterDialog = dialog
        dialog.setOnDismissListener {
            if (characterDialog === dialog) {
                characterDialog = null
                updateCharacterDialog = null
            }
            if (session.meditatingContinuously) session.stopStudySeries(redraw = true)
        }
        updateCharacterDialog = { active, locked ->
            val state = active.state
            val character = state.character
            val rules = active.exploration.timeRules
            val meditation = active.exploration.meditation
            val meditationBlock = meditation?.requirement
            val running = session.meditatingContinuously
            val age = active.exploration.age
            val appearance = active.exploration.appearanceDescription
            val growth = active.exploration.permanentAttributes
            attributeTexts.forEach { (attribute, field) ->
                val name = context.getString(attribute.label())
                field.text = if (growth == null) context.getString(R.string.attribute_value, name, character.attributes[attribute])
                    else context.getString(R.string.permanent_attribute_value, name, growth.current[attribute],
                        2 * growth.innate[attribute], growth.innate[attribute])
            }
            ageText.visibility = if (age != null) View.VISIBLE else View.GONE
            if (age != null) ageText.text = context.getString(R.string.character_age, age)
            appearanceTitle.visibility = if (appearance != null) View.VISIBLE else View.GONE
            appearanceText.visibility = appearanceTitle.visibility
            appearanceText.text = appearance
            seniorText.visibility = if (age != null && age >= 60) View.VISIBLE else View.GONE
            vitals.text = context.getString(R.string.home_character_vitals,
                character.health, character.effectiveMaxHealth, character.innerPower, character.maxInnerPower)
            needs.text = context.getString(R.string.home_character_needs, state.hunger, rules.maxHunger, state.thirst, rules.maxThirst)
            progress.text = context.getString(R.string.home_character_progress, state.gameTime, state.coins)
            meditationText.text = when {
                meditation == null -> context.getString(R.string.meditation_cost, rules.meditationDuration)
                meditationBlock != null -> context.requirementText(meditationBlock)
                meditation.canCultivate -> context.getString(R.string.cultivation_preview, meditation.duration,
                    meditation.recovery, meditation.progress, meditation.limit, meditation.gain, meditation.newCapacity)
                else -> context.getString(R.string.meditation_recovery_preview, meditation.duration, meditation.recovery)
            }
            val canStart = !locked && meditationBlock == null
            heal.isEnabled = !locked && !running && active.exploration.innerHealing != null
            recover.visibility = if (meditation != null && !running && character.innerPower < character.maxInnerPower) View.VISIBLE else View.GONE
            recover.isEnabled = canStart
            cultivate.visibility = if (meditation?.canCultivate == true && !meditation.limitReached && !running) View.VISIBLE else View.GONE
            cultivate.isEnabled = canStart
            stop.visibility = if (running) View.VISIBLE else View.GONE
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = canStart && !running
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = !locked && !running
        }
        updateCharacterDialog?.invoke(game, false)
    }

    private class Meter(val layout: View, private val value: TextView, private val progress: ProgressBar) {
        fun show(current: Int, limit: Int, label: String? = null) {
            value.text = label ?: value.context.getString(R.string.meter_value, current, limit)
            progress.max = limit
            progress.progress = current
        }
    }

    private companion object {
        const val WELL_PANEL_WIDTH = 260
        const val STEP_INTERVAL_MS = 165L
        const val SAVE_POLL_MS = 45L
    }
}

package com.baijin.game

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.OneShotPreDrawListener
import com.baijin.game.core.GameAction
import com.baijin.game.core.CombatAction
import com.baijin.game.core.CombatOption
import com.baijin.game.core.CombatOptions
import com.baijin.game.core.Force
import com.baijin.game.core.SparringSide
import com.baijin.game.core.SavedSparring
import com.baijin.game.core.SparringFighter
import com.baijin.game.core.SparringResult
import com.baijin.game.core.Disposition
import com.baijin.game.core.DispositionView
import com.baijin.game.core.challengeImpact

internal class SparringScreen(private val context: Context, private val session: GameSession) {
    private val handler = Handler(Looper.getMainLooper())
    private val advanceCue = Runnable { advancePlayback() }
    private var playback: GameSession.Screen.PlayingSparring? = null
    private var cues = emptyList<SparringCue>()
    private var nextCue = 0
    private var shownBattle: SavedSparring? = null
    private var latestPending = false
    private var hasUnread = false
    private var dialog: AlertDialog? = null
    private var force = Force.NONE

    private val title = context.gameText(16f).apply {
        useDisplayTypeface()
        gravity = Gravity.CENTER
    }
    private val roundLabel = context.gameText(14f, R.color.muted_ink).apply { gravity = Gravity.CENTER }
    private val forceLabel = context.gameText(14f, R.color.action_ink)
    private val player = FighterPanel(context, Gravity.START)
    private val opponent = FighterPanel(context, Gravity.END)
    private val log = readingText()
    private val logScroll = ScrollView(context).apply { addView(log) }
    private val resultText = readingText()
    private val resultScroll = ScrollView(context).apply { addView(resultText) }
    private val notice = context.gameText(14f, R.color.muted_ink).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val attack = context.gameButton(R.string.sparring_attack, primary = true)
    private val moves = context.gameButton(R.string.sparring_moves)
    private val items = context.gameButton(R.string.sparring_items)
    private val more = context.gameButton(R.string.sparring_more)
    private val actions = listOf(attack, moves, items, more)
    private val skip = context.gameButton(R.string.sparring_skip).apply {
        visibility = View.GONE
        setOnClickListener {
            val round = playback ?: return@setOnClickListener
            handler.removeCallbacks(advanceCue)
            cues.remainingCue(nextCue)?.let { showCue(it, firstCue = nextCue == 0) }
            nextCue = cues.size
            session.finishSparringPlayback(round)
        }
    }
    private val latest = context.gameButton(R.string.sparring_latest).apply {
        visibility = View.GONE
        setOnClickListener { followLatest() }
    }
    private val quests = context.gameButton(R.string.quests)
    private val spare = context.gameButton(R.string.disposition_spare)
    private val confirm = context.gameButton(R.string.sparring_claim, primary = true)
    private val review = context.gameButton(R.string.sparring_log).apply {
        setOnClickListener {
            val text = readingText().apply {
                setPadding(context.dp(20), context.dp(4), context.dp(20), context.dp(12))
                this.text = log.text
            }
            dialog = AlertDialog.Builder(context).setTitle(R.string.sparring_log)
                .setView(ScrollView(context).apply { addView(text) })
                .setPositiveButton(R.string.close, null).show()
        }
    }
    private val retry = context.gameButton(R.string.retry_save).apply {
        setOnClickListener { session.retrySave() }
    }
    private val combatControls = buttonRow(actions)
    private val resultControls = buttonRow(listOf(review, quests, spare, confirm))

    val view = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val gap = context.dp(12)
        setPadding(gap, gap, gap, gap)
        setBackgroundColor(context.getColor(R.color.paper))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(player.view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(context.column().apply {
                gravity = Gravity.CENTER
                setPadding(gap, 0, gap, 0)
                addView(title, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                addView(context.gameText(30f, R.color.action_ink).apply {
                    text = context.getText(R.string.sparring_versus)
                    useDisplayTypeface()
                    gravity = Gravity.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    topMargin = context.dp(4)
                    bottomMargin = context.dp(4)
                })
                addView(roundLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, .8f))
            addView(opponent.view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(forceLabel, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(latest)
            addView(skip, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginStart = context.dp(4)
            })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(FrameLayout(context).apply {
            background = GradientDrawable().apply {
                setColor(context.getColor(R.color.paper_shade))
                cornerRadius = context.dp(4).toFloat()
            }
            addView(logScroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(resultScroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
            topMargin = context.dp(8)
            bottomMargin = context.dp(8)
        })
        addView(notice)
        addView(retry)
        addView(combatControls)
        addView(resultControls)
    }

    init {
        logScroll.setOnScrollChangeListener { _, _, _, _, _ ->
            if (!latestPending && !logScroll.canScrollVertically(1)) setUnread(false)
        }
    }

    fun render(game: SaveSlot.ReadResult.Available, locked: Boolean, message: String?, canRetry: Boolean) {
        val battle = checkNotNull(game.sparring)
        val fight = battle.fight
        if (shownBattle !== battle) {
            val previous = shownBattle
            if (previous?.boutId != battle.boutId) force = Force.NONE
            val justPlayed = playback?.round === fight.rounds.lastOrNull() && playback != null
            if (!justPlayed && (previous?.boutId != battle.boutId || previous.fight.rounds != fight.rounds)) {
                log.text = if (fight.rounds.isEmpty()) context.getText(R.string.sparring_first_action) else {
                    SpannableStringBuilder().apply {
                        fight.rounds.forEachIndexed { index, round ->
                            if (index > 0) append("\n\n")
                            append(formatLines(round.logLines()))
                        }
                    }
                }
                followLatest()
            }
            shownBattle = battle
        }
        stopPlayback()
        val result = battle.result
        val disposition = game.exploration.disposition
        val resolvedRound = result != null || disposition != null
        val historical = battle.historicalSource != null
        title.text = if (disposition != null) context.getText(R.string.combat_victory) else when (result) {
            is SparringResult.Victory -> context.getText(
                if (fight.formal) R.string.combat_victory else R.string.sparring_victory,
            )
            SparringResult.Death -> context.getText(R.string.sparring_death)
            null -> context.getString(
                if (fight.formal) R.string.combat_title else R.string.sparring_title, fight.opponentName,
            )
        }
        roundLabel.text = context.getString(R.string.sparring_round, fight.rounds.size + if (resolvedRound) 0 else 1)
        player.name.setText(R.string.sparring_player)
        opponent.name.text = fight.opponentName
        player.portrait.showPlayer(game.state.character.gender, game.state.equipped)
        opponent.portrait.showOpponent(fight.opponentId, fight.opponentName)
        showReadings(SparringReadings(fight.player, fight.opponent))
        logScroll.visibility = if (resolvedRound) View.GONE else View.VISIBLE
        resultScroll.visibility = if (resolvedRound) View.VISIBLE else View.GONE
        combatControls.visibility = if (resolvedRound) View.GONE else View.VISIBLE
        resultControls.visibility = if (resolvedRound) View.VISIBLE else View.GONE
        latest.visibility = if (!resolvedRound && hasUnread) View.VISIBLE else View.GONE
        notice.text = message.orEmpty()
        notice.visibility = if (message != null) View.VISIBLE else View.GONE
        retry.visibility = if (canRetry) View.VISIBLE else View.GONE
        actions.forEach { it.isEnabled = !locked }
        listOf(moves, items, more).forEach { it.visibility = if (historical) View.GONE else View.VISIBLE }
        confirm.isEnabled = !locked
        spare.isEnabled = !locked
        spare.visibility = if (disposition != null) View.VISIBLE else View.GONE
        showForce(!historical && !resolvedRound && !locked)
        val submit: (CombatAction) -> Unit = { action ->
            session.play(GameAction.ActInBattle(battle.boutId, fight.rounds.size + 1, action))
        }
        attack.setOnClickListener { submit(CombatAction.Attack(if (historical) Force.NONE else force)) }
        moves.setOnClickListener { showMoves(session.combatOptions(game, force).moves, submit) }
        items.setOnClickListener { showItems(session.combatOptions(game, force).medicines, submit) }
        more.setOnClickListener { showMore(session.combatOptions(game, force), submit) }
        if (disposition != null) showDisposition(battle, disposition, game.exploration.challengeImpact())
        else if (result != null) showResult(game, battle, result)
    }

    fun play(round: GameSession.Screen.PlayingSparring) {
        if (playback === round) return
        if (round.round.strikes.any { it.attacker == SparringSide.PLAYER }) force = Force.NONE
        render(round.previous.game, locked = true, message = null, canRetry = false)
        val fight = checkNotNull(round.previous.game.sparring).fight
        playback = round
        cues = round.round.playback(SparringReadings(fight.player, fight.opponent))
        nextCue = 0
        roundLabel.text = context.getString(R.string.sparring_round, round.round.number)
        skip.visibility = View.VISIBLE
        advancePlayback()
    }

    fun leave() {
        stopPlayback()
        shownBattle = null
        force = Force.NONE
        latestPending = false
        setUnread(false)
        dismissDialog()
    }

    fun dismissDialog() {
        dialog?.dismiss()
        dialog = null
    }

    private fun stopPlayback() {
        handler.removeCallbacks(advanceCue)
        playback = null
        cues = emptyList()
        skip.visibility = View.GONE
    }

    private fun advancePlayback() {
        val round = playback ?: return
        if (nextCue == cues.size) {
            session.finishSparringPlayback(round)
            return
        }
        val cue = cues[nextCue]
        showCue(cue, firstCue = nextCue == 0)
        nextCue++
        val delay = cue.delayAfterMillis
        if (delay == 0L) session.finishSparringPlayback(round) else handler.postDelayed(advanceCue, delay)
    }

    private fun showCue(cue: SparringCue, firstCue: Boolean) {
        val follow = latestPending || !logScroll.canScrollVertically(1)
        val lines = formatLines(cue.lines)
        if (firstCue && playback?.round?.number == 1) log.text = lines else {
            log.append(if (firstCue) "\n\n" else "\n")
            log.append(lines)
        }
        showReadings(cue.readings)
        if (follow) followLatest() else setUnread(true)
    }

    private fun followLatest() {
        setUnread(false)
        if (latestPending) return
        latestPending = true
        OneShotPreDrawListener.add(logScroll) {
            latestPending = false
            logScroll.scrollTo(0, log.height)
        }
    }

    private fun setUnread(unread: Boolean) {
        hasUnread = unread
        latest.visibility = if (unread && logScroll.visibility == View.VISIBLE) View.VISIBLE else View.GONE
    }

    private fun showReadings(readings: SparringReadings) {
        player.render(readings.player)
        opponent.render(readings.opponent)
    }

    private fun showDisposition(battle: SavedSparring, disposition: DispositionView, impact: String?) {
        val text = formatLines(battle.fight.rounds.last().logLines()).append("\n\n")
            .append(context.getString(R.string.disposition_impact, disposition.name, disposition.reputationLoss))
        impact?.let { text.append("\n").append(it) }
        if (disposition.closedQuestNames.isNotEmpty()) {
            text.append("\n").append(context.getString(R.string.disposition_quests, disposition.closedQuestNames.joinToString("、")))
        }
        if (resultText.text.toString() != text.toString()) {
            resultText.text = text
            resultScroll.scrollTo(0, 0)
        }
        quests.visibility = View.GONE
        spare.setOnClickListener { session.play(GameAction.ResolveDisposition(battle.boutId, Disposition.SPARE)) }
        confirm.setText(R.string.disposition_kill)
        confirm.setOnClickListener { session.play(GameAction.ResolveDisposition(battle.boutId, Disposition.KILL)) }
    }

    private fun showResult(game: SaveSlot.ReadResult.Available, battle: SavedSparring, result: SparringResult) {
        val summary = when (result) {
            is SparringResult.Victory -> if (result.loot.isEmpty()) context.getString(R.string.sparring_no_loot) else {
                val names = game.exploration.items.associate { it.id to it.name }
                result.loot.entries.joinToString("\n") { (id, quantity) ->
                    context.getString(R.string.sparring_loot_item, names.getValue(id), quantity)
                }
            }
            SparringResult.Death -> context.getString(R.string.sparring_killed, battle.fight.opponentName)
        }
        val decisiveRound = battle.fight.rounds.last().logLines()
        val ending = game.exploration.finale?.takeIf { it.encounterId == battle.fight.encounterId }?.progress?.let(context::endingText)
        val text = formatLines(decisiveRound).append("\n\n").append(ending ?: summary)
        if (result is SparringResult.Victory && result.experienceGranted > 0) {
            val reward = if (result.potentialGranted > 0) {
                context.getString(R.string.pursuit_paid, result.experienceGranted, result.potentialGranted)
            } else context.getString(R.string.combat_first_victory_experience, result.experienceGranted)
            text.append("\n").append(reward)
        }
        val drill = game.exploration.quests.firstOrNull { it.awaitsConfirmation }
        quests.visibility = if (drill == null) View.GONE else View.VISIBLE
        if (drill != null) {
            val round = context.getString(R.string.quest_round, checkNotNull(drill.round).number)
            val status = context.drillStatus(drill)
            text.append("\n").append(drill.quest.name).append(" · ").append(round).append(" · ").append(status)
            quests.setOnClickListener {
                dialog = AlertDialog.Builder(context).setTitle(drill.quest.name)
                    .setMessage("$round\n${checkNotNull(drill.objective).name}\n$status")
                    .setPositiveButton(R.string.close, null).show()
            }
        }
        if (resultText.text.toString() != text.toString()) {
            resultText.text = text
            resultScroll.scrollTo(0, 0)
        }
        when (result) {
            is SparringResult.Victory -> {
                confirm.setText(if (ending == null) R.string.sparring_claim else R.string.finale_return)
                confirm.setOnClickListener { session.play(GameAction.ClaimSparringLoot(battle.boutId)) }
            }
            SparringResult.Death -> {
                confirm.setText(R.string.sparring_read_before)
                confirm.setOnClickListener { session.play(GameAction.ReadBeforeSparring(battle.boutId)) }
            }
        }
    }

    private fun formatLines(lines: List<SparringLogLine>) = SpannableStringBuilder().apply {
        lines.forEachIndexed { index, line ->
            if (index > 0) append('\n')
            val start = length
            append(line.displayText)
            if (line.boldLength > 0) {
                setSpan(StyleSpan(Typeface.BOLD), start, start + line.boldLength, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private fun readingText() = context.gameText(16f).apply {
        setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
        setLineSpacing(context.dp(5).toFloat(), 1f)
    }

    private fun buttonRow(buttons: List<View>) = LinearLayout(context).apply {
        buttons.forEachIndexed { index, button ->
            addView(button, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                if (index > 0) marginStart = context.dp(6)
            })
        }
    }

    private fun showForce(visible: Boolean = true) {
        forceLabel.visibility = if (visible && force != Force.NONE) View.VISIBLE else View.GONE
        forceLabel.text = context.getString(R.string.combat_force_selected, force.cost, force.power)
    }

    private fun showMoves(options: List<CombatOption>, submit: (CombatAction) -> Unit) {
        showChoices(R.string.sparring_moves, R.string.sparring_no_moves, options.map {
            val label = context.getString(R.string.combat_action_cost, it.name, it.cost)
            val selected = (it.action as? CombatAction.Move)?.force?.takeIf(Force::formalOnly)
            val forceText = selected?.let { rate ->
                context.getString(R.string.combat_force_option, rate.cost, rate.power)
            }
            choice(listOfNotNull(label, forceText).joinToString("\n"), it) { submit(it.action) }
        })
    }

    private fun showItems(options: List<CombatOption>, submit: (CombatAction) -> Unit) {
        showChoices(R.string.sparring_items, R.string.sparring_no_items, options.map {
            val label = context.getString(R.string.combat_medicine_owned, it.name, it.quantity)
            choice(label, it) {
                confirmAction(it.name, context.getString(R.string.combat_medicine_confirm, it.name, it.recovery)) {
                    submit(it.action)
                }
            }
        })
    }

    private fun showMore(options: CombatOptions, submit: (CombatAction) -> Unit) {
        val choices = buildList {
            if (options.innerPowerUnlocked) {
                val breath = options.breath
                add(choice(context.getString(R.string.combat_action_cost, breath.name, breath.cost), breath) {
                    submit(breath.action)
                })
                add(context.getString(R.string.combat_force) to { chooseForce() })
            }
            options.fleePercent?.let { percent ->
                val label = context.getString(R.string.combat_flee_chance, percent)
                add(label to {
                    confirmAction(context.getString(R.string.combat_flee), context.getString(R.string.combat_flee_confirm, percent)) {
                        submit(CombatAction.Flee)
                    }
                })
            }
        }
        showChoices(R.string.sparring_more, R.string.combat_inner_locked, choices)
    }

    private fun chooseForce() {
        val rates = Force.entries.filterNot(Force::formalOnly)
        dialog = AlertDialog.Builder(context).setTitle(R.string.combat_force)
            .setSingleChoiceItems(rates.map {
                context.getString(R.string.combat_force_option, it.cost, it.power)
            }.toTypedArray(), rates.indexOf(force)) { menu, index ->
                force = rates[index]
                showForce()
                menu.dismiss()
            }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun choice(label: String, option: CombatOption, select: () -> Unit): Pair<String, () -> Unit> {
        val reason = option.requirement?.let(context::requirementText) ?: return label to select
        return "$label\n$reason" to {
            dialog = AlertDialog.Builder(context).setTitle(option.name).setMessage(reason)
                .setPositiveButton(R.string.close, null).show()
        }
    }

    private fun showChoices(title: Int, emptyMessage: Int, choices: List<Pair<String, () -> Unit>>) {
        val menu = AlertDialog.Builder(context).setTitle(title).setNegativeButton(R.string.close, null)
        if (choices.isEmpty()) menu.setMessage(emptyMessage)
        else menu.setItems(choices.map { it.first }.toTypedArray()) { _, index -> choices[index].second() }
        dialog = menu.show()
    }

    private fun confirmAction(title: String, message: String, submit: () -> Unit) {
        dialog = AlertDialog.Builder(context).setTitle(title).setMessage(message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.combat_confirm) { _, _ -> submit() }.show()
    }
}

private class FighterPanel(context: Context, alignment: Int) {
    val name = context.gameText(20f).apply {
        useDisplayTypeface()
        gravity = alignment
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setAutoSizeTextTypeUniformWithConfiguration(14, 20, 1, TypedValue.COMPLEX_UNIT_SP)
    }
    val portrait = BattlePortraitView(context)
    private val health = context.gameText(14f)
    private val originalHealthLimit = context.gameText(12f, R.color.muted_ink)
    private val innerPower = context.gameText(14f)
    private val healthBar = track(context, R.color.health_ink)
    private val innerPowerBar = track(context, R.color.thirst_ink)
    val view = context.column().apply {
        gravity = alignment
        addView(name, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(portrait, LinearLayout.LayoutParams(context.dp(72), context.dp(72)).apply {
            topMargin = context.dp(3)
            bottomMargin = context.dp(4)
        })
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(health, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(originalHealthLimit)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(healthBar, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(5)))
        addView(innerPower, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = context.dp(3)
        })
        addView(innerPowerBar, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(5)))
    }

    fun render(fighter: SparringFighter) {
        val context = view.context
        health.text = context.getString(R.string.sparring_health, fighter.health, fighter.effectiveMaxHealth)
        originalHealthLimit.text = context.getString(R.string.sparring_original_health_limit, fighter.maxHealth)
        originalHealthLimit.visibility = if (fighter.effectiveMaxHealth < fighter.maxHealth) View.VISIBLE else View.GONE
        innerPower.text = context.getString(R.string.sparring_inner_power, fighter.innerPower, fighter.maxInnerPower)
        healthBar.max = fighter.maxHealth
        healthBar.secondaryProgress = fighter.effectiveMaxHealth
        healthBar.progress = fighter.health
        innerPowerBar.max = fighter.maxInnerPower
        innerPowerBar.progress = fighter.innerPower
    }

    private fun track(context: Context, tint: Int) =
        ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            progressTintList = ColorStateList.valueOf(context.getColor(tint))
            secondaryProgressTintList = ColorStateList.valueOf(context.getColor(R.color.paper_line))
            progressBackgroundTintList = ColorStateList.valueOf(context.getColor(R.color.paper_line))
        }
}

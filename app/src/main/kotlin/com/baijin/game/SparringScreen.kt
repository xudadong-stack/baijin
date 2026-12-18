package com.baijin.game

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.OneShotPreDrawListener
import com.baijin.game.core.GameAction
import com.baijin.game.core.CombatAction
import com.baijin.game.core.Force
import com.baijin.game.core.SparringSide
import com.baijin.game.core.SavedSparring
import com.baijin.game.core.SparringResult
import com.baijin.game.core.Disposition
import com.baijin.game.core.DispositionView
import com.baijin.game.core.challengeImpact

internal class SparringScreen(context: Context, private val session: GameSession, root: View) : JadeLayout(context) {
    init {
        val screen = context.resources.displayMetrics
        val w = (root.width - root.paddingLeft - root.paddingRight).takeIf { it > 0 } ?: screen.widthPixels
        val h = (root.height - root.paddingTop - root.paddingBottom).takeIf { it > 0 } ?: screen.heightPixels
        scale = minOf(w / 1794f, h / 1017f)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val advanceCue = Runnable { advancePlayback() }
    private var playback: GameSession.Screen.PlayingSparring? = null
    private var cues = emptyList<SparringCue>()
    private var nextCue = 0
    private var shownBattle: SavedSparring? = null
    private var following = true
    private var latestPending = false
    private var hasUnread = false
    private var force = Force.NONE

    private val roundLabel = label("", 41, IVORY, Gravity.CENTER)
    private val emblem = icon(R.drawable.jade_duel)
    private val player = JadeFighter(this, true)
    private val opponent = JadeFighter(this, false)
    private val forceLabel = label("", 34, GOLD, Gravity.CENTER).apply {
        border(R.drawable.jade_cell)
        minimumHeight = u(76)
    }
    private val reportTitle = label("", 41)
    private val log = column()
    private val logScroll = ScrollView(context).apply { addView(log, MATCH_PARENT, WRAP_CONTENT) }
    private var roundRows = emptyList<ReportRow>()
    private var resultKey: SavedSparring? = null
    private val resultTitle = label("", 59, GOLD, Gravity.CENTER)
    private val resultText = label("", 35, IVORY, Gravity.CENTER, false).apply {
        setLineSpacing(u(8).toFloat(), 1f)
    }
    private val rewards = column()
    private val resultScroll = ScrollView(context).apply {
        addView(column().apply {
            put(resultTitle, top = 31)
            put(resultText, top = 20)
            put(rewards, top = 18)
        }, MATCH_PARENT, WRAP_CONTENT)
    }
    private val notice = label("", 32, GOLD, Gravity.CENTER).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private fun button(text: Int, icon: Int = 0, primary: Boolean = false) = action(str(text), true, primary) {}.apply {
        if (icon != 0) {
            val mark = checkNotNull(context.getDrawable(icon)).mutate()
            mark.setTint(if (primary) 0xFF453620.toInt() else GOLD)
            mark.setBounds(0, 0, u(48), u(48))
            setCompoundDrawablesRelative(mark, null, null, null)
            compoundDrawablePadding = u(18)
            addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
                val content = mark.bounds.width() + compoundDrawablePadding + paint.measureText(this.text.toString()).toInt()
                val pad = ((right - left - content) / 2 - u(6)).coerceAtLeast(u(12))
                if (paddingLeft != pad) setPadding(pad, u(10), pad, u(10))
            }
        }
        minimumHeight = target(130)
    }

    private val attack = button(R.string.sparring_attack, R.drawable.jade_fist, true)
    private val moves = button(R.string.sparring_moves, R.drawable.jade_tai)
    private val items = button(R.string.sparring_items, R.drawable.jade_pack)
    private val more = button(R.string.sparring_more, R.drawable.jade_dots)
    private val actions = listOf(attack, moves, items, more)
    private val skip = button(R.string.sparring_skip, primary = true).apply {
        visibility = View.GONE
        setOnClickListener {
            val round = playback ?: return@setOnClickListener
            handler.removeCallbacks(advanceCue)
            cues.remainingCue(nextCue)?.let { showCue(it, cues.size) }
            nextCue = cues.size
            session.finishSparringPlayback(round)
        }
    }
    private val latest = button(R.string.sparring_latest).apply {
        visibility = View.GONE
        setOnClickListener { followLatest() }
    }
    private val quests = button(R.string.quests)
    private val spare = button(R.string.disposition_spare)
    private val confirm = button(R.string.sparring_claim, primary = true)
    private val review = button(R.string.sparring_log).apply { setOnClickListener { reviewLog() } }
    private val retry = button(R.string.retry_save).apply { setOnClickListener { session.retrySave() } }
    private val combatControls = buttonRow(actions)
    private val resultControls = buttonRow(listOf(review, quests, spare, confirm)).apply {
        setPadding(u(190), 0, u(190), 0)
    }
    private val reviewLink = label(str(R.string.sparring_log), 36, GOLD, Gravity.CENTER).apply {
        minimumHeight = target(116)
        interactive { reviewLog() }
    }
    private val heading = row().apply {
        symbol(R.drawable.jade_scroll, GOLD, 48)
        put(reportTitle, WRAP_CONTENT, start = 20)
        put(View(context).apply { setBackgroundColor(0x665F8376) }, 0, maxOf(1, u(2)), 1f, start = 30)
        put(latest, WRAP_CONTENT, start = 12)
        symbol(R.drawable.jade_book, GOLD, 42, 28)
        put(reviewLink, u(201))
    }

    val view = column().apply {
        border(R.drawable.jade_arena)
        setPadding(u(72), u(32), u(67), u(56))
        put(row().apply {
            put(player.view, 0, MATCH_PARENT, 1f)
            put(column().apply {
                gravity = Gravity.CENTER
                put(emblem, u(238), u(238))
                put(roundLabel, top = 5)
            }, u(420))
            put(opponent.view, 0, MATCH_PARENT, 1f)
        }, height = u(355))
        put(heading)
        put(logScroll, height = 0, weight = 1f)
        put(resultScroll, height = 0, weight = 1f)
        put(forceLabel)
        put(notice)
        put(retry)
        put(combatControls, top = 18)
        put(resultControls, top = 18)
        put(skip, u(525), top = 18).apply {
            (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
        }
    }
    private val menu = JadeCombatMenu(this, view)

    init {
        logScroll.setOnScrollChangeListener { _, _, _, _, _ ->
            // The saving notice can resize the viewport without the reader scrolling.
            if (!latestPending) {
                following = !logScroll.canScrollVertically(1)
                if (following) setUnread(false)
            }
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
                log.removeAllViews()
                if (fight.rounds.isEmpty()) {
                    log.put(label(str(R.string.sparring_first_action), 39, MUTED, Gravity.CENTER).apply {
                        minimumHeight = u(230)
                    })
                }
                for (round in fight.rounds) {
                    log.sectionTitle(str(R.string.sparring_round, round.number), gap = 0)
                    round.reportRows().forEach { log.report(it) }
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
        resultTitle.text = if (disposition != null) context.getText(R.string.combat_victory) else when (result) {
            is SparringResult.Victory -> context.getText(
                if (fight.formal) R.string.combat_victory else R.string.sparring_victory,
            )
            SparringResult.Death -> context.getText(R.string.sparring_death)
            null -> context.getString(
                if (fight.formal) R.string.combat_title else R.string.sparring_title, fight.opponentName,
            )
        }
        val lost = result == SparringResult.Death
        emblem.setImageResource(when {
            lost -> R.drawable.jade_loss
            resolvedRound -> R.drawable.jade_victory
            else -> R.drawable.jade_duel
        })
        emblem.contentDescription = resultTitle.text
        resultTitle.setTextColor(if (lost) CORAL else GOLD)
        reportTitle.setText(if (fight.rounds.isEmpty()) R.string.jade_this_round else R.string.jade_last_round)
        reviewLink.isEnabled = fight.rounds.isNotEmpty() && !locked
        reviewLink.alpha = if (reviewLink.isEnabled) 1f else .52f
        heading.visibility = if (resolvedRound) View.GONE else View.VISIBLE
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
        (actions + confirm + spare).forEach {
            it.isEnabled = !locked
            it.alpha = if (locked) .52f else 1f
        }
        listOf(moves, items, more).forEach { it.visibility = if (historical) View.GONE else View.VISIBLE }
        spare.visibility = if (disposition != null) View.VISIBLE else View.GONE
        showForce(!historical && !resolvedRound && !locked)
        val submit: (CombatAction) -> Unit = { action ->
            session.play(GameAction.ActInBattle(battle.boutId, fight.rounds.size + 1, action))
        }
        attack.setOnClickListener { submit(CombatAction.Attack(if (historical) Force.NONE else force)) }
        moves.setOnClickListener { menu.moves(session.combatOptions(game, force).moves, submit) }
        items.setOnClickListener { menu.items(game, session.combatOptions(game, force).medicines, submit) }
        more.setOnClickListener {
            menu.more(session.combatOptions(game, force), force, { force = it; showForce() }, submit,
                platinum = battle.platinum != null)
        }
        if (resultKey !== battle) {
            resultKey = battle
            rewards.removeAllViews()
            resultScroll.scrollTo(0, 0)
        }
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
        roundRows = round.round.reportRows()
        nextCue = 0
        reportTitle.setText(R.string.jade_this_round)
        combatControls.visibility = View.GONE
        roundLabel.text = context.getString(R.string.sparring_round, round.round.number)
        skip.visibility = View.VISIBLE
        advancePlayback()
    }

    fun leave() {
        stopPlayback()
        shownBattle = null
        resultKey = null
        log.removeAllViews()
        force = Force.NONE
        latestPending = false
        setUnread(false)
        dismissDialog()
    }

    fun dismissDialog() {
        menu.dismiss()
    }

    private fun stopPlayback() {
        handler.removeCallbacks(advanceCue)
        playback = null
        cues = emptyList()
        roundRows = emptyList()
        skip.visibility = View.GONE
    }

    private fun advancePlayback() {
        val round = playback ?: return
        if (nextCue == cues.size) {
            session.finishSparringPlayback(round)
            return
        }
        val cue = cues[nextCue]
        showCue(cue, nextCue + 1)
        nextCue++
        val delay = cue.delayAfterMillis
        if (delay == 0L) session.finishSparringPlayback(round) else handler.postDelayed(advanceCue, delay)
    }

    private fun showCue(cue: SparringCue, end: Int) {
        if (nextCue == 0) {
            val round = checkNotNull(playback).round
            if (round.number == 1) log.removeAllViews()
            log.sectionTitle(str(R.string.sparring_round, round.number), gap = 0)
        }
        for (index in nextCue until end) log.report(roundRows[index])
        showReadings(cue.readings)
        if (following) followLatest() else setUnread(true)
    }

    private fun followLatest() {
        following = true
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
        if (battle.platinum == null) {
            text.append(context.getString(R.string.disposition_impact, disposition.name, disposition.reputationLoss))
        } else {
            text.append("这一刀是劈还是不劈呢？")
            val change = -disposition.reputationLoss
            if (change != 0) text.append("\n击杀后善恶 ${if (change > 0) "+" else ""}$change。")
        }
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
        confirm.setOnClickListener {
            if (battle.platinum == null) session.play(GameAction.ResolveDisposition(battle.boutId, Disposition.KILL))
            else PlatinumBattleDialogs(context).confirmKill(battle) { action -> session.play(action) }
        }
    }

    private fun showResult(game: SaveSlot.ReadResult.Available, battle: SavedSparring, result: SparringResult) {
        val summary = when (result) {
            is SparringResult.Victory -> if (result.loot.isEmpty()) {
                val empty = if (result.coinsGranted > 0) R.string.sparring_no_item_drop else R.string.sparring_no_loot
                listOfNotNull(battle.fight.rounds.last().resultText, str(empty)).joinToString("\n")
            } else ""
            SparringResult.Death -> listOfNotNull(
                battle.fight.rounds.lastOrNull()?.resultText?.substringAfter('\n', "")
                    ?.takeIf { battle.platinum != null && it.isNotBlank() },
                str(R.string.sparring_killed, battle.fight.opponentName),
                str(R.string.jade_reload),
            ).joinToString("\n")
        }
        val platinum = battle.platinum
        val ending = when {
            platinum == null -> game.exploration.finale?.takeIf { it.encounterId == battle.fight.encounterId }
                ?.progress?.let(context::endingText)
            platinum.npcNumber in 126..128 && result is SparringResult.Victory ->
                context.platinumEndingText(game.state.finale)
            else -> null
        }
        if (result is SparringResult.Victory && ending == null && rewards.childCount == 0) rewards.loot(game, result)
        val text = SpannableStringBuilder(ending ?: summary)
        if (result is SparringResult.Victory && result.experienceGranted > 0) {
            val reward = if (result.potentialGranted > 0) {
                context.getString(R.string.pursuit_paid, result.experienceGranted, result.potentialGranted)
            } else context.getString(R.string.combat_first_victory_experience, result.experienceGranted)
            if (text.isNotEmpty()) text.append("\n")
            text.append(reward)
        }
        if (result is SparringResult.Victory && result.coinsGranted > 0) {
            if (text.isNotEmpty()) text.append("\n")
            if (battle.awardsNpcFirstVictory) text.append("首胜奖励 · ")
            val pursuit = game.state.pursuitRound?.takeIf { it.completed && it.encounterId == battle.fight.encounterId }
            text.append(pursuit?.let { context.pursuitCoins(it) } ?: str(R.string.jade_coin_gain, result.coinsGranted))
        }
        val drill = game.exploration.quests.firstOrNull { it.awaitsConfirmation }
        quests.visibility = if (drill == null) View.GONE else View.VISIBLE
        if (drill != null) {
            val round = context.getString(R.string.quest_round, checkNotNull(drill.round).number)
            val status = context.drillStatus(drill)
            text.append("\n").append(drill.quest.name).append(" · ").append(round).append(" · ").append(status)
            quests.setOnClickListener {
                menu.show(drill.quest.name, R.drawable.jade_scroll) {
                    put(label("$round\n${checkNotNull(drill.objective).name}\n$status", 37, IVORY, Gravity.CENTER))
                }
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

    private fun buttonRow(buttons: List<TextView>) = row().apply {
        gravity = Gravity.CENTER
        buttons.forEachIndexed { index, button -> share(button, start = if (index == 0) 0 else 17) }
    }

    private fun showForce(visible: Boolean = true) {
        val next = if (visible && force != Force.NONE) View.VISIBLE else View.GONE
        if (forceLabel.visibility != next && following) followLatest()
        forceLabel.visibility = next
        forceLabel.text = str(R.string.combat_force_selected, force.cost, force.power)
    }

    private fun reviewLog() {
        val battle = shownBattle ?: return
        menu.show(str(R.string.sparring_log) + " · " + battle.fight.opponentName, R.drawable.jade_book, history = true) {
            for (round in battle.fight.rounds) {
                sectionTitle(str(R.string.sparring_round, round.number))
                round.reportRows().forEach { report(it, compact = true) }
            }
        }
    }

    private fun LinearLayout.report(entry: ReportRow, compact: Boolean = false) {
        val paragraph = entry.paragraph
        val own = paragraph.side == SparringSide.PLAYER
        val move = paragraph.moveName ?: if (entry.basicAttack) str(R.string.sparring_attack) else null
        put(row(if (compact) 74 else 112).apply {
            val padding = u(if (compact) 7 else 10)
            setPadding(u(18), padding, u(18), padding)
            put(sideMark(own), WRAP_CONTENT)
            if (move != null) {
                put(label(move, 36, GOLD).apply { maxWidth = u(218) }, WRAP_CONTENT, start = 35)
            }
            share(label(paragraph.text, 35, IVORY, display = false), start = 40)
            entry.damage?.let { amount ->
                put(label(str(R.string.health), 32, MUTED), WRAP_CONTENT, start = 26)
                put(label(if (amount == 0) "0" else "−$amount", 45, if (amount == 0) MUTED else CORAL,
                    Gravity.END).apply { minimumWidth = u(83) }, WRAP_CONTENT, start = 22)
            }
        })
        paragraph.following.forEach { text ->
            put(label(text, 33, JADE, display = false).apply {
                setPadding(u(153), 0, u(18), u(16))
            })
        }
        if (!compact) rule(0xFF38534F.toInt())
    }

    private fun LinearLayout.loot(game: SaveSlot.ReadResult.Available, reward: SparringResult.Victory) {
        val items = game.exploration.items.associateBy { it.id }
        for (pair in reward.loot.entries.chunked(2)) {
            put(row().apply {
                gravity = Gravity.CENTER
                for ((index, record) in pair.withIndex()) {
                    val item = items.getValue(record.key)
                    put(row(151).apply {
                        border(R.drawable.jade_cell)
                        setPadding(u(22), u(13), u(24), u(13))
                        put(itemImage(item), u(109), u(109))
                        share(label(item.name, 40), start = 16)
                        put(label(str(R.string.inventory_stack_count, record.value), 35, GOLD), WRAP_CONTENT)
                    }, u(525), start = index * 24)
                }
            }, top = 8)
        }
    }
}

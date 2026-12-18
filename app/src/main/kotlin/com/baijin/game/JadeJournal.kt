package com.baijin.game

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.baijin.game.core.Exploration
import com.baijin.game.core.HerbDisputeStage
import com.baijin.game.core.PursuitStatus
import com.baijin.game.core.QuestStage
import com.baijin.game.core.QuestView

private data class JournalEntry(
    val id: String,
    val title: String,
    val status: String,
    val group: Int,
    val quest: QuestView? = null,
    val notes: List<String> = emptyList(),
)

private fun JadeMenu.entries(view: Exploration): List<JournalEntry> = buildList {
    for (q in view.quests.sortedByDescending { it.awaitsTurnIn && it.turnInBlock == null }) {
        val group = when (q.round?.stage) {
            null -> R.string.jade_inactive
            QuestStage.TURNED_IN -> R.string.jade_done
            else -> R.string.jade_current
        }
        val status = when {
            q.round == null -> if (q.acceptanceBlock == null) R.string.jade_accept else R.string.jade_locked
            group == R.string.jade_done -> R.string.jade_done
            q.awaitsConfirmation -> R.string.jade_pending
            q.awaitsTurnIn && q.turnInBlock == null -> R.string.jade_ready
            else -> R.string.jade_ongoing
        }
        add(JournalEntry(q.quest.id, q.quest.name, str(status), group, q))
    }
    view.pursuit?.let { pursuit ->
        val round = pursuit.round ?: return@let
        val status = when {
            round.completed -> R.string.jade_done
            pursuit.status == PursuitStatus.EXPIRED -> R.string.jade_expired
            else -> R.string.jade_ongoing
        }
        add(JournalEntry("pursuit", str(R.string.pursuit), str(status),
            if (round.completed) R.string.jade_done else R.string.jade_current,
            notes = buildList { descriptions.pursuitDescription(pursuit) { add(it) } }))
    }
    view.herbDispute?.stage?.let { stage ->
        val status = when (stage) {
            HerbDisputeStage.REPORTED, HerbDisputeStage.HUNT_DONE -> R.string.jade_done
            HerbDisputeStage.TARGET_GONE -> R.string.jade_closed
            else -> R.string.jade_ongoing
        }
        add(JournalEntry("herb", str(R.string.herb_dispute), str(status),
            if (status == R.string.jade_ongoing) R.string.jade_current else R.string.jade_done,
            notes = listOf(descriptions.herbDescription(view))))
    }
    view.sealTrials?.takeIf { it.opened }?.let { seals ->
        val status = str(R.string.jade_tokens, seals.trials.count { it.collected }, seals.trials.size)
        add(JournalEntry("seals", str(R.string.seal_trials), status,
            if (seals.verified) R.string.jade_done else R.string.jade_current,
            notes = buildList { descriptions.sealDescription(view, { add(it) }) }))
    }
    view.finale?.progress?.let(context::endingText)?.let { ending ->
        add(JournalEntry("ending", str(R.string.jade_record), str(R.string.jade_done), R.string.jade_done, notes = listOf(ending)))
    }
}

internal fun JadeMenu.journal(game: SaveSlot.ReadResult.Available): View {
    val view = game.exploration
    val all = entries(view)
    val current = all.filter { it.group == R.string.jade_current }
    val selected = all.find { it.id == questId } ?: current.firstOrNull()
        ?: all.firstOrNull { it.status == str(R.string.jade_accept) } ?: all.firstOrNull()
    if (questId == null && selected != null && current.isEmpty()) expanded.add(selected.group)
    questId = selected?.id
    val list = column().apply {
        fun showEntry(item: JournalEntry) {
            val image = when {
                item.quest == null -> R.drawable.jade_scroll
                item.quest.awaitsTurnIn -> R.drawable.jade_mail
                else -> R.drawable.jade_flag
            }
            entry(item == selected, icon(image, GOLD), item.title, item.status) {
                questId = item.id
                refresh()
            }
        }
        heading(str(R.string.jade_current), str(R.string.jade_quest_count, current.size))
        current.forEach(::showEntry)
        for (group in listOf(R.string.jade_inactive, R.string.jade_done)) {
            val items = all.filter { it.group == group }
            if (items.isEmpty()) continue
            val open = group in expanded
            put(row().apply {
                minimumHeight = target(110)
                symbol(R.drawable.jade_arrow, MUTED, 36, 18).rotation = if (open) 90f else 0f
                share(label(str(group), 36, MUTED), start = 30)
                interactive {
                    if (open) expanded.remove(group) else expanded.add(group)
                    refresh(resetDetail = false)
                }
            })
            rule()
            if (open) items.forEach(::showEntry)
        }
    }
    val detail = when {
        selected == null -> label(str(R.string.jade_empty), 36, MUTED)
        selected.quest != null -> questPage(selected.quest, selected.status, view)
        else -> column().apply {
            put(banner(selected.title, null, R.drawable.jade_moon) {
                put(label(selected.status, 37, JADE))
            })
            rule(GOLD)
            selected.notes.forEach { put(label(it, 35), top = 25) }
        }
    }
    return split(list, detail)
}

private data class JournalStep(val title: String, val place: String, val done: Boolean)

private fun JadeMenu.questPage(q: QuestView, status: String, view: Exploration): View {
    val quest = q.quest
    val stage = q.round?.stage
    val finished = stage == QuestStage.TURNED_IN
    val ready = q.awaitsTurnIn && q.turnInBlock == null
    val message = quest.id == "training_message"
    val site = when {
        ready || finished -> q.turnInSite
        stage == null -> q.giverSite
        else -> q.objectiveSite ?: q.giverSite
    }
    val portrait = when {
        ready || finished -> quest.turnInNpcId
        stage == null -> quest.giverNpcId
        else -> q.objective?.npcId ?: quest.giverNpcId
    }
    val notes = buildList {
        if (message && ready) add(str(R.string.jade_message_hint, q.turnInName))
        else descriptions.questDescription(q, fromJournal = true) { add(it) }
    }
    val steps = buildList {
        add(JournalStep(str(R.string.jade_accepted, q.giverName), q.giverSite, stage != null))
        q.objective?.let {
            add(JournalStep(if (message) str(R.string.jade_message_objective) else it.actionLabel,
                q.objectiveSite.orEmpty(), finished || stage == QuestStage.READY && !quest.dialogueItemDelivery))
        }
        if (!quest.settleOnObjective && !quest.itemCommission && quest.deliverySceneId == null && q.objective != null) {
            val label = if (message) R.string.jade_message_return else R.string.jade_return_to
            add(JournalStep(str(label, q.turnInName), q.turnInSite, finished))
        }
    }
    return column().apply {
        put(banner(quest.name, status, R.drawable.jade_moon, portrait) {
            put(row(66).apply {
                symbol(R.drawable.jade_pin, JADE, 42)
                share(label(site, 37, JADE), start = 12)
            })
            if (notes.isNotEmpty()) put(label(notes.first(), 34, IVORY, display = false), top = 12)
        })
        rule(0xFFC2A671.toInt())
        notes.drop(1).forEach { put(label(it, 33, MUTED), top = 16) }
        if (stage != null) {
            val focus = steps.indexOfFirst { !it.done }
            steps.forEachIndexed { index, step ->
                put(stepRow(step, index == focus, index > 0, index < steps.lastIndex), top = if (index == 0) 28 else 0)
            }
        }
        rewards(q, view)?.let { put(it, top = 22) }
        q.round?.let { if (quest.repeats) put(label(str(R.string.quest_round, it.number), 30, MUTED), top = 10) }
    }
}

private fun JadeMenu.stepRow(step: JournalStep, current: Boolean, before: Boolean, after: Boolean) = row(88).apply {
    val marker = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val x = width / 2f
            val y = height / 2f
            paint.color = MUTED
            paint.strokeWidth = u(3).toFloat()
            if (before || after) canvas.drawLine(x, if (before) 0f else y, x, if (after) height.toFloat() else y, paint)
            paint.color = when {
                current -> CORAL
                step.done -> 0xFF387966.toInt()
                else -> 0xFF50675F.toInt()
            }
            canvas.drawCircle(x, y, u(21).toFloat(), paint)
            if (step.done) {
                val tick = context.getDrawable(R.drawable.jade_tick) ?: return
                tick.setBounds(x.toInt() - u(16), y.toInt() - u(16), x.toInt() + u(16), y.toInt() + u(16))
                tick.draw(canvas)
            } else {
                paint.color = 0xFF173432.toInt()
                canvas.drawCircle(x, y, u(19).toFloat(), paint)
                if (current) {
                    paint.color = CORAL
                    canvas.rotate(45f, x, y)
                    canvas.drawRect(x - u(9), y - u(9), x + u(9), y + u(9), paint)
                }
            }
        }
    }
    put(marker, u(60), MATCH_PARENT)
    share(label(step.title, 36, if (current) CORAL else IVORY), 2f, 20)
    share(label(step.place, 32, MUTED, Gravity.END), start = 12)
}

private fun JadeMenu.rewards(q: QuestView, view: Exploration): View? {
    val quest = q.quest
    val reward = quest.reward
    val items = buildList {
        if (quest.objectives.any { it.commissionTarget != null }) {
            val paid = q.round?.commission?.takeIf { q.round?.stage == QuestStage.TURNED_IN }
            when {
                paid == null -> add(str(R.string.commission_random) to null)
                paid.inPotential -> add(str(R.string.jade_potential_gain, paid.potential) to R.drawable.jade_lotus)
                else -> add(str(R.string.jade_exp_gain, paid.experience) to null)
            }
        }
        if (reward.potential > 0) add(str(R.string.jade_potential_gain, reward.potential) to R.drawable.jade_lotus)
        quest.turnInAffinity?.let { add(str(R.string.jade_affinity_gain, q.turnInName, it.increase) to R.drawable.jade_heart) }
        if (reward.coins > 0) add(str(R.string.jade_coin_gain, reward.coins) to R.drawable.jade_coin)
        if (reward.experience > 0) add(str(R.string.jade_exp_gain, reward.experience) to null)
        reward.items.forEach { grant ->
            view.items.find { it.id == grant.itemId }?.let { add(str(R.string.jade_item_gain, it.name, grant.quantity) to null) }
        }
        q.grantedArtNames.forEach { add(it to null) }
    }
    if (items.isEmpty()) return null
    return column().apply {
        background = GradientDrawable().apply {
            setColor(0xAA304B43.toInt())
            setStroke(u(2), 0xFF827452.toInt())
            cornerRadius = u(8).toFloat()
        }
        setPadding(u(24), u(8), u(16), u(8))
        items.chunked(2).forEachIndexed { index, pair ->
            put(row(80).apply {
                val title = if (quest.settleOnObjective) R.string.jade_settlement else R.string.jade_rewards
                put(label(if (index == 0) str(title) else "", 33, MUTED), u(175))
                put(View(context).apply { setBackgroundColor(0xFFB6975F.toInt()) }, u(2), u(46))
                pair.forEach { (name, image) ->
                    val tint = when (image) {
                        R.drawable.jade_heart -> CORAL
                        R.drawable.jade_lotus -> JADE
                        else -> GOLD
                    }
                    share(row().apply {
                        if (image != null) symbol(image, tint, 42)
                        share(label(name, 35, tint), start = 10)
                    }, start = 25)
                }
            })
        }
    }
}

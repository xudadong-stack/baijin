package com.baijin.game

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import com.baijin.game.core.Exploration
import com.baijin.game.core.PursuitRound
import com.baijin.game.core.PursuitView
import com.baijin.game.core.QuestStage
import com.baijin.game.core.QuestView
import com.baijin.game.core.SealTrialsView
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.NpcService

/** The originating NPC menu owns navigation. Only the detail column scrolls during a transaction. */
internal fun JadeLayout.serviceSheet(
    exploration: Exploration, service: NpcService, title: String, body: LinearLayout, backLabel: Int,
    locked: Boolean, scroll: ScrollView, back: () -> Unit,
) = column().apply {
    border(R.drawable.jade_sheet)
    setPadding(u(17), u(14), u(21), u(36))
    val icon = when (service) {
        NpcService.TRAINING -> R.drawable.jade_book
        NpcService.PURSUIT, NpcService.TRIAL -> R.drawable.jade_flag
        NpcService.HERB_DISPUTE -> R.drawable.jade_bowl
        else -> R.drawable.jade_scroll
    }
    put(sheetTitle(title, icon, back))
    val previous = action(str(backLabel), !locked, click = back).apply { centerMark(R.drawable.jade_back, 36) }
    // Multiple entries keep their own actions beside their costs, especially restitution and drills.
    val multiple = service == NpcService.SECT || service == NpcService.RESTITUTION && exploration.restitution.size > 1
    val last = body.getChildAt(body.childCount - 1)
    val single = last?.takeIf { !multiple && it.isClickable && (0 until body.childCount).count { body.getChildAt(it).isClickable } == 1 }
    single?.let(body::removeView)
    val choices = service == NpcService.HERB_DISPUTE && last is LinearLayout && last.childCount == 2 &&
        last.getChildAt(0).isClickable && last.getChildAt(1).isClickable
    if (choices) body.removeView(last)
    val portrait = servicePortrait(exploration, if (choices) 270 else 336)
    if (choices) portrait.put(previous, top = 14)
    scroll.addView(body, MATCH_PARENT, WRAP_CONTENT)
    put(row().apply {
        setPadding(u(22), u(26), u(33), 0)
        put(ScrollView(context).apply {
            isFillViewport = true
            addView(portrait, MATCH_PARENT, WRAP_CONTENT)
        }, u(367), MATCH_PARENT)
        put(icon(R.drawable.jade_divider), u(23), MATCH_PARENT, start = 15)
        put(column().apply {
            put(scroll, height = 0, weight = 1f)
            if (choices) put(last, top = 12)
            else put(row().apply {
                share(previous)
                if (single != null) share(single, 1.39f, start = 22)
            }, top = 12)
        }, 0, MATCH_PARENT, 1f, start = 39)
    }, height = 0, weight = 1f)
}

internal fun JadeLayout.serviceHeading(title: String, state: String? = null, end: String? = null) = column().apply {
    put(row(91).apply {
        put(label(title, if (title.length > 7) 39 else 46).apply { maxWidth = u(475) }, WRAP_CONTENT)
        state?.let { put(stamp(it), WRAP_CONTENT, start = 21) }
        end?.let { share(label(it, 34, MUTED, Gravity.END), start = 12) }
    })
    rule(top = 5)
}

internal fun JadeLayout.payment(item: ItemDefinition, quantity: Int, available: Int, worn: Boolean = false) = row(99).apply {
    put(itemImage(item), u(64), u(64))
    share(label(str(R.string.jade_item_gain, item.name, quantity), 37), start = 21)
    val enough = available >= quantity
    val stock = when {
        !enough -> str(R.string.jade_need_more, available, quantity - available)
        worn -> str(R.string.jade_unworn_count, available)
        else -> str(R.string.jade_available, available)
    }
    put(label(stock, 34, if (enough) JADE else CORAL, Gravity.END), WRAP_CONTENT)
}

internal fun JadeLayout.errand(view: QuestView, exploration: Exploration, offered: Boolean) = column().apply {
    val quest = view.quest
    val round = view.round
    val state = when {
        offered -> R.string.jade_accept
        round == null -> R.string.jade_locked
        round.stage == QuestStage.TURNED_IN -> R.string.jade_done
        view.awaitsTurnIn -> R.string.jade_ready
        else -> R.string.jade_in_progress
    }
    put(serviceHeading(quest.name, str(state), round?.let { str(R.string.quest_round, it.number) }))
    if (!offered && round?.stage == QuestStage.TURNED_IN) return@apply
    if (quest.deliverySceneId != null) put(row(98).apply {
        symbol(R.drawable.jade_pin, GOLD, 42)
        put(label(str(R.string.jade_travel_to), 34, MUTED), WRAP_CONTENT, start = 18)
        share(label(view.turnInPlace, 36), start = 36)
    })
    val required = quest.turnInItems
    for (amount in required) {
        val item = exploration.items.first { it.id == amount.itemId }
        val available = exploration.inventory.stacks.firstOrNull { it.item.id == item.id }?.available ?: 0
        if (quest.deliverySceneId != null && offered) {
            put(label(str(R.string.jade_item_gain, item.name, amount.quantity), 37, GOLD))
        } else put(payment(item, amount.quantity, available, item.equipment != null))
    }
    val reward = quest.reward
    reward.items.forEach { amount ->
        val item = exploration.items.first { it.id == amount.itemId }
        put(row(100).apply {
            put(itemImage(item), u(65), u(65))
            share(label(str(R.string.jade_obtain, item.name, amount.quantity), 37, JADE), start = 20)
            put(label(str(R.string.jade_after_turn_in), 32, MUTED), WRAP_CONTENT)
        })
    }
    if (reward.coins + reward.potential + reward.experience > 0) put(row(83).apply {
        setBackgroundColor(0x550D2222)
        setPadding(u(12), 0, u(12), 0)
        put(label(str(R.string.jade_rewards_short), 33, MUTED), WRAP_CONTENT)
        if (reward.coins > 0) share(label(str(R.string.jade_coin_gain, reward.coins), 34, JADE, Gravity.CENTER))
        if (reward.potential > 0) share(label(str(R.string.jade_potential_gain, reward.potential), 34, JADE, Gravity.CENTER))
        if (reward.experience > 0) share(label(str(R.string.jade_exp_gain, reward.experience), 34, JADE, Gravity.END), 1.35f)
    }, top = 6)
}

internal fun Context.pursuitCoins(round: PursuitRound): String =
    if (round.bonusCoins > 0) getString(R.string.pursuit_coin_breakdown, round.totalCoins, round.lootCoins, round.bonusCoins)
    else getString(R.string.jade_coin_gain, round.lootCoins)

internal fun JadeLayout.pursuitCard(view: PursuitView) = column().apply {
    val round = checkNotNull(view.round)
    put(serviceHeading(view.targetName.orEmpty(), str(R.string.jade_ongoing), str(R.string.jade_pursuit_tier, round.tier)))
    put(row(88).apply {
        symbol(R.drawable.jade_pin, GOLD, 44)
        put(label(str(R.string.jade_pursuit_where), 34, MUTED), WRAP_CONTENT, start = 16)
        share(label(view.placeName.orEmpty(), 37), start = 25)
    })
    put(label(str(R.string.jade_pursuit_time, view.remainingTime), 36, CORAL).apply { mark(R.drawable.jade_clock, 40) })
    put(label(str(R.string.jade_pursuit_tip), 33, MUTED), top = 9)
    put(row(84).apply {
        put(label(str(R.string.jade_rewards_short), 34, MUTED), WRAP_CONTENT)
        share(label(str(R.string.jade_exp_gain, round.experience), 36, JADE), start = 33)
        share(label(str(R.string.jade_potential_gain, round.potential), 36, JADE))
    })
    put(label(context.pursuitCoins(round), 35, GOLD))
}

internal fun JadeLayout.sealSheet(
    exploration: Exploration, trials: SealTrialsView, locked: Boolean, notice: String?, backLabel: Int,
    back: () -> Unit, begin: (String) -> Unit,
) = column().apply {
    border(R.drawable.jade_sheet)
    setPadding(u(18), u(14), u(18), u(35))
    put(sheetTitle(str(R.string.seal_trials), R.drawable.jade_flag, back))
    val held = trials.trials.count { it.collected }
    val npc = checkNotNull(exploration.dialogue).npc
    put(row(95).apply {
        put(label(npc.name, 39), WRAP_CONTENT, start = 42)
        share(label(exploration.locations.firstOrNull { it.id == npc.locationId }?.name ?: exploration.scene.name, 34, MUTED), start = 30)
        put(label(str(R.string.seal_summary, held, trials.trials.size), 37, GOLD), WRAP_CONTENT)
        put(View(context), u(42), 1)
    })
    val grid = row().apply {
        gravity = Gravity.TOP
        setPadding(u(34), 0, u(34), 0)
        val half = (trials.trials.size + 1) / 2
        for ((index, group) in trials.trials.chunked(maxOf(1, half)).withIndex()) {
            if (index > 0) put(icon(R.drawable.jade_divider), u(19), MATCH_PARENT, start = 22)
            share(column().apply {
                for (trial in group) {
                    val eligible = trial.encounterId in exploration.formalBattleIds
                    val pending = !trial.known && held < trial.minimumTokens
                    val color = when {
                        trial.collected -> JADE
                        eligible -> GOLD
                        pending -> MUTED
                        else -> IVORY
                    }
                    val status = when {
                        trial.collected -> str(R.string.seal_token_collected, trial.token)
                        trial.known -> str(R.string.jade_seal_known)
                        pending -> str(R.string.jade_seal_need, trial.minimumTokens)
                        else -> trial.cluePlace
                    }
                    put(row(152).apply {
                        setPadding(u(14), u(11), u(18), u(11))
                        put(label(trial.name.take(1), 47, color, Gravity.CENTER).apply {
                            border(R.drawable.jade_cell)
                        }, u(84), u(84))
                        share(column().apply {
                            put(label(trial.name, 38, color))
                            put(label(status, 33, MUTED), top = 8)
                        }, start = 25)
                        if (eligible) {
                            val text = str(if (trial.collected) R.string.jade_again else R.string.jade_seal_ready)
                            put(label(text, 34, color), WRAP_CONTENT)
                            symbol(if (trial.collected) R.drawable.jade_tick else R.drawable.jade_arrow, color, 37, 9)
                            if (!trial.collected) border(R.drawable.jade_cell_on)
                            contentDescription = trial.name + " · " + status + " · " + text
                            interactive(!locked) { begin(trial.encounterId) }
                        } else symbol(when {
                            trial.collected -> R.drawable.jade_tick
                            pending -> R.drawable.jade_lock
                            else -> R.drawable.jade_pin
                        }, color, 42)
                    })
                    rule()
                }
            }, start = if (index == 0) 0 else 22)
        }
    }
    put(ScrollView(context).apply { addView(grid, MATCH_PARENT, WRAP_CONTENT) }, height = 0, weight = 1f)
    put(row().apply {
        val help = if (trials.verified) R.string.seal_verified else R.string.jade_seal_help
        share(label(notice ?: str(help), 34, if (notice == null) MUTED else JADE), start = 40)
        put(action(str(backLabel), true, click = back).apply { centerMark(R.drawable.jade_back, 36) }, u(387), start = 21)
    }, top = 12)
}

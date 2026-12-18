package com.baijin.game

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.TextView
import com.baijin.game.core.GameState
import com.baijin.game.core.PlatinumChore
import com.baijin.game.core.PlatinumJournalEntry
import com.baijin.game.core.PlatinumNpcProfiles
import com.baijin.game.core.PursuitStatus
import com.baijin.game.core.PlatinumHouseworkState
import com.baijin.game.core.PlatinumTown
import com.baijin.game.core.PlatinumTownConfirmation
import com.baijin.game.core.PlatinumTownReply
import com.baijin.game.core.PlatinumTownSale
import com.baijin.game.core.label
import kotlin.random.Random

internal class PlatinumTownUi(private val context: Context, private val host: PlatinumHost) {
    private val town by lazy { PlatinumTown(host.content) }
    private val handler = Handler(Looper.getMainLooper())
    private var workDialog: Dialog? = null
    private var workLabel: TextView? = null
    private var displayedWork: PlatinumHouseworkState? = null
    private var workTimer: Runnable? = null

    private fun oldPursuit(state: GameState): String? {
        val view = host.legacyQuests?.pursuitView(state) ?: return null
        return when (view.status) {
            PursuitStatus.ACTIVE -> "前往${view.placeName}，追缉${view.targetName}。剩余 ${view.remainingTime} 个时间单位。"
            PursuitStatus.COOLDOWN -> "上一轮追缉已完成，${view.remainingTime} 个时间单位后再来。"
            else -> null
        }
    }

    private fun finishPreviousRound(state: GameState, number: Int): Boolean {
        val archive = host.legacyQuests ?: return false
        if (number == 3 || number == 125) oldPursuit(state)?.let {
            show("追缉", it)
            return true
        }
        val npc = PlatinumNpcProfiles.byOriginalNumber(number) ?: return false
        val view = archive.commissionAt(state, npc.id) ?: return false
        val message = view.requirement?.let { context.requirementText(it) } ?: view.instruction
        if (view.contactNpcId != npc.id || view.requirement != null) {
            show(view.title, message)
        } else {
            JadePrompt(context).show(view.title, message, view.confirmation) {
                val latest = current() ?: return@show
                val result = archive.confirmCommission(latest, npc.id, view) ?: return@show
                val blocked = result.requirement
                if (blocked != null) show(view.title, context.requirementText(blocked))
                else host.submit(latest, result.state, result.notice)
            }
        }
        return true
    }

    fun talk(number: Int) {
        val state = current() ?: return
        if (finishPreviousRound(state, number)) return
        val title = town.npcName(state, number)
        val reply = town.talk(state, number, Random.Default)
        val confirm = reply.confirmation
        if (confirm == null) {
            resolve(state, title, reply)
        } else {
            val ask = {
                JadePrompt(context).show(title, reply.text, if (confirm is PlatinumTownConfirmation.Exchange) "交换" else "交物") {
                    val latest = current() ?: return@show
                    resolve(latest, title, town.confirm(latest, confirm))
                }
                Unit
            }
            val proposed = reply.proposed
            if (proposed == null) ask() else host.submit(state, proposed, saved = ask)
        }
    }

    fun shop(number: Int) {
        val state = current() ?: return
        if (!town.canReach(state, number)) return
        val pawn = number == 11
        val name = town.npcName(state, number)
        val itemsById = host.content.items.associateBy { it.id }
        val layout = JadePrompt(context)
        lateinit var dialog: Dialog
        lateinit var header: TextView
        lateinit var rows: android.widget.LinearLayout
        fun render(latest: GameState, feedback: String? = null): Unit = with(layout) {
            header.text = listOfNotNull("持有 ${latest.coins} 铜钱", feedback).joinToString(" · ")
            rows.removeAllViews()
            val goods = town.sales(latest, number)
            if (goods.isEmpty()) rows.put(label(if (pawn) "没有可列出的典当物。" else "目前没有商品。", display = false))
            for (line in goods) rows.put(row().apply {
                val count = if (pawn) "持有 ${line.quantity} · 可用 ${line.available}" else "持有 ${line.quantity}"
                val button = if (pawn) "典当 ${line.price} 铜" else "购买 ${line.price} 铜"
                val info = listOfNotNull(line.name, count, line.details, "已穿戴".takeIf { line.worn }).joinToString("\n")
                val item = itemsById[line.itemId]
                if (item != null) put(itemImage(item), u(100), u(100))
                share(label(info, 31, display = false), start = if (item != null) 14 else 0)
                put(action(button, !pawn || line.available > 0, primary = true) {
                    if (!dialog.isShowing) return@action
                    confirmTrade(number, name, line, pawn) { expected, reply ->
                        val proposed = reply.proposed
                        if (proposed == null) render(expected, message(reply))
                        else host.submit(expected, proposed, saved = {
                            if (reply.closeShop) {
                                dialog.dismiss()
                                show(name, reply.text)
                            } else if (dialog.isShowing) {
                                render(current() ?: proposed, reply.text)
                            }
                        })
                    }
                }, target(336), target(124), start = 18)
            }, top = 16)
            Unit
        }
        dialog = layout.show(
            name,
            if (pawn) "有什么不用的东西就拿来吧！" else "要买什么你自己看看吧！",
            mark = R.drawable.jade_coin,
            width = 1240,
            content = {
                with(layout) {
                    header = label("", 32, GOLD, display = false)
                    rows = column()
                    put(header, top = 10)
                    put(rows)
                }
            },
        )
        render(state)
    }

    private fun confirmTrade(
        seller: Int, name: String, line: PlatinumTownSale, pawn: Boolean,
        answer: (GameState, PlatinumTownReply) -> Unit,
    ) {
        val action = if (pawn) "典当" else "购买"
        val text = if (pawn) {
            val item = if (line.worn) "未穿戴的备用件" else "一件"
            "${line.name} · $item\n典当后获得 ${line.price} 铜钱。"
        } else "${line.name} ×1\n花费 ${line.price} 铜钱。"
        JadePrompt(context).show("$name · $action", text, action, mark = R.drawable.jade_coin) {
            val latest = current() ?: return@show
            val reply = if (pawn) town.pawn(latest, line.itemId, selectedWorn = false)
                else town.buy(latest, seller, line.itemId)
            answer(latest, reply)
        }
    }

    fun journal() {
        val state = current() ?: return
        val entries = buildList {
            host.legacyQuests?.commissions(state)?.forEach { view ->
                add(PlatinumJournalEntry(view.title, view.requirement?.let { context.requirementText(it) } ?: view.instruction))
            }
            oldPursuit(state)?.let { add(PlatinumJournalEntry("追缉", it)) }
            addAll(town.journal(state))
        }
        val layout = JadePrompt(context)
        layout.show("任务簿", if (entries.isEmpty()) "眼下没有进行中的差事。" else null,
            mark = R.drawable.jade_journal, width = 1240, content = {
                with(layout) {
                    for (entry in entries) {
                        put(label(entry.title, 36, GOLD, display = false), top = 22)
                        put(label(entry.text, 32, display = false), top = 8)
                    }
                }
            })
    }

    fun fish() {
        val state = current() ?: return
        JadePrompt(context).show("抛竿", "手部须装备钓杆。\n每次抛竿消耗 40 气血，经过 4 个游戏时间单位。\n当前气血 ${state.character.health}。",
            "抛竿", mark = R.drawable.jade_fish) {
            val latest = current() ?: return@show
            val reply = town.fish(latest, Random.Default)
            val proposed = reply.proposed
            val catch = reply.fishingCatch
            if (proposed != null && catch != null) host.submitFishing(latest, proposed, catch, reply.text)
            else resolve(latest, "渔获", reply)
        }
    }

    fun notice() {
        val state = current() ?: return
        show("衙门告示", oldPursuit(state) ?: town.notice(state).text)
    }

    fun mat() {
        val state = current() ?: return
        resolve(state, "草席", town.mat(state))
    }

    fun chore(chore: PlatinumChore): Boolean {
        val state = current() ?: return false
        val begun = town.chore(state, chore) ?: return false
        resolve(state, chore.label, begun) {
            if (begun.proposed?.platinum?.housework?.working != null) resumeWork()
            else show(chore.label, message(begun))
        }
        return true
    }

    fun useItem(itemId: String): Boolean {
        val state = current() ?: return false
        val action = town.itemAction(itemId) ?: return false
        val item = host.content.items.firstOrNull { it.id == itemId } ?: return false
        JadePrompt(context).show(item.name, "${action}一份${item.name}？\n持有 ${state.inventory[itemId] ?: 0} 份",
            action, mark = R.drawable.jade_bag) {
            val latest = current() ?: return@show
            val reply = town.useItem(latest, itemId, Random.Default) ?: return@show
            resolve(latest, item.name, reply)
        }
        return true
    }

    fun claimBook(itemId: String): Boolean {
        val state = current() ?: return false
        val reply = town.claimBook(state, itemId) ?: return false
        resolve(state, "取书", reply)
        return true
    }

    fun resumeWork() {
        val state = current() ?: return
        val work = state.platinum.housework
        val chore = work.working ?: return suspendWork()
        if (displayedWork == work) return
        if (workDialog?.isShowing != true) showWorkDialog()
        displayedWork = work
        workLabel?.text = context.getString(R.string.platinum_chore_step, chore.label, work.step + 1,
            chore.steps.size, chore.steps[work.step])
        workTimer?.let(handler::removeCallbacks)
        workTimer = Runnable { finishStep(work) }.also { handler.postDelayed(it, WORK_STEP_MILLIS) }
    }

    fun suspendWork() {
        workTimer?.let(handler::removeCallbacks)
        workTimer = null
        displayedWork = null
        workLabel = null
        val dialog = workDialog
        workDialog = null
        dialog?.dismiss()
    }

    private fun finishStep(work: PlatinumHouseworkState) {
        workTimer = null
        if (workDialog?.isShowing != true) return
        val state = current() ?: run {
            displayedWork = null
            return
        }
        val reply = town.advanceWork(state, work) ?: return
        val proposed = reply.proposed ?: return
        val accepted = host.submit(state, proposed, saved = {
            if (proposed.platinum.housework.working == null) {
                suspendWork()
                if (current() != null) show("家务", reply.text)
            } else resumeWork()
        })
        if (!accepted) displayedWork = null
    }

    private fun showWorkDialog() {
        val dialog = Dialog(context)
        val layout = JadeLayout(context)
        val screen = context.resources.displayMetrics
        layout.scale = minOf(screen.widthPixels / 1920f, screen.heightPixels / 1080f)
        val body = with(layout) {
            column().apply {
                border(R.drawable.jade_sheet)
                setPadding(u(48), u(36), u(48), u(36))
                put(label("", 40, IVORY, Gravity.CENTER, display = false).also { workLabel = it })
            }
        }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(body, android.view.ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        dialog.setCancelable(false)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            setDimAmount(.28f)
        }
        dialog.show()
        dialog.window?.setLayout(minOf(screen.widthPixels - context.dp(32), maxOf(layout.u(975), context.dp(320))), WRAP_CONTENT)
        workDialog = dialog
    }

    private fun resolve(state: GameState, title: String, reply: PlatinumTownReply, saved: () -> Unit = {
        show(title, message(reply))
    }) {
        val proposed = reply.proposed
        if (proposed == null) show(title, message(reply))
        else host.submit(state, proposed, saved = saved)
    }

    private fun message(reply: PlatinumTownReply) = reply.requirement?.let(context::requirementText) ?: reply.text

    private fun show(title: String, text: String) {
        if (text.isNotBlank()) JadePrompt(context).show(title, text)
    }

    private fun current(): GameState? = host.state?.takeIf(town::isAvailable)

    private companion object {
        const val WORK_STEP_MILLIS = 1_875L
    }
}

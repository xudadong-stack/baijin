package com.baijin.game

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.OneShotPreDrawListener
import com.baijin.game.core.CombatAction
import com.baijin.game.core.CombatOption
import com.baijin.game.core.CombatOptions
import com.baijin.game.core.Force

/** Only the list scrolls. The sheet stops below the live health and round display. */
internal class JadeCombatMenu(layout: JadeLayout, private val arena: View) : JadeLayout(layout.context) {
    init { scale = layout.scale }
    private var dialog: Dialog? = null

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    fun show(title: String, mark: Int, history: Boolean = false, narrow: Boolean = false,
             content: LinearLayout.() -> Unit) {
        dismiss()
        val menu = Dialog(context)
        dialog = menu
        val body = column().apply {
            setPadding(u(48), u(6), u(48), u(20))
            content()
        }
        val scroll = ScrollView(context).apply { addView(body, MATCH_PARENT, WRAP_CONTENT) }
        val sheet = column().apply {
            border(R.drawable.jade_sheet)
            setPadding(u(17), u(16), u(17), u(16))
            put(sheetTitle(title, mark, ::dismiss))
            put(scroll, height = WRAP_CONTENT, weight = 1f)
        }
        val width = minOf(arena.width - u(80), u(if (history) 1560 else if (narrow) 1170 else 1340))
        val available = (arena.height * if (history) .92f else .59f).toInt()
        sheet.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.AT_MOST))
        menu.requestWindowFeature(Window.FEATURE_NO_TITLE)
        menu.setContentView(sheet)
        menu.setCanceledOnTouchOutside(true)
        menu.setOnKeyListener { _, code, event ->
            if (code != KeyEvent.KEYCODE_ESCAPE) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP) dismiss()
            true
        }
        menu.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(if (history) .62f else .26f)
            if (!history) attributes = attributes.apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = u(24)
            }
        }
        menu.show()
        menu.window?.setLayout(width, sheet.measuredHeight)
        if (history) OneShotPreDrawListener.add(scroll) { scroll.scrollTo(0, body.height) }
    }

    private fun LinearLayout.choice(mark: Int, name: String, detail: String, state: String = "",
                                    option: CombatOption? = null, select: () -> Unit) {
        val reason = option?.requirement?.let(context::requirementText)
        if (childCount > 0) rule(0xFF39554F.toInt())
        put(row().apply {
            minimumHeight = target(127)
            setPadding(u(11), u(12), u(10), u(12))
            symbol(mark, GOLD, 50)
            put(label(name, 39), u(220), start = 36)
            put(View(context).apply { setBackgroundColor(0x77D3BB80) }, u(2), u(44))
            share(label(detail, 34, MUTED, display = false), 1.45f, start = 38)
            if (reason != null || state.isNotEmpty()) {
                share(label(reason ?: state, 34, if (reason == null) JADE else CORAL, Gravity.END), start = 16)
            }
            if (reason == null) symbol(R.drawable.jade_arrow, GOLD, 32, 28)
            interactive(reason == null) {
                dismiss()
                select()
            }
        })
    }

    private fun LinearLayout.empty(text: Int) =
        put(label(str(text), 36, MUTED, Gravity.CENTER).apply { minimumHeight = u(180) })

    fun moves(options: List<CombatOption>, submit: (CombatAction) -> Unit) =
        show(str(R.string.jade_moves), R.drawable.jade_tai) {
            if (options.isEmpty()) empty(R.string.sparring_no_moves)
            for (option in options) {
                val force = (option.action as? CombatAction.Move)?.force?.takeIf(Force::formalOnly)
                val detail = listOfNotNull(str(R.string.jade_cost, option.cost), force?.let {
                    str(R.string.combat_force_option, it.cost, it.power)
                }).joinToString("\n")
                choice(R.drawable.jade_fist, option.name, detail, str(R.string.jade_ready_move), option) {
                    submit(option.action)
                }
            }
        }

    fun items(game: SaveSlot.ReadResult.Available, options: List<CombatOption>, submit: (CombatAction) -> Unit) {
        fun medicine(option: CombatOption) {
            val id = (option.action as CombatAction.Medicine).itemId
            val item = game.exploration.items.first { it.id == id }
            val health = checkNotNull(game.sparring).fight.player.health
            show(str(R.string.jade_items), R.drawable.jade_pack, narrow = true) {
                put(row(265).apply {
                    val art = FrameLayout(context)
                    art.addView(icon(R.drawable.jade_halo), MATCH_PARENT, MATCH_PARENT)
                    art.addView(itemImage(item), FrameLayout.LayoutParams(u(165), u(165), Gravity.CENTER).apply {
                        marginStart = u(14)
                    })
                    put(art, u(288), u(220))
                    share(column().apply {
                        put(row().apply {
                            put(label(item.name, 50), WRAP_CONTENT)
                            share(label(str(R.string.inventory_owned, option.quantity), 34, MUTED), start = 42)
                        })
                        put(row(94).apply {
                            symbol(R.drawable.jade_heart, CORAL, 39)
                            put(label(str(R.string.health)), WRAP_CONTENT, start = 14)
                            put(label(health.toString(), 43, CORAL), WRAP_CONTENT, start = 36)
                            put(label("→", 36, MUTED), WRAP_CONTENT, start = 30)
                            put(label((health + option.recovery).toString(), 43, JADE), WRAP_CONTENT, start = 30)
                            share(label("+" + option.recovery, 38, JADE, Gravity.END))
                        })
                        put(label(option.requirement?.let(context::requirementText) ?: str(R.string.jade_medicine_notice),
                            33, if (option.requirement == null) MUTED else CORAL))
                    }, start = 15)
                })
                confirm(R.string.jade_use_medicine, option.requirement == null) { submit(option.action) }
            }
        }
        if (options.size == 1) return medicine(options.single())
        show(str(R.string.jade_items), R.drawable.jade_pack) {
            if (options.isEmpty()) empty(R.string.sparring_no_items)
            for (option in options) {
                choice(R.drawable.jade_heart, option.name, str(R.string.inventory_owned, option.quantity),
                    str(R.string.jade_recovery, option.recovery), option) { medicine(option) }
            }
        }
    }

    fun more(options: CombatOptions, force: Force, change: (Force) -> Unit, submit: (CombatAction) -> Unit,
             platinum: Boolean = false) =
        show(str(R.string.jade_more), R.drawable.jade_dots) {
            if (options.innerPowerUnlocked) {
                val breath = options.breath
                choice(R.drawable.jade_lotus, breath.name, str(R.string.jade_breath, breath.cost, breath.recovery),
                    option = breath) { submit(breath.action) }
                choice(R.drawable.jade_flame, str(R.string.combat_force), str(R.string.jade_force_help), forceName(force)) {
                    chooseForce(force, platinum, change)
                }
            }
            options.fleePercent?.let { percent ->
                choice(R.drawable.jade_speed, str(R.string.combat_flee), str(R.string.jade_flee_notice),
                    str(R.string.jade_odds, percent)) {
                    show(str(R.string.combat_flee), R.drawable.jade_speed, narrow = true) {
                        put(label(str(R.string.combat_flee_confirm, percent), 38, IVORY, Gravity.CENTER)
                            .apply { minimumHeight = u(190) })
                        confirm(R.string.combat_flee) { submit(CombatAction.Flee) }
                    }
                }
            }
            if (childCount == 0) empty(R.string.combat_inner_locked)
        }

    private fun LinearLayout.confirm(text: Int, enabled: Boolean = true, submit: () -> Unit) {
        put(row().apply {
            share(action(str(R.string.cancel), true, click = ::dismiss))
            share(action(str(text), enabled, true) {
                if (dialog?.isShowing == true) {
                    dismiss()
                    submit()
                }
            }, start = 22)
        }, top = 10)
    }

    private fun forceName(value: Force): String = when (value) {
        Force.NONE -> str(R.string.jade_force_none)
        Force.LIGHT -> str(R.string.jade_force_light)
        Force.STRONG -> str(R.string.jade_force_strong)
        Force.FORMAL_LIGHT, Force.FORMAL_MEDIUM, Force.FORMAL_STRONG -> "加力 ${value.cost}"
    }

    private fun chooseForce(current: Force, platinum: Boolean, change: (Force) -> Unit) =
        show(str(R.string.jade_force), R.drawable.jade_flame) {
            for (rate in Force.entries.filter { it == Force.NONE || it.formalOnly == platinum }) {
                val none = rate == Force.NONE
                val cost = if (none) str(R.string.jade_no_cost) else str(R.string.jade_invest, rate.cost)
                val state = listOfNotNull(str(R.string.jade_current_force).takeIf { current == rate },
                    str(R.string.jade_power, rate.power).takeUnless { none }).joinToString(" · ")
                choice(if (none) R.drawable.jade_wave else R.drawable.jade_flame, forceName(rate), cost, state) {
                    change(rate)
                }
            }
        }
}

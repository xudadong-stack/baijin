package com.baijin.game

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.ScrollView
import com.baijin.game.core.Disposition
import com.baijin.game.core.FinaleOpponent
import com.baijin.game.core.FinaleProgress
import com.baijin.game.core.GameAction
import com.baijin.game.core.PlatinumNpcProfiles
import com.baijin.game.core.SavedSparring

internal class PlatinumBattleDialogs(context: Context) : JadeLayout(context) {
    private var finale: Dialog? = null

    fun confirmChallenge(name: String, start: () -> Unit) = JadePrompt(context).show(
        title = "挑战$name",
        message = "确认与${name}交战？",
        positive = "开始交战",
        mark = R.drawable.jade_challenge,
        submit = start,
    )

    fun closeFinale() {
        finale?.dismiss()
        finale = null
    }

    fun openFinale(opponent: FinaleOpponent, ready: () -> Boolean, start: () -> Unit) {
        if (finale?.isShowing == true) return
        val screen = context.resources.displayMetrics
        scale = minOf(screen.widthPixels / 1920f, screen.heightPixels / 1080f, context.dp(400) / 932f)
        val window = Dialog(context)
        val lines = column().apply {
            for ((speaker, words) in opponent.openingLines()) {
                put(row().apply {
                    gravity = Gravity.TOP
                    put(label(speaker, 36, if (speaker == "你") JADE else GOLD), maxOf(u(176), context.dp(56)))
                    share(label(words, 36, display = false).apply { setLineSpacing(u(6).toFloat(), 1f) }, start = 12)
                }, top = 15)
            }
        }
        val sheet = column().apply {
            border(R.drawable.jade_sheet)
            setPadding(u(60), u(30), u(60), u(36))
            put(label("时空的尽头", 47, GOLD, Gravity.CENTER).apply {
                minimumHeight = u(100)
                border(R.drawable.jade_heading)
            })
            put(ScrollView(context).apply { addView(lines) }, height = WRAP_CONTENT, weight = 1f, top = 10)
            put(label("开战后无法撤离。", 33, CORAL, Gravity.CENTER), top = 22)
            put(row().apply {
                if (opponent.canReturnBeforeBattle) {
                    share(action("回去", true) { window.dismiss() }, .35f)
                }
                share(action(opponent.battleReply(), true, true) {
                    if (finale !== window || !window.isShowing || !ready()) return@action
                    closeFinale()
                    start()
                }, start = if (opponent.canReturnBeforeBattle) 18 else 0)
            }, top = 18)
        }
        window.requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.setContentView(sheet)
        window.setCancelable(opponent.canReturnBeforeBattle)
        window.setCanceledOnTouchOutside(opponent.canReturnBeforeBattle)
        window.setOnDismissListener { if (finale === window) finale = null }
        window.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.60f)
        }
        finale = window
        window.show()
        window.window?.setLayout(minOf(screen.widthPixels - context.dp(32), maxOf(u(1390), context.dp(328))), WRAP_CONTENT)
    }

    fun confirmKill(battle: SavedSparring, play: (GameAction) -> Unit) = JadePrompt(context).show(
        title = "击杀${battle.fight.opponentName}",
        message = if (battle.platinum?.npcNumber == 125) "击杀后，本轮追缉目标离场。"
            else "击杀后，此人将离场，无法再向其交谈或办理事务。",
        positive = "确认击杀",
        mark = R.drawable.jade_duel,
    ) { play(GameAction.ResolveDisposition(battle.boutId, Disposition.KILL)) }

    fun showInspection(name: String, inspection: String) = JadePrompt(context).show(
        title = name,
        message = inspection.removePrefix("$name\n"),
        mark = R.drawable.jade_look,
    )
}

// NC2000 fight.s, boss_msg through boss_msg3. This edition has no player name field.
internal fun FinaleOpponent.openingLines(): List<Pair<String, String>> {
    val name = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(npcNumber)).name
    return when (this) {
        FinaleOpponent.WOSHISHUI -> listOf(
            name to "在每个故事的结尾，通常都会有一个最终BOSS。遇上我，是你的不幸，要怪就怪那个幕后的导演吧！",
        )
        FinaleOpponent.DONGFANG_QIUBAI -> listOf(
            name to "哈哈----------！没想到吧。",
            "你" to "难道神秘人是……",
            name to "不错。十年前，自诩为名门正派的六大门派合力偷袭，把我关在这里……",
            "你" to "我会把你再次封印。",
            name to "做梦吧。以你的实力，十万年还早！",
        )
        FinaleOpponent.DAODE_MONK -> listOf(
            name to "苦海无边，回头是岸。",
            "你" to "不可能！难道你没有死？",
            name to "施主罪孽深重，老纳是不会让你回到原来的世界再次危害天下的。施主，请回吧。",
        )
    }
}

internal fun FinaleOpponent.battleReply(): String =
    if (canReturnBeforeBattle) "少废话，这次你会死的很难看的！" else "开始交战"

internal fun Context.platinumEndingText(progress: FinaleProgress): String? {
    val ending = progress.platinumEnding ?: return null
    val text = when (ending) {
        FinaleOpponent.WOSHISHUI -> "我是谁 · 结局\n守关人退开，你走出了时空的尽头。"
        FinaleOpponent.DONGFANG_QIUBAI -> "东方求败 · 结局\n东方求败收手，时空的尽头重归寂静。"
        FinaleOpponent.DAODE_MONK -> "道德和尚 · 结局\n和尚让开归路，往日恩怨就此了结。"
    }
    return progress.firstWinGameTime?.let { "$text\n${getString(R.string.finale_first_win_time, it)}" } ?: text
}

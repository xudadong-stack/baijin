package com.baijin.game

import android.content.Context
import com.baijin.game.core.Disposition
import com.baijin.game.core.FinaleOpponent
import com.baijin.game.core.FinaleProgress
import com.baijin.game.core.GameAction
import com.baijin.game.core.SavedSparring

internal class PlatinumBattleDialogs(private val context: Context) {
    fun confirmChallenge(name: String, npcNumber: Int, start: () -> Unit) = JadePrompt(context).show(
        title = "挑战$name",
        message = if (npcNumber in 126..128) "开战后无法撤离。" else "确认与${name}交战？",
        positive = "开始交战",
        mark = R.drawable.jade_challenge,
        submit = start,
    )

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

internal fun Context.platinumEndingText(progress: FinaleProgress): String? {
    val ending = progress.platinumEnding ?: return null
    val text = when (ending) {
        FinaleOpponent.WOSHISHUI -> "我是谁 · 结局\n守关人退开，你走出了时空的尽头。"
        FinaleOpponent.DONGFANG_QIUBAI -> "东方求败 · 结局\n东方求败收手，时空的尽头重归寂静。"
        FinaleOpponent.DAODE_MONK -> "道德和尚 · 结局\n和尚让开归路，往日恩怨就此了结。"
    }
    return progress.firstWinGameTime?.let { "$text\n${getString(R.string.finale_first_win_time, it)}" } ?: text
}

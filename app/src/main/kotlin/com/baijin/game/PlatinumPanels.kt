package com.baijin.game

import android.content.Context
import com.baijin.game.core.GameState
import com.baijin.game.core.PlatinumContent
import com.baijin.game.core.PlatinumFinale
import com.baijin.game.core.PlatinumTown

/** One owner per exploration screen, including timers that must stop when it leaves the foreground. */
internal class PlatinumPanels(private val context: Context, private val session: GameSession) {
    val town = PlatinumTownUi(context, session)
    val lessons = PlatinumLearningUi(context, session)
    val battle = PlatinumBattleDialogs(context)
    private val transactions by lazy { PlatinumTown(session.content) }
    fun itemAction(id: String) = transactions.itemAction(id)

    fun menu(page: MenuPage, game: GameState): Boolean {
        if (game.contentVersion != PlatinumContent.VERSION) return false
        when (page) {
            MenuPage.ARTS -> lessons.martial()
            MenuPage.QUESTS -> town.journal()
            MenuPage.CHARACTER -> return false
        }
        return true
    }

    fun site(id: String?, offer: (String, Int, () -> Unit) -> Unit) {
        when (id) {
            PlatinumContent.BASIN_BOOKCASE -> offer("查看书架", R.drawable.jade_book, lessons::shelf)
            PlatinumContent.SOUTH_POND, PlatinumContent.RIVER_WHARF -> offer("钓鱼", R.drawable.jade_fish, town::fish)
            PlatinumContent.STRAW_MAT -> offer("查看草席", R.drawable.jade_scroll, town::mat)
            PlatinumContent.COURTHOUSE_NOTICE -> offer("查看告示", R.drawable.jade_scroll, town::notice)
            PlatinumContent.TIME_END_FINALE -> offer("时空的尽头", R.drawable.jade_challenge, ::finale)
            PlatinumContent.LANGHUAN_RETURN, PlatinumContent.LANGHUAN_BOOKS,
            PlatinumContent.LANGHUAN_ARRIVAL -> offer("琅嬛福地", R.drawable.jade_book, lessons::langhuan)
            PlatinumContent.LANGHUAN_MEDITATION -> offer("打坐", R.drawable.jade_book, lessons::meditate)
            PlatinumContent.LANGHUAN_PRACTICE -> offer("自练", R.drawable.jade_book, lessons::practice)
        }
    }

    private fun finale() {
        val state = session.state ?: return
        val opponent = PlatinumFinale.opponentAt(state, session.content)
        if (opponent == null) {
            JadePrompt(context).show("时空的尽头", context.platinumEndingText(state.finale)
                ?: "已集齐 ${state.sealTrials.registeredSects.size}/6 块石板。集齐六派石板后再来。")
            return
        }
        battle.openFinale(opponent, ready = {
            session.state?.let { PlatinumFinale.opponentAt(it, session.content) } == opponent
        }) { session.challenge(opponent.npcNumber) }
    }

    fun pause() {
        battle.closeFinale()
        lessons.close()
        town.suspendWork()
    }
}

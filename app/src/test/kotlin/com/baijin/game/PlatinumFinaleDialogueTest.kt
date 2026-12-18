package com.baijin.game

import com.baijin.game.core.FinaleOpponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumFinaleDialogueTest {
    @Test fun theSelectedOpponentSpeaksBeforeTheBattleAndOnlyTheMonkOffersToTurnBack() {
        val guard = FinaleOpponent.WOSHISHUI.openingLines().single()
        assertEquals("我是谁", guard.first)
        assertTrue(guard.second.contains("幕后的导演"))
        val dongfang = FinaleOpponent.DONGFANG_QIUBAI.openingLines()
        assertEquals(listOf("东方求败", "你", "东方求败", "你", "东方求败"), dongfang.map { it.first })
        assertTrue(dongfang[2].second.contains("六大门派合力偷袭"))
        assertEquals("我会把你再次封印。", dongfang[3].second)
        val monk = FinaleOpponent.DAODE_MONK.openingLines()
        assertEquals(listOf("道德和尚", "你", "道德和尚"), monk.map { it.first })
        assertTrue(monk[1].second.contains("难道你没有死"))
        assertTrue(monk[2].second.contains("再次危害天下"))
        assertEquals(listOf(FinaleOpponent.DAODE_MONK), FinaleOpponent.entries.filter { it.canReturnBeforeBattle })
        assertEquals("少废话，这次你会死的很难看的！", FinaleOpponent.DAODE_MONK.battleReply())
        assertEquals("开始交战", FinaleOpponent.WOSHISHUI.battleReply())
        assertEquals("开始交战", FinaleOpponent.DONGFANG_QIUBAI.battleReply())
    }
}

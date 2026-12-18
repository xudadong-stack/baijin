package com.baijin.game

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import com.baijin.game.GameSession.HistoricalRecoveryStatus
import com.baijin.game.SaveSlot.ReadResult

internal class JadeTitleScreen(
    context: Context, root: ViewGroup, start: () -> Unit, resume: () -> Unit, restore: () -> Unit,
) : JadeLayout(context) {
    val view = LayoutInflater.from(context).inflate(R.layout.activity_main, root, false) as ScrollView
    private val size = fitScreen(root)
    private val wide = size.first > size.second * 2
    private val actions = view.findViewById<LinearLayout>(R.id.title_actions)
    private val status = label("", 36, IVORY, Gravity.CENTER).apply { id = R.id.startup_status }
    private val failure = label(str(R.string.jade_load_error), 43, CORAL, Gravity.CENTER).apply {
        mark(R.drawable.jade_alert, 44, CORAL)
    }
    private val retained = label(str(R.string.jade_save_kept), 34, MUTED, Gravity.CENTER)
    private val buttons = column()
    private val newGame = action(str(R.string.new_game), false, click = start).apply { id = R.id.new_game }
    private val continueGame = action(str(R.string.continue_game), false, click = resume).apply { id = R.id.continue_game }
    private val recovery = action("", false, click = restore).apply { id = R.id.restore_historical_battle }

    init {
        val center = size.first * (if (wide) 1783 else 1366) / (if (wide) 2274 else 1794)
        val half = u(370)
        view.border(if (wide) R.drawable.jade_title_wide else R.drawable.jade_title)
        view.setPadding(center - half, u(16), size.first - center - half, u(82))
        actions.put(failure, WRAP_CONTENT, top = 12)
        actions.put(status, WRAP_CONTENT)
        actions.put(retained, WRAP_CONTENT)
        actions.put(buttons, u(if (wide) 586 else 534))
    }

    fun render(menu: GameSession.Screen.Menu?, message: String) {
        val historical = menu?.save is ReadResult.HistoricalRecovery
        val saved = menu?.save is ReadResult.Available
        val pending = menu?.historicalRecoveryStatus
        val invalid = when (menu?.save) {
            ReadResult.Unreadable, ReadResult.Corrupt, is ReadResult.UnsupportedVersion, is ReadResult.IncompatibleContent -> true
            else -> false
        }
        failure.visibility = if (invalid) View.VISIBLE else View.GONE
        retained.visibility = failure.visibility
        retained.minimumHeight = u(70)
        status.text = message
        status.minimumHeight = u(if (invalid) 72 else if (historical) 115 else 148)
        status.setTextColor(when {
            pending == HistoricalRecoveryStatus.FAILED -> CORAL
            saved || historical || invalid -> IVORY
            menu == null || menu.save == ReadResult.Empty -> MUTED
            else -> CORAL
        })
        if (saved) status.mark(R.drawable.jade_pin, 43, gap = 18)
        else status.setCompoundDrawablesRelative(null, null, null, null)
        continueGame.setText(if (historical) R.string.retry_historical_read else R.string.continue_game)
        recovery.setText(if (pending == HistoricalRecoveryStatus.FAILED) R.string.retry_save else R.string.restore_historical_battle)
        newGame.available(menu != null && pending == null)
        continueGame.available(pending == null && (saved || historical))
        recovery.available(historical && pending != HistoricalRecoveryStatus.SAVING)
        buttons.removeAllViews()
        val order = when {
            historical -> listOf(continueGame, recovery, newGame)
            saved -> listOf(continueGame, newGame)
            else -> listOf(newGame, continueGame)
        }
        order.forEachIndexed { index, button ->
            val primary = if (pending == HistoricalRecoveryStatus.FAILED) button == recovery else index == 0
            button.border(if (primary) R.drawable.jade_primary else R.drawable.jade_button)
            button.setTextColor(if (primary) 0xFF213B35.toInt() else IVORY)
            buttons.put(button, top = if (index == 0) 8 else if (historical) 14 else 24)
        }
        view.scrollTo(0, 0)
    }
}

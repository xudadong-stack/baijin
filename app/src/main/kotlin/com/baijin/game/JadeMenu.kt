package com.baijin.game

import com.baijin.game.core.ExplorationPosture

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView

internal enum class MenuPage(label: Int, normal: Int, active: Int) {
    CHARACTER(R.string.character, R.drawable.jade_person, R.drawable.jade_person_on),
    ARTS(R.string.martial_arts, R.drawable.jade_books, R.drawable.jade_books_on),
    QUESTS(R.string.quests, R.drawable.jade_journal, R.drawable.jade_journal_on);

    val tab = JadeTab(label, normal, active)
}

internal class JadeMenu(context: Context, val session: GameSession, val map: TownMapView,
                        val descriptions: QuestDialogs, val panels: PlatinumPanels) : JadeLayout(context) {
    private var dialog: Dialog? = null
    private val root = column()
    private var page = MenuPage.CHARACTER
    private var listScroll: ScrollView? = null
    private var detailScroll: ScrollView? = null
    var artId: String? = null
    var questId: String? = null
    val expanded = mutableSetOf<Int>()

    fun show(start: MenuPage, game: SaveSlot.ReadResult.Available, posture: ExplorationPosture) {
        if (dialog != null || session.screen !is GameSession.Screen.Exploring) return
        if (panels.menu(start, game.state)) return
        page = start
        artId = null
        questId = null
        expanded.clear()
        val (width, height) = menuSize(map)
        val windowDialog = Dialog(context)
        dialog = windowDialog
        windowDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        windowDialog.setContentView(root)
        windowDialog.setCanceledOnTouchOutside(true)
        windowDialog.setOnKeyListener { _, key, event ->
            if (key != KeyEvent.KEYCODE_ESCAPE) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP) dismiss()
            true
        }
        windowDialog.setOnDismissListener { if (dialog === windowDialog) release() }
        windowDialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.6f)
        }
        draw(game, posture, false)
        windowDialog.show()
        windowDialog.window?.setLayout(width, height)
    }

    private fun release() {
        dialog = null
        root.removeAllViews()
        (root.parent as? android.view.ViewGroup)?.removeView(root)
        listScroll = null
        detailScroll = null
        session.stopStudySeries()
    }

    fun dismiss() {
        val open = dialog ?: return
        open.dismiss()
        release()
    }

    fun active(expected: MenuPage) = dialog?.isShowing == true && page == expected

    fun render(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture, locked: Boolean) {
        if (dialog?.isShowing == true) draw(game, posture, locked)
    }

    fun refresh(resetList: Boolean = false, resetDetail: Boolean = true) {
        val current = session.screen as? GameSession.Screen.Exploring ?: return
        if (resetList) listScroll = null
        if (resetDetail) detailScroll = null
        draw(current.game, current.posture, false)
    }

    private fun draw(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture, locked: Boolean) {
        root.removeAllViews()
        root.setBackgroundResource(R.drawable.jade_frame)
        root.setPadding(u(42), u(11), u(42), u(47))
        root.put(menuHeader(game, MenuPage.entries.map { it.tab }, page.tab, ::dismiss) { tab ->
            if (session.screen is GameSession.Screen.Exploring) {
                session.stopStudySeries()
                page = MenuPage.entries.first { it.tab == tab }
                if (panels.menu(page, game.state)) dismiss() else refresh(resetList = true)
            }
        }, height = target(144))
        val body = when (page) {
            MenuPage.CHARACTER -> character(game, posture, locked)
            MenuPage.ARTS -> martialArts(game, posture, locked)
            MenuPage.QUESTS -> journal(game)
        }
        root.put(body, height = 0, weight = 1f)
    }

    private fun scroll(view: View, previous: ScrollView?): ScrollView {
        val offset = previous?.scrollY ?: 0
        return ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(view)
            if (offset > 0) post { scrollTo(0, offset) }
        }
    }

    fun split(list: View, detail: View, person: Boolean = false) = row().apply {
        val first = scroll(list, listScroll).also { listScroll = it }
        val second = scroll(detail, detailScroll).also { detailScroll = it }
        setPadding(u(if (person) 0 else 14), u(if (person) 8 else 10), u(39), 0)
        put(first, 0, MATCH_PARENT, if (person) .305f else .335f)
        put(icon(R.drawable.jade_divider), u(24), MATCH_PARENT, start = if (person) 0 else 13)
        put(second, 0, MATCH_PARENT, if (person) .695f else .665f, start = 45)
    }
}

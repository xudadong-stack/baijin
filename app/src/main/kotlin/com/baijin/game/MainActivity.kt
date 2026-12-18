package com.baijin.game

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.baijin.game.GameSession.HistoricalRecoveryStatus
import com.baijin.game.GameSession.Screen
import com.baijin.game.SaveSlot.ReadResult

class MainActivity : Activity() {
    private val session by lazy { (application as BaijinApplication).session }
    private val renderScreen: (Screen) -> Unit = { if (root.width > 0) render(it) }
    private lateinit var root: FrameLayout
    private val startup by lazy {
        JadeTitleScreen(this, root, ::requestNewGame, { session.continueGame() }, ::requestHistoricalRecovery)
    }
    private val creation by lazy { CharacterCreationScreen(this, session, root) }
    private val exploration = lazy { ExplorationScreen(this, session, root) }
    private var started = false
    private val sparring = lazy { SparringScreen(this, session, root) }
    private var replaceDialog: Dialog? = null
    private var interceptsBack = false
    private val backCallback by lazy { OnBackInvokedCallback { session.returnToMenu() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.paper)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safeArea = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.mandatorySystemGestures(),
            )
            view.setPadding(safeArea.left, safeArea.top, safeArea.right, safeArea.bottom)
            insets
        }
        // The first session notification can arrive before the safe area has a measured size.
        root.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (oldLeft == oldRight && left < right) {
                root.post { if (started && root.childCount == 0) render(session.screen) }
            }
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    override fun onStart() {
        super.onStart()
        started = true
        session.observe(renderScreen)
    }

    override fun onStop() {
        started = false
        session.removeObserver(renderScreen)
        if (exploration.isInitialized()) exploration.value.releaseMovement()
        if (sparring.isInitialized()) sparring.value.leave()
        (session.screen as? Screen.PlayingSparring)?.let(session::finishSparringPlayback)
        (session.screen as? Screen.PlayingFishing)?.let { playback ->
            if (exploration.isInitialized()) exploration.value.abandonFishing()
            session.finishFishingPlayback(playback, keepNotice = true)
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        session.resumeClock()
        if (exploration.isInitialized()) {
            exploration.value.resumeWork()
            exploration.value.resumeFishing()
        }
    }

    override fun onPause() {
        if (exploration.isInitialized()) exploration.value.pause()
        session.pauseClock()
        super.onPause()
    }

    override fun onDestroy() {
        replaceDialog?.dismiss()
        if (exploration.isInitialized()) exploration.value.dismissDialog()
        interceptBack(false)
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (exploration.isInitialized() && exploration.value.handleInteractionKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    // API 33+ uses the system back callback registered in interceptBack.
    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    @Deprecated("Back navigation fallback for Android 12 and earlier")
    override fun onBackPressed() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && session.returnToMenu()) return
        super.onBackPressed()
    }

    private fun requestNewGame() {
        val menu = session.screen as? Screen.Menu ?: return
        if (menu.save == ReadResult.Empty) {
            session.startNewGame()
        } else {
            replaceDialog = jadeConfirm(getString(R.string.new_game), getString(R.string.replace_save_prompt),
                R.string.replace_save) { session.startNewGame(menu.save) }
        }
    }

    private fun requestHistoricalRecovery() {
        val menu = session.screen as? Screen.Menu ?: return
        val candidate = menu.save as? ReadResult.HistoricalRecovery ?: return
        when (menu.historicalRecoveryStatus) {
            HistoricalRecoveryStatus.SAVING -> Unit
            HistoricalRecoveryStatus.FAILED -> session.restoreHistorical(candidate)
            null -> {
                replaceDialog = jadeConfirm(getString(R.string.restore_historical_battle),
                    getString(R.string.restore_historical_battle_prompt), R.string.confirm_restore_historical_battle) {
                    session.restoreHistorical(candidate)
                }
            }
        }
    }

    private fun render(screen: Screen) {
        if (screen is Screen.PlayingSparring) {
            interceptBack(true)
            showView(sparring.value.view)
            sparring.value.play(screen)
            return
        }
        if (screen is Screen.PlayingFishing) {
            interceptBack(true)
            showView(exploration.value.view)
            exploration.value.playFishing(screen)
            return
        }
        val active = when (screen) {
            is Screen.Active -> screen
            is Screen.Saving -> screen.previous
            is Screen.SaveFailed -> screen.previous
            else -> null
        }
        if (active !is Screen.Sparring && sparring.isInitialized()) sparring.value.leave()
        interceptBack(active != null || (screen as? Screen.Menu)?.historicalRecoveryStatus == HistoricalRecoveryStatus.SAVING)
        if (active != null) {
            val notice = when (screen) {
                is Screen.Saving -> if (active is Screen.Creating || active is Screen.Sparring) {
                    getString(R.string.saving_game)
                } else null
                is Screen.SaveFailed -> getString(R.string.save_failed)
                else -> null
            }
            val locked = screen !is Screen.Active
            val canRetry = screen is Screen.SaveFailed
            val target = when (active) {
                is Screen.Creating -> creation.apply { render(active, locked, notice ?: active.notice, canRetry) }.view
                is Screen.Exploring -> exploration.value.apply {
                    render(active.game, active.posture, locked, notice ?: active.notice, canRetry)
                }.view
                is Screen.Sparring -> {
                    if (exploration.isInitialized()) {
                        exploration.value.releaseMovement()
                        exploration.value.dismissDialog()
                    }
                    sparring.value.apply { render(active.game, locked, notice ?: active.notice, canRetry) }.view
                }
            }
            showView(target)
            return
        }
        if (exploration.isInitialized()) {
            exploration.value.releaseMovement()
            exploration.value.dismissDialog()
        }
        val menu = screen as? Screen.Menu
        val recoveryStatus = menu?.historicalRecoveryStatus
        val status = when (screen) {
            Screen.Loading -> getString(R.string.loading_game)
            is Screen.ContentInvalid -> screen.issues.joinToString("\n") {
                getString(R.string.content_issue, it.path, it.message)
            }
            is Screen.Menu -> when (recoveryStatus) {
                HistoricalRecoveryStatus.SAVING -> getString(R.string.saving_game)
                HistoricalRecoveryStatus.FAILED -> getString(R.string.save_failed)
                null -> menuStatus(screen.save)
            }
            else -> error("Active screens are drawn before the startup menu")
        }
        startup.render(menu, status)
        showView(startup.view)
    }

    private fun menuStatus(save: ReadResult): String = when (save) {
        ReadResult.Empty -> getString(R.string.no_save)
        is ReadResult.Available -> getString(R.string.last_location, save.exploration.locationName)
        ReadResult.Unreadable -> getString(R.string.save_unreadable)
        ReadResult.Corrupt -> getString(R.string.save_corrupt)
        is ReadResult.UnsupportedVersion -> getString(R.string.save_version_unsupported, save.version)
        is ReadResult.IncompatibleContent -> getString(R.string.save_content_invalid, requirementText(save.requirement).trimEnd('。'))
        is ReadResult.HistoricalRecovery -> getString(R.string.historical_battle_blocked)
    }

    private fun showView(target: View) {
        if (target.parent === root) return
        root.removeAllViews()
        root.addView(target, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun interceptBack(intercept: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || interceptsBack == intercept) return
        interceptsBack = intercept
        if (intercept) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback)
        } else {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        }
    }
}

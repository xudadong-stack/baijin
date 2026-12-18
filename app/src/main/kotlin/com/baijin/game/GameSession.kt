package com.baijin.game

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.util.Log
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.PlatinumContent
import com.baijin.game.core.GameState
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.ActionResult
import com.baijin.game.core.Attribute
import com.baijin.game.core.Attributes
import com.baijin.game.core.Direction
import com.baijin.game.core.ExplorationPosture
import com.baijin.game.core.GameAction
import com.baijin.game.core.content.ShopUnlock
import com.baijin.game.core.GameEngine
import com.baijin.game.core.HouseworkRun
import com.baijin.game.core.Gender
import com.baijin.game.core.QuestRound
import com.baijin.game.core.QuestStage
import com.baijin.game.core.SparringRound
import com.baijin.game.core.Force
import com.baijin.game.core.FishingCatch
import com.baijin.game.core.content.CharacterCreationDefinition
import com.baijin.game.core.content.ContentIssue
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.SectStudyTier
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

internal class GameSession(private val application: Application) : PlatinumHost {
    enum class HistoricalRecoveryStatus { SAVING, FAILED }

    sealed interface Screen {
        data object Loading : Screen
        data class ContentInvalid(val issues: List<ContentIssue>) : Screen
        data class Menu(
            val save: SaveSlot.ReadResult,
            val historicalRecoveryStatus: HistoricalRecoveryStatus? = null,
        ) : Screen

        sealed interface Active : Screen

        data class Creating(
            val previousSave: SaveSlot.ReadResult,
            val rules: CharacterCreationDefinition,
            val attributes: Attributes = rules.balancedAttributes,
            val gender: Gender? = null,
            val notice: String? = null,
        ) : Active

        data class Exploring(
            val game: SaveSlot.ReadResult.Available,
            val notice: String? = null,
            val posture: ExplorationPosture = ExplorationPosture.STANDING,
        ) : Active
        data class Sparring(val game: SaveSlot.ReadResult.Available, val notice: String? = null) : Active

        data class PlayingSparring(val previous: Sparring, val round: SparringRound, val next: Active) : Screen
        data class PlayingFishing(val catch: FishingCatch, val next: Exploring) : Screen
        data class Saving(val previous: Active) : Screen
        data class SaveFailed(
            val previous: Active,
            val pending: ActionResult.Changed,
            val noticeAfterSave: String?,
            val postureAfterSave: ExplorationPosture,
            val fishingCatch: FishingCatch? = null,
        ) : Screen
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val saveSlot by lazy { SaveSlot(File(application.filesDir, "save.json")) }
    private val observers = mutableSetOf<(Screen) -> Unit>()
    private lateinit var engine: GameEngine
    private lateinit var legacyEngine: GameEngine
    override lateinit var content: GameContent
        private set
    override val state: GameState? get() = (screen as? Screen.Exploring)?.game?.state
    override val legacyQuests get() = engine.legacyQuests
    private var studying = false
    private var onCommitted: (() -> Unit)? = null
    private fun engineFor(state: GameState) = if (state.contentVersion == 5) legacyEngine else engine

    override fun trainingActive(active: Boolean) {
        if (studying == active) return
        sampleClock()
        studying = active
        scheduleClock()
    }

    override fun submit(
        expected: GameState, proposed: GameState, notice: String?, postureAfterSave: ExplorationPosture?,
        saved: () -> Unit,
    ): Boolean {
        return submitChange(expected, proposed, notice, saved, postureAfterSave = postureAfterSave)
    }

    override fun submitFishing(expected: GameState, proposed: GameState, catch: FishingCatch, result: String): Boolean {
        return submitChange(expected, proposed, result, fishingCatch = catch)
    }

    private fun submitChange(
        expected: GameState, proposed: GameState, notice: String?, saved: (() -> Unit)? = null,
        fishingCatch: FishingCatch? = null, postureAfterSave: ExplorationPosture? = null,
    ): Boolean {
        val current = screen as? Screen.Exploring ?: return false
        if (current.game.state != expected || proposed.contentVersion != engine.contentVersion) return false
        if (proposed.gameTime < expected.gameTime) return false
        val checked = engine.restoreSavedGame(proposed) as? ActionResult.Display ?: return false
        onCommitted = saved
        val posture = if (fishingCatch == null) postureAfterSave ?: current.posture else ExplorationPosture.STANDING
        commit(current, ActionResult.Changed(checked.state, checked.exploration), notice, posture,
            fishingCatch = fishingCatch)
        return true
    }

    fun challenge(number: Int) {
        sampleClock()
        val active = screen as? Screen.Exploring ?: return
        when (val result = engine.platinumChallenge(active.game.state, number)) {
            is ActionResult.Changed -> commit(active, result)
            is ActionResult.Blocked -> show(active.copy(notice = application.requirementText(result.requirement)))
            else -> Unit
        }
    }

    fun inspection(number: Int): String = state?.let { engine.platinumInspection(it, number) }.orEmpty()

    private data class StudySeries(
        val action: GameAction,
        val isOpen: () -> Boolean,
        val targetLevel: Int? = null,
        val finished: (SaveSlot.ReadResult.Available) -> Boolean,
    )
    private var studySeries: StudySeries? = null
    private var foreground = false
    private var clockStart: Long? = null
    private val clockTick = Runnable { checkpoint() }

    fun resumeClock() {
        foreground = true
        scheduleClock()
    }

    fun pauseClock() {
        stopHousework()
        stopStudySeries()
        checkpoint()
        foreground = false
        studying = false
        onCommitted = null
        scheduleClock()
    }

    private fun scheduleClock() {
        main.removeCallbacks(clockTick)
        val active = screen
        // Movement saves run off the UI thread. Their duration must not reset the interval.
        if (foreground && active is Screen.Saving && active.previous is Screen.Exploring) return
        if (!foreground || active !is Screen.Exploring && active !is Screen.Sparring) {
            clockStart = null
            return
        }
        val now = SystemClock.elapsedRealtime()
        val start = clockStart ?: now.also { clockStart = it }
        if (active is Screen.Exploring && housework == null && studySeries == null && !studying &&
            active.game.state.platinum.housework.working == null) {
            val period = active.game.exploration.timeRules.recoverySeconds * 1000L
            main.postDelayed(clockTick, (period - active.game.state.recoveryMillis - (now - start)).coerceAtLeast(1))
        }
    }

    // Fold a partial interval into the next action, so moving repeatedly cannot restart the timer.
    private fun sampleClock() {
        val start = clockStart ?: return
        val now = SystemClock.elapsedRealtime()
        clockStart = now
        val elapsed = now - start
        if (elapsed <= 0L) return
        when (val current = screen) {
            is Screen.Exploring -> {
                val game = current.game
                val next = engine.elapse(game.state, elapsed, busy = housework != null || studySeries != null ||
                    studying || game.state.platinum.housework.working != null, posture = current.posture)
                val view = if (next.character == game.state.character && next.food == game.state.food && next.water == game.state.water &&
                    next.playedMillis / 1000 == game.state.playedMillis / 1000) game.exploration
                else (engine.dispatch(next, GameAction.InspectLocation) as ActionResult.Display).exploration
                screen = current.copy(game = game.copy(state = next, exploration = view))
            }
            is Screen.Sparring -> {
                val game = current.game
                val (state, battle) = engineFor(game.state).elapseInBattle(game.state, checkNotNull(game.sparring), elapsed)
                screen = current.copy(game = game.copy(state = state, sparring = battle))
            }
            else -> Unit
        }
    }

    private fun checkpoint(toMenu: Boolean = false) {
        sampleClock()
        when (val active = screen) {
            is Screen.Exploring -> commit(active, ActionResult.Changed(active.game.state, active.game.exploration),
                posture = active.posture, toMenu = toMenu)
            is Screen.Sparring -> {
                // Version 5 replays the final blow. Version 6 persists the unresolved choice itself.
                if (active.game.state.contentVersion == 5 && active.game.exploration.disposition != null) {
                    if (toMenu) show(Screen.Menu(active.game))
                } else commit(active, ActionResult.Changed(active.game.state, active.game.exploration,
                    active.game.sparring), active.notice, toMenu = toMenu)
            }
            else -> Unit
        }
    }

    private val nextStudy = Runnable { continueStudy() }

    var housework: HouseworkRun? = null
        private set
    private val nextCue = Runnable {
        housework?.let { work ->
            if (observers.isNotEmpty()) play(GameAction.AdvanceHousework(work)) else stopHousework()
        }
    }

    fun stopHousework() {
        if (housework == null) return
        sampleClock()
        main.removeCallbacks(nextCue)
        housework = null
        val active = screen as? Screen.Exploring ?: return
        show(active.copy(notice = application.getString(R.string.housework_stopped)))
    }

    var screen: Screen = Screen.Loading
        private set

    init {
        worker.execute {
            when (val result = loadSampleContent()) {
                is ContentLoadResult.Loaded -> {
                    val oldEngine = GameEngine(result.content)
                    val production = PlatinumContent.create(result.content)
                    val loadedEngine = GameEngine(production, result.content)
                    val save = saveSlot.read(loadedEngine, oldEngine)
                    main.post {
                        legacyEngine = oldEngine
                        content = production
                        engine = loadedEngine
                        show(Screen.Menu(save))
                    }
                }
                is ContentLoadResult.Invalid -> main.post { show(Screen.ContentInvalid(result.issues)) }
            }
        }
    }

    fun observe(observer: (Screen) -> Unit) {
        observers.add(observer)
        observer(screen)
    }

    fun removeObserver(observer: (Screen) -> Unit) {
        observers.remove(observer)
    }

    fun startNewGame(confirmedSave: SaveSlot.ReadResult? = null) {
        val menu = screen as? Screen.Menu ?: return
        if (menu.historicalRecoveryStatus != null) return
        if (menu.save !== SaveSlot.ReadResult.Empty && menu.save !== confirmedSave) return
        show(Screen.Creating(menu.save, engine.creation))
    }

    fun chooseGender(gender: Gender) {
        val creation = screen as? Screen.Creating ?: return
        show(creation.copy(gender = gender, notice = null))
    }

    fun adjustAttribute(attribute: Attribute, delta: Int) {
        val creation = screen as? Screen.Creating ?: return
        val value = creation.attributes[attribute].toLong() + delta
        if (value !in creation.rules.minAttribute.toLong()..creation.rules.maxAttribute.toLong()) return
        val attributes = creation.attributes.withValue(attribute, value.toInt())
        if (creation.rules.remainingPoints(attributes) < 0) return
        show(creation.copy(attributes = attributes, notice = null))
    }

    fun balanceAttributes() {
        val creation = screen as? Screen.Creating ?: return
        show(creation.copy(attributes = creation.rules.balancedAttributes, notice = null))
    }

    fun confirmCharacter() {
        val creation = screen as? Screen.Creating ?: return
        val gender = creation.gender ?: return
        when (val result = engine.dispatch(null, GameAction.Start(gender, creation.attributes))) {
            is ActionResult.Changed -> commit(creation, result)
            is ActionResult.Blocked -> show(creation.copy(notice = application.requirementText(result.requirement)))
            is ActionResult.Display, is ActionResult.PendingDisposition -> error("Start did not produce a new game state")
        }
    }

    fun continueGame() {
        val menu = screen as? Screen.Menu ?: return
        if (menu.historicalRecoveryStatus != null) return
        when (menu.save) {
            is SaveSlot.ReadResult.Available -> show(activeScreen(menu.save, menu.save.state.lastSparring?.notice))
            is SaveSlot.ReadResult.HistoricalRecovery -> {
                show(Screen.Loading)
                worker.execute {
                    val latest = saveSlot.read(engine, legacyEngine)
                    main.post { show(Screen.Menu(latest)) }
                }
            }
            else -> Unit
        }
    }

    fun restoreHistorical(candidate: SaveSlot.ReadResult.HistoricalRecovery) {
        val menu = screen as? Screen.Menu ?: return
        if (menu.save !== candidate || menu.historicalRecoveryStatus == HistoricalRecoveryStatus.SAVING) return
        show(menu.copy(historicalRecoveryStatus = HistoricalRecoveryStatus.SAVING))
        worker.execute {
            val next = try {
                if (saveSlot.restoreHistorical(candidate)) {
                    Screen.Exploring(candidate.restored, application.getString(R.string.historical_battle_restored))
                } else {
                    Screen.Menu(saveSlot.read(engine, legacyEngine))
                }
            } catch (error: IOException) {
                Log.w(TAG, "Could not restore the historical pre-battle save", error)
                menu.copy(historicalRecoveryStatus = HistoricalRecoveryStatus.FAILED)
            }
            main.post { show(next) }
        }
    }

    fun returnToMenu(): Boolean = when (val current = screen) {
        is Screen.Creating -> {
            show(Screen.Menu(current.previousSave))
            true
        }
        is Screen.Exploring -> {
            if (housework != null) stopHousework() else checkpoint(toMenu = true)
            true
        }
        is Screen.Sparring -> {
            checkpoint(toMenu = true)
            true
        }
        is Screen.PlayingSparring -> {
            val saved = when (val next = current.next) {
                is Screen.Sparring -> next.game
                is Screen.Exploring -> next.game
                is Screen.Creating -> error("A completed round cannot open character creation")
            }
            show(Screen.Menu(saved))
            true
        }
        is Screen.PlayingFishing -> true
        is Screen.Saving, is Screen.SaveFailed -> true
        is Screen.Menu -> current.historicalRecoveryStatus == HistoricalRecoveryStatus.SAVING
        else -> false
    }

    fun move(direction: Direction) = play(GameAction.Move(direction))

    fun inspectNpc(npcId: String): SaveSlot.ReadResult.Available? {
        if (housework != null) return null
        val current = screen as? Screen.Exploring ?: return null
        val result = engine.dispatch(current.game.state, GameAction.InspectNpc(npcId)) as? ActionResult.Display
            ?: return null
        val focused = current.game.copy(state = result.state, exploration = result.exploration)
        show(current.copy(game = focused, notice = null))
        return focused
    }

    fun meditate() = play(GameAction.Meditate)

    fun toggleSitting() {
        sampleClock()
        val current = screen as? Screen.Exploring ?: return
        val posture = if (current.posture == ExplorationPosture.STANDING) ExplorationPosture.CROSS_LEGGED
        else ExplorationPosture.STANDING
        show(current.copy(posture = posture, notice = null))
    }

    fun drink() = play(GameAction.Drink)

    fun combatOptions(game: SaveSlot.ReadResult.Available, force: Force) =
        engineFor(game.state).combatOptions(game.state, checkNotNull(game.sparring), force)

    val runningStudy: GameAction.StudyArt? get() = studySeries?.action as? GameAction.StudyArt
    val studyTarget: Int? get() = studySeries?.targetLevel
    val meditatingContinuously: Boolean get() = studySeries?.action == GameAction.Meditate

    fun startStudySeries(action: GameAction.StudyArt, target: Int, isOpen: () -> Boolean) {
        beginStudySeries(StudySeries(action, isOpen, target) { it.state.martialTraining.levelOf(action.artId) >= target })
    }

    fun startMeditationSeries(cultivate: Boolean, isOpen: () -> Boolean) {
        val game = (screen as? Screen.Exploring)?.game ?: return
        val target = game.state.character.maxInnerPower
        beginStudySeries(StudySeries(GameAction.Meditate, isOpen) {
            val meditation = it.exploration.meditation
            meditation == null || meditation.requirement != null || if (cultivate) {
                !meditation.canCultivate || meditation.limitReached
            } else it.state.character.innerPower >= target
        })
    }

    private fun beginStudySeries(series: StudySeries) {
        if (studySeries != null || screen !is Screen.Exploring || !series.isOpen()) return
        sampleClock()
        studySeries = series
        continueStudy()
    }

    fun stopStudySeries(redraw: Boolean = false) {
        if (studySeries == null) return
        sampleClock()
        studySeries = null
        main.removeCallbacks(nextStudy)
        scheduleClock()
        if (redraw) (screen as? Screen.Exploring)?.let(::show)
    }

    private fun continueStudy() {
        val series = studySeries ?: return
        val current = screen as? Screen.Exploring
        if (current == null || observers.isEmpty() || !series.isOpen() || series.finished(current.game)) {
            stopStudySeries(redraw = true)
            return
        }
        play(series.action)
    }

    fun play(action: GameAction): Boolean {
        sampleClock()
        val previous = screen
        val game = when (previous) {
            is Screen.Exploring -> previous.game
            is Screen.Sparring -> previous.game
            else -> return false
        }
        if (action is GameAction.AdvanceHousework) {
            if (action.work !== housework) return false
            housework = null
        } else if (housework != null) return false
        if (action != studySeries?.action) stopStudySeries()
        val state = game.state
        val currentPosture = (previous as? Screen.Exploring)?.posture ?: ExplorationPosture.STANDING
        val postureAfterMove = if (action is GameAction.Move) ExplorationPosture.STANDING else currentPosture
        if (state.platinum.housework.working != null) return false
        return when (val result = engineFor(state).dispatch(state, action, game.sparring)) {
            is ActionResult.Changed -> {
                fun objectiveNotice(text: String, round: QuestRound?): String {
                    val payment = round?.commission ?: return application.getString(
                        R.string.quest_objective_paid, text, result.state.coins - state.coins,
                        result.state.potential - state.potential, result.state.experience - state.experience,
                    )
                    val gain = if (payment.inPotential) application.getString(R.string.jade_potential_gain, payment.potential)
                        else application.getString(R.string.jade_exp_gain, payment.experience)
                    return "$text $gain"
                }
                val notice = when (action) {
                    is GameAction.TalkToNpc -> result.exploration.quests.firstOrNull {
                        it.quest.giverNpcId == action.npcId && it.round != state.questRounds[it.quest.id]
                    }?.objective?.assignmentText
                    is GameAction.AcceptQuest -> {
                        val quest = result.exploration.quests.first { it.quest.id == action.questId }.quest
                        application.getString(
                            if (quest.deliverySceneId == null) R.string.quest_accepted else R.string.delivery_loaded,
                            quest.name,
                        )
                    }
                    is GameAction.AdvanceHousework -> application.getString(
                        R.string.housework_paid, action.work.objective.completionText,
                        state.character.health - result.state.character.health, result.state.coins - state.coins,
                        result.state.potential - state.potential, result.state.experience - state.experience,
                    )
                    is GameAction.CompleteQuestObjective -> {
                        val quest = result.exploration.quests.first { it.quest.id == action.questId }
                        val text = checkNotNull(quest.objective).completionText
                        if (quest.round?.stage == QuestStage.TURNED_IN) objectiveNotice(text, quest.round) else text
                    }
                    is GameAction.TurnInQuest -> {
                        val view = result.exploration.quests.first { it.quest.id == action.questId }
                        val rewardNotice = when {
                            view.quest.itemCommission -> checkNotNull(view.objective).completionText
                            view.quest.dialogueItemDelivery -> objectiveNotice(checkNotNull(view.objective).completionText, view.round)
                            result.exploration.sectPreparation?.questId == action.questId ->
                                application.getString(R.string.sect_preparation_unlocked, result.state.coins - state.coins)
                            else -> application.getString(
                                if (view.quest.sectDrill) R.string.drill_paid else R.string.quest_paid,
                                result.state.coins - state.coins,
                                result.state.potential - state.potential, result.state.experience - state.experience,
                            )
                        }
                        view.quest.turnInAffinity?.let { "${it.reply}\n$rewardNotice" } ?: rewardNotice
                    }
                    is GameAction.JoinSect -> application.getString(
                        R.string.sect_joined, checkNotNull(result.exploration.martialTraining.sect).name,
                    )
                    is GameAction.LearnMartialArt -> application.getString(
                        R.string.martial_art_learned,
                        result.exploration.martialTraining.lessons.first { it.art.id == action.artId }.art.name,
                        action.targetLevel, state.potential - result.state.potential,
                    )
                    is GameAction.MasterSectMove -> application.getString(
                        R.string.sect_move_learned, result.exploration.sectMoveOptions.first { it.moveId == action.moveId }.name,
                    )
                    is GameAction.BuyFood -> application.getString(R.string.food_bought, state.coins - result.state.coins)
                    is GameAction.BuyItem -> application.getString(
                        R.string.shop_bought, result.exploration.items.first { it.id == action.itemId }.name,
                        state.coins - result.state.coins,
                    )
                    is GameAction.SellItem -> application.getString(
                        R.string.shop_sold, result.exploration.items.first { it.id == action.itemId }.name,
                        result.state.coins - state.coins,
                    )
                    is GameAction.Gather -> {
                        val item = checkNotNull(result.exploration.gathering).reward
                        val quantity = (result.state.inventory[item.id] ?: 0) - (state.inventory[item.id] ?: 0)
                        if (quantity == 0) application.getString(R.string.fishing_empty)
                        else application.getString(R.string.gathering_received, item.name, quantity)
                    }
                    is GameAction.ExchangeItems -> checkNotNull(result.exploration.exchange).reward.let {
                        application.getString(R.string.exchange_received, it.item.name, it.quantity)
                    }
                    is GameAction.TakeHiddenBook -> application.getString(R.string.study_book_received,
                        result.exploration.items.first { it.id == action.itemId }.name)
                    is GameAction.Eat -> {
                        val item = result.exploration.items.first { it.id == action.itemId }
                        val food = result.state.food - state.food
                        val water = result.state.water - state.water
                        if (item.waterGain == null) application.getString(R.string.food_eaten, item.name, food)
                        else {
                            val gains = buildList {
                                if (food > 0) add(application.getString(R.string.inventory_food_gain, food))
                                if (water > 0) add(application.getString(R.string.inventory_water_gain, water))
                            }
                            application.getString(R.string.drink_used, item.name, gains.joinToString("，"))
                        }
                    }
                    is GameAction.UseMedicine -> {
                        val woundRecovered = result.state.character.effectiveMaxHealth - state.character.effectiveMaxHealth
                        if (woundRecovered > 0) application.getString(R.string.inventory_wound_repaired, woundRecovered)
                        else application.getString(R.string.inventory_healed, result.state.character.health - state.character.health)
                    }
                    is GameAction.Equip -> {
                        val item = result.exploration.items.first { it.id == action.itemId }
                        val slot = checkNotNull(item.equipment).slot
                        application.getString(
                            if (slot in state.equipped) R.string.inventory_replaced else R.string.inventory_equipped, item.name,
                        )
                    }
                    is GameAction.Unequip -> application.getString(R.string.inventory_removed,
                        result.exploration.items.first { it.id == action.itemId }.name)
                    GameAction.Drink -> application.getString(R.string.water_drunk, result.state.water - state.water)
                    GameAction.Meditate -> {
                        application.getString(
                            R.string.meditation_result,
                            result.state.gameTime - state.gameTime,
                            result.state.character.health - state.character.health,
                            result.state.character.innerPower - state.character.innerPower,
                        )
                    }
                    GameAction.HealWounds -> {
                        val before = state.character
                        val after = result.state.character
                        val repaired = (before.maxHealth - before.effectiveMaxHealth) - (after.maxHealth - after.effectiveMaxHealth)
                        application.getString(R.string.inner_healing_result, repaired, after.effectiveMaxHealth, after.innerPower)
                    }
                    is GameAction.ClaimSparringLoot -> if (!state.trialTurnedIn && result.state.trialTurnedIn) {
                        application.getString(R.string.public_trial_confirmed)
                    } else {
                        result.exploration.quests.firstOrNull {
                            state.questRounds[it.quest.id]?.pendingBoutId == action.boutId && it.awaitsTurnIn
                        }?.objective?.completionText
                    }
                    is GameAction.AttackSparring -> result.state.lastSparring
                        ?.takeIf { it.boutId == action.boutId }?.notice
                    is GameAction.ActInBattle -> result.state.lastSparring
                        ?.takeIf { it.boutId == action.boutId }?.notice
                    is GameAction.ResolveDisposition -> {
                        val notice = result.state.lastSparring?.notice
                        if (result.state.story.herbDispute == com.baijin.game.core.HerbDisputeStage.HUNT_DONE &&
                            state.story.herbDispute == com.baijin.game.core.HerbDisputeStage.HUNT) {
                            val reward = checkNotNull(result.exploration.herbDispute).reward
                            val names = result.exploration.items.associate { it.id to it.name }
                            val items = reward.items.joinToString("、") { "${names.getValue(it.itemId)} ×${it.quantity}" }
                            application.getString(R.string.herb_dispute_paid, reward.experience, reward.potential, items)
                        } else notice
                    }
                    is GameAction.PayRestitution -> application.getString(R.string.restitution_paid)
                    GameAction.OpenSealTrials -> application.getString(R.string.seal_trials_opened)
                    GameAction.EnrollPublicTrial -> application.getString(R.string.public_trial_enrolled)
                    is GameAction.ReceiveInnerInstruction -> application.getString(R.string.cultivation_instruction_received)
                    is GameAction.ChooseAtGate -> application.getString(R.string.finale_choice_recorded, application.gateChoiceText(action.choice))
                    is GameAction.ActAtSealSite -> application.getString(
                        if (action.activity == com.baijin.game.core.SealActivity.VERIFY) R.string.seal_verified else R.string.seal_clue_recorded,
                    )
                    else -> null
                }
                val posture = when {
                    result.state.position != state.position -> ExplorationPosture.STANDING
                    action == GameAction.Meditate -> ExplorationPosture.CROSS_LEGGED
                    else -> postureAfterMove
                }
                val outcome = result.state.platinum.lastResult.takeIf { game.sparring != null && result.sparring == null }
                commit(previous, result, outcome ?: notice, posture)
                true
            }
            is ActionResult.Blocked -> {
                stopStudySeries()
                val notice = if (result.requirement == ActionRequirement.PathBlocked) null
                    else application.requirementText(result.requirement)
                show(activeScreen(game, notice, postureAfterMove))
                false
            }
            is ActionResult.Display -> {
                if (result.housework != null) {
                    housework = result.housework
                    main.postDelayed(nextCue, HouseworkRun.CUE_MILLIS)
                    show(Screen.Exploring(game))
                } else if (action is GameAction.TalkToNpc) {
                    show(activeScreen(game.copy(exploration = result.exploration), null, postureAfterMove))
                }
                false
            }
            is ActionResult.PendingDisposition -> {
                if (result.state.contentVersion == PlatinumContent.VERSION) {
                    commit(previous, ActionResult.Changed(result.state, result.exploration, result.battle, result.round))
                    return true
                }
                val previousBattle = previous as Screen.Sparring
                val next = Screen.Sparring(SaveSlot.ReadResult.Available(result.state, result.exploration, result.battle))
                if (observers.isEmpty()) show(next) else show(Screen.PlayingSparring(previousBattle, result.round, next))
                true
            }
        }
    }

    fun retrySave() {
        val failure = screen as? Screen.SaveFailed ?: return
        commit(failure.previous, failure.pending, failure.noticeAfterSave, failure.postureAfterSave,
            fishingCatch = failure.fishingCatch)
    }

    fun finishSparringPlayback(playback: Screen.PlayingSparring) {
        if (screen === playback) show(playback.next)
    }

    fun finishFishingPlayback(playback: Screen.PlayingFishing, keepNotice: Boolean = false): Boolean {
        if (screen !== playback) return false
        show(if (keepNotice) playback.next else playback.next.copy(notice = null))
        return true
    }

    private fun commit(
        previous: Screen.Active,
        change: ActionResult.Changed,
        notice: String? = null,
        posture: ExplorationPosture = ExplorationPosture.STANDING,
        toMenu: Boolean = false,
        fishingCatch: FishingCatch? = null,
    ) {
        val pending = if (change.state.contentVersion == 5 && change.sparring == null) {
            val next = engine.fromArchivedExploration(change.state) as? ActionResult.Display
            if (next == null) {
                show(Screen.SaveFailed(previous, change, notice, posture, fishingCatch))
                return
            }
            change.copy(state = next.state, exploration = next.exploration)
        } else change
        show(Screen.Saving(previous))
        worker.execute {
            val next = try {
                saveSlot.write(pending.state, pending.sparring)
                val game = SaveSlot.ReadResult.Available(pending.state, pending.exploration, pending.sparring)
                val saved = activeScreen(game, notice, posture)
                val round = change.completedSparringRound
                when {
                    toMenu -> Screen.Menu(game)
                    fishingCatch != null && saved is Screen.Exploring -> Screen.PlayingFishing(fishingCatch, saved)
                    previous is Screen.Sparring && round != null -> Screen.PlayingSparring(previous, round, saved)
                    else -> saved
                }
            } catch (error: IOException) {
                Log.w(TAG, "Could not commit the save slot", error)
                Screen.SaveFailed(previous, pending, notice, posture, fishingCatch)
            }
            main.post {
                val series = studySeries
                if (next is Screen.Exploring && series != null && !series.finished(next.game)) {
                    main.postDelayed(nextStudy, 600)
                } else stopStudySeries()
                val callback = if (next is Screen.SaveFailed) null else onCommitted.also { onCommitted = null }
                when {
                    observers.isEmpty() && next is Screen.PlayingSparring -> show(next.next)
                    (!foreground || observers.isEmpty()) && next is Screen.PlayingFishing -> show(next.next)
                    else -> show(next)
                }
                if (foreground && observers.isNotEmpty() && next is Screen.Exploring && screen === next) callback?.invoke()
            }
        }
    }

    private fun activeScreen(
        game: SaveSlot.ReadResult.Available,
        notice: String?,
        posture: ExplorationPosture = ExplorationPosture.STANDING,
    ): Screen.Active =
        if (game.sparring == null) Screen.Exploring(game, notice, posture) else Screen.Sparring(game, notice)

    private fun show(next: Screen) {
        screen = next
        scheduleClock()
        observers.forEach { it(next) }
    }

    private fun loadSampleContent(): ContentLoadResult = try {
        application.assets.open(SAMPLE_ASSET).bufferedReader(Charsets.UTF_8).use { reader ->
            ContentLoader.load(reader.readText())
        }
    } catch (_: IOException) {
        val issue = ContentIssue(SAMPLE_ASSET, application.getString(R.string.content_unreadable))
        ContentLoadResult.Invalid(listOf(issue))
    }

    private companion object {
        const val SAMPLE_ASSET = "content/sample.json"
        const val TAG = "GameSession"
    }
}

internal fun Context.requirementText(requirement: ActionRequirement): String = when (requirement) {
    ActionRequirement.StartRequired -> getString(R.string.start_required)
    is ActionRequirement.ContentVersionMismatch ->
        getString(R.string.content_version_mismatch, requirement.actual, requirement.expected)
    is ActionRequirement.UnknownLocation -> getString(R.string.location_missing, requirement.locationId)
    is ActionRequirement.UnknownScene -> getString(R.string.scene_missing, requirement.sceneId)
    ActionRequirement.InvalidPosition -> getString(R.string.position_invalid)
    ActionRequirement.InvalidCharacterState -> getString(R.string.character_invalid)
    is ActionRequirement.AttributeOutOfRange -> getString(R.string.attribute_out_of_range, requirement.min, requirement.max)
    ActionRequirement.AttributeBudgetMismatch -> getString(R.string.attribute_budget_mismatch)
    ActionRequirement.PathBlocked -> getString(R.string.path_blocked)
    ActionRequirement.ExitUnavailable -> getString(R.string.exit_unavailable)
    ActionRequirement.RoadIntroductionRequired -> getString(R.string.road_introduction_required)
    is ActionRequirement.ExplorationQuestRequired -> getString(R.string.exploration_quest_required, requirement.questName)
    ActionRequirement.ExplorationTrialRequired -> getString(R.string.exploration_trial_required)
    is ActionRequirement.ExplorationTokensRequired -> getString(R.string.exploration_tokens_required, requirement.current, requirement.needed)
    ActionRequirement.GatheringUnavailable -> getString(R.string.gathering_unavailable)
    is ActionRequirement.GatheringRest -> getString(R.string.gathering_rest, requirement.remaining)
    is ActionRequirement.GatheringHealth -> getString(R.string.gathering_health, requirement.cost, requirement.current)
    is ActionRequirement.GatheringToolsMissing -> getString(R.string.gathering_tools_missing, requirement.names.joinToString("、"))
    ActionRequirement.ExchangeUnavailable -> getString(R.string.service_unavailable)
    ActionRequirement.RestitutionUnavailable -> getString(R.string.restitution_unavailable)
    ActionRequirement.HerbDisputeUnavailable -> getString(R.string.herb_dispute_unavailable)
    ActionRequirement.HerbReportSuspended -> getString(R.string.herb_dispute_report_suspended)
    ActionRequirement.SealTrialUnavailable -> getString(R.string.seal_trials_unavailable)
    ActionRequirement.SealTrialAlreadyRecorded -> getString(R.string.seal_trial_already_recorded)
    is ActionRequirement.SealTokensMissing -> getString(R.string.seal_tokens_missing, requirement.names.joinToString("、"))
    is ActionRequirement.FinaleGateRequired -> getString(when {
        requirement.missingSeal && requirement.missingChoice -> R.string.finale_both_required
        requirement.missingSeal -> R.string.finale_seal_required
        else -> R.string.finale_choice_required
    })
    ActionRequirement.FinaleAlreadyChosen -> getString(R.string.finale_choice_locked)
    is ActionRequirement.NpcServicesClosed -> getString(R.string.npc_services_closed, requirement.name)
    is ActionRequirement.ExchangeItemsMissing -> getString(R.string.exchange_cost, requirement.name, requirement.required, requirement.available)
    ActionRequirement.TimeLimitReached -> getString(R.string.time_limit_reached)
    ActionRequirement.InvalidInventory -> getString(R.string.inventory_invalid)
    ActionRequirement.EquipmentLocked -> getString(R.string.equipment_locked)
    ActionRequirement.EquipmentChanged -> getString(R.string.equipment_changed)
    ActionRequirement.ItemNotEquipment -> getString(R.string.item_not_equipment)
    ActionRequirement.ItemMissing -> getString(R.string.inventory_item_missing)
    ActionRequirement.ItemNotHealing -> getString(R.string.item_not_healing)
    ActionRequirement.HealingUnavailable -> getString(R.string.inventory_healing_unavailable)
    ActionRequirement.NoWound -> getString(R.string.inventory_no_wound)
    ActionRequirement.InnerHealingUnavailable -> getString(R.string.inner_healing_unavailable)
    ActionRequirement.InnerHealingArtRequired -> getString(R.string.inner_healing_art_required)
    is ActionRequirement.InnerHealingSevereWound ->
        getString(R.string.inner_healing_severe_wound, requirement.current, requirement.minimum)
    is ActionRequirement.InnerHealingLevelRequired ->
        getString(R.string.inner_healing_level_required, requirement.current, requirement.minimum)
    is ActionRequirement.InnerHealingCapacityRequired ->
        getString(R.string.inner_healing_capacity_required, requirement.current, requirement.minimum)
    is ActionRequirement.InnerHealingPowerRequired ->
        getString(R.string.inner_healing_power_required, requirement.current, requirement.minimum)
    is ActionRequirement.EquipmentAttributeRequired -> getString(
        R.string.equipment_requirement, getString(requirement.attribute.label()), requirement.level, requirement.current,
    )
    is ActionRequirement.EquipmentArtRequired ->
        getString(R.string.equipment_art_requirement, requirement.name, requirement.level, requirement.current)
    ActionRequirement.SellerUnavailable -> getString(R.string.seller_unavailable)
    ActionRequirement.SellerTooFar -> getString(R.string.seller_too_far)
    ActionRequirement.ItemNotSoldHere -> getString(R.string.shop_item_not_sold)
    ActionRequirement.ItemNotBoughtHere -> getString(R.string.shop_item_not_bought)
    ActionRequirement.ItemQuestBound -> getString(R.string.shop_quest_item)
    ActionRequirement.ItemWorn -> getString(R.string.shop_worn_item)
    ActionRequirement.TradeCoinLimit -> getString(R.string.shop_coin_limit)
    is ActionRequirement.ShopProgressRequired -> getString(when (requirement.unlock) {
        ShopUnlock.START, ShopUnlock.INTRODUCTION -> R.string.shop_introduction_gate
        ShopUnlock.TRIAL -> R.string.shop_trial_gate
        ShopUnlock.TWO_TOKENS -> R.string.shop_two_tokens_gate
        ShopUnlock.FOUR_TOKENS -> R.string.shop_four_tokens_gate
    })
    is ActionRequirement.CoinsMissing -> getString(R.string.coins_missing, requirement.amount)
    ActionRequirement.InventoryFull -> getString(R.string.inventory_full)
    ActionRequirement.ItemNotEdible -> getString(R.string.item_not_edible)
    ActionRequirement.FoodMissing -> getString(R.string.food_missing)
    ActionRequirement.FoodFull -> getString(R.string.food_full)
    ActionRequirement.SuppliesFull -> getString(R.string.inventory_supplies_full)
    ActionRequirement.WellTooFar -> getString(R.string.well_too_far)
    ActionRequirement.WaterFull -> getString(R.string.water_full)
    ActionRequirement.InvalidQuestState -> getString(R.string.quest_state_invalid)
    ActionRequirement.QuestUnavailable -> getString(R.string.quest_unavailable)
    ActionRequirement.TrialIntroductionRequired -> getString(R.string.trial_introduction_required)
    ActionRequirement.CommissionIntroductionRequired -> getString(R.string.commission_introduction_required)
    is ActionRequirement.DeliveryLoadMismatch -> getString(R.string.delivery_load_mismatch, requirement.name)
    is ActionRequirement.QuestMaterialMissing -> getString(R.string.find_material_missing, requirement.name)
    is ActionRequirement.QuestItemMissing -> getString(
        if (requirement.worn) R.string.commission_worn else R.string.commission_missing, requirement.name,
    )
    ActionRequirement.QuestLocation -> getString(R.string.quest_wrong_location)
    is ActionRequirement.HouseworkHealth -> with(requirement) {
        if (limit < 30) getString(R.string.housework_rest, limit)
        else if (limit < cost) getString(R.string.housework_low_limit, limit, cost)
        else getString(R.string.housework_low_health, cost, current, cost - current)
    }
    ActionRequirement.QuestRoundChanged -> getString(R.string.quest_round_changed)
    ActionRequirement.QuestAlreadyActive -> getString(R.string.quest_already_active)
    ActionRequirement.QuestAlreadyTurnedIn -> getString(R.string.quest_already_turned_in)
    is ActionRequirement.HouseworkRetired -> getString(R.string.housework_retired, requirement.experience)
    ActionRequirement.RewardLimit -> getString(R.string.quest_reward_limit)
    ActionRequirement.InvalidMartialTraining -> getString(R.string.invalid_martial_training)
    ActionRequirement.TrainingUnavailable -> getString(R.string.training_unavailable)
    ActionRequirement.StudyNeedsSupplies -> getString(R.string.study_needs_supplies)
    ActionRequirement.CultivationAlreadyInstructed -> getString(R.string.cultivation_instruction_received)
    ActionRequirement.StudyWounded -> getString(R.string.study_wounded)
    is ActionRequirement.StudyInnerPowerMissing -> getString(R.string.study_inner_cost, requirement.needed)
    is ActionRequirement.StudyExperienceRequired -> getString(R.string.study_experience_required, requirement.needed)
    is ActionRequirement.StudyLimitReached -> getString(R.string.study_limit_reached, requirement.level)
    is ActionRequirement.BookEquipmentRequired -> getString(R.string.study_book_equipment, requirement.name)
    ActionRequirement.BookAlreadyTaken -> getString(R.string.study_book_already_taken)
    ActionRequirement.BookMoveAlreadyMastered -> getString(R.string.study_book_move_mastered)
    ActionRequirement.SectMoveAlreadyMastered -> getString(R.string.study_book_move_mastered)
    ActionRequirement.SectMoveTeacherRequired -> getString(R.string.sect_move_teacher_required)
    is ActionRequirement.SectMoveTierRequired -> getString(when (requirement.tier) {
        SectStudyTier.ENTRY -> R.string.sect_move_needs_entry
        SectStudyTier.ADVANCED -> R.string.sect_move_needs_advanced
        SectStudyTier.CORE -> R.string.sect_move_needs_core
    })
    ActionRequirement.StudyExamPreviousRequired -> getString(R.string.study_exam_previous_required)
    ActionRequirement.IndependentBookArtRequired -> getString(R.string.study_book_independent_required)
    ActionRequirement.PublicTrialAlreadyEnrolled -> getString(R.string.public_trial_enrolled)
    ActionRequirement.PublicTrialEnrollmentRequired -> getString(R.string.public_trial_enrollment_required)
    ActionRequirement.TrainingLocation -> getString(R.string.training_location)
    is ActionRequirement.AlreadyInSect -> getString(R.string.already_in_sect, requirement.name)
    is ActionRequirement.SectEnrollmentGender -> getString(R.string.sect_enrollment_gender, getString(requirement.gender.label()))
    is ActionRequirement.SectStudyInsightRequired -> getString(R.string.sect_study_insight, requirement.minimum)
    ActionRequirement.SectRequired -> getString(R.string.sect_required)
    is ActionRequirement.MartialLevelRequired ->
        getString(R.string.martial_level_required, requirement.name, requirement.level)
    is ActionRequirement.PotentialMissing -> getString(R.string.potential_missing, requirement.amount)
    ActionRequirement.MartialLevelChanged -> getString(R.string.martial_level_changed)
    ActionRequirement.OpeningTrainingComplete -> getString(R.string.opening_training_complete)
    ActionRequirement.ArtApplicationUnavailable -> getString(R.string.art_application_unavailable)
    ActionRequirement.SparringUnavailable -> getString(R.string.sparring_unavailable)
    ActionRequirement.SparringChanged -> getString(R.string.sparring_changed)
    ActionRequirement.InvalidSparring -> getString(R.string.sparring_invalid)
    ActionRequirement.InnerPowerActionsLocked -> getString(R.string.combat_inner_locked)
    ActionRequirement.MoveUnavailable -> getString(R.string.combat_move_unavailable)
    ActionRequirement.SwordOrSaberRequired -> getString(R.string.combat_sword_or_saber_required)
    ActionRequirement.FleeUnavailable -> getString(R.string.combat_flee_unavailable)
    ActionRequirement.CombatHealthFull -> getString(R.string.inventory_full_health)
    is ActionRequirement.CombatWeaponRequired -> when (val weapon = requirement.weapon) {
        null -> getString(R.string.combat_unarmed)
        else -> getString(R.string.combat_weapon_required, getString(weapon.label()))
    }
    is ActionRequirement.CombatArtNotApplied -> getString(R.string.combat_art_not_applied, requirement.name)
    is ActionRequirement.CombatEffectActive -> getString(R.string.combat_effect_active, requirement.name, requirement.remaining)
    is ActionRequirement.CombatInnerPowerMissing -> getString(R.string.combat_inner_missing, requirement.amount)
}

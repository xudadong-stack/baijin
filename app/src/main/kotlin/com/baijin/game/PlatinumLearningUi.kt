package com.baijin.game

import com.baijin.game.core.ExplorationPosture

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Window
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.ArtApplication
import com.baijin.game.core.Attribute
import com.baijin.game.core.GameAction
import com.baijin.game.core.GameState
import com.baijin.game.core.LearningChange
import com.baijin.game.core.LearningSource
import com.baijin.game.core.LearningTechnique
import com.baijin.game.core.MeditationRules
import com.baijin.game.core.OriginalBookRefusal
import com.baijin.game.core.PlatinumLearning
import com.baijin.game.core.PlatinumLessonRun
import com.baijin.game.core.PlatinumStudyRules
import com.baijin.game.core.StudyOption
import com.baijin.game.core.SunflowerShelfRefusal
import com.baijin.game.core.TeacherVisit
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.SectStudyTier
import java.util.Locale

internal class PlatinumLearningUi(context: Context, private val host: PlatinumHost) : JadeLayout(context) {
    private val rules by lazy { PlatinumLearning.create(host.content) }
    private val main = Handler(Looper.getMainLooper())

    private sealed interface Page {
        data class Courses(val source: LearningSource) : Page
        data object Martial : Page
        data object Meditate : Page
        data object Shelf : Page
        data object Langhuan : Page
    }

    private var page: Page? = null
    private var dialog: Dialog? = null
    private var question: Dialog? = null
    private var body: LinearLayout? = null
    private var selected: String? = null
    private var notice: String? = null
    private var applying: ArtApplication? = null
    private var run: PlatinumLessonRun? = null
    private var meditateRepeatedly = false
    private var clockPaused = false
    private var pending = false
    private var generation = 0
    private val next = Runnable {
        if (active()) {
            val current = run
            if (current != null && !current.awaitingContinuation) learn(current)
            else if (meditateRepeatedly) meditateRound()
        } else stop()
    }

    fun teacherService(number: Int): String {
        val teacher = host.state?.let { rules?.teacher(it, number) }
        return when (teacher?.visit) {
            TeacherVisit.Enroll -> str(R.string.platinum_apprentice)
            TeacherVisit.Promote -> "晋升"
            is TeacherVisit.Refer -> "师承指引"
            else -> if (teacher?.training?.promotion != null) "请教与晋升" else "请教"
        }
    }

    fun teacher(number: Int) {
        val teacher = host.state?.let { rules?.teacher(it, number) } ?: return
        val courses = Page.Courses(LearningSource.Teacher(number))
        val reply = when (val visit = teacher.visit) {
            TeacherVisit.Lessons -> return open(courses, str(R.string.platinum_teacher_greeting))
            TeacherVisit.Enroll, TeacherVisit.Promote -> return open(courses)
            TeacherVisit.OtherSect -> str(R.string.platinum_teacher_other_sect)
            TeacherVisit.Xiaoyao -> str(R.string.platinum_teacher_xiaoyao)
            TeacherVisit.Refused -> when (val reason = checkNotNull(teacher.requirement)) {
                is ActionRequirement.StudyExperienceRequired -> str(R.string.platinum_teacher_low_experience)
                else -> context.requirementText(reason)
            }
            is TeacherVisit.Refer -> when {
                !visit.present -> "${visit.name}已离场，暂时无法办理${tierName(visit.tier)}师承。"
                visit.tier == SectStudyTier.ENTRY -> "请先向${visit.name}拜师，加入${checkNotNull(teacher.training).sect.name}。"
                else -> "请先找${visit.name}确认${tierName(visit.tier)}师承。"
            }
        }
        close()
        question = JadePrompt(context).show(teacher.name, reply, mark = R.drawable.jade_talk)
    }

    fun practice() = open(Page.Courses(LearningSource.Practice))
    fun meditate() = open(Page.Meditate)
    fun shelf() = open(Page.Shelf)
    fun langhuan() = open(Page.Langhuan)
    fun martial() = open(Page.Martial)

    fun book(itemId: String) {
        open(Page.Courses(LearningSource.Book(itemId)))
        val state = host.state ?: return close()
        val reading = rules?.openBook(state, itemId) ?: return close()
        val refusal = reading.refusal
        when {
            reading.ritual -> ritual(itemId)
            refusal != null -> feedback(bookRefusal(refusal))
            reading.proposed != null -> confirm(itemName(itemId),
                "打开本书课表将登记为逍遥派，并开放琅嬛福地。", "打开课表", cancelled = ::close) {
                val latest = host.state ?: return@confirm
                val updated = rules?.openBook(latest, itemId)
                val proposed = updated?.proposed
                if (proposed != null) save(latest, proposed, "已入逍遥派。") { render() }
                else updated?.refusal?.let { feedback(bookRefusal(it)) } ?: render()
            }
            else -> render()
        }
    }

    private fun ritual(itemId: String) {
        confirm(itemName(itemId), str(R.string.platinum_cauliflower_first), "继续", cancelled = ::close) {
            confirm(itemName(itemId), str(R.string.platinum_cauliflower_second), "确认", cancelled = ::close) second@{
                val state = host.state ?: return@second
                val proposed = rules?.confirmRitual(state, itemId) ?: return@second
                save(state, proposed, "已修完首重。可重新打开《菜花宝典》。") { close() }
            }
        }
    }

    fun close() {
        generation++
        stop()
        question?.dismiss()
        question = null
        val old = dialog
        dialog = null
        body = null
        page = null
        pending = false
        old?.dismiss()
    }

    private fun open(value: Page, opening: String? = null) {
        close()
        if (rules == null || host.state == null) return
        page = value
        selected = null
        notice = opening
        applying = null
        val window = Dialog(context)
        window.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel = column()
        body = panel
        panel.border(R.drawable.jade_frame)
        window.setContentView(panel)
        window.setOnDismissListener { if (dialog === window) close() }
        window.setCanceledOnTouchOutside(true)
        dialog = window
        window.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.60f)
        }
        window.show()
        val screen = context.resources.displayMetrics
        // The host's visible frame excludes the side navigation bar on landscape devices.
        val frame = Rect().also { (context as? Activity)?.window?.decorView?.getWindowVisibleDisplayFrame(it) }
        val width = ((frame.width().takeIf { it > 0 } ?: screen.widthPixels) * .926f).toInt()
        val height = minOf(((frame.height().takeIf { it > 0 } ?: screen.heightPixels) * .916f).toInt(), context.dp(400))
        scale = minOf(width / 1662f, height / 932f)
        window.window?.setLayout(width, height)
        // The frame stretches with the window. Keep both columns inside its gold rails on wide displays.
        val side = maxOf(u(54), (width * .036f).toInt())
        panel.setPadding(side, u(24), side, u(56))
        render()
    }

    private fun active(): Boolean = dialog?.isShowing == true && host.state != null && !pending

    private fun stop() {
        main.removeCallbacks(next)
        run = null
        meditateRepeatedly = false
        setTrainingActive(false)
    }

    private fun setTrainingActive(active: Boolean) {
        if (clockPaused == active) return
        clockPaused = active
        host.trainingActive(active)
    }

    private fun render() {
        val state = host.state ?: return
        val current = page ?: return
        val panel = body ?: return
        panel.removeAllViews()
        when (current) {
            is Page.Courses -> renderCourses(panel, state, current.source)
            Page.Martial -> renderMartial(panel, state)
            Page.Meditate -> renderMeditation(panel, state)
            Page.Shelf -> renderShelf(panel, state)
            Page.Langhuan -> renderLanghuan(panel, state)
        }
    }

    private fun header(panel: LinearLayout, title: String, onClose: () -> Unit = ::close) {
        panel.put(sheetTitle(title, R.drawable.jade_book, onClose))
        notice?.let { panel.put(label(it, 35, JADE), top = 9) }
    }

    private fun scroller(content: LinearLayout) = ScrollView(context).apply { addView(content) }

    private fun renderCourses(panel: LinearLayout, state: GameState, source: LearningSource) {
        val learning = checkNotNull(rules)
        val teacher = (source as? LearningSource.Teacher)?.let { learning.teacher(state, it.number) }
        val title = when (source) {
            is LearningSource.Teacher -> teacher?.name ?: "请教"
            is LearningSource.Book -> itemName(source.itemId)
            is LearningSource.Chapter -> listOf("入门篇", "进阶篇", "高阶篇")[source.chapter - 1]
            LearningSource.Practice -> "自练"
        }
        header(panel, title, if (source is LearningSource.Chapter) ::langhuan else ::close)
        val lessons = learning.options(state, source, run?.session)
        val techniques = learning.techniques(state, source)
        val offer = teacher?.training
        val schoolEntry = teacher?.visit == TeacherVisit.Enroll || offer?.promotion != null
        val ids = buildList {
            if (schoolEntry) add("school")
            addAll(lessons.map { it.artId })
            addAll(techniques.map { it.id })
        }
        val chosen = selected.takeIf { it in ids } ?: lessons.firstOrNull()?.artId ?: ids.firstOrNull()
        selected = chosen
        val catalog = column().apply {
            if (offer != null) {
                val standing = offer.tier?.let { "${offer.sect.name} · ${tierName(it)}" } ?: offer.sect.name
                put(label(standing, 35, GOLD), top = 8)
            }
            if (schoolEntry) courseRow("school", if (offer?.tier == null) "拜师" else "晋升", "", chosen)
            for (lesson in lessons) courseRow(lesson.artId, lesson.name, "${lesson.level} 级", chosen)
            for (technique in techniques) courseRow(technique.id, technique.name, "招式", chosen)
        }
        val detail = column().apply {
            when {
                chosen == "school" && offer != null -> {
                    val promotion = offer.promotion
                    val target = promotion?.tier ?: SectStudyTier.ENTRY
                    val block = promotion?.requirement ?: if (promotion == null) offer.enrollmentBlock else null
                    val name = if (promotion == null) "拜入${offer.sect.name}" else "晋升${tierName(target)}"
                    put(label(name, 48, GOLD))
                    block?.let { put(label(context.requirementText(it), 35, CORAL), top = 12) }
                    put(action(name, !pending && block == null, true) {
                        confirm(name, "由${teacher.name}确认${if (promotion == null) "入门" else tierName(target)}师承。", "确认") {
                            val latest = host.state ?: return@confirm
                            val change = learning.changeSchool(latest, source.number, target)
                            val success = if (target == SectStudyTier.ENTRY) {
                                str(R.string.platinum_teacher_joined, teacher.name)
                            } else {
                                "${teacher.name}已确认你晋升为${offer.sect.name}${tierName(target)}弟子。"
                            }
                            submitChange(latest, change, success)
                        }
                    }, top = 22)
                }
                lessons.any { it.artId == chosen } -> showCourse(source, lessons.single { it.artId == chosen })
                techniques.any { it.id == chosen } -> showTechnique(source, techniques.single { it.id == chosen })
                else -> {
                    val message = when {
                        source == LearningSource.Practice -> "先在武学页运用已习得的特殊拳脚、兵器或轻功。"
                        source is LearningSource.Chapter -> "本篇需要识字 ${listOf(20, 80, 150)[source.chapter - 1]} 级。"
                        source is LearningSource.Teacher -> "请到授业者身边，并确认本门师承。"
                        else -> if (notice == null) "当前没有可研读的课程。" else ""
                    }
                    if (message.isNotBlank()) put(label(message, 37))
                }
            }
        }
        panel.put(row().apply {
            if (ids.isNotEmpty()) put(scroller(catalog), 0, MATCH_PARENT, .34f)
            put(scroller(detail), 0, MATCH_PARENT, .66f, start = if (ids.isEmpty()) 0 else 30)
        }, height = 0, weight = 1f, top = 20)
    }

    private fun LinearLayout.courseRow(id: String, title: String, detail: String, current: String?) {
        entry(id == current, icon(R.drawable.jade_book, if (id == current) GOLD else MUTED), title, detail) {
            if (pending || id == current) return@entry
            stop()
            selected = id
            notice = null
            render()
        }
    }

    private fun LinearLayout.showCourse(source: LearningSource, option: StudyOption) {
        put(label(option.name, 50, GOLD))
        put(label("${option.level} 级   本课程至 ${option.levelLimit} 级", 37, JADE), top = 12)
        if (option.currentGoal > 0) {
            val progress = option.currentProgress ?: 0
            put(label("进度 ${studyPoints(progress)} / ${studyPoints(option.currentGoal)}", 35), top = 15)
            put(gauge(JADE, progress, option.currentGoal), height = u(24), top = 9)
        }
        val costs = buildList {
            if (option.potential > 0) add("潜能 ${option.potential}")
            if (option.coins > 0) add("铜钱 ${option.coins}")
            add("耗时 ${option.elapsed}")
        }
        put(label(costs.joinToString("　"), 34, MUTED), top = 17)
        val series = run
        option.requirement?.takeUnless { series?.awaitingContinuation == true }?.let {
            val message = if (source is LearningSource.Teacher && it is ActionRequirement.StudyLimitReached) {
                "你的功夫已经不输为师了，真是可喜可贺呀。"
            } else context.requirementText(it)
            if (message != notice) put(label(message, 36, CORAL), top = 11)
        }
        if (series?.artId == option.artId && series.target != null) {
            put(label("连续修习目标 ${series.target} 级", 35, JADE), top = 14)
            put(action("停止", true, true) { stop(); render() }, top = 12)
        } else {
            val ready = !pending && option.requirement == null
            val verb = when (source) {
                LearningSource.Practice -> "自练一次"
                is LearningSource.Teacher -> "请教一次"
                else -> "研读一次"
            }
            put(row().apply {
                share(action(verb, ready, true) {
                    stop()
                    learn(PlatinumLessonRun(source, option.artId, null))
                })
                share(action("连续修习", ready && option.level < option.levelLimit) { target(source, option) }, start = 16)
            }, top = 27)
        }
    }

    private fun target(source: LearningSource, option: StudyOption) {
        val first = option.level + 1
        val last = option.levelLimit
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine()
            setText(String.format(Locale.ROOT, "%d", first))
            selectAll()
            setTextColor(IVORY)
        }
        val prompt = JadePrompt(context)
        question = prompt.show(option.name, "目标等级 $first～$last", "开始", onKeyboard = {}, validate = {
            val valid = input.text.toString().toIntOrNull() in first..last && active()
            if (!valid) input.error = "请输入 $first～$last 之间的等级"
            valid
        }, content = { put(input) }) {
            val target = input.text.toString().toIntOrNull() ?: return@show
            stop()
            learn(PlatinumLessonRun(source, option.artId, target))
        }
    }

    private fun learn(current: PlatinumLessonRun) {
        if (!active()) return
        setTrainingActive(true)
        val state = host.state ?: return stop()
        val learning = checkNotNull(rules)
        run = current
        val change = learning.round(state, current.source, current.artId, current.session)
        val reason = refusal(change, current.source)
        val proposed = change.proposed
        if (proposed == null) {
            if (reason != null) feedback(reason) else { stop(); render() }
            return
        }
        val message = reason ?: if (change.upgraded) "已升至 ${proposed.martialTraining.levelOf(current.artId)} 级。"
            else if (change.gained > 0) "修习进度 +${change.gained}" else "本轮修习已完成。"
        save(state, proposed, message) continuation@{
            if (run !== current) { render(); return@continuation }
            val saved = current.afterSave(change)
            run = saved
            when {
                saved == null -> stop()
                saved.awaitingContinuation -> {
                    render()
                    val id = generation
                    val level = proposed.martialTraining.levelOf(saved.artId)
                    question = context.askToContinuePlatinumLesson(level, saved.target, { active() && run === saved }) answer@{ yes ->
                        if (generation != id || run !== saved) return@answer
                        question = null
                        run = saved.answerContinuation(yes, level)
                        if (run != null) main.post(next) else { stop(); render() }
                    }
                    return@continuation
                }
                else -> main.postDelayed(next, ROUND_DELAY)
            }
            render()
        }
    }

    private fun LinearLayout.showTechnique(source: LearningSource, technique: LearningTechnique) {
        put(label(technique.name, 48, GOLD))
        put(label("潜能 ${technique.potential}　耗时 ${technique.duration}", 35, MUTED), top = 15)
        technique.requirement?.let { put(label(context.requirementText(it), 36, CORAL), top = 11) }
        put(action("参悟招式", technique.requirement == null && !pending, true) {
            confirm(technique.name, "消耗 ${technique.potential} 潜能，耗时 ${technique.duration}。", "习得") {
                val state = host.state ?: return@confirm
                submitChange(state, checkNotNull(rules).master(state, source, technique.id), "已习得${technique.name}。")
            }
        }, top = 25)
    }

    private fun renderMartial(panel: LinearLayout, state: GameState) {
        header(panel, "武学")
        val learning = checkNotNull(rules)
        val arts = host.content.martialArts.filter { state.martialTraining.levelOf(it.id) > 0 || it.id in state.martialTraining.studiedArts }
        val left = column().apply {
            put(action("自练", !pending, click = ::practice))
            put(action("打坐", !pending, click = ::meditate), top = 10)
            if (learning.canEnterLanghuan(state) || learning.atLanghuan(state)) put(action("琅嬛福地", !pending, click = ::langhuan), top = 10)
            sectionTitle("已学武学 ${arts.size} / ${PlatinumStudyRules.SKILL_CAPACITY}")
            for (art in arts) put(label("${art.name}　${state.martialTraining.levelOf(art.id)} 级", 35, JADE), top = 10)
        }
        val right = column().apply {
            val options = learning.applications(state)
            val selected = applying?.let { previous -> options.firstOrNull { it.slot == previous.slot && it.weapon == previous.weapon } }
            if (selected == null) {
                sectionTitle("武学运用")
                for (application in options) {
                    val title = applicationName(application)
                    val art = arts.firstOrNull { it.id == application.selectedId }?.name ?: "未运用"
                    put(action("$title　$art", !pending) { applying = application; render() }, top = 8)
                }
                if (options.isEmpty()) put(label("习得特殊武学后可在此运用。", 35, MUTED), top = 9)
            } else {
                sectionTitle(applicationName(selected))
                for (art in selected.choices) put(action(art.name, !pending && art.id != selected.selectedId) {
                    applyArt(selected, art.id)
                }, top = 9)
                put(action("取消运用", !pending && selected.selectedId != null) { applyArt(selected, null) }, top = 9)
                put(action("返回运用列表", !pending) { applying = null; render() }, top = 9)
            }
        }
        panel.put(row().apply {
            put(scroller(left), 0, MATCH_PARENT, .45f)
            put(scroller(right), 0, MATCH_PARENT, .55f, start = 25)
        }, height = 0, weight = 1f, top = 13)
    }

    private fun applicationName(application: ArtApplication): String = when (application.slot) {
        CombatArtSlot.UNARMED -> "拳脚"
        CombatArtSlot.WEAPON -> when (application.weapon) {
            com.baijin.game.core.WeaponType.SWORD -> "剑术"
            com.baijin.game.core.WeaponType.SABER -> "刀法"
            com.baijin.game.core.WeaponType.STAFF -> "棍杖"
            com.baijin.game.core.WeaponType.WHIP -> "鞭法"
            null -> "兵器"
        }
        CombatArtSlot.INNER -> "内功"
        CombatArtSlot.LIGHTNESS -> "轻功"
        CombatArtSlot.PARRY -> "招架"
        CombatArtSlot.BASIC -> "基本功"
    }

    private fun applyArt(application: ArtApplication, artId: String?) {
        val state = host.state ?: return
        val proposed = rules?.apply(state, GameAction.SetArtApplication(application.slot, application.weapon, artId))
        if (proposed != null) save(state, proposed, "已调整武学运用。") { render() }
    }

    private fun renderMeditation(panel: LinearLayout, state: GameState) {
        header(panel, "打坐")
        val plan = rules?.meditation(state) ?: return
        panel.put(column().apply {
            put(label("内力 ${state.character.innerPower} / ${state.character.maxInnerPower}", 45, JADE))
            put(label(meditationText(plan), 36), top = 18)
            if (plan.time > 0) put(label("每轮耗时 ${plan.time}", 33, MUTED), top = 12)
            if (meditateRepeatedly) put(action("停止打坐", true, true) { stop(); render() }, top = 22)
            else put(row().apply {
                share(action("打坐一次", !pending && plan.outcome != MeditationRules.Outcome.NOT_ENABLED, true, ::meditateRound))
                share(action("连续打坐", !pending && plan.canContinue) {
                    meditateRepeatedly = true
                    meditateRound()
                }, start = 16)
            }, top = 22)
        }, top = 30)
    }

    private fun meditationText(plan: MeditationRules.Round) = when (plan.outcome) {
        MeditationRules.Outcome.NOT_ENABLED -> "先在武学中运用一门特殊内功。"
        MeditationRules.Outcome.NO_EFFECTIVE_INNER_ART -> "当前内功无效。内力归至上限。"
        MeditationRules.Outcome.GROWTH_LIMIT -> "已达当前增长界限。内力归至上限。"
        MeditationRules.Outcome.RECOVERED -> "内力可回复至 ${plan.currentInnerPower}。"
        MeditationRules.Outcome.EXPANDED -> "内力上限将升至 ${plan.maxInnerPower}，当前内力归零。"
    }

    private fun meditateRound() {
        if (!active()) return
        setTrainingActive(true)
        val state = host.state ?: return stop()
        val learning = checkNotNull(rules)
        val plan = learning.meditation(state) ?: return
        val change = learning.meditate(state, plan)
        val proposed = change.proposed
        if (proposed == null) {
            feedback(change.requirement?.let(context::requirementText) ?: meditationText(plan))
        } else {
            val posture = ExplorationPosture.CROSS_LEGGED.takeIf { plan.canContinue }
            save(state, proposed, meditationText(plan), postureAfterSave = posture) {
                if (meditateRepeatedly && plan.canContinue) main.postDelayed(next, ROUND_DELAY)
                else stop()
                render()
            }
        }
    }

    private fun renderShelf(panel: LinearLayout, state: GameState) {
        header(panel, "书架")
        val peek = rules?.shelf(state)
        val summary = if (peek == null) "请到山间盆地书架前。" else when (peek.second) {
            SunflowerShelfRefusal.FEMALE, SunflowerShelfRefusal.DISPOSITION, SunflowerShelfRefusal.AGE -> "翻看书架，一无所获。"
            SunflowerShelfRefusal.GLASSES -> "字迹太细，须佩戴老花镜。"
            SunflowerShelfRefusal.FULL -> "发现《菜花宝典》。背包已满。"
            null -> "发现《菜花宝典》。"
        }
        panel.put(label(summary, 38), top = 28)
        if (peek != null && peek.second == null) panel.put(action("取书", !pending, true) {
            val latest = host.state ?: return@action
            val result = rules?.shelf(latest)
            if (result != null && result.second == null) save(latest, result.first, "已取得《菜花宝典》。") { render() }
            else render()
        }, top = 22)
    }

    private fun renderLanghuan(panel: LinearLayout, state: GameState) {
        header(panel, "琅嬛福地")
        val learning = checkNotNull(rules)
        val routes = column().apply {
            if (learning.atLanghuan(state)) {
                for ((index, name) in listOf("入门篇 · 识字 20", "进阶篇 · 识字 80", "高阶篇 · 识字 150").withIndex()) {
                    put(action(name, !pending) { open(Page.Courses(LearningSource.Chapter(index + 1))) }, top = 11)
                }
                put(action("返回来处", !pending, true) { travel(false) }, top = 15)
            } else if (learning.canEnterLanghuan(state)) put(action("进入福地", !pending, true) { travel(true) })
            else put(label("琅嬛福地向逍遥派弟子开放。", 37))
        }
        panel.put(scroller(routes), height = 0, weight = 1f, top = 25)
    }

    private fun travel(enter: Boolean) {
        val state = host.state ?: return
        val learning = checkNotNull(rules)
        val proposed = if (enter) learning.enterLanghuan(state) else learning.leaveLanghuan(state)
        if (proposed == null) feedback("当前路径不可通行。")
        else save(state, proposed, if (enter) "已到琅嬛福地。" else "已返回来处。") {
            if (enter) render() else close()
        }
    }

    private fun confirm(
        title: String, message: String, button: String, cancelled: (() -> Unit)? = null, confirmed: () -> Unit,
    ) {
        val id = generation
        var answered = false
        question = JadePrompt(context).show(title, message, button, validate = {
            (id == generation && active()).also { answered = it }
        }, submit = confirmed).apply {
            if (cancelled != null) setOnDismissListener { if (!answered && generation == id) cancelled() }
        }
    }

    private fun save(
        expected: GameState, proposed: GameState, message: String,
        postureAfterSave: ExplorationPosture? = null, saved: () -> Unit,
    ) {
        if (!active()) return
        val id = generation
        pending = true
        notice = "正在记录本轮结果。"
        render()
        val accepted = host.submit(expected, proposed, message, postureAfterSave) onSaved@{
            if (id != generation || dialog?.isShowing != true) return@onSaved
            pending = false
            notice = message
            saved()
        }
        if (!accepted && pending) {
            pending = false
            stop()
            notice = "提交未完成。可按游戏提示重试，或关闭当前页面。"
            render()
        }
    }

    private fun submitChange(state: GameState, change: LearningChange, message: String) {
        val proposed = change.proposed
        if (proposed == null) feedback(refusal(change) ?: "当前无法完成。")
        else save(state, proposed, message) {
            if (selected == "school") selected = null
            render()
        }
    }

    private fun feedback(message: String) {
        stop()
        notice = message
        render()
    }

    private fun refusal(change: LearningChange, source: LearningSource? = null): String? {
        change.requirement?.let { return context.requirementText(it) }
        change.attributeRequirement?.let { (attribute, minimum) ->
            val name = when (attribute) {
                Attribute.STRENGTH -> "膂力"
                Attribute.AGILITY -> "敏捷"
                Attribute.INSIGHT -> "悟性"
                Attribute.CONSTITUTION -> "根骨"
            }
            return "须有$name $minimum。"
        }
        if (change.full) return "技能已占满 20 格，可继续修习已学课程。"
        return when (change.stop) {
            PlatinumStudyRules.Stop.TEACHING_LIMIT -> if (source is LearningSource.Teacher) "你的功夫已经不输为师了，真是可喜可贺呀。" else "已达此来源的授艺上限。"
            PlatinumStudyRules.Stop.EXPERIENCE -> "你的武学经验不足，无法领会更深的功夫。"
            PlatinumStudyRules.Stop.POTENTIAL -> "你的潜能已经发挥到极限了。"
            PlatinumStudyRules.Stop.TUITION -> "没钱读什么书啊，回去准备够学费再来吧。"
            PlatinumStudyRules.Stop.NOT_ENABLED -> "须先运用相应的特殊武学。"
            PlatinumStudyRules.Stop.MAXIMUM_LEVEL -> "已达武学等级上限。"
            PlatinumStudyRules.Stop.WOUND -> "先治好内伤，才能继续。"
            PlatinumStudyRules.Stop.EQUIPMENT -> "请卸下兵器或换成匹配的兵器。"
            PlatinumStudyRules.Stop.MISSING_BASIC -> "须先习得相应基本功。"
            PlatinumStudyRules.Stop.BASIC_LEVEL -> "相应基本功的已学等级不足。"
            PlatinumStudyRules.Stop.INNER_POWER_CAPACITY -> "实际内力上限不足。"
            null -> null
        }
    }

    private fun bookRefusal(refusal: OriginalBookRefusal) = when (refusal) {
        OriginalBookRefusal.NOT_HELD -> "背包里没有这本书。"
        OriginalBookRefusal.LITERACY -> "须先习得读书识字。"
        OriginalBookRefusal.SECT -> "已有师门，不能研读这册原书。"
    }

    private fun itemName(id: String) = host.content.items.firstOrNull { it.id == id }?.name ?: "研读"

    private fun tierName(tier: SectStudyTier) = when (tier) {
        SectStudyTier.ENTRY -> "入门"
        SectStudyTier.ADVANCED -> "进阶"
        SectStudyTier.CORE -> "核心"
    }

    private companion object {
        const val ROUND_DELAY = 350L
    }
}

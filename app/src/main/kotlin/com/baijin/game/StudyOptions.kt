package com.baijin.game

import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.GameAction
import com.baijin.game.core.InnerInstructionView
import com.baijin.game.core.STUDY_PROGRESS_SCALE
import com.baijin.game.core.StudyMethod
import com.baijin.game.core.StudyOption
import java.util.Locale

internal fun studyPoints(value: Int) = String.format(Locale.ROOT, "%.3f", value / STUDY_PROGRESS_SCALE.toDouble())
    .trimEnd('0').trimEnd('.')

internal fun StudyOption.command() = GameAction.StudyArt(artId, method, bookId)

private fun JadeLayout.studyCosts(option: StudyOption) = buildList {
    if (option.potential > 0) add(R.drawable.jade_lotus to str(R.string.study_potential_cost, option.potential))
    if (option.coins > 0) {
        add(R.drawable.jade_coin to str(R.string.study_coin_cost, option.coins))
    } else if (option.method == StudyMethod.LESSON || option.method == StudyMethod.SECT_LESSON) {
        add(R.drawable.jade_coin to str(R.string.study_no_fee))
    }
    if (option.innerPower > 0) add(R.drawable.jade_flame to str(R.string.study_inner_cost, option.innerPower))
    add(R.drawable.jade_clock to str(R.string.jade_elapsed, option.elapsed))
}

internal fun JadeLayout.studyPreview(option: StudyOption, progress: Int, session: GameSession) = column().apply {
    val running = session.runningStudy == option.command()
    val goal = option.currentGoal
    val completed = option.currentProgress ?: progress
    val blocked = option.requirement
    fun fraction(value: Int, total: Int) = studyPoints(value) + " / " + studyPoints(total)
    if (option.method == StudyMethod.READING) sectionTitle(str(R.string.jade_read_art, option.name))
    if (goal > 0 && (option.method != StudyMethod.READING || blocked == null)) {
        put(row(84).apply {
            put(label(str(R.string.jade_progress), 37), WRAP_CONTENT)
            share(label(fraction(completed, goal), 37, JADE), start = 30)
            if (running) put(label(str(R.string.jade_target, checkNotNull(session.studyTarget)), 36, JADE), WRAP_CONTENT)
            else if (blocked == null && !option.randomRound) {
                put(label(str(R.string.jade_gain, studyPoints(option.gain)), 34, GOLD), WRAP_CONTENT)
            }
        })
        put(gauge(JADE, completed, goal, if (!running && blocked == null && !option.randomRound) option.gain else 0), height = u(23))
    }
    if (blocked != null) {
        put(label(context.requirementText(blocked), 34, CORAL).apply { mark(R.drawable.jade_lock, 38, CORAL) }, top = 21)
    } else {
        if (!option.randomRound) {
            val next = when {
                option.nextGoal == 0 -> str(R.string.jade_limit_after, option.nextLevel)
                else -> str(if (option.nextLevel > option.level) R.string.jade_pass_level else R.string.jade_study_forecast,
                    option.nextLevel, fraction(option.nextProgress, option.nextGoal))
            }
            put(label(next, 35, JADE).apply { mark(R.drawable.jade_arrow, 35, JADE) }, top = 26)
        }
        put(row(82).apply {
            for ((icon, text) in studyCosts(option)) share(label(text, 34, GOLD).apply { mark(icon, 39) })
        }, top = 6)
    }
}

internal fun JadeLayout.studyActions(option: StudyOption, locked: Boolean, session: GameSession, isOpen: () -> Boolean): View {
    val request = option.command()
    if (session.runningStudy == request) return action(str(R.string.study_stop_series), true, true) {
        session.stopStudySeries(redraw = true)
    }
    val once = when (option.method) {
        StudyMethod.LESSON, StudyMethod.SECT_LESSON -> R.string.study_confirm_lesson
        StudyMethod.PRACTICE -> R.string.study_confirm_practice
        StudyMethod.READING -> R.string.study_confirm_reading
    }
    val enabled = !locked && option.requirement == null && session.runningStudy == null
    return row().apply {
        share(action(str(R.string.study_start_series), enabled) {
            chooseStudyTarget(option, request, session, isOpen)
        }.apply { centerMark(R.drawable.jade_lotus, 39) })
        share(action(str(once), enabled, true) { session.play(request) }.apply {
            centerMark(R.drawable.jade_book, 39, currentTextColor)
        }, start = 20)
    }
}

internal fun JadeLayout.chooseStudyTarget(option: StudyOption, action: GameAction.StudyArt, session: GameSession, isOpen: () -> Boolean) {
    val minimum = option.level + 1
    val maximum = option.levelLimit
    if (minimum > maximum) return
    with(JadePrompt(context)) {
        val field = EditText(context)
        val outline = GradientDrawable().apply { setColor(0xFF0D2425.toInt()) }
        lateinit var decrease: TextView
        lateinit var increase: TextView
        lateinit var hint: TextView
        lateinit var current: View
        lateinit var caption: TextView
        var compact = false
        val cost = str(R.string.jade_per_study, studyCosts(option).joinToString("  ·  ") { it.second })
        fun value() = field.text.toString().toIntOrNull()
        fun refresh() {
            val number = value()
            val error = when {
                number == null -> str(R.string.study_target_range, minimum, maximum)
                number > maximum -> str(R.string.jade_too_high, maximum)
                number < minimum -> str(R.string.jade_too_low, minimum)
                else -> null
            }
            decrease.available(number == null || number > minimum)
            increase.available(number == null || number < maximum)
            field.setTextColor(if (error == null) IVORY else CORAL)
            outline.setStroke(context.dp(1), if (error == null) GOLD else CORAL)
            hint.text = error ?: cost
            hint.setTextColor(if (error == null) GOLD else CORAL)
            hint.visibility = if (compact && error == null) View.GONE else View.VISIBLE
            enableSubmit(error == null)
        }
        fun step(delta: Int) {
            val next = ((value()?.toLong() ?: (minimum.toLong() - delta)) + delta)
                .coerceIn(minimum.toLong(), maximum.toLong())
            field.setText(String.format(Locale.ROOT, "%d", next))
            field.setSelection(field.length())
        }
        show(str(R.string.study_start_series), positive = str(R.string.jade_start_study),
            mark = R.drawable.jade_lotus, width = 1154, onKeyboard = { visible ->
                compact = visible
                current.visibility = if (visible) View.GONE else View.VISIBLE
                caption.text = if (visible) option.name else str(R.string.jade_target_level)
                refresh()
            }, validate = { value()?.let { it in minimum..maximum } == true }, content = {
                current = put(row(106).apply {
                    share(label(option.name, 46))
                    put(label(str(R.string.jade_current_level, option.level), 36, MUTED), WRAP_CONTENT)
                })
                rule()
                put(row(146).apply {
                    share(column().apply {
                        caption = put(label(str(R.string.jade_target_level), 39))
                        put(label(str(R.string.jade_range, minimum, maximum), 32, MUTED), top = 7)
                    })
                    decrease = put(action("−", false) { step(-1) }.apply {
                        contentDescription = str(R.string.jade_decrease)
                    }, target(132))
                    put(field.apply {
                        contentDescription = str(R.string.study_target, option.name, minimum, maximum)
                        gravity = Gravity.CENTER
                        setSingleLine()
                        inputType = InputType.TYPE_CLASS_NUMBER
                        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, maxOf(u(51), context.dp(16)).toFloat())
                        minHeight = target(126)
                        outline.cornerRadius = u(10).toFloat()
                        background = outline
                        setText(String.format(Locale.ROOT, "%d", minimum))
                        selectAll()
                    }, u(241), start = 17)
                    increase = put(action("＋", true) { step(1) }.apply {
                        contentDescription = str(R.string.jade_increase)
                    }, target(132), start = 17)
                })
                hint = put(label(cost, 34, GOLD, Gravity.END).apply {
                    minimumHeight = u(56)
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                })
            }) { if (isOpen()) value()?.let { session.startStudySeries(action, it, isOpen) } }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        refresh()
    }
}

internal fun JadeLayout.instruction(view: InnerInstructionView, locked: Boolean, session: GameSession) = column().apply {
    val block = view.requirement
    val text = block?.let(context::requirementText) ?: str(R.string.cultivation_instruction_description)
    put(label(text, 35, if (block == null) IVORY else CORAL))
    if (block != ActionRequirement.CultivationAlreadyInstructed) {
        put(action(str(R.string.cultivation_instruction), !locked && block == null, true) {
            session.play(GameAction.ReceiveInnerInstruction(view.npcId))
        }, top = 22)
    }
}

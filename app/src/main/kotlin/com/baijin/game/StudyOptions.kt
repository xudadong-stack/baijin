package com.baijin.game

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.GameAction
import com.baijin.game.core.InnerInstructionView
import com.baijin.game.core.STUDY_PROGRESS_SCALE
import com.baijin.game.core.StudyMethod
import com.baijin.game.core.StudyOption
import java.util.Locale

internal fun LinearLayout.studyOption(option: StudyOption, locked: Boolean, session: GameSession, isOpen: () -> Boolean) {
    val title = context.getString(R.string.martial_art_level, option.name, option.level)
    addView(context.gameText(16f).apply { text = title })
    val cost = buildList {
        if (option.potential > 0) add(context.getString(R.string.study_potential_cost, option.potential))
        if (option.coins > 0) add(context.getString(R.string.study_coin_cost, option.coins))
        if (option.innerPower > 0) add(context.getString(R.string.study_inner_cost, option.innerPower))
    }.joinToString(" · ")
    if (option.gain > 0) addView(context.gameText(14f).apply {
        text = if (option.nextGoal > 0) context.getString(R.string.study_preview, cost, option.elapsed,
            studyPoints(option.gain), option.nextLevel, studyPoints(option.nextProgress), studyPoints(option.nextGoal))
        else context.getString(R.string.study_at_limit_preview, cost, option.elapsed, studyPoints(option.gain), option.nextLevel)
    })
    option.requirement?.let { requirement ->
        addView(context.gameText(14f).apply { text = context.requirementText(requirement) })
    }
    val label = when (option.method) {
        StudyMethod.LESSON, StudyMethod.SECT_LESSON -> R.string.study_confirm_lesson
        StudyMethod.PRACTICE -> R.string.study_confirm_practice
        StudyMethod.READING -> R.string.study_confirm_reading
    }
    val action = GameAction.StudyArt(option.artId, option.method, option.bookId)
    val running = session.runningStudy
    if (running == action) {
        addView(context.gameButton(R.string.study_stop_series).apply {
            setOnClickListener { session.stopStudySeries(redraw = true) }
        })
    } else {
        val enabled = !locked && option.requirement == null && running == null
        addView(LinearLayout(context).apply {
            addView(context.gameButton(label).apply {
                isEnabled = enabled
                setOnClickListener { session.play(action) }
            })
            addView(context.gameButton(R.string.study_start_series).apply {
                isEnabled = enabled
                setOnClickListener { chooseStudyTarget(option, action, session, isOpen) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = context.dp(6)
            })
        })
    }
}

private fun LinearLayout.chooseStudyTarget(option: StudyOption, action: GameAction.StudyArt, session: GameSession, isOpen: () -> Boolean) {
    val minimum = option.level + 1
    val maximum = option.levelLimit
    val goal = EditText(context).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setText(minimum.toString())
        selectAll()
    }
    val dialog = AlertDialog.Builder(context).setTitle(R.string.study_start_series)
        .setMessage(context.getString(R.string.study_target, option.name, minimum, maximum))
        .setView(goal)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(R.string.combat_confirm, null)
        .show()
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val target = goal.text.toString().toIntOrNull()
        if (target == null || target !in minimum..maximum) {
            goal.error = context.getString(R.string.study_target_range, minimum, maximum)
        } else {
            dialog.dismiss()
            session.startStudySeries(action, target, isOpen)
        }
    }
}

private fun studyPoints(value: Int) = String.format(Locale.ROOT, "%.3f", value / STUDY_PROGRESS_SCALE.toDouble())
    .trimEnd('0').trimEnd('.')

internal fun LinearLayout.innerInstruction(view: InnerInstructionView, locked: Boolean, session: GameSession) {
    val block = view.requirement
    if (block == ActionRequirement.CultivationAlreadyInstructed) {
        addView(context.gameText(14f).apply { text = context.requirementText(block) })
        return
    }
    addView(context.gameText(14f).apply {
        text = block?.let(context::requirementText) ?: context.getString(R.string.cultivation_instruction_description)
    })
    addView(context.gameButton(R.string.cultivation_instruction).apply {
        isEnabled = !locked && block == null
        setOnClickListener { session.play(GameAction.ReceiveInnerInstruction(view.npcId)) }
    })
}

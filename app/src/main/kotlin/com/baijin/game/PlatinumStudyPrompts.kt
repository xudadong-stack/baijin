package com.baijin.game

import android.app.Dialog
import android.content.Context

internal fun Context.askToContinuePlatinumLesson(
    level: Int, target: Int?, stillOpen: () -> Boolean, answer: (Boolean) -> Unit,
): Dialog {
    var accepted = false
    val progress = when {
        target == null -> getString(R.string.platinum_lesson_level, level)
        level >= target -> getString(R.string.platinum_lesson_at_goal, level)
        else -> getString(R.string.platinum_lesson_to_goal, level, target)
    }
    return JadePrompt(this).show(
        title = getString(R.string.platinum_lesson_upgraded),
        message = "$progress\n${getString(R.string.platinum_lesson_continue_question)}",
        positive = getString(R.string.platinum_lesson_continue),
        validate = { stillOpen().also { accepted = it } },
    ).apply { setOnDismissListener { answer(accepted && stillOpen()) } }
}

internal fun Context.confirmCauliflowerManual(stillOpen: () -> Boolean, submit: () -> Unit) {
    val title = getString(R.string.platinum_cauliflower_manual)
    val confirm = getString(R.string.combat_confirm)
    JadePrompt(this).show(title, getString(R.string.platinum_cauliflower_first), confirm, validate = stillOpen) {
        JadePrompt(this).show(title, getString(R.string.platinum_cauliflower_second), confirm, validate = stillOpen, submit = submit)
    }
}

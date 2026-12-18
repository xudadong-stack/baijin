package com.baijin.game

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.baijin.game.core.ArtApplication
import com.baijin.game.core.ExplorationPosture
import com.baijin.game.core.GameAction
import com.baijin.game.core.StudyOption
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.MartialArtDefinition

internal fun JadeMenu.martialArts(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture, locked: Boolean): View {
    val training = game.exploration.martialTraining
    val known = game.state.martialTraining
    val applied = training.applications.mapNotNull { it.selectedId }.toSet()
    val arts = training.learnedArts.sortedWith(compareByDescending<MartialArtDefinition> {
        it.id in applied
    }.thenByDescending { known.levelOf(it.id) })
    val selected = arts.find { it.id == artId } ?: arts.firstOrNull()
    artId = selected?.id
    val list = column().apply {
        heading(str(R.string.jade_learned), str(R.string.jade_art_count, arts.size))
        if (arts.isEmpty()) {
            put(hero(game, posture), height = u(422), top = 28)
            put(label(str(R.string.no_martial_arts), 36, MUTED, Gravity.CENTER), top = 15)
        }
        for (art in arts) {
            val badge = if (art.id == "taiji_fist") icon(R.drawable.jade_tai, GOLD)
            else label(art.name.removePrefix("基本").take(1), 33, GOLD, Gravity.CENTER).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xFF234741.toInt())
                    setStroke(u(2), 0xFFAC956E.toInt())
                }
            }
            entry(art == selected, badge, art.name, str(R.string.jade_level, known.levelOf(art.id))) {
                if (session.screen is GameSession.Screen.Exploring && art != selected) {
                    session.stopStudySeries()
                    artId = art.id
                    refresh()
                }
            }
        }
    }
    val detail = column().apply {
        val school = training.formalSectName ?: training.sect?.name ?: str(R.string.no_sect)
        val power = str(R.string.unarmed_power, training.unarmedAttack.power)
        if (selected == null) {
            put(banner(str(R.string.martial_arts), null, R.drawable.jade_yin_yang) {
                put(label(school, 36, JADE))
                put(label(power, 34, MUTED), top = 18)
            })
            rule(GOLD)
            put(label(str(R.string.jade_teachers), 40, GOLD), top = 34)
            for (hint in listOf(R.string.jade_master, R.string.jade_basics, R.string.jade_literacy)) {
                put(row(84).apply {
                    symbol(R.drawable.jade_pin, JADE, 40)
                    share(label(str(hint), 35), start = 20)
                })
            }
            return@apply
        }
        val groups = training.applications.filter { group ->
            group.selectedId == selected.id || group.choices.any { it.id == selected.id }
        }
        val category = when (selected.combatSlot) {
            CombatArtSlot.UNARMED -> R.string.jade_unarmed
            CombatArtSlot.WEAPON -> selected.weaponType?.label()
            CombatArtSlot.LIGHTNESS -> R.string.jade_lightness
            CombatArtSlot.INNER -> R.string.jade_inner
            CombatArtSlot.PARRY -> R.string.jade_parry
            else -> null
        }
        val stamp = if (selected.id in applied) str(R.string.jade_in_use) else null
        put(banner(selected.name, stamp, R.drawable.jade_yin_yang) {
            put(label(listOfNotNull(school, category?.let { str(it) }).joinToString("   ·   "), 36, JADE))
            put(label(power, 34, MUTED), top = 18)
        })
        rule(0xFFC3AB7C.toInt())
        val practice = game.exploration.selfPractice.find { it.artId == selected.id }
        val level = known.levelOf(selected.id)
        val progress = known.studyProgress[selected.id] ?: 0
        if (practice != null) {
            practicePreview(this, practice, progress, game.state.character.innerPower)
        } else {
            put(label(str(R.string.jade_level, level), 40, JADE), top = 36)
            put(label(str(R.string.jade_no_practice), 34, MUTED), top = 18)
        }
        val enabled = !locked && session.runningStudy == null
        val primary = groups.firstOrNull()
        put(row().apply {
            primary?.let { share(applicationButton(it, selected.id, enabled)) }
            if (practice != null) {
                val action = GameAction.StudyArt(selected.id, practice.method, practice.bookId)
                val canStudy = enabled && practice.requirement == null
                val gap = if (primary == null) 0 else 14
                if (session.runningStudy == action) {
                    share(action(str(R.string.study_stop_series), true) { session.stopStudySeries(redraw = true) }, start = gap)
                } else {
                    share(action(str(R.string.study_start_series), canStudy) {
                        chooseStudyTarget(practice, action, session) { active(MenuPage.ARTS) && artId == selected.id }
                    }, start = gap)
                }
                share(action(str(R.string.study_confirm_practice), canStudy, primary = true) {
                    session.play(action)
                }, start = 14)
            }
        }, top = 16)
        groups.drop(1).forEach { put(applicationButton(it, selected.id, enabled), top = 12) }
    }
    return split(list, detail)
}

private fun JadeMenu.applicationButton(group: ArtApplication, id: String, enabled: Boolean): View {
    val on = group.selectedId == id
    val title = when {
        group.slot == CombatArtSlot.PARRY -> if (on) R.string.jade_stop_parry else R.string.apply_parry
        on -> R.string.art_application_stop
        group.slot == CombatArtSlot.WEAPON -> R.string.jade_apply_weapon
        group.slot == CombatArtSlot.INNER -> R.string.apply_inner
        group.slot == CombatArtSlot.LIGHTNESS -> R.string.apply_lightness
        else -> R.string.apply_unarmed
    }
    return action(str(title), enabled) {
        session.play(GameAction.SetArtApplication(group.slot, group.weapon, if (on) null else id))
    }
}

private fun JadeMenu.practicePreview(parent: LinearLayout, option: StudyOption, progress: Int, innerPower: Int) = with(parent) {
    // Progress and the forecast use the same fixed-point units as the study action.
    fun fraction(value: Int, goal: Int) = studyPoints(value) + " / " + studyPoints(goal)
    val goal = option.currentGoal
    val target = session.studyTarget.takeIf { session.runningStudy == option.command() }
    put(row(104).apply {
        put(label(str(R.string.jade_progress), 39), WRAP_CONTENT)
        share(label(str(R.string.jade_level, option.level), 36, JADE), start = 34)
        if (target != null) put(label(str(R.string.jade_target, target), 35, GOLD), WRAP_CONTENT, start = 12)
        if (goal > 0) put(label(fraction(progress, goal), 38), WRAP_CONTENT)
    })
    if (goal > 0) put(gauge(JADE, progress, goal, if (option.requirement == null) option.gain else 0), height = u(25))
    val block = option.requirement
    if (block != null) {
        put(label(context.requirementText(block), 34, CORAL), top = 24)
    } else {
        val next = buildList {
            if (option.nextLevel != option.level) add(str(R.string.jade_level, option.nextLevel))
            if (option.nextGoal > 0) add(fraction(option.nextProgress, option.nextGoal))
        }
        put(row(97).apply {
            put(label(str(R.string.jade_after), 33, MUTED), WRAP_CONTENT)
            share(label(next.joinToString(" · "), 37, JADE), start = 20)
            put(label(str(R.string.jade_gain, studyPoints(option.gain)), 32, GOLD), WRAP_CONTENT)
        })
    }
    put(row(67).apply {
        symbol(R.drawable.jade_lotus, JADE, 44)
        share(label(str(R.string.jade_cost, option.innerPower), 34), start = 15)
        symbol(R.drawable.jade_clock, JADE, 41)
        share(label(str(R.string.jade_elapsed, option.elapsed), 34), start = 15)
        put(label(str(R.string.jade_remaining, innerPower), 33, MUTED), WRAP_CONTENT)
    })
}

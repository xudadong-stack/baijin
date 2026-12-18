package com.baijin.game

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Exploration
import com.baijin.game.core.GameAction
import com.baijin.game.core.QuestStage
import com.baijin.game.core.QuestView
import com.baijin.game.core.SectPromotion
import com.baijin.game.core.StudyOption
import com.baijin.game.core.content.SectStudyTier

/** Selection belongs to this one visit. Rebuild the offer and costs after each saved turn. */
internal class JadeLessons(context: Context, private val session: GameSession, private val publicStudy: Boolean,
                           private val back: () -> Unit, private val open: () -> Boolean) : JadeLayout(context) {
    val view = column()
    var confirmPromotion: ((SectPromotion) -> Unit)? = null
    private var group = 0
    private var selected: String? = null
    private var list: ScrollView? = null
    private var detail: ScrollView? = null
    private data class Entry(val id: String, val name: String, val icon: Int, val lesson: StudyOption? = null,
                             val blocked: Boolean = false, val show: (LinearLayout.() -> Unit)? = null)

    private fun scroll(body: LinearLayout, previous: ScrollView? = null) = ScrollView(context).apply {
        val offset = previous?.scrollY ?: 0
        addView(body, MATCH_PARENT, WRAP_CONTENT)
        if (offset > 0) post { scrollTo(0, offset) }
    }

    private fun exams(exploration: Exploration, locked: Boolean, offer: LinearLayout.(QuestView) -> Unit) = buildList {
        val promote = confirmPromotion
        if (promote != null && !publicStudy) exploration.formalSectTraining?.promotion?.let { promotion ->
            val title = when (promotion.tier) {
                SectStudyTier.CORE -> str(R.string.platinum_promotion_core)
                SectStudyTier.ADVANCED -> str(R.string.platinum_promotion_advanced)
                SectStudyTier.ENTRY -> str(R.string.platinum_apprentice)
            }
            add(Entry("sect_promotion", title, R.drawable.jade_flag, blocked = promotion.requirement != null) {
                val block = promotion.requirement
                if (block != null) put(label(context.requirementText(block), 35, CORAL))
                else put(action(title, !locked, true) {
                    val teacher = exploration.dialogue?.npc?.name.orEmpty()
                    context.jadeConfirm(title, str(R.string.platinum_promotion_confirm, teacher)) {
                        if (open()) promote(promotion)
                    }
                })
            })
        }
        val ids = if (publicStudy) exploration.studyExamQuestIds else listOfNotNull(exploration.formalSectTraining?.nextExamId)
        val exam = ids.firstNotNullOfOrNull { id ->
            exploration.quests.firstOrNull { it.quest.id == id && it.round?.stage != QuestStage.TURNED_IN }
        }
        exploration.innerInstruction?.let { lesson ->
            add(Entry("inner", str(R.string.jade_intro_name), R.drawable.jade_lotus,
                blocked = lesson.requirement != null) { put(instruction(lesson, locked, session)) })
        }
        if (exam != null) add(Entry(exam.quest.id, exam.quest.name, R.drawable.jade_flag,
            blocked = exam.round == null && exam.acceptanceBlock != null) {
            if (exam.round == null && exam.acceptanceBlock is ActionRequirement.MartialLevelRequired) {
                put(label(context.requirementText(checkNotNull(exam.acceptanceBlock)), 35, CORAL).apply {
                    mark(R.drawable.jade_lock, 37, CORAL)
                }, top = 10)
                val candidates = if (publicStudy) exploration.publicLessons else exploration.sectLessons.filter { it.sectId != null }
                if (candidates.size > 1) candidates.maxByOrNull { it.level }?.let {
                    put(label(str(R.string.jade_highest, it.name, it.level), 35), top = 20)
                }
            } else offer(exam)
        })
        if (publicStudy) {
            exploration.publicTrial?.takeIf { it.atEnrollment && !it.prepared && !it.completed }?.let { trial ->
                val text = str(R.string.public_trial_enroll)
                add(Entry("enroll", text, R.drawable.jade_scroll, blocked = trial.enrollmentBlock != null) {
                    trial.enrollmentBlock?.let { put(label(context.requirementText(it), 35, CORAL)) }
                    put(action(text, !locked && trial.enrollmentBlock == null, true) {
                        session.play(GameAction.EnrollPublicTrial)
                    }, top = 23)
                })
            }
        } else exploration.sectMoveOptions.forEach { move ->
            val learn = str(R.string.sect_move_learn, move.name)
            val cost = str(R.string.study_book_move_cost, move.potential, move.duration)
            val block = move.requirement
            add(Entry(move.moveId, move.name, R.drawable.jade_book, blocked = block != null) {
                if (block == ActionRequirement.SectMoveAlreadyMastered) {
                    put(label(str(R.string.sect_move_learned, move.name), 37, JADE))
                } else {
                    put(label(cost, 36, GOLD))
                    block?.let { put(label(context.requirementText(it), 35, CORAL), top = 22) }
                    put(action(learn, !locked && block == null, true) {
                        context.jadeConfirm(learn, cost) { if (open()) session.play(GameAction.MasterSectMove(move.moveId)) }
                    }, top = 27)
                }
            })
        }
    }

    fun render(game: SaveSlot.ReadResult.Available, locked: Boolean, notice: String?, backLabel: Int,
               offer: LinearLayout.(QuestView) -> Unit): Boolean {
        val exploration = game.exploration
        val npc = checkNotNull(exploration.dialogue).npc
        val courses = if (publicStudy) exploration.publicLessons else exploration.sectLessons
        val tests = exams(exploration, locked, offer)
        val single = publicStudy && courses.size == 1
        val title = str(if (publicStudy) R.string.study_public else R.string.view_training)
        val practice = game.state.martialTraining.studyProgress
        val formal = exploration.formalSectTraining
        val tier = when (formal?.tier) {
            SectStudyTier.ENTRY -> R.string.jade_entry
            SectStudyTier.ADVANCED -> R.string.jade_advanced
            SectStudyTier.CORE -> R.string.jade_core
            null -> R.string.jade_public
        }
        val entries = courses.map { option ->
            val icon = when (option.artId) {
                "basic_unarmed" -> R.drawable.jade_fist
                "basic_lightness" -> R.drawable.jade_wave
                "basic_parry" -> R.drawable.jade_shield
                "basic_inner" -> R.drawable.jade_lotus
                else -> if (option.sectId == null) R.drawable.jade_book else R.drawable.jade_tai
            }
            Entry(option.artId, option.name, icon, option)
        }
        val tabs = linkedMapOf(
            (if (publicStudy) R.string.jade_lessons else R.string.jade_basic) to entries.filter { it.lesson?.sectId == null },
            R.string.jade_special to entries.filter { it.lesson?.sectId != null },
            (if (confirmPromotion == null) R.string.jade_tests else R.string.platinum_lineage) to tests,
        ).filterValues { it.isNotEmpty() }
        if (group !in tabs) group = tabs.keys.firstOrNull() ?: 0
        val visible = tabs[group].orEmpty()
        val current = visible.firstOrNull { it.id == selected } ?: visible.firstOrNull()
        selected = current?.id
        fun change(tab: Int, id: String?) {
            if (locked || !open() || (group == tab && selected == id)) return
            session.stopStudySeries()
            if (group != tab) list = null
            group = tab
            selected = id
            detail = null
            render(game, false, null, backLabel, offer)
        }
        view.removeAllViews()
        view.border(if (single) R.drawable.jade_sheet else R.drawable.jade_frame)
        view.setPadding(u(if (single) 18 else 42), u(12), u(if (single) 18 else 42), u(39))
        if (single) view.put(sheetTitle(title, R.drawable.jade_book, back))
        else view.put(row().apply {
            share(label(title, 51, GOLD).apply { mark(R.drawable.jade_lotus, 47) }, start = 24)
            put(label(str(R.string.jade_potential, game.state.potential), 34).apply { mark(R.drawable.jade_lotus, 43) }, WRAP_CONTENT)
            put(label(str(R.string.jade_coins, game.state.coins), 34).apply { mark(R.drawable.jade_coin, 42) }, WRAP_CONTENT, start = 54)
            put(closeButton(back), target(126), target(126), start = 29)
        }, height = target(144))
        val left = if (single) servicePortrait(exploration) else column().apply {
            if (tabs.size > 1) put(row().apply {
                for (tab in tabs.keys) share(column().apply {
                    val active = tab == group
                    put(label(str(tab), 35, if (active) GOLD else MUTED, Gravity.CENTER).apply {
                        minimumHeight = target(113)
                        isSelected = active
                        interactive(!locked) { if (!active) change(tab, null) }
                    })
                    rule(if (active) GOLD else MUTED)
                })
            })
            val items = column().apply {
                for (item in visible) {
                    val icon = if (item.blocked) R.drawable.jade_lock else item.icon
                    val level = item.lesson?.let { str(R.string.jade_level, it.level) }.orEmpty()
                    entry(item == current, icon(icon, if (item == current) GOLD else MUTED), item.name, level) {
                        change(group, item.id)
                    }
                }
            }
            list = put(scroll(items, list), height = 0, weight = 1f)
            put(row().apply {
                share(label(str(backLabel), 33, MUTED, Gravity.CENTER).apply {
                    centerMark(R.drawable.jade_back, 36, MUTED)
                    minimumHeight = target(114)
                    interactive(onClick = back)
                })
                if (visible.size > 4 && group != R.string.jade_tests) {
                    put(label(str(R.string.jade_art_count, visible.size), 32, MUTED), WRAP_CONTENT, start = 15)
                }
            })
        }
        val lesson = current?.lesson
        val info = column().apply {
            if (current == null) return@apply
            if (single) {
                put(row(90).apply {
                    put(label(current.name, 49), WRAP_CONTENT)
                    put(stamp(str(if (session.runningStudy == null) R.string.jade_public else R.string.jade_studying)),
                        WRAP_CONTENT, start = 18)
                    share(label(str(R.string.jade_level, checkNotNull(lesson).level), 38, GOLD, Gravity.END))
                })
            } else {
                put(banner(npc.name, str(tier), R.drawable.jade_mountains, npc.id, artWidth = 370) {
                    put(row().apply {
                        put(label(formal?.sect?.name ?: str(R.string.jade_public_basic), 35, MUTED), WRAP_CONTENT)
                        lesson?.let { share(label(str(R.string.jade_limit, it.levelLimit), 35, GOLD), start = 36) }
                    })
                    put(row(103).apply {
                        put(label(current.name, if (current.name.length > 6) 44 else 54, GOLD).apply {
                            maxWidth = u(if (lesson == null) 480 else 346)
                        }, WRAP_CONTENT)
                        lesson?.let { put(label(str(R.string.jade_level, it.level), 38, JADE), WRAP_CONTENT, start = 30) }
                    })
                })
                rule(GOLD)
            }
            if (lesson != null) {
                put(studyPreview(lesson, practice[lesson.artId] ?: 0, session))
                if (single && session.runningStudy == null) for (test in tests) {
                    rule(top = 10)
                    put(label(test.name, 34, MUTED), top = 12)
                    test.show?.invoke(this)
                }
            } else {
                sectionTitle(str(R.string.jade_conditions))
                current.show?.invoke(this)
            }
        }
        val right = column().apply {
            setPadding(0, u(8), u(25), 0)
            detail = put(scroll(info, detail), height = 0, weight = 1f)
            if (notice != null) put(label(notice, 32, JADE), top = 6)
            if (lesson != null) put(studyActions(lesson, locked, session) { open() && selected == lesson.artId }, top = 9)
            else if (courses.isNotEmpty()) put(action(str(R.string.jade_back_lessons), !locked) {
                change(tabs.keys.first(), null)
            }, top = 12)
        }
        view.put(row().apply {
            put(left, 0, MATCH_PARENT, .335f)
            put(icon(R.drawable.jade_divider), u(24), MATCH_PARENT, start = 14)
            put(right, 0, MATCH_PARENT, .665f, start = 43)
        }, height = 0, weight = 1f)
        return single
    }
}

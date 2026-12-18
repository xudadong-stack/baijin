package com.baijin.game.core

import java.math.BigInteger

/** Exact fraction of the current level, shared by all study methods. */
data class PlatinumStudyProgress(val numerator: Long = 0, val denominator: Long = 1) {
    init {
        require(denominator > 0 && numerator in 0 until denominator)
    }

    fun pointsAt(requiredPoints: Int): Int {
        require(requiredPoints > 0)
        return (numerator.toBigInteger() * requiredPoints.toBigInteger() / denominator.toBigInteger()).intValueExact()
    }

    internal fun add(points: Int, requiredPoints: Int): PlatinumStudyProgress? {
        require(points >= 0 && requiredPoints > 0)
        if (points == 0) return this
        val denominator = denominator.toBigInteger()
        val requirement = requiredPoints.toBigInteger()
        val total = numerator.toBigInteger() * requirement + points.toBigInteger() * denominator
        val wholeLevel = denominator * requirement
        if (total >= wholeLevel) return null
        val divisor: BigInteger = total.gcd(wholeLevel)
        return PlatinumStudyProgress((total / divisor).longValueExact(), (wholeLevel / divisor).longValueExact())
    }
}

object PlatinumStudyRules {
    const val SKILL_CAPACITY = 20
    const val MAX_LEVEL = 300
    const val ROUND_TIME = 4

    enum class Registration {
        EXISTING, TEMPORARY, FULL;

        fun discardOnExit(level: Int): Boolean = this == TEMPORARY && level == 0
    }

    enum class Stop {
        TEACHING_LIMIT, EXPERIENCE, POTENTIAL, TUITION,
        NOT_ENABLED, MAXIMUM_LEVEL, WOUND, EQUIPMENT, MISSING_BASIC, BASIC_LEVEL, INNER_POWER_CAPACITY,
    }

    enum class PracticeSlot { UNARMED, WEAPON, LIGHTNESS }

    data class PracticeArt(
        val id: String,
        val slot: PracticeSlot,
        val basicArtId: String,
        val weaponClass: PlatinumWeaponClass? = null,
    ) {
        init {
            require((slot == PracticeSlot.WEAPON) == (weaponClass != null))
        }
    }

    data class Course(val limit: Int, val studyAtLimit: Boolean, val literacy: Boolean = false) {
        init {
            require(limit in 0..MAX_LEVEL)
        }
    }

    data class StudyState(val level: Int, val progress: PlatinumStudyProgress = PlatinumStudyProgress()) {
        init {
            require(level >= 0)
        }
    }

    data class Round(
        val study: StudyState,
        val pointsEarned: Int = 0,
        val potentialSpent: Int = 0,
        val coinsSpent: Int = 0,
        val time: Int = 0,
        val upgraded: Boolean = false,
        val stop: Stop? = null,
    )

    fun registration(
        levels: Map<String, Int>,
        artId: String,
        progressOnlySkillIds: Set<String> = emptySet(),
    ): Registration = when {
        artId in levels || artId in progressOnlySkillIds -> Registration.EXISTING
        (levels.keys + progressOnlySkillIds).size >= SKILL_CAPACITY -> Registration.FULL
        else -> Registration.TEMPORARY
    }

    fun requiredExperience(level: Int): Int {
        require(level in 0..MAX_LEVEL)
        return level * level * level / 10
    }

    fun requiredPoints(level: Int): Int {
        require(level in 0..MAX_LEVEL)
        return (level + 1) * (level + 1)
    }

    fun literacyTuition(level: Int): Int {
        require(level >= 0)
        return when (level) {
            in 0..19 -> 5
            in 20..29 -> 10
            in 30..59 -> 50
            in 60..79 -> 150
            in 80..99 -> 300
            in 100..119 -> 500
            else -> 1_000
        }
    }

    fun study(
        course: Course,
        current: StudyState,
        experience: Int,
        potential: Int,
        coins: Int,
        comprehension: Int,
        luck: Int,
        draw: (exclusiveUpperBound: Int) -> Int,
    ): Round {
        val level = current.level
        if (level >= MAX_LEVEL || level > course.limit || (level == course.limit && !course.studyAtLimit)) {
            return Round(current, stop = Stop.TEACHING_LIMIT)
        }
        if (experience < requiredExperience(level)) return Round(current, stop = Stop.EXPERIENCE)
        if (potential < 1) return Round(current, stop = Stop.POTENTIAL)
        val tuition = if (course.literacy) literacyTuition(level) else 0
        if (coins < tuition) return Round(current, potentialSpent = 1, stop = Stop.TUITION)

        require(comprehension >= 0 && luck >= 0)
        val comprehensionDraw = checkedDraw(comprehension, draw)
        val luckDraw = checkedDraw(luck / 5, draw)
        val gained = ((comprehension / 2L + comprehensionDraw) / 2L + luckDraw).toInt()
        return advance(current, gained).copy(potentialSpent = 1, coinsSpent = tuition)
    }

    /** Pass only special arts and the three corresponding enable positions from content. */
    fun practiceCandidates(
        enabled: Map<PracticeSlot, String>,
        specialArts: Map<String, PracticeArt>,
        levels: Map<String, Int>,
    ): List<PracticeArt> = PracticeSlot.entries.mapNotNull { slot ->
        specialArts[enabled[slot]]?.takeIf { it.slot == slot && (levels[it.id] ?: 0) > 0 }
    }

    fun practice(
        artId: String,
        candidates: List<PracticeArt>,
        levels: Map<String, Int>,
        progress: PlatinumStudyProgress,
        weaponClass: PlatinumWeaponClass?,
        effectiveMaxHealth: Int,
        maxHealth: Int,
        experience: Int,
        maxInnerPower: Int,
    ): Round {
        val current = StudyState(levels[artId] ?: 0, progress)
        val art = candidates.firstOrNull { it.id == artId }
        if (art == null || current.level == 0) return Round(current, stop = Stop.NOT_ENABLED)
        if (current.level >= MAX_LEVEL) return Round(current, stop = Stop.MAXIMUM_LEVEL)
        if (effectiveMaxHealth < maxHealth) return Round(current, stop = Stop.WOUND)
        if (art.slot != PracticeSlot.LIGHTNESS && art.weaponClass != weaponClass) {
            return Round(current, stop = Stop.EQUIPMENT)
        }

        val basic = levels[art.basicArtId] ?: 0
        if (basic <= 0) return Round(current, stop = Stop.MISSING_BASIC)
        if (basic < current.level) return Round(current, stop = Stop.BASIC_LEVEL)
        if (experience < requiredExperience(current.level)) return Round(current, stop = Stop.EXPERIENCE)
        if (maxInnerPower < 10L * (current.level + basic / 2L)) {
            return Round(current, stop = Stop.INNER_POWER_CAPACITY)
        }
        return advance(current, basic / 5 + 1)
    }

    fun practiceTarget(basicLevel: Int): Int {
        require(basicLevel >= 0)
        return basicLevel.coerceAtMost(MAX_LEVEL - 1) + 1
    }

    private fun checkedDraw(bound: Int, draw: (Int) -> Int): Int {
        if (bound == 0) return 0
        return draw(bound).also { require(it in 0 until bound) }
    }

    private fun advance(current: StudyState, points: Int): Round {
        val progress = current.progress.add(points, requiredPoints(current.level))
        return if (progress == null) {
            Round(StudyState(current.level + 1), points, time = ROUND_TIME, upgraded = true)
        } else {
            Round(current.copy(progress = progress), points, time = ROUND_TIME)
        }
    }
}

enum class PlatinumWeaponClass { SPEAR, SABER, CLUB, AXE, FORK, HAMMER, SWORD, STAFF, THROWING, WHIP }

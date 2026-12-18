package com.baijin.game.core

import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.GameContent
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import kotlinx.serialization.Serializable

@Serializable
data class InnerCultivationState(
    val instructed: Boolean = false,
    val numerator: String = "0",
    val denominator: String = "1",
    val sunflowerRitualCompleted: Boolean = false,
)

data class InnerInstructionView(val npcId: String, val requirement: ActionRequirement?)

data class MeditationView(
    val duration: Int,
    val recovery: Int,
    val progress: String,
    val gain: String,
    val newCapacity: Int,
    val limit: Int,
    val canCultivate: Boolean,
    val limitReached: Boolean,
    val requirement: ActionRequirement?,
)

data class InnerHealingView(
    val innerPowerCost: Int,
    val duration: Int,
    val repair: Int,
    val effectiveMaxHealthBefore: Int,
    val requirement: ActionRequirement?,
)

internal class InnerCultivation(private val content: GameContent, private val growth: PermanentGrowth) {
    private val study = content.study
    private val arts = content.martialArts.associateBy { it.id }
    private val instructor = content.openingTraining?.staff?.questId?.let { id ->
        content.quests.firstOrNull { it.id == id }?.giverNpcId
    }

    fun platinumRound(state: GameState): MeditationRules.Round? {
        val definition = study?.takeIf { it.platinum != null } ?: return null
        val training = state.martialTraining
        val character = state.character
        val time = content.time
        val currentAge = time.unitsPerYear?.let { AgeRules(it).ageAt(state.playedMillis / 1000) } ?: 14L
        return MeditationRules.meditate(MeditationRules.Input(
            currentInnerPower = character.innerPower,
            maxInnerPower = character.maxInnerPower,
            innateConstitution = growth.view(state).innate.constitution,
            age = currentAge.coerceAtMost(60).toInt(),
            experience = state.experience,
            basicInnerLevel = training.levelOf(definition.basicInnerArtId).takeIf {
                training.hasStudyRecord(definition.basicInnerArtId)
            },
            enabledSpecialInnerLevel = training.appliedInnerArtId
                ?.takeIf { arts[it]?.combatSlot == CombatArtSlot.INNER }?.let(training::levelOf),
        ))
    }

    fun validState(state: GameState): Boolean {
        val saved = state.cultivation
        val progress = saved.progress() ?: return false
        if (study == null) return saved == InnerCultivationState()
        if (content.contentVersion == 6) return true // Old fractional cultivation is historical in v6.
        val basics = basics(state)
        return (!saved.instructed || basics >= FIRST_LESSON_LEVEL) &&
            (progress == Fraction.ZERO || qualified(state) && progress <= Fraction.of(limit(state, basics)))
    }

    fun instruction(state: GameState, npcId: String?): InnerInstructionView? {
        val definition = study ?: return null
        if (definition.platinum != null) return null
        val training = state.martialTraining
        val formalInstructor = training.formalMembership?.let { membership ->
            definition.sects.firstOrNull { it.id == membership.sectId }?.instructorNpcId
        }
        val source = formalInstructor ?: when (training.sectId) {
            SELF_FOUNDED_SECT -> return null
            null -> definition.basicTeacher.npcId
            else -> instructor
        } ?: return null
        if (npcId != source) return null
        val block = when {
            state.cultivation.instructed -> ActionRequirement.CultivationAlreadyInstructed
            basics(state) < FIRST_LESSON_LEVEL -> ActionRequirement.MartialLevelRequired(
                arts.getValue(definition.basicInnerArtId).name, FIRST_LESSON_LEVEL,
            )
            else -> null
        }
        return InnerInstructionView(source, block)
    }

    fun instruct(state: GameState, nearbyNpc: String?, npcId: String, changed: (GameState) -> ActionResult): ActionResult {
        val view = instruction(state, nearbyNpc)?.takeIf { it.npcId == npcId }
            ?: return ActionResult.Blocked(ActionRequirement.QuestLocation)
        view.requirement?.let { return ActionResult.Blocked(it) }
        return changed(state.copy(cultivation = state.cultivation.copy(instructed = true)))
    }

    fun plan(state: GameState): MeditationPlan? {
        if (study == null) return null
        val time = content.time
        val duration = time.meditationDuration
        val character = state.character
        val basics = basics(state)
        val constitution = growth.value(state, Attribute.CONSTITUTION)
        val special = appliedInnerLevel(state)
        val budget = 20 + 2 * constitution + basics / 5 + special / 5
        val limit = limit(state, basics)
        val progress = checkNotNull(state.cultivation.progress())
        val cap = Fraction.of(limit)
        val canCultivate = qualified(state) && character.effectiveMaxHealth == character.maxHealth
        val requirement = when {
            state.gameTime > Long.MAX_VALUE - duration -> ActionRequirement.TimeLimitReached
            !state.hasSupplies -> ActionRequirement.StudyNeedsSupplies
            else -> null
        }

        val available = if (requirement == null) budget else 0
        val recovery = minOf(character.maxInnerPower - character.innerPower, available)
        val remaining = available - recovery
        val gain = if (canCultivate && progress < cap && remaining > 0) {
            val wholeSession = 1 + constitution / 10 + basics / 50 + special / 50
            val doctrine = state.martialTraining.levelOf(RED_LOTUS_DOCTRINE)
            val earned = Fraction.of(wholeSession * (1000L + doctrine) * remaining, 1000L * budget)
            minOf(earned, cap - progress)
        } else Fraction.ZERO
        val next = progress + gain
        val nextState = state.cultivation.copy(numerator = next.numerator.toString(), denominator = next.denominator.toString())
        val newCapacity = next.whole() - progress.whole()
        val view = MeditationView(duration, recovery, progress.label(), gain.label(), newCapacity, limit,
            canCultivate, qualified(state) && progress >= cap, requirement)
        return MeditationPlan(view, nextState)
    }

    fun healingView(state: GameState): InnerHealingView {
        val character = state.character
        val missing = character.maxHealth - character.effectiveMaxHealth
        val special = appliedInnerLevel(state)
        val effective = basics(state) / 2 + special
        val minimumHealth = character.maxHealth / 3
        val requirement = when {
            character.health == 0 -> ActionRequirement.InnerHealingUnavailable
            missing == 0 -> ActionRequirement.NoWound
            character.effectiveMaxHealth < minimumHealth ->
                ActionRequirement.InnerHealingSevereWound(character.effectiveMaxHealth, minimumHealth)
            special == 0 -> ActionRequirement.InnerHealingArtRequired
            effective < HEALING_MINIMUM_LEVEL -> ActionRequirement.InnerHealingLevelRequired(effective, HEALING_MINIMUM_LEVEL)
            character.maxInnerPower < HEALING_MINIMUM_CAPACITY ->
                ActionRequirement.InnerHealingCapacityRequired(character.maxInnerPower, HEALING_MINIMUM_CAPACITY)
            character.innerPower < HEALING_MINIMUM_INNER ->
                ActionRequirement.InnerHealingPowerRequired(character.innerPower, HEALING_MINIMUM_INNER)
            state.gameTime > Long.MAX_VALUE - HEALING_DURATION -> ActionRequirement.TimeLimitReached
            else -> null
        }
        return InnerHealingView(HEALING_COST, HEALING_DURATION, minOf(missing, 10 + effective / 5),
            character.effectiveMaxHealth, requirement)
    }

    fun healWounds(state: GameState, changed: (GameState, Int) -> ActionResult): ActionResult {
        val view = healingView(state)
        view.requirement?.let { return ActionResult.Blocked(it) }
        val character = state.character
        return changed(state.copy(character = character.copy(
            innerPower = character.innerPower - view.innerPowerCost,
            effectiveMaxHealth = character.effectiveMaxHealth + view.repair,
        )), view.duration)
    }

    private fun basics(state: GameState) = study?.let { state.martialTraining.levelOf(it.basicInnerArtId) } ?: 0

    private fun appliedInnerLevel(state: GameState): Int =
        state.martialTraining.appliedInnerArtId?.takeIf { arts[it]?.combatSlot == CombatArtSlot.INNER }
            ?.let(state.martialTraining::levelOf) ?: 0

    private fun qualified(state: GameState): Boolean =
        basics(state) >= FIRST_LESSON_LEVEL && (state.cultivation.instructed || state.martialTraining.sectId == SELF_FOUNDED_SECT)

    private fun limit(state: GameState, basics: Int): Int {
        val highest = state.martialTraining.levels.entries.filter { arts[it.key]?.combatSlot == CombatArtSlot.INNER }
            .maxOfOrNull { it.value } ?: 0
        return growth.value(state, Attribute.CONSTITUTION) * (basics + highest) / 10
    }

    internal data class MeditationPlan(val view: MeditationView, val settled: InnerCultivationState)

    private fun InnerCultivationState.progress(): Fraction? {
        val n = numerator.toBigIntegerOrNull() ?: return null
        val d = denominator.toBigIntegerOrNull() ?: return null
        if (n.signum() < 0 || d.signum() <= 0 || n.gcd(d) != BigInteger.ONE) return null
        return Fraction(n, d)
    }

    private data class Fraction(val numerator: BigInteger, val denominator: BigInteger) : Comparable<Fraction> {
        override fun compareTo(other: Fraction) = (numerator * other.denominator).compareTo(other.numerator * denominator)

        operator fun plus(other: Fraction): Fraction =
            reduced(numerator * other.denominator + other.numerator * denominator, denominator * other.denominator)

        operator fun minus(other: Fraction): Fraction =
            reduced(numerator * other.denominator - other.numerator * denominator, denominator * other.denominator)

        fun whole(): Int = numerator.divide(denominator).toInt()

        fun label(): String = BigDecimal(numerator).divide(BigDecimal(denominator), 6, RoundingMode.DOWN)
            .stripTrailingZeros().toPlainString()

        companion object {
            val ZERO = of(0)
            fun of(value: Int) = of(value.toLong(), 1)
            fun of(numerator: Long, denominator: Long) = reduced(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator))

            private fun reduced(numerator: BigInteger, denominator: BigInteger): Fraction {
                val divisor = numerator.gcd(denominator)
                return Fraction(numerator / divisor, denominator / divisor)
            }
        }
    }

    private companion object {
        const val FIRST_LESSON_LEVEL = 30
        const val HEALING_DURATION = 4
        const val HEALING_COST = 50
        const val HEALING_MINIMUM_LEVEL = 45
        const val HEALING_MINIMUM_CAPACITY = 150
        const val HEALING_MINIMUM_INNER = 100
        const val SELF_FOUNDED_SECT = "xiaoyao"
        const val RED_LOTUS_DOCTRINE = "red_lotus_doctrine"
    }
}

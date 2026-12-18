package com.baijin.game.core

import com.baijin.game.core.content.GameContent

data class PermanentAttributes(val innate: Attributes, val current: Attributes)

internal class PermanentGrowth(content: GameContent) {
    private val platinum = content.contentVersion == 6
    private val trainingArts = mapOf(
        Attribute.STRENGTH to content.openingTraining?.basicUnarmedArtId,
        Attribute.AGILITY to content.basicLightnessArtId,
        Attribute.INSIGHT to content.study?.literacyArtId,
        Attribute.CONSTITUTION to content.study?.basicInnerArtId,
    )

    fun view(state: GameState): PermanentAttributes {
        val attributes = state.character.attributes
        val innate = Attributes(
            formalAttribute(attributes, Attribute.STRENGTH), formalAttribute(attributes, Attribute.AGILITY),
            formalAttribute(attributes, Attribute.INSIGHT), formalAttribute(attributes, Attribute.CONSTITUTION),
        )
        val current = Attribute.entries.fold(innate) { values, attribute ->
            values.withValue(attribute, innate[attribute] + bonus(state, attribute, innate[attribute]))
        }
        return PermanentAttributes(innate, current)
    }

    fun value(state: GameState, attribute: Attribute): Int {
        val innate = formalAttribute(state.character.attributes, attribute)
        return innate + bonus(state, attribute, innate)
    }

    fun constitutionBonus(state: GameState): Int =
        bonus(state, Attribute.CONSTITUTION, formalAttribute(state.character.attributes, Attribute.CONSTITUTION))

    private fun bonus(state: GameState, attribute: Attribute, innate: Int): Int {
        val level = trainingArts[attribute]?.let(state.martialTraining::levelOf)?.coerceIn(0, 300) ?: 0
        if (platinum && attribute == Attribute.INSIGHT) return level / 10
        return innate * level / 300
    }
}

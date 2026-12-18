package com.baijin.game.core

import kotlin.random.Random

internal data class NpcConversation(
    val state: GameState,
    val text: String,
    val exchange: ExchangeView? = null,
)

/** Each handler returns null only when the next branch should run. */
internal fun resolveNpcConversation(
    state: GameState,
    seed: Long,
    issuer: () -> NpcConversation?,
    visit: () -> NpcConversation?,
    personalTopics: List<String>,
    commonTopics: List<String>,
    offerExchange: () -> ExchangeView?,
): NpcConversation {
    issuer()?.let { return it }
    visit()?.let { return it }

    val random = Random(seed)
    val text = personalTopics.randomOrNull(random)
        ?: return NpcConversation(state, commonTopics.random(random))
    return NpcConversation(state, text, offerExchange())
}

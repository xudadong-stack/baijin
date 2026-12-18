package com.baijin.game.core.content

import kotlinx.serialization.Serializable

@Serializable
data class RestitutionDefinition(val npcId: String, val cost: ItemAmount)

@Serializable
data class HerbDisputeDefinition(
    val physicianId: String,
    val carrierId: String,
    val constableId: String,
    val encounterId: String,
    val reward: QuestReward,
)

@Serializable
data class SealTrialDefinition(val hostNpcId: String, val sealLocationId: String, val trials: List<SealTrialEntry>)

@Serializable
data class SealTrialEntry(
    val tokenKey: String,
    val clueLocationId: String,
    val encounterId: String,
    val name: String,
    val minimumTokens: Int = 0,
)

@Serializable
data class PublicTrialDefinition(
    val enrollmentNpcId: String,
    val basicArtId: String,
    val minimumLevel: Int,
    val encounterId: String,
)

@Serializable
data class FinaleDefinition(
    val gateExitId: String,
    val choiceLocationId: String,
    val arenaLocationId: String,
    val encounterId: String,
)

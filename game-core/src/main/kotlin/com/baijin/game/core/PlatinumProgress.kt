package com.baijin.game.core

import kotlinx.serialization.Serializable

/** Active rules for the NC2000 interactions. Version 5 histories are retained separately. */
@Serializable
data class PlatinumProgress(
    val morality: Int = 128,
    val commissions: PlatinumCommissionState = PlatinumCommissionState(),
    val fishing: PlatinumFishingState = PlatinumFishingState(),
    val housework: PlatinumHouseworkState = PlatinumHouseworkState(),
    val pursuit: PlatinumPursuitRound? = null,
    val kills: PlatinumKillCounts = PlatinumKillCounts(),
    val studyProgress: Map<String, SavedPlatinumStudyProgress> = emptyMap(),
    val langhuan: LanghuanVisit? = null,
    val removed: Set<String> = emptySet(),
    val legacyTraining: MartialTrainingState? = null,
    val lastResult: String? = null,
)

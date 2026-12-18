package com.baijin.game.core.content

import kotlinx.serialization.Serializable

@Serializable
data class StudyDefinition(
    val literacyArtId: String,
    val basicInnerArtId: String,
    val basicTeacher: StudyTeacher,
    val literacyTeacher: StudyTeacher,
    val books: List<StudyBook> = emptyList(),
)

@Serializable
data class StudyTeacher(
    val npcId: String,
    val artIds: List<String>,
    val lessonLimit: Int = 100,
    val examQuestIds: List<String> = emptyList(),
)

@Serializable
data class StudyBook(
    val itemId: String,
    val locationId: String,
    val neededEquipmentId: String? = null,
    val literacyLevel: Int,
    val artIds: List<String>,
    val lessonLimit: Int,
    val move: StudyBookMove? = null,
    val independentArts: Set<String> = emptySet(),
)

@Serializable
data class StudyBookMove(val moveId: String, val potential: Int)

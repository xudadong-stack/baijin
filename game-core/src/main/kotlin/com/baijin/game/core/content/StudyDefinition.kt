package com.baijin.game.core.content

import com.baijin.game.core.Gender
import com.baijin.game.core.Attribute
import kotlinx.serialization.Serializable

@Serializable
data class StudyDefinition(
    val literacyArtId: String,
    val basicInnerArtId: String,
    val basicTeacher: StudyTeacher,
    val literacyTeacher: StudyTeacher,
    val books: List<StudyBook> = emptyList(),
    val sects: List<SectStudyDefinition> = emptyList(),
    val platinum: PlatinumStudyDefinition? = null,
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

@Serializable
enum class SectStudyTier(val lessonLimit: Int) { ENTRY(100), ADVANCED(200), CORE(300) }

@Serializable
data class SectStudyDefinition(
    override val id: String,
    override val name: String,
    val instructorNpcId: String,
    val courses: List<SectStudyCourse>,
    val examQuestIds: List<String> = emptyList(),
    val requiredGender: Gender? = null,
) : ContentEntry

@Serializable
data class SectStudyCourse(
    val artId: String,
    val earliestTier: SectStudyTier = SectStudyTier.ENTRY,
    val initialRequirements: Map<String, Int> = emptyMap(),
    val initialInsight: Int = 0,
    val initialAttributes: Map<Attribute, Int> = emptyMap(),
)

@Serializable
data class PlatinumStudyDefinition(
    val basicArtIds: List<String>,
    val instructors: List<PlatinumSectInstructor>,
    val originalBooks: List<PlatinumStudyBook>,
    val sunflowerShelf: SunflowerShelf,
    val langhuanArts: List<String>,
    val supportingArtIds: Map<String, String> = emptyMap(),
)

@Serializable
data class PlatinumSectInstructor(
    val npcId: String,
    val sectId: String,
    val artIds: List<String>,
    val literacy: Int? = null,
    val firstTier: SectStudyTier = SectStudyTier.ENTRY,
    val lastTier: SectStudyTier = SectStudyTier.CORE,
    val confirmsTiers: Set<SectStudyTier> = emptySet(),
)

@Serializable
data class PlatinumStudyBook(val itemId: String, val courses: Map<String, Int>)

@Serializable
data class SunflowerShelf(val locationId: String, val itemId: String, val glassesId: String)

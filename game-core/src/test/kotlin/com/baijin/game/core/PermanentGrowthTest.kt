package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Test

class PermanentGrowthTest {
    private val sample = loadBundledSample()
    private val content = sample.copy(time = sample.time.copy(healthRecoveryInterval = 100, innerPowerRecoveryInterval = 100))
    private val engine = GameEngine(content) { 44 }
    private val player = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state

    @Test
    fun learningPastTheConstitutionThresholdAddsEmptyCapacityAndSurvivesRestore() {
        val study = checkNotNull(content.study)
        val rootArt = study.basicInnerArtId
        val teacher = content.npcs.single { it.id == study.basicTeacher.npcId }
        val location = content.locations.single { it.id == teacher.locationId }
        val before = player.copy(
            position = WorldPosition(location.sceneId, location.tile), potential = 100, experience = 5000,
            character = player.character.copy(health = 25, effectiveMaxHealth = player.character.maxHealth - 7, innerPower = 75),
            martialTraining = MartialTrainingState(levels = mapOf(rootArt to 14), studiedArts = setOf(rootArt),
                studyProgress = mapOf(rootArt to 5300)),
        )
        val action = GameAction.StudyArt(rootArt, StudyMethod.LESSON)
        val learned = engine.dispatch(before, action) as ActionResult.Changed
        assertEquals(21, learned.exploration.permanentAttributes?.current?.constitution)
        assertEquals(15, learned.state.martialTraining.levelOf(rootArt))
        assertEquals(1, learned.state.constitutionGrowthCredit)
        val expected = before.character.copy(maxHealth = before.character.maxHealth + 5,
            effectiveMaxHealth = before.character.effectiveMaxHealth + 5, maxInnerPower = before.character.maxInnerPower + 5)
        assertEquals(expected, learned.state.character)
        assertEquals(4L, learned.state.gameTime)
        val current = engine.restoreSavedGame(learned.state) as ActionResult.Display
        assertEquals(learned.state, current.state)
        val older = engine.restoreSavedGame(before.copy(martialTraining = learned.state.martialTraining)) as ActionResult.Display
        assertEquals(expected, older.state.character)
        val olderReloaded = engine.restoreSavedGame(older.state) as ActionResult.Display
        assertEquals(older.state, olderReloaded.state)
    }

    @Test
    fun eachAttributeUsesItsOwnLearnedSkillAndItsInnateCap() {
        val growth = PermanentGrowth(content)
        val study = checkNotNull(content.study)
        val levels = mapOf(checkNotNull(content.openingTraining).basicUnarmedArtId to 100,
            checkNotNull(content.basicLightnessArtId) to 200, study.literacyArtId to 300, study.basicInnerArtId to 300)
        val state = player.copy(character = player.character.copy(attributes = Attributes(10, 20, 30, 20)),
            martialTraining = MartialTrainingState(levels = levels))
        val view = growth.view(state)
        assertEquals(Attributes(10, 20, 30, 20), view.innate)
        assertEquals(Attributes(13, 33, 60, 40), view.current)
    }
}

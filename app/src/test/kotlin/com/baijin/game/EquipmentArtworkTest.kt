package com.baijin.game

import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.Gender
import com.baijin.game.core.PlatinumContent
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EquipmentArtworkTest {
    @Test fun everyEquipmentItemHasAnIndependentIconAndWearableArt() {
        val base = (ContentLoader.load(resource("content/sample.json").decodeToString()) as ContentLoadResult.Loaded).content
        val equipment = (base.items + PlatinumContent.create(base).items)
            .associateBy { it.id }.values.filter { it.equipment != null }

        val iconHashes = mutableSetOf<List<Byte>>()
        val heldHashes = mutableSetOf<List<Byte>>()
        val poseHashes = mutableSetOf<List<Byte>>()
        val seatedHashes = mutableSetOf<List<Byte>>()
        for (item in equipment) {
            val slot = checkNotNull(item.equipment).slot
            assertTrue(item.id, iconHashes.add(hash(EquipmentArtwork.iconPath(item.id))))
            if (slot == EquipmentSlot.WEAPON || item.id == "fishing_rod") {
                assertTrue(item.id, heldHashes.add(hash(EquipmentArtwork.heldPath(item.id))))
            } else {
                for (gender in Gender.entries) {
                    assertTrue("${item.id} $gender", poseHashes.add(hash(EquipmentArtwork.posePath(item.id, gender))))
                    if (slot == EquipmentSlot.FEET) {
                        assertTrue("${item.id} $gender", seatedHashes.add(hash(EquipmentArtwork.seatedPath(item.id, gender))))
                    }
                }
            }
        }
        assertEquals(equipment.size, iconHashes.size)
    }

    private fun hash(path: String): List<Byte> {
        val bytes = resource(path)
        assertTrue("Invalid WebP: $path", bytes.size > 20 && bytes.copyOfRange(8, 12).decodeToString() == "WEBP")
        return MessageDigest.getInstance("SHA-256").digest(bytes).toList()
    }

    private fun resource(path: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/$path")) { "Missing equipment art: $path" }.use { it.readBytes() }
}

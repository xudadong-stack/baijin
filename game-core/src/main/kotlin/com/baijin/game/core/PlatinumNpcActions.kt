package com.baijin.game.core

import com.baijin.game.core.content.FormalDefenseLevels
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal fun LoadedPlatinumNpc.platinumAttackLines() = PlatinumNpcActions.lines(
    attackArtNumber, attackArtLevel, weapon?.originalNumber, attributes.damage,
)

internal fun PlatinumPursuitProfile.platinumAttackLines(): List<String> {
    // The target always carries its sect's weapon. Its application slots are already decoded.
    val art = applications[1]
    return PlatinumNpcActions.lines(art, skills.getValue(art), weaponNumber, stats.damage and 0xff)
}

/** NC2000 kf_addr_tbl order. Basic and footwork rows have no combat modifiers. */
@Serializable
internal data class PlatinumNpcAction(
    val level: Int,
    val damageType: Int?,
    val ap: Int,
    val dp: Int,
    val pp: Int,
    val damage: Int,
    val force: Int,
    val text: String,
) {
    fun defense(levels: FormalDefenseLevels) = FormalDefenseLevels(
        (levels.effectiveLightness + dp).coerceAtLeast(0),
        (levels.effectiveParry + pp).coerceAtLeast(0),
    )
}

internal data class PlatinumNpcStrike(
    val id: String,
    val action: PlatinumNpcAction,
    val text: String,
    val extraPower: Long,
)

internal object PlatinumNpcActions {
    private const val PREFIX = "nc2000_"
    private val limbs = listOf(
        "头部", "颈部", "胸口", "后心", "左肩", "右肩", "左臂", "右臂",
        "左手", "右手", "腰间", "小腹", "左腿", "右腿", "左脚", "右脚",
    )
    private val tables: Map<Int, List<PlatinumNpcAction>> by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/content/platinum-npc-actions.json"))
        stream.bufferedReader(Charsets.UTF_8).use { Json.decodeFromString(it.readText()) }
    }
    private fun id(art: Int, index: Int) = "${PREFIX}${art}_${index + 1}"
    private val byId by lazy {
        buildMap {
            tables.forEach { (art, rows) -> rows.forEachIndexed { index, row -> put(id(art, index), row) } }
        }
    }

    // New bouts keep eligible action keys and their equipment context in the existing line list.
    // Older bouts retain plain prose, use the original rotation, and consume no extra random draws.
    fun lines(art: Int, level: Int, weapon: Int?, damage: Int): List<String> {
        // string.s new_random stops at the first unmet threshold, even the 95,90 pair in 雪山剑法.
        val rows = tables.getValue(art).takeWhile { it.level <= level }
        check(rows.isNotEmpty())
        return rows.indices.map { "${id(art, it)}:${weapon ?: 0}:$damage" }
    }

    fun byMoveId(id: String?): PlatinumNpcAction? =
        if (id != null && id.startsWith(PREFIX)) byId[id] else null

    fun draw(attacker: SparringFighter, name: String, draw: (IntRange) -> Int): PlatinumNpcStrike? {
        val lines = attacker.attackLines
        if (attacker.platinumAttackLevel == null || lines.firstOrNull()?.startsWith(PREFIX) != true) return null
        val limb = limbs[draw(limbs.indices)]
        val (id, weapon, damage) = lines[draw(lines.indices)].split(':')
        val action = byId.getValue(id)
        val weaponName = PlatinumGoods.byOriginalNumber(weapon.toInt())?.name.orEmpty()
        // 079 equips 鹤翔身法 in the fist slot. Its six dodge lines name the practitioner with $n.
        val footwork = action.damageType == null
        val text = action.text.replace("\$N", if (footwork) "你" else name)
            .replace("\$n", if (footwork) name else "你")
            .replace("\$w", weaponName)
            .replace("\$1", limb).replace("\$l", limb).replace(',', '，')
        val extraPower = damage.toLong() * action.damage / 100 + attacker.strength.toLong() * action.force / 100
        return PlatinumNpcStrike(id, action, text, extraPower)
    }
}

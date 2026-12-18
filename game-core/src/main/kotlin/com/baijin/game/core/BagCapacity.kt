package com.baijin.game.core

/** Capacity applies when receiving goods; existing over-capacity bags are kept intact. */
object BagCapacity {
    const val SLOTS = 20

    data class Receipt(val requested: Int, val accepted: Int) {
        val canAcceptAll: Boolean get() = accepted == requested
    }

    fun available(held: Int, equipped: Int = 0, unrecovered: Int = 0): Int {
        require(held >= 0 && equipped in 0..held && unrecovered in 0..(held - equipped))
        return held - equipped - unrecovered
    }

    fun occupied(inventory: Map<String, Int>, occupiesSlotPerUnit: (String) -> Boolean): Long =
        inventory.entries.sumOf { (id, count) ->
            require(count >= 0)
            when {
                count == 0 -> 0L
                occupiesSlotPerUnit(id) -> count.toLong()
                else -> 1L
            }
        }

    fun receive(
        inventory: Map<String, Int>,
        itemId: String,
        quantity: Int,
        occupiesSlotPerUnit: (String) -> Boolean,
    ): Receipt {
        require(quantity >= 0)
        val freeSlots = (SLOTS - occupied(inventory, occupiesSlotPerUnit)).coerceAtLeast(0).toInt()
        val held = inventory[itemId] ?: 0
        val fits = when {
            occupiesSlotPerUnit(itemId) -> freeSlots
            held > 0 || freeSlots > 0 -> Int.MAX_VALUE - held
            else -> 0
        }
        return Receipt(quantity, minOf(quantity, fits))
    }
}

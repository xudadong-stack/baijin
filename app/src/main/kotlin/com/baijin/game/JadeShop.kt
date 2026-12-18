package com.baijin.game

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.GameAction
import com.baijin.game.core.InventoryStack
import com.baijin.game.core.ShopOffer
import com.baijin.game.core.content.ItemKind

/** One panel per visit. The shop snapshot stays authoritative after each transaction. */
internal class JadeShop(context: Context, private val session: GameSession, private var selling: Boolean) : JadeLayout(context) {
    val view = column().apply { border(R.drawable.jade_frame) }
    private var slot: EquipmentSlot? = null
    private var selectedId: String? = null
    private var stockScroll: ScrollView? = null
    private val buy = JadeTab(R.string.shop_buy, R.drawable.jade_buy, R.drawable.jade_buy_on)
    private val sell = JadeTab(R.string.shop_sell, R.drawable.jade_sell, R.drawable.jade_sell_on)

    fun render(game: SaveSlot.ReadResult.Available, locked: Boolean, notice: String?, backLabel: Int,
               back: () -> Unit, close: () -> Unit) {
        val npc = game.exploration.dialogue?.npc ?: return
        val shop = game.exploration.shop ?: return
        val offers = if (selling) shop.sell else shop.buy
        val stacks = game.exploration.inventory.stacks.associateBy { it.item.id }
        val slots = EquipmentSlot.entries.filter { key -> offers.any { it.item.equipment?.slot == key } }
        if (slot !in slots) slot = null
        val stock = offers.filter { slot == null || it.item.equipment?.slot == slot }
        val chosen = stock.firstOrNull { it.item.id == selectedId } ?: stock.firstOrNull()
        selectedId = chosen?.item?.id
        val offset = stockScroll?.scrollY ?: 0
        fun refresh(reset: Boolean) {
            if (reset) {
                selectedId = null
                stockScroll = null
            }
            render(game, locked, null, backLabel, back, close)
        }
        view.removeAllViews()
        view.setPadding(u(42), u(11), u(42), u(47))
        view.put(row().apply {
            val tabs = if (shop.offersPurchases) listOf(buy, sell) else listOf(sell)
            for (tab in tabs) {
                val active = selling == (tab == sell)
                put(icon(if (active) tab.active else tab.normal).apply {
                    isSelected = active
                    contentDescription = str(tab.label)
                    interactive(!locked) {
                        if (!active) {
                            selling = !selling
                            slot = null
                            refresh(true)
                        }
                    }
                }, u(250), MATCH_PARENT)
            }
            put(View(context), 0, 1, 1f)
            put(BattlePortraitView(context).apply { showOpponent(npc.id, npc.name) }, u(102), u(102))
            put(label(npc.name, 39).apply { maxWidth = u(265) }, WRAP_CONTENT, start = 17)
            put(View(context).apply { setBackgroundColor(0x77D3BB80) }, u(2), u(42), start = 56)
            symbol(R.drawable.jade_coin, GOLD, 47, 35)
            put(label(str(R.string.jade_coins, game.state.coins), 36, GOLD), WRAP_CONTENT, start = 12)
            put(closeButton(close), target(126), target(126))
        }, height = target(144))
        val sidebar = column().apply {
            setPadding(u(25), u(12), u(27), u(20))
            if (!selling && slots.size > 1) put(row().apply {
                for (key in listOf(null) + slots) {
                    val active = key == slot
                    val tab = label(str(key?.label() ?: R.string.inventory_filter_all), 35,
                        if (active) GOLD else MUTED, Gravity.CENTER).apply {
                        minimumHeight = target(112)
                        isSelected = active
                        interactive(!locked) {
                            slot = key
                            refresh(true)
                        }
                    }
                    share(column().apply {
                        put(tab)
                        rule(if (active) GOLD else 0xFF59726B.toInt())
                    })
                }
            }) else sectionTitle(str(if (selling) R.string.jade_returns else R.string.jade_stock))
            val grid = column().apply {
                for (pair in stock.chunked(2)) put(row().apply {
                    for ((index, offer) in pair.withIndex()) {
                        val cell = card(offer, stacks[offer.item.id], chosen == offer, locked) {
                            selectedId = offer.item.id
                            refresh(false)
                        }
                        // The empty column has no height. Let a lone card measure the row.
                        val height = if (pair.size == 1) WRAP_CONTENT else MATCH_PARENT
                        put(cell, 0, height, 1f, start = 14 * index)
                    }
                    if (pair.size == 1) share(View(context), start = 14)
                }, top = 14)
                val gate = if (selling) shop.sellBlock else shop.nextUnlock
                if (gate != null) {
                    val line = if (selling && gate == ActionRequirement.EquipmentLocked) str(R.string.shop_recycle_gate)
                        else context.requirementText(gate)
                    put(label(line, 32, MUTED), top = 22)
                }
                if (selling) {
                    val bound = stacks.values.filter { it.item.kind == ItemKind.QUEST }
                    if (bound.isNotEmpty()) {
                        put(label(bound.joinToString("、") { it.item.name }, 33, GOLD), top = 18)
                        put(label(context.requirementText(ActionRequirement.ItemQuestBound), 32, MUTED), top = 8)
                    }
                }
                if (stock.size <= 2 && !selling) {
                    put(banner(npc.name, null, R.drawable.jade_mountains, npc.id) {
                        minimumHeight = u(263)
                    }, top = 33)
                }
            }
            val scroll = ScrollView(context).apply { addView(grid, MATCH_PARENT, WRAP_CONTENT) }
            stockScroll = put(scroll, height = 0, weight = 1f)
            scroll.post { scroll.scrollTo(0, offset) }
        }
        val details = column().apply {
            setPadding(u(35), u(17), u(28), u(18))
            val description = column().apply {
                if (chosen == null) {
                    put(label(str(if (selling) R.string.shop_no_sell else R.string.shop_no_buy), 37, MUTED), top = 65)
                } else describe(game, chosen, stacks[chosen.item.id])
            }
            put(ScrollView(context).apply { addView(description, MATCH_PARENT, WRAP_CONTENT) }, height = 0, weight = 1f)
            if (notice != null) put(label(notice, 32, JADE), top = 8)
            if (chosen != null) price(game.state.coins, chosen)
            put(row().apply {
                share(label(str(backLabel), 33, MUTED).apply {
                    minimumHeight = target(114)
                    interactive(!locked, back)
                })
                if (chosen != null) {
                    val text = str(if (selling) R.string.shop_confirm_sell else R.string.shop_confirm_buy)
                    share(action(text, !locked && chosen.block == null, true) {
                        val id = chosen.item.id
                        session.play(if (selling) GameAction.SellItem(npc.id, id) else GameAction.BuyItem(npc.id, id))
                    }, 1.45f)
                }
            }, top = 10)
        }
        view.put(row().apply {
            put(sidebar, 0, MATCH_PARENT, .48f)
            put(icon(R.drawable.jade_divider), u(16), MATCH_PARENT)
            put(details, 0, MATCH_PARENT, .52f)
        }, height = 0, weight = 1f)
    }

    private fun card(offer: ShopOffer, stack: InventoryStack?, active: Boolean, locked: Boolean, select: () -> Unit) =
        row(173).apply {
            isSelected = active
            border(if (active) R.drawable.jade_cell_on else R.drawable.jade_cell)
            setPadding(u(13), u(14), u(15), u(14))
            put(itemImage(offer.item), u(109), u(109))
            share(column().apply {
                put(label(offer.item.name, 34, if (active) GOLD else IVORY))
                put(row().apply {
                    if (selling && stack?.worn == true && stack.available == 0) {
                        symbol(R.drawable.jade_tick, JADE, 32)
                        share(label(str(R.string.jade_wearing), 30, JADE), start = 9)
                    } else {
                        symbol(R.drawable.jade_coin, GOLD, 35)
                        share(label(offer.price.toString(), 37, GOLD), start = 9)
                        if (selling && stack != null) put(label(str(R.string.inventory_stack_count, stack.quantity), 30, MUTED), WRAP_CONTENT)
                    }
                }, top = 14)
            }, start = 10)
            interactive(!locked, select)
        }

    private fun LinearLayout.describe(game: SaveSlot.ReadResult.Available, offer: ShopOffer, stack: InventoryStack?) {
        val item = offer.item
        val gear = item.equipment
        val food = game.exploration.supplies.foodGainFor(item)
        val water = item.waterGain
        val type = gear?.slot?.label() ?: when {
            item.healthRecovery != null || item.woundRecovery != null || item.kind == ItemKind.MEDICINE -> R.string.jade_medicine
            food != null -> R.string.inventory_filter_supplies
            item.kind == ItemKind.MATERIAL -> R.string.inventory_material
            else -> R.string.inventory_other
        }
        val emblem = FrameLayout(context)
        emblem.addView(icon(R.drawable.jade_halo), FrameLayout.LayoutParams(u(282), u(211), Gravity.END))
        emblem.addView(itemImage(item), FrameLayout.LayoutParams(u(151), u(151), Gravity.END).apply {
            marginEnd = u(51)
            topMargin = u(30)
        })
        emblem.addView(column().apply {
            setPadding(0, u(21), u(222), u(11))
            put(row().apply {
                put(label(item.name, if (item.name.length > 4) 46 else 59).apply { maxWidth = u(303) }, WRAP_CONTENT)
                put(stamp(str(type)), WRAP_CONTENT, start = 14)
            })
            put(row().apply {
                put(label(str(R.string.inventory_owned, stack?.quantity ?: 0), 36, MUTED), WRAP_CONTENT)
                if (selling && stack?.worn == true) share(label(str(R.string.jade_available, stack.available), 34,
                    if (stack.available == 0) CORAL else JADE), start = 24)
            }, top = 33)
        }, MATCH_PARENT, WRAP_CONTENT)
        put(emblem)
        rule(0xAAAF945E.toInt(), top = 8)
        if (gear != null) {
            sectionTitle(str(R.string.equipment_attributes), gap = 10)
            val stats = gear.stats
            if (gear.weaponType == null) put(row(66).apply {
                symbol(R.drawable.jade_shield, GOLD, 43)
                put(label(str(R.string.equipment_protection)), WRAP_CONTENT, start = 14)
                share(label(stats.protection.signed(), 43, JADE), start = 33)
                symbol(R.drawable.jade_wave, GOLD, 43)
                put(label(str(R.string.equipment_evasion)), WRAP_CONTENT, start = 14)
                share(label(stats.evasion.signed() + "%", 43, if (stats.evasion < 0) CORAL else JADE), start = 33)
            }) else put(label(str(R.string.shop_weapon_stats, stats.power, stats.hit, stats.parry), 35, JADE), top = 16)
            val gates = gear.requiredAttributes.map { (key, value) ->
                str(R.string.shop_attribute_gate, str(key.label()), value)
            } + listOfNotNull(gear.requiredArt?.let {
                str(R.string.shop_art_gate, offer.requiredArtName ?: return@let null, it.level)
            })
            val requirement = if (gates.isEmpty()) str(R.string.shop_no_gear_gate)
                else str(R.string.shop_gear_gate, gates.joinToString(" · "))
            put(label(requirement, 31, MUTED), top = 9)
        } else if (food != null && water != null) {
            put(row(98).apply {
                symbol(R.drawable.jade_bowl, 0xFFD7AC61.toInt(), 43)
                share(label(str(R.string.inventory_food_gain, food), 36, IVORY), start = 14)
                symbol(R.drawable.jade_drop, 0xFF7EBBD6.toInt(), 43)
                share(label(str(R.string.inventory_water_gain, water), 36, IVORY), start = 14)
            }, top = 10)
        } else if (food != null || item.healthRecovery != null || item.woundRecovery != null) {
            sectionTitle(str(R.string.jade_use_effect))
            val effect = when {
                food != null -> str(R.string.inventory_food_description, food)
                item.healthRecovery != null -> str(R.string.inventory_heal_description, checkNotNull(item.healthRecovery))
                else -> str(R.string.inventory_wound_description, checkNotNull(item.woundRecovery))
            }
            put(row(86).apply {
                symbol(if (food != null) R.drawable.jade_bowl else R.drawable.jade_heart, CORAL, 43)
                share(label(effect, 35, IVORY, display = false), start = 16)
            })
        }
        item.description?.let { put(label(it, 33, MUTED, display = false), top = 15) }
    }

    private fun Int.signed() = if (this > 0) "+$this" else toString()

    private fun LinearLayout.price(coins: Int, offer: ShopOffer) {
        rule(top = 10)
        put(row(98).apply {
            symbol(R.drawable.jade_coin, GOLD, 45)
            put(label(str(if (selling) R.string.jade_sell_price else R.string.jade_buy_price)), WRAP_CONTENT, start = 14)
            put(label(offer.price.toString(), 41, GOLD), WRAP_CONTENT, start = 25)
            val block = offer.block
            if (block == null) {
                val after = if (selling) coins + offer.price else coins - offer.price
                share(label(coins.toString(), 37, MUTED, Gravity.END), start = 12)
                put(label("→", 34, MUTED), WRAP_CONTENT, start = 20)
                put(label(after.toString(), 41, JADE), WRAP_CONTENT, start = 20)
            } else {
                val reason = if (block == ActionRequirement.ItemWorn) str(R.string.jade_worn_block, offer.item.name)
                    else context.requirementText(block)
                share(label(reason, 32, CORAL, Gravity.END), start = 18)
            }
        })
    }
}

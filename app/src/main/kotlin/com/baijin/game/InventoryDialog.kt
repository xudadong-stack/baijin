package com.baijin.game

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Direction
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.EquipmentStats
import com.baijin.game.core.GameAction
import com.baijin.game.core.Gender
import com.baijin.game.core.InventoryEffect
import com.baijin.game.core.InventoryReading
import com.baijin.game.core.InventoryStack
import com.baijin.game.core.InventoryUse
import com.baijin.game.core.EquipmentSlot.*
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.ItemKind
import com.baijin.game.core.WeaponType

internal class InventoryDialog(context: Context, private val session: GameSession) : JadeLayout(context) {
    private enum class Category(@get:StringRes val label: Int) {
        ALL(R.string.inventory_filter_all), GEAR(R.string.equipment),
        SUPPLY(R.string.inventory_filter_supplies), OTHER(R.string.inventory_filter_other);

        fun includes(stack: InventoryStack): Boolean = when (this) {
            ALL -> true
            GEAR -> stack.item.equipment != null
            SUPPLY -> stack.use != null || stack.item.kind == ItemKind.MEDICINE
            OTHER -> stack.item.equipment == null && !SUPPLY.includes(stack)
        }
    }

    private enum class Metric(
        @get:StringRes val label: Int, val rate: Boolean = false, val value: (EquipmentStats) -> Int,
    ) {
        ATTACK(R.string.equipment_power, value = EquipmentStats::power),
        HIT(R.string.equipment_hit, true, EquipmentStats::hit),
        PARRY(R.string.equipment_parry, true, EquipmentStats::parry),
        PROTECTION(R.string.equipment_protection, value = EquipmentStats::protection),
        EVASION(R.string.equipment_evasion, true, EquipmentStats::evasion);

        fun format(number: Int): String = (if (number > 0) "+" else "") + number + if (rate) "%" else ""
    }

    private var dialog: Dialog? = null
    private var root: LinearLayout? = null
    private var bagScroll: ScrollView? = null
    private val bagTab = JadeTab(R.string.inventory, R.drawable.jade_bag, R.drawable.jade_bag_on)
    private val gearTab = JadeTab(R.string.equipment, R.drawable.jade_gear, R.drawable.jade_gear_on)
    private var columns = 4
    private var equipmentPage = false
    private var category = Category.ALL
    private var bagItem: String? = null
    private var bookIds = emptySet<String>()
    private var slot = WEAPON
    private var candidate: String? = null
    private val portraitArtwork by lazy { TravellerArtwork(context) }
    fun show(game: SaveSlot.ReadResult.Available, viewport: View) {
        dismiss()
        equipmentPage = false
        category = Category.ALL
        bagItem = null
        slot = WEAPON
        candidate = null
        val (width, height) = menuSize(viewport)
        columns = ((width / 2 - u(75)) / (target(148) + u(14))).coerceIn(2, 4)
        val content = column().apply {
            setBackgroundResource(R.drawable.jade_frame)
            setPadding(u(42), u(11), u(42), u(47))
        }
        root = content
        dialog = Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(content)
            setCanceledOnTouchOutside(true)
            setOnKeyListener { _, key, event ->
                if (key != KeyEvent.KEYCODE_ESCAPE) return@setOnKeyListener false
                if (event.action == KeyEvent.ACTION_UP) this@InventoryDialog.dismiss()
                true
            }
            setOnDismissListener { if (dialog === this) clear() }
            window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setDimAmount(.6f)
            }
            show()
            window?.setLayout(width, height)
        }
        render(game, locked = false, notice = null)
    }

    fun dismiss() {
        val previous = dialog
        clear()
        previous?.dismiss()
    }

    private fun clear() {
        if (dialog != null) session.stopStudySeries()
        dialog = null
        root = null
        bagScroll = null
    }

    fun render(game: SaveSlot.ReadResult.Available, locked: Boolean, notice: String?, resetScroll: Boolean = false) {
        val content = root ?: return
        val scrollY = if (resetScroll) 0 else bagScroll?.scrollY ?: 0
        bagScroll = null
        content.removeAllViews()
        content.apply {
            put(menuHeader(game, listOf(bagTab, gearTab), if (equipmentPage) gearTab else bagTab,
                ::dismiss) { tab ->
                session.stopStudySeries()
                equipmentPage = tab == gearTab
                render(game, locked, notice, resetScroll = true)
            }, height = target(144))
            put(if (equipmentPage) equipment(game, locked, notice) else bag(game, locked, notice), height = 0, weight = 1f)
        }
        bagScroll?.let { scroll -> scroll.post { scroll.scrollTo(0, scrollY) } }
    }

    private fun bag(game: SaveSlot.ReadResult.Available, locked: Boolean, notice: String?): View {
        bookIds = game.exploration.bookStudy.mapNotNull { it.bookId }.toSet()
        val all = game.exploration.inventory.stacks
        val items = all.filter(category::includes).sortedBy {
            when {
                it.use != null -> 0
                it.item.equipment == null -> 1
                else -> 2
            }
        }
        val selected = items.firstOrNull { it.item.id == bagItem } ?: items.firstOrNull()
        bagItem = selected?.item?.id
        val sidebar = column().apply {
            put(row().apply {
                Category.entries.forEach { entry ->
                    val chosen = category == entry
                    share(column().apply {
                        isSelected = chosen
                        contentDescription = str(entry.label)
                        interactive {
                            if (!chosen) {
                                session.stopStudySeries()
                                category = entry
                                render(game, locked, null, resetScroll = true)
                            }
                        }
                        put(label(str(entry.label), 36, if (chosen) GOLD else MUTED, Gravity.CENTER).apply {
                            minimumHeight = target(116)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        })
                        rule(if (chosen) GOLD else 0xFF59726B.toInt())
                    })
                }
            })
            val grid = column().apply {
                cells(items, columns, selected, true) { stack ->
                    if (bagItem != stack.item.id) session.stopStudySeries()
                    bagItem = stack.item.id
                    render(game, locked, null)
                }
                if (items.isEmpty()) put(label(str(
                    if (all.isEmpty()) R.string.inventory_empty else R.string.inventory_empty_category,
                ), 35, MUTED), top = 36)
            }
            put(scroll(grid).also { bagScroll = it }, height = 0, weight = 1f, top = 10)
        }
        val button = selected?.let { stack ->
            val equipment = stack.item.equipment
            when {
                equipment != null -> footerAction(R.string.inventory_view_slot, locked) {
                    slot = equipment.slot
                    candidate = stack.item.id.takeUnless { stack.worn }
                    equipmentPage = true
                    render(game, locked, null)
                }
                else -> stack.use?.let { use -> supplyAction(stack.item.id, use, locked) }
            }
        }
        val detail = detail(notice, button, selected?.use) {
            selected?.let { stack ->
                showBagItem(stack)
                game.exploration.bookStudy.filter { it.bookId == stack.item.id }.forEach { option ->
                    val progress = game.state.martialTraining.studyProgress[option.artId] ?: 0
                    put(studyPreview(option, progress, session))
                    val host = dialog
                    put(studyActions(option, locked, session) {
                        dialog === host && host?.isShowing == true && !equipmentPage && bagItem == stack.item.id
                    }, top = 18)
                }
                game.exploration.bookMoveOptions.firstOrNull { it.bookId == stack.item.id }?.let { move ->
                    rule(top = 23)
                    val block = move.requirement
                    val detail = block?.let(context::requirementText)
                        ?: str(R.string.study_book_move_cost, move.potential, move.duration)
                    put(row().apply {
                        share(column().apply {
                            put(label(move.name, 39))
                            put(label(detail, 33, if (block == null) MUTED else CORAL), top = 11)
                        })
                        if (block != ActionRequirement.BookMoveAlreadyMastered) {
                            put(action(str(R.string.study_master_move), !locked && block == null && session.runningStudy == null) {
                                session.play(GameAction.MasterBookMove(move.bookId))
                            }, u(271), start = 14)
                        }
                    }, top = 15)
                }
            }
        }
        return split(sidebar, detail, .53f)
    }

    private fun supplyAction(itemId: String, use: InventoryUse, locked: Boolean): View {
        val food = use.effect == InventoryEffect.FOOD
        val blocked = !use.canUse
        val label = when {
            use.water != null -> if (blocked) R.string.inventory_supplies_full else R.string.drink_one
            !blocked -> if (food) R.string.eat_one else R.string.inventory_use_one
            food -> R.string.inventory_food_full
            use.effect == InventoryEffect.REPAIR_WOUND && use.primary.current == use.primary.maximum -> R.string.inventory_no_wound
            use.primary.current == use.primary.maximum -> R.string.inventory_full_health
            else -> R.string.inventory_unavailable
        }
        return footerAction(label, locked || blocked, if (food) R.id.eat_food else View.NO_ID) {
            session.play(if (food) GameAction.Eat(itemId) else GameAction.UseMedicine(itemId))
        }
    }

    private fun LinearLayout.showBagItem(stack: InventoryStack) {
        val item = stack.item
        val equipment = item.equipment
        val quantity = if (stack.worn) str(R.string.inventory_worn_count, stack.quantity, stack.available)
            else str(R.string.inventory_owned, stack.quantity)
        if (item.id in bookIds) {
            put(row(161).apply {
                share(column().apply {
                    put(label(item.name, 47))
                    put(row().apply {
                        put(stamp(descriptionLabel(stack)), WRAP_CONTENT)
                        share(label(quantity, 34, MUTED), start = 22)
                    }, top = 9)
                })
                put(icon(R.drawable.jade_book, GOLD), u(107), u(107), start = 15)
            })
            rule(GOLD)
            item.description?.let { put(label(it, 32, IVORY, display = false), top = 15) }
            return
        }
        summary(item.name, descriptionLabel(stack), quantity, item, null)
        rule(GOLD, top = 10)
        val use = stack.use
        if (use != null && use.water == null) sectionTitle(str(R.string.jade_use_effect), 25)
        val description = when (use?.effect) {
            InventoryEffect.FOOD -> foodDescription(use.primary.amount, use.water?.amount)
            InventoryEffect.HEAL -> str(R.string.inventory_heal_description, use.primary.amount)
            InventoryEffect.REPAIR_WOUND -> str(R.string.inventory_wound_description, use.primary.amount)
            null -> item.description
        }
        description?.let { put(label(it, 35, IVORY, display = false), top = 20) }
        use?.let { readings(it) }
        if (equipment != null) {
            sectionTitle(str(R.string.equipment_attributes))
            stats(equipment.stats)
            stack.equipBlock?.let { requirement(it) }
        }
    }

    private fun equipment(game: SaveSlot.ReadResult.Available, locked: Boolean, notice: String?): View {
        val inventory = game.exploration.inventory
        val stacks = inventory.stacks
        val current = stacks.firstOrNull { it.item.id == inventory.equipped[slot] }
        val options = stacks.filter { it.item.equipment?.slot == slot && !it.worn }
        val selected = options.firstOrNull { it.item.id == candidate }
        candidate = selected?.item?.id
        val shown = selected ?: current
        val buttons = row().apply {
            if (current != null) share(action(str(R.string.equipment_remove) + current.item.name, !locked) {
                session.play(GameAction.Unequip(slot, current.item.id))
            })
            if (selected != null) {
                val title = when {
                    selected.equipBlock != null -> R.string.equipment_conditions_missing
                    current == null -> R.string.equipment
                    else -> R.string.equipment_replace
                }
                share(footerAction(title, locked || selected.equipBlock != null) {
                    session.play(GameAction.Equip(selected.item.id))
                }, start = if (current == null) 0 else 18)
            }
        }
        val detail = detail(notice, buttons.takeIf { it.childCount > 0 }) {
            val status = when {
                selected != null && current != null -> str(R.string.equipment_current, current.item.name)
                selected != null && selected.equipBlock == null -> str(R.string.equipment_can_equip)
                current != null -> str(R.string.equipment_worn)
                else -> str(R.string.equipment_not_worn)
            }
            summary(shown?.item?.name ?: str(slot.label()), shown?.let { str(slot.label()) }, status, shown?.item, slot)
            rule(GOLD)
            shown?.item?.equipment?.let { stats(it.stats, current?.item?.equipment?.stats?.takeIf { selected != null }) }
            val block = if (!inventory.equipmentUnlocked) ActionRequirement.EquipmentLocked else selected?.equipBlock
            block?.let { requirement(it) }
            sectionTitle(str(R.string.equipment_candidates), 7)
            if (options.isEmpty()) {
                put(label(str(R.string.equipment_no_candidates), 34, MUTED), top = 8)
            } else cells(options, minOf(columns, 3), selected, false) {
                candidate = it.item.id
                render(game, locked, null)
            }
        }
        return split(rack(game) { chosen ->
            slot = chosen
            candidate = null
            render(game, locked, null)
        }, detail, .50f)
    }

    private fun rack(game: SaveSlot.ReadResult.Available, onSelect: (EquipmentSlot) -> Unit): View {
        val inventory = game.exploration.inventory
        val compact = context.dp(48) > u(132)
        fun side(keys: List<EquipmentSlot>) = column().apply {
            keys.forEachIndexed { i, key ->
                val item = inventory.stacks.firstOrNull { it.item.id == inventory.equipped[key] }?.item
                val name = item?.name ?: str(R.string.equipment_empty_slot)
                put(column().apply {
                    gravity = Gravity.CENTER
                    isSelected = slot == key
                    contentDescription = str(R.string.equipment_slot_title, str(key.label()), name)
                    border(if (isSelected) R.drawable.jade_cell_on else R.drawable.jade_cell)
                    interactive { onSelect(key) }
                    val pad = u(if (compact) 4 else 8)
                    setPadding(u(8), pad, u(8), pad)
                    minimumHeight = target(if (compact) 144 else 158)
                    val tint = if (isSelected) GOLD else MUTED
                    put(label(str(key.label()), 29, tint, Gravity.CENTER))
                    put(itemImage(item, key), u(80), u(if (compact) 50 else 67))
                    put(label(name, 31, if (item == null || isSelected) tint else IVORY, Gravity.CENTER))
                }, top = if (i == 0) 0 else 12)
            }
        }
        val body = column().apply {
            val scenery = FrameLayout(context).apply {
                border(R.drawable.jade_mountains)
                addView(row().apply {
                    share(side(listOf(HEAD, BODY, FEET)))
                    put(portrait(game.state.character.gender, inventory.equipped), 0, u(if (compact) 446 else 489), 1.78f)
                    share(side(listOf(WEAPON, HANDS)))
                }, MATCH_PARENT, WRAP_CONTENT)
            }
            put(scenery, top = 18)
            sectionTitle(str(R.string.equipment_totals), 9)
            val totals = Metric.entries.filter { it.value(inventory.stats) != 0 }
                .ifEmpty { listOf(Metric.ATTACK, Metric.PROTECTION) }
            totals.chunked(3).forEach { group ->
                put(row(74).apply {
                    group.forEach { metric ->
                        share(row().apply {
                            gravity = Gravity.CENTER
                            metric.symbol()?.let { symbol(it, GOLD, 38) }
                            put(label(str(metric.label), 34), WRAP_CONTENT, start = 12)
                            put(label(metric.format(metric.value(inventory.stats)), 37, JADE), WRAP_CONTENT, start = 18)
                        })
                    }
                })
            }
        }
        return scroll(body)
    }

    private fun portrait(gender: Gender, equipped: Map<EquipmentSlot, String>) = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x28675843 }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val center = width / 2f
            val feet = height * 0.91f
            val size = minOf(height * 0.82f, width * 1.65f)
            canvas.drawOval(center - size * 0.24f, feet - size * 0.028f,
                center + size * 0.24f, feet + size * 0.018f, shadow)
            portraitArtwork.draw(canvas, gender, Direction.SOUTH, 0, center, feet, size, 1f, paint, equipped)
        }
    }.apply {
        contentDescription = context.getString(R.string.equipment_portrait)
    }

    private fun descriptionLabel(stack: InventoryStack): String {
        val item = stack.item
        item.equipment?.let {
            return str(it.slot.label())
        }
        return context.getString(when {
            stack.use != null || item.kind == ItemKind.MEDICINE -> R.string.inventory_filter_supplies
            item.kind == ItemKind.QUEST -> R.string.inventory_quest_item
            item.kind == ItemKind.MATERIAL -> R.string.inventory_material
            else -> R.string.inventory_other
        })
    }

    private fun LinearLayout.summary(title: String, tag: String?, info: String, item: ItemDefinition?, key: EquipmentSlot?) {
        val large = key == null && item?.waterGain == null
        val artSize = if (large) 237 else 186
        val band = FrameLayout(context)
        band.addView(icon(R.drawable.jade_halo), FrameLayout.LayoutParams(u(artSize * 4 / 3), u(artSize), Gravity.END))
        band.addView(itemImage(item, key), FrameLayout.LayoutParams(u(artSize * 3 / 4), u(artSize * 3 / 4),
            Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = u(artSize / 5) })
        val content = column().apply {
            setPadding(0, u(if (large) 38 else 21), u(artSize), u(20))
            val name = label(title, if (title.length > 4) 48 else 59)
            ViewCompat.setAccessibilityHeading(name, true)
            if (tag != null && title.length <= 4 && tag.length <= 3 && context.resources.configuration.fontScale <= 1.1f && columns == 4) {
                put(row().apply {
                    put(name, WRAP_CONTENT)
                    put(stamp(tag), WRAP_CONTENT, start = 16)
                })
            } else {
                put(name)
                if (tag != null) put(stamp(tag), WRAP_CONTENT, top = 10)
            }
            put(label(info, 35, MUTED), top = if (large) 32 else 15)
        }
        band.addView(content, MATCH_PARENT, WRAP_CONTENT)
        put(band, top = if (large) 12 else 5)
    }

    private fun LinearLayout.readings(use: InventoryUse) {
        val name = when (use.effect) {
            InventoryEffect.FOOD -> R.string.food
            InventoryEffect.HEAL -> R.string.health
            InventoryEffect.REPAIR_WOUND -> R.string.inventory_effective_health
        }
        val food = use.effect == InventoryEffect.FOOD
        reading(use.primary, name, if (food) R.drawable.jade_bowl else R.drawable.jade_heart,
            if (food) 0xFFD7AC61.toInt() else 0xFFE5856C.toInt())
        use.water?.let { reading(it, R.string.water, R.drawable.jade_drop, 0xFF7EBBD6.toInt()) }
    }

    private fun LinearLayout.reading(value: InventoryReading, @StringRes name: Int, @DrawableRes icon: Int, color: Int) {
        put(row().apply {
            symbol(icon, color, 40)
            share(label(str(name), 36), start = 14)
            put(label(str(R.string.inventory_effect_before, value.current, value.maximum), 36, color), WRAP_CONTENT)
            if (value.gain > 0) put(label(str(R.string.inventory_effect_after, value.after, value.maximum),
                36, JADE), WRAP_CONTENT, start = 22)
        }, top = 25)
        put(gauge(color, value.current, value.maximum, value.gain), height = u(22), top = 16)
    }

    private fun LinearLayout.requirement(block: ActionRequirement) {
        put(label(context.requirementText(block), 33, CORAL).apply { mark(R.drawable.jade_lock, 38, CORAL) }, top = 17)
    }

    private fun Metric.symbol() = when (this) {
        Metric.PROTECTION -> R.drawable.jade_shield
        Metric.EVASION -> R.drawable.jade_wave
        else -> null
    }

    private fun LinearLayout.stats(values: EquipmentStats, comparedTo: EquipmentStats? = null) {
        Metric.entries.forEach { metric ->
            val value = metric.value(values)
            val previous = comparedTo?.let(metric.value) ?: 0
            if (value == 0 && previous == 0) return@forEach
            val delta = value - previous
            put(row(73).apply {
                metric.symbol()?.let { symbol(it, GOLD, 39) }
                share(label(str(metric.label), 36), 1.35f, start = 14)
                if (comparedTo != null) {
                    share(label(metric.format(previous), 36, MUTED, Gravity.CENTER))
                    put(label("→", 39, MUTED), WRAP_CONTENT)
                }
                share(label(metric.format(value), 39, IVORY, Gravity.CENTER))
                if (comparedTo != null) {
                    share(label(if (delta != 0) metric.format(delta) else "—", 38,
                        when { delta < 0 -> CORAL; delta > 0 -> JADE; else -> MUTED }, Gravity.END))
                }
            })
        }
    }

    private fun split(left: View, right: View, fraction: Float) = row().apply {
        setPadding(u(28), u(8), u(39), 0)
        put(left, 0, MATCH_PARENT, fraction)
        put(icon(R.drawable.jade_divider), u(24), MATCH_PARENT, start = 32)
        put(right, 0, MATCH_PARENT, 1f - fraction, start = 42)
    }

    private fun detail(notice: String?, button: View?, use: InventoryUse? = null,
                       draw: LinearLayout.() -> Unit) = column().apply {
        val content = column().apply(draw)
        if (notice != null) put(label(notice, 33, JADE).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, top = 6)
        put(scroll(content), height = 0, weight = 1f)
        if (button != null) put(row().apply {
            if (use != null && use.canUse) {
                val water = use.water
                if (water != null) {
                    share(column().apply {
                        put(label(if (use.primary.gain > 0) str(R.string.inventory_food_gain, use.primary.gain)
                            else str(R.string.inventory_food_full), 33, JADE))
                        put(label(if (water.gain > 0) str(R.string.inventory_water_gain, water.gain)
                            else str(R.string.jade_quenched), 33, JADE))
                    })
                } else {
                    val title = if (use.effect == InventoryEffect.FOOD) R.string.jade_food_gain else R.string.jade_recovery
                    share(label(str(title, use.primary.gain), 35, JADE))
                }
            }
            share(button, 1.2f)
        }, top = 12)
    }

    private fun footerAction(@StringRes title: Int, locked: Boolean, viewId: Int = View.NO_ID, onClick: () -> Unit) =
        action(str(title), !locked, true, onClick).apply { id = viewId }

    private fun scroll(body: View) = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        addView(body, MATCH_PARENT, WRAP_CONTENT)
    }

    private fun LinearLayout.cells(items: List<InventoryStack>, count: Int, selected: InventoryStack?,
                                   bag: Boolean, choose: (InventoryStack) -> Unit) {
        items.chunked(count).forEach { group ->
            put(row().apply {
                repeat(count) { i ->
                    val stack = group.getOrNull(i)
                    val cell = if (stack == null) View(context) else itemButton(stack, stack == selected, bag) { choose(stack) }
                    put(cell, 0, WRAP_CONTENT, 1f, start = if (i == 0) 0 else 10)
                }
            }, top = 10)
        }
    }

    private fun itemButton(stack: InventoryStack, selected: Boolean, bag: Boolean, click: () -> Unit) = column().apply {
        gravity = Gravity.CENTER
        val item = stack.item
        isSelected = selected
        contentDescription = if (bag) str(
            if (stack.worn) R.string.inventory_worn_accessibility else R.string.inventory_item_accessibility,
            item.name, stack.quantity,
        ) else item.name
        border(if (selected) R.drawable.jade_cell_on else R.drawable.jade_cell)
        minimumHeight = target(if (bag) 180 else 128)
        setPadding(u(8), u(6), u(8), u(9))
        interactive(onClick = click)
        val size = if (bag) 106 else 70
        put(FrameLayout(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            val book = item.id in bookIds
            val artwork = if (book) icon(R.drawable.jade_book, GOLD) else itemImage(item)
            val edge = u(if (book) size * 3 / 4 else size)
            addView(artwork, FrameLayout.LayoutParams(edge, edge, Gravity.CENTER))
            if (bag && stack.quantity > 1) addView(label(str(R.string.inventory_stack_count, stack.quantity), 28,
                if (selected) GOLD else MUTED), FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.END))
            if (stack.worn) addView(icon(R.drawable.jade_tick, JADE),
                FrameLayout.LayoutParams(u(35), u(35), Gravity.START))
            if (stack.equipBlock != null && stack.equipBlock != ActionRequirement.EquipmentLocked) {
                addView(icon(R.drawable.jade_lock, CORAL),
                    FrameLayout.LayoutParams(u(34), u(34), Gravity.START or Gravity.BOTTOM))
            }
        }, height = u(size))
        put(label(item.name, 32, if (selected) GOLD else IVORY, Gravity.CENTER).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
    }
}

private fun JadeLayout.foodDescription(food: Int, water: Int?): String =
    if (water == null) str(R.string.inventory_food_description, food)
    else str(R.string.inventory_drink_description, food, water)

internal fun JadeLayout.itemImage(item: ItemDefinition?, empty: EquipmentSlot? = null) = ImageView(context).apply {
    if (item == null) {
        setImageResource(checkNotNull(empty).emptyIcon())
        setColorFilter(MUTED)
    } else {
        setImageResource(itemIcon(item))
        if (item.waterGain != null) setColorFilter(GOLD)
        // Keep the base outlines and shading while distinguishing cloth variants.
        val rgb = when (item.id) {
            "layered_coat" -> floatArrayOf(.74f, .95f, 1.35f)
            "padded_coat" -> floatArrayOf(1.12f, .78f, .85f)
            "short_training_coat" -> floatArrayOf(.9f, 1.16f, 1.55f)
            "seamed_vest" -> floatArrayOf(.88f, .68f, 1.13f)
            "wide_sleeve_coat" -> floatArrayOf(1.17f, .97f, .80f)
            "stitched_jacket" -> floatArrayOf(.88f, 1.1f, 1.45f)
            else -> null
        }
        if (rgb != null) colorFilter = ColorMatrixColorFilter(floatArrayOf(
            rgb[0], 0f, 0f, 0f, 0f, 0f, rgb[1], 0f, 0f, 0f, 0f, 0f, rgb[2], 0f, 0f, 0f, 0f, 0f, 1f, 0f,
        ))
    }
}

@StringRes
internal fun EquipmentSlot.label(): Int = when (this) {
    WEAPON -> R.string.equipment_weapon
    HEAD -> R.string.equipment_head
    BODY -> R.string.equipment_body
    HANDS -> R.string.equipment_hands
    FEET -> R.string.equipment_feet
}

@DrawableRes
private fun EquipmentSlot.emptyIcon(): Int = when (this) {
    WEAPON -> R.drawable.item_sword_empty
    HEAD -> R.drawable.item_cap_empty
    BODY -> R.drawable.item_coat_empty
    HANDS -> R.drawable.item_bracers_empty
    FEET -> R.drawable.item_shoes_empty
}

@DrawableRes
private fun itemIcon(item: ItemDefinition): Int {
    val gear = item.equipment
    return when (gear?.slot) {
        WEAPON -> when {
            gear.weaponType == WeaponType.STAFF -> R.drawable.item_staff
            item.id == "willow_sword" -> R.drawable.item_willow
            else -> R.drawable.item_sword
        }
        HEAD -> if (item.id == "reading_glasses") R.drawable.jade_spectacles else R.drawable.item_cap
        BODY -> R.drawable.item_coat
        HANDS -> R.drawable.item_bracers
        FEET -> R.drawable.item_shoes
        null -> when {
            item.id == "trauma_powder" -> R.drawable.jade_powder
            item.healthRecovery != null || item.kind == ItemKind.MEDICINE -> R.drawable.item_medicine
            item.waterGain != null -> R.drawable.jade_cup
            item.id == "crucian_carp" -> R.drawable.item_fish
            item.id == "ration" || item.foodGain != null -> R.drawable.item_ration
            item.kind == ItemKind.MATERIAL -> R.drawable.item_cloth
            else -> R.drawable.item_token
        }
    }
}

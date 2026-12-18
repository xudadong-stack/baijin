package com.baijin.game

import android.content.Context
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import com.baijin.game.core.Attribute
import com.baijin.game.core.Gender
import com.baijin.game.core.WeaponType
import kotlin.math.roundToInt

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.gameText(size: Float, @ColorRes color: Int = R.color.ink) = TextView(this).apply {
    textSize = size
    setTextColor(context.getColor(color))
}

@StringRes
internal fun Attribute.label(): Int = when (this) {
    Attribute.STRENGTH -> R.string.strength
    Attribute.AGILITY -> R.string.agility
    Attribute.INSIGHT -> R.string.insight
    Attribute.CONSTITUTION -> R.string.constitution
}

@StringRes
internal fun Gender.label(): Int = when (this) {
    Gender.MALE -> R.string.male
    Gender.FEMALE -> R.string.female
}

@StringRes
internal fun WeaponType.label(): Int = when (this) {
    WeaponType.SWORD -> R.string.combat_sword
    WeaponType.SABER -> R.string.combat_saber
    WeaponType.STAFF -> R.string.combat_staff
    WeaponType.WHIP -> R.string.combat_whip
}

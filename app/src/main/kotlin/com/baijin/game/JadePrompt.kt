package com.baijin.game

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

internal fun JadeLayout.sheetTitle(text: String, mark: Int, close: () -> Unit) = row().apply {
    border(R.drawable.jade_heading)
    put(View(context), target(126), 1)
    val heading = row().apply {
        gravity = Gravity.CENTER
        if (mark != 0) symbol(mark, GOLD, 47)
        put(label(text, if (text.length > 8) 39 else 48, IVORY, Gravity.CENTER), WRAP_CONTENT, start = 15)
    }
    share(heading)
    put(closeButton(close), target(126), target(126))
}

/** A secondary window owns the pending input. Only its positive button can commit it. */
internal class JadePrompt(context: Context) : JadeLayout(context) {
    private var accept: TextView? = null

    fun enableSubmit(enabled: Boolean) {
        accept?.apply {
            isEnabled = enabled
            alpha = if (enabled) 1f else .52f
        }
    }

    fun show(
        title: String, message: String? = null, positive: String? = null, mark: Int = R.drawable.jade_scroll,
        width: Int = 975, onKeyboard: ((Boolean) -> Unit)? = null,
        validate: () -> Boolean = { true }, content: LinearLayout.() -> Unit = {}, submit: () -> Unit = {},
    ): Dialog {
        val screen = context.resources.displayMetrics
        scale = minOf(screen.widthPixels / 1920f, screen.heightPixels / 1080f, context.dp(400) / 932f)
        val input = onKeyboard != null
        val dialog = Dialog(context)
        val body = column().apply {
            val pad = u(if (input) 12 else 36)
            setPadding(u(52), pad, u(52), pad)
            if (message != null) put(label(message, 37, IVORY, Gravity.CENTER, false).apply {
                minimumHeight = u(79)
                setLineSpacing(u(7).toFloat(), 1f)
            })
            content()
            put(row().apply {
                val back = if (positive == null) R.string.close else R.string.cancel
                share(action(str(back), true) { dialog.dismiss() })
                if (positive != null) {
                    val button = action(positive, true, true) {
                        if (dialog.isShowing && validate()) {
                            dialog.dismiss()
                            submit()
                        }
                    }
                    accept = button
                    share(button, start = 26)
                }
            }, top = if (input) 15 else 38)
        }
        val heading = sheetTitle(title, mark, dialog::dismiss)
        val sheet = column().apply {
            border(R.drawable.jade_sheet)
            setPadding(u(17), u(16), u(17), u(15))
            put(heading)
            put(body)
        }
        if (onKeyboard != null) ViewCompat.setOnApplyWindowInsetsListener(sheet) { _, insets ->
            val compact = insets.isVisible(WindowInsetsCompat.Type.ime())
            heading.visibility = if (compact) View.GONE else View.VISIBLE
            onKeyboard(compact)
            insets
        }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(sheet, MATCH_PARENT, WRAP_CONTENT)
        })
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnKeyListener { _, key, event ->
            if (key != KeyEvent.KEYCODE_ESCAPE) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP) dialog.dismiss()
            true
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.60f)
            // Android 8–10 deliver IME insets to this floating window through adjustResize.
            @Suppress("DEPRECATION")
            if (input) setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
        dialog.window?.setLayout(minOf(screen.widthPixels - context.dp(32), maxOf(u(width), context.dp(328))), WRAP_CONTENT)
        return dialog
    }
}

internal fun Context.jadeConfirm(title: String, message: String, positive: Int = R.string.combat_confirm,
                                 submit: () -> Unit) =
    JadePrompt(this).show(title, message, getString(positive), submit = submit)

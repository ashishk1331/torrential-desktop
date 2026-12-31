package dev.torrential.app.policy

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.torrential.app.R

/** Native controls for network, power and storage policy, drawn like the app's own pages. */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = PolicyStore(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }
        page.addView(label("Downloads and power", 20f, R.color.ink, medium = true))
        page.addView(label("When Torrential may download, and how much room it leaves on this phone.", 15f, R.color.pencil), below(4))

        val card = card()
        card.addView(choice("Only on Wi-Fi", "Waits while the phone is on mobile data or another metered network.", store.unmeteredOnly) { store.unmeteredOnly = it })
        card.addView(line())
        card.addView(choice("Only while charging", "Waits until the phone is plugged in.", store.chargingOnly) { store.chargingOnly = it })
        card.addView(line())
        card.addView(choice("Pause on low battery", "Goes on once the battery has charged.", store.pauseOnLowBattery) { store.pauseOnLowBattery = it })
        page.addView(card, below(24))

        val room = card().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        val name = label("Free space to keep, in GiB", 16f, R.color.ink, medium = true)
        val free = EditText(this).apply {
            id = View.generateViewId()
            setText(store.minimumFreeGiB.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
            setTextColor(getColor(R.color.ink))
            textSize = 16f
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), 0, dp(14), 0)
            minHeight = dp(48)
        }
        name.labelFor = free.id
        room.addView(name)
        room.addView(label("Downloads stop before the phone has less room than this.", 14f, R.color.pencil), below(2))
        room.addView(free, below(12))
        page.addView(room, below(16))

        page.addView(
            Button(this, null, 0).apply {
                text = "Save"
                isAllCaps = false
                gravity = Gravity.CENTER
                textSize = 16f
                typeface = MEDIUM
                setTextColor(getColor(R.color.paper))
                setBackgroundResource(R.drawable.bg_button_primary)
                isFocusable = true
                isClickable = true
                minHeight = dp(48)
                setOnClickListener {
                    store.minimumFreeGiB = free.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 1
                    finish()
                }
            },
            below(24),
        )

        val scroll = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.paper))
            isFillViewport = true
            clipToPadding = false
            // Opening the page should not open the keyboard.
            isFocusableInTouchMode = true
            descendantFocusability = ScrollView.FOCUS_BEFORE_DESCENDANTS
            addView(page)
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setContentView(scroll)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun below(space: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(space) }

    private fun label(words: String, size: Float, color: Int, medium: Boolean = false) = TextView(this).apply {
        text = words
        textSize = size
        setTextColor(getColor(color))
        if (medium) typeface = MEDIUM
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_card)
    }

    private fun line() = View(this).apply {
        setBackgroundColor(getColor(R.color.rule))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1).apply {
            marginStart = dp(16)
            marginEnd = dp(16)
        }
    }

    /** One row: what it does, a word more about it, and its switch. The whole row turns it. */
    private fun choice(title: String, about: String, on: Boolean, turned: (Boolean) -> Unit): View {
        val switch = Switch(this).apply {
            isChecked = on
            contentDescription = title
            setOnCheckedChangeListener { _, value -> turned(value) }
        }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(title, 16f, R.color.ink, medium = true))
            addView(label(about, 14f, R.color.pencil), below(2))
        }
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(words, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(16) })
            addView(switch)
            setOnClickListener { switch.toggle() }
        }
    }

    private companion object {
        val MEDIUM: android.graphics.Typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
}

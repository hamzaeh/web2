package tv.hometimer

import android.content.Context
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Full-screen PIN screen drawn over everything: "time is up", or the guard in front of TV settings. */
class BlockView(
    context: Context,
    val forSettings: Boolean,
    private val store: Store,
    private val onSideButton: () -> Unit,
    /** Settings guard: PIN was right. Time lock: also carries the minutes to add, null for the rest of today. */
    private val onUnlock: (minutes: Int?) -> Unit,
) : FrameLayout(context) {
    private val pad: PinPadView
    private val grants: LinearLayout
    val selection = SelectionKeeper(this) { if (grantsShown()) grants.getChildAt(1) else null }

    init {
        LayoutInflater.from(context).inflate(R.layout.overlay_block, this)
        pad = findViewById(R.id.pin_pad)
        grants = findViewById(R.id.grants)
        findViewById<TextView>(R.id.title).setText(if (forSettings) R.string.gate_title else R.string.lock_title)
        findViewById<TextView>(R.id.message).text = if (forSettings) context.getString(R.string.gate_message)
        else if (store.isNight) context.getString(R.string.bedtime_message)
        else resources.getStringArray(R.array.lock_ideas).random()
        findViewById<MoonView>(R.id.moon).mood = if (forSettings) Mood.HAPPY else Mood.ASLEEP
        findViewById<TextView>(R.id.side_button).apply {
            setText(if (forSettings) R.string.go_back else R.string.turn_off)
            setOnClickListener {
                showPad()
                onSideButton()
            }
        }
        for ((label, minutes) in GRANTS) {
            val button = TextView(context, null, 0, R.style.TvButton)
            button.setText(label)
            button.setOnClickListener { onUnlock(minutes) }
            val height = resources.getDimensionPixelSize(R.dimen.button_height)
            grants.addView(button, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, height).apply {
                bottomMargin = height / 5
            })
        }
        pad.onPin = {
            if (pad.verify(store, it)) if (forSettings) onUnlock(null) else showGrants()
        }
        showPad()
    }

    private fun grantsShown() = grants.visibility == View.VISIBLE

    fun showPad() {
        grants.visibility = View.GONE
        pad.visibility = View.VISIBLE
        pad.ask(R.string.parent_pin)
        pad.focusPad()
    }

    private fun showGrants() {
        grants.visibility = View.VISIBLE
        pad.visibility = View.GONE
        grants.getChildAt(1).select()
        post { if (grants.isShown && grants.findFocus() == null) grants.getChildAt(1).select() }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) {
            // Number keys work wherever the highlight is.
            return super.dispatchKeyEvent(event) || (pad.visibility == View.VISIBLE && pad.dispatchKeyEvent(event))
        }
        if (event.action == KeyEvent.ACTION_UP) if (forSettings) onSideButton() else showPad()
        return true
    }

    private companion object {
        val GRANTS = listOf(
            R.string.add_15 to 15, R.string.add_30 to 30, R.string.add_60 to 60, R.string.rest_of_day to null,
        )
    }
}

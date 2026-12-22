package tv.hometimer

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Number pad for the remote's arrows; number keys on the remote work too. */
class PinPadView(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val title = text(22f, R.color.text)
    private val dots = text(34f, R.color.accent)
    private val message = text(16f, R.color.error)
    private var pin = ""
    private lateinit var firstKey: View

    /** Called with four digits. The pad has already been emptied. */
    var onPin: (String) -> Unit = {}

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        addView(title)
        addView(dots)
        addView(message)
        for (row in listOf("123", "456", "789", " 0<")) {
            val line = LinearLayout(context)
            row.forEach { line.addView(key(it)) }
            addView(line)
        }
        showDots()
    }

    fun ask(titleRes: Int, error: String? = null) {
        title.setText(titleRes)
        message.text = error.orEmpty()
        pin = ""
        showDots()
    }

    /** Checks [entered] against the saved PIN and shows what went wrong if it does not match. */
    fun verify(store: Store, entered: String): Boolean {
        if (store.checkPin(entered)) return true
        val wait = store.pinWaitSeconds()
        message.text = if (wait > 0) context.getString(R.string.pin_wait, "$wait") else context.getString(R.string.wrong_pin)
        return false
    }

    /** Also asks after layout, when a pad that has only just been shown can take the focus. */
    fun focusPad() {
        firstKey.requestFocus()
        post { if (isShown && findFocus() == null) firstKey.requestFocus() }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val digit = when (event.keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> event.keyCode - KeyEvent.KEYCODE_0
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> event.keyCode - KeyEvent.KEYCODE_NUMPAD_0
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) press('0' + digit)
        return true
    }

    private fun press(c: Char) {
        message.text = ""
        pin = if (c == '<') pin.dropLast(1) else pin + c
        val entered = pin
        if (entered.length == 4) pin = ""
        showDots()
        if (entered.length == 4) onPin(entered)
    }

    private fun showDots() {
        dots.text = "●".repeat(pin.length) + "○".repeat(4 - pin.length)
    }

    private fun key(c: Char): View {
        val view = TextView(context, null, 0, R.style.TvButton)
        view.layoutParams = LayoutParams(dp(72), dp(52)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        if (c == ' ') {
            view.visibility = INVISIBLE
            return view
        }
        view.text = if (c == '<') "⌫" else c.toString()
        view.textSize = 22f
        if (c == '<') view.contentDescription = context.getString(R.string.delete)
        if (c == '1') firstKey = view
        view.setOnClickListener { press(c) }
        return view
    }

    private fun text(size: Float, color: Int) = TextView(context).apply {
        textSize = size
        setTextColor(context.getColor(color))
        gravity = Gravity.CENTER
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

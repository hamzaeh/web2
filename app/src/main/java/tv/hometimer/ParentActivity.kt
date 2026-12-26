package tv.hometimer

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.time.DayOfWeek
import java.time.format.TextStyle

/** PIN-protected screen for limits, today's time, and setup. */
class ParentActivity : Activity() {
    private lateinit var store: Store
    private lateinit var pad: PinPadView
    private lateinit var panel: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_parent)
        SelectionKeeper(window.decorView)
        store = Store.get(this)
        pad = findViewById(R.id.pin_pad)
        panel = findViewById(R.id.panel)
        buildPanel()
        if (store.hasPin) {
            showPad()
            pad.ask(R.string.enter_pin)
            pad.onPin = { if (pad.verify(store, it)) showPanel() }
        } else {
            choosePin()
        }
    }

    override fun onResume() {
        super.onResume()
        store.settingsAllowedUntil = 0
        store.editing = panel.visibility == View.VISIBLE
        showStatus()
    }

    override fun onRestart() {
        super.onRestart()
        // Settings were left open for too long to still trust whoever comes back.
        if (SystemClock.elapsedRealtime() >= store.settingsAllowedUntil) finish()
    }

    override fun onPause() {
        store.editing = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // Ask for the PIN again next time, except on return from the TV settings opened from here.
        if (SystemClock.elapsedRealtime() >= store.settingsAllowedUntil && !isChangingConfigurations) finish()
    }

    private fun showPad() {
        panel.visibility = View.GONE
        pad.visibility = View.VISIBLE
        pad.focusPad()
    }

    private fun showPanel() {
        store.editing = true
        panel.visibility = View.VISIBLE
        pad.visibility = View.GONE
        showStatus()
        val turnOn = findViewById<View>(R.id.turn_on)
        if (turnOn.visibility == View.VISIBLE) turnOn.requestFocus()
        else findViewById<LinearLayout>(R.id.now_row).getChildAt(0).requestFocus()
    }

    private fun choosePin(error: String? = null) {
        showPad()
        pad.ask(R.string.new_pin, error)
        pad.onPin = { first ->
            pad.ask(R.string.repeat_pin)
            pad.onPin = { second ->
                if (first == second) {
                    store.setPin(first)
                    toast(R.string.pin_saved)
                    showPanel()
                } else {
                    choosePin(getString(R.string.pin_mismatch))
                }
            }
        }
    }

    private fun buildPanel() {
        findViewById<View>(R.id.turn_on).setOnClickListener {
            toast(R.string.turn_on_help)
            openSettings(R.string.open_manually, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        }

        val now = findViewById<LinearLayout>(R.id.now_row)
        val choices = listOf(
            R.string.add_30 to 30, R.string.add_60 to 60, R.string.two_hours to 120,
            R.string.no_limit to null, R.string.lock_now to 0,
        )
        for ((label, minutes) in choices) {
            val button = button {
                store.grant(minutes)
                if (minutes == 0) store.editing = false
                TimerService.running?.refresh()
                showStatus()
            }
            button.setText(label)
            now.addView(button, params(width = LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val days = findViewById<LinearLayout>(R.id.days)
        val locale = resources.configuration.locales[0]
        for (day in DayOfWeek.values()) {
            val name = day.getDisplayName(TextStyle.FULL_STANDALONE, locale)
            days.addStepper({ "$name:  ‹  ${formatLimit(this, store.limits[day.ordinal])}  ›" }) { up ->
                store.limits = store.limits.mapIndexed { i, v -> if (i == day.ordinal) stepLimit(v, up) else v }
            }
        }
        findViewById<LinearLayout>(R.id.bedtime)
            .addStepper({ "${getString(R.string.bedtime)}  ‹  ${formatBedtime(this, store.bedtime)}  ›" }) { up ->
                store.bedtime = stepBedtime(store.bedtime, up)
            }

        findViewById<View>(R.id.all_apps).setOnClickListener { startActivity(Intent(this, AppsActivity::class.java)) }
        findViewById<View>(R.id.tv_settings).setOnClickListener {
            openSettings(R.string.cannot_open, Intent(Settings.ACTION_SETTINGS))
        }

        val protect = findViewById<TextView>(R.id.protect)
        fun showProtect() = protect.setText(if (store.protectSettings) R.string.protect_on else R.string.protect_off)
        showProtect()
        protect.setOnClickListener {
            store.protectSettings = !store.protectSettings
            showProtect()
        }
        findViewById<View>(R.id.change_pin).setOnClickListener { choosePin() }
        val home = findViewById<TextView>(R.id.set_home)
        fun showHome() = home.setText(if (store.replaceHome) R.string.home_on else R.string.home_off)
        showHome()
        home.setOnClickListener {
            store.replaceHome = !store.replaceHome
            showHome()
        }
    }

    /** A row whose value the left and right keys change. */
    private fun LinearLayout.addStepper(text: () -> String, step: (up: Boolean) -> Unit) {
        val row = button { }
        row.text = text()
        row.setOnKeyListener { _, code, event ->
            if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_DOWN) {
                step(code == KeyEvent.KEYCODE_DPAD_RIGHT)
                row.text = text()
                showStatus()
            }
            true
        }
        addView(row, params(width = LinearLayout.LayoutParams.MATCH_PARENT))
    }

    private fun showStatus() {
        val on = TimerService.running != null
        val left = store.remaining()
        findViewById<TextView>(R.id.status).setText(if (on) R.string.status_on else R.string.status_off)
        findViewById<TextView>(R.id.status_detail).text = when {
            !on -> getString(R.string.turn_on_help)
            left == null -> getString(R.string.no_limit_today)
            left == 0L -> getString(R.string.time_up)
            else -> getString(R.string.time_left, formatTime(this, left))
        }
        findViewById<View>(R.id.turn_on).visibility = if (on) View.GONE else View.VISIBLE
    }

    /** Opens the first screen this TV has, and lets it through the settings guard for five minutes. */
    private fun openSettings(fallback: Int, vararg intents: Intent) {
        store.settingsAllowedUntil = SystemClock.elapsedRealtime() + 5 * MINUTE_MS
        for (intent in intents) {
            // Google TV answers for screens it lacks with an empty stand-in.
            if (intent.resolveActivity(packageManager)?.packageName == "com.google.android.tv.frameworkpackagestubs") continue
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, 1)
                return
            } catch (e: RuntimeException) {
                // Not on this TV; try the next one.
            }
        }
        store.settingsAllowedUntil = 0
        toast(fallback)
    }

    private fun button(onClick: () -> Unit) = TextView(this, null, 0, R.style.TvButton).apply {
        setOnClickListener { onClick() }
    }

    private fun params(width: Int): LinearLayout.LayoutParams {
        val height = resources.getDimensionPixelSize(R.dimen.button_height)
        return LinearLayout.LayoutParams(width, height).apply {
            marginEnd = if (width == LinearLayout.LayoutParams.MATCH_PARENT) 0 else height / 5
            bottomMargin = height / 5
        }
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

package tv.hometimer

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** The children's home screen: the trip to the moon, and only the apps a parent put here. */
class HomeActivity : Activity() {
    private lateinit var store: Store
    private lateinit var rows: LinearLayout
    private lateinit var journey: JourneyView
    private val handler = Handler(Looper.getMainLooper())
    private var shown: List<String>? = null
    private var selected: String? = null
    private lateinit var selection: SelectionKeeper

    private val clock = object : Runnable {
        override fun run() {
            showTime()
            selection.restore()
            handler.postDelayed(this, 1000)
        }
    }
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            shown = null
            showApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        store = Store.get(this)
        rows = findViewById(R.id.rows)
        journey = findViewById(R.id.journey)
        selection = SelectionKeeper(window.decorView, ::startTile)
        findViewById<View>(R.id.parent_button).setOnClickListener {
            startActivity(Intent(this, ParentActivity::class.java))
        }
        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        showApps()
        clock.run()
    }

    override fun onStop() {
        handler.removeCallbacks(clock)
        super.onStop()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // As the home screen there is nothing to go back to; opened as an app, Back leaves it.
        if (!store.replaceHome && intent?.hasCategory(Intent.CATEGORY_HOME) != true) @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun showTime() {
        show(R.id.clock, formatClock(this))
        val allowed = store.usage.allowed(store.limits)
        val left = store.remaining()
        val on = TimerService.running != null && store.hasPin
        val limited = on && left != null && allowed != null
        val ending = limited && left!! <= 10 * MINUTE_MS

        journey.progress = if (limited && allowed!! > 0) 1f - left!!.toFloat() / allowed else if (limited) 1f else 0f
        journey.mood = if (limited && left == 0L) Mood.ASLEEP else if (ending) Mood.SLEEPY else Mood.HAPPY
        show(R.id.time_text, when {
            !on -> getString(R.string.hello)
            !limited -> getString(R.string.no_limit_today)
            left == 0L -> getString(R.string.time_up)
            else -> formatTime(this, left!!)
        })
        show(R.id.time_note, when {
            !on -> getString(R.string.limit_off)
            !limited -> getString(R.string.trip_free)
            left == 0L -> ""
            ending -> getString(R.string.trip_ending)
            else -> getString(R.string.trip_going)
        })
    }

    /** Setting even the same text makes the TV lay out and draw the screen again. */
    private fun show(id: Int, text: String) {
        val view = findViewById<TextView>(id)
        if (view.text.toString() != text) view.text = text
    }

    private fun showApps() {
        val chosen = store.favourites
        val keep = selected
        if (chosen == shown) return
        shown = chosen
        rows.removeAllViews()
        val byKey = loadApps(this).associateBy { it.key }
        val apps = chosen.mapNotNull { byKey[it] }
        findViewById<View>(R.id.no_apps).visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        apps.chunked(COLUMNS).forEachIndexed { r, chunk ->
            val row = LinearLayout(this)
            row.clipChildren = false
            row.clipToPadding = false
            row.gravity = Gravity.CENTER
            chunk.forEachIndexed { c, app -> row.addView(sticker(app, r * COLUMNS + c, row)) }
            rows.addView(row)
        }
        selected = keep
        // New tiles may only be able to take the focus once they have been laid out.
        val start = startTile()
        start.select()
        rows.post { if (rows.findFocus() == null) start.select() }
    }

    /** The tile that was selected last, or else the first one. */
    private fun startTile(): View = selected?.let { rows.findViewWithTag(it) }
        ?: (rows.getChildAt(0) as? LinearLayout)?.getChildAt(0)
        ?: findViewById(R.id.parent_button)

    /** Tiles look like stickers put on by hand: each a little crooked, straightening up when chosen. */
    private fun sticker(app: App, index: Int, row: LinearLayout): View {
        val view = layoutInflater.inflate(R.layout.item_sticker, row, false)
        view.tag = app.key
        view.findViewById<TextView>(R.id.label).text = app.label
        view.findViewById<ImageView>(R.id.art).showArt(app)
        val tilt = TILTS[index % TILTS.size]
        view.rotation = tilt
        view.setOnFocusChangeListener { v, focused ->
            if (focused) selected = app.key
            v.animate().scaleX(if (focused) 1.13f else 1f).scaleY(if (focused) 1.13f else 1f)
                .rotation(if (focused) 0f else tilt)
                .setInterpolator(OvershootInterpolator(3f)).setDuration(260).start()
            v.translationZ = if (focused) 1f else 0f
        }
        view.setOnClickListener { open(app) }
        return view
    }

    private companion object {
        const val COLUMNS = 4
        val TILTS = floatArrayOf(-2.5f, 2f, -1.5f, 2.5f, 1.5f, -2f, 2.5f)
    }
}

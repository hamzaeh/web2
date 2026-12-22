package tv.hometimer

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/** The home screen: clock, time left today, and every app as a large tile. */
class HomeActivity : Activity() {
    private class App(val component: ComponentName, val label: String, val banner: Drawable?, val icon: Drawable) {
        val key: String get() = component.flattenToShortString()
    }

    private lateinit var store: Store
    private lateinit var rows: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var apps = emptyList<App>()

    private val clock = object : Runnable {
        override fun run() {
            showTime()
            handler.postDelayed(this, 1000)
        }
    }
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = reload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        store = Store.get(this)
        rows = findViewById(R.id.rows)
        findViewById<View>(R.id.parent_button).setOnClickListener {
            startActivity(Intent(this, ParentActivity::class.java))
        }
        findViewById<View>(R.id.settings_button).setOnClickListener { open(Intent(Settings.ACTION_SETTINGS)) }
        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        reload()
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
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
        val text = findViewById<TextView>(R.id.time_text)
        val bar = findViewById<ProgressBar>(R.id.time_bar)
        val allowed = store.usage.allowed(store.limits)
        val left = store.remaining()
        val on = TimerService.running != null && store.hasPin
        bar.visibility = if (on && allowed != null) View.VISIBLE else View.INVISIBLE
        text.text = when {
            !on -> getString(R.string.limit_off)
            left == null || allowed == null -> getString(R.string.no_limit_today)
            left == 0L -> getString(R.string.time_up)
            else -> getString(R.string.time_left, formatTime(this, left))
        }
        if (allowed != null && left != null && allowed > 0) bar.progress = (1000 * left / allowed).toInt()
    }

    private fun reload() {
        apps = loadApps()
        showApps(focusKey = currentFocus?.tag as? String)
    }

    private fun loadApps(): List<App> {
        fun find(category: String): List<ResolveInfo> =
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)

        val tv = find(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val tvPackages = tv.map { it.activityInfo.packageName }.toSet()
        // Phone-style apps that were installed on the TV have no TV entry, so stock launchers hide them.
        val other = find(Intent.CATEGORY_LAUNCHER).filter { it.activityInfo.packageName !in tvPackages }
        return (tv + other)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                val info = it.activityInfo
                App(
                    ComponentName(info.packageName, info.name),
                    it.loadLabel(packageManager).toString(),
                    info.loadBanner(packageManager) ?: info.applicationInfo.loadBanner(packageManager),
                    it.loadIcon(packageManager),
                )
            }
            .distinctBy { it.key }
            .sortedBy { it.label.lowercase() }
    }

    private fun showApps(focusKey: String?) {
        rows.removeAllViews()
        val byKey = apps.associateBy { it.key }
        val favourites = store.favourites.mapNotNull { byKey[it] }
        if (favourites.isNotEmpty()) addSection(R.string.favourites, favourites)
        addSection(R.string.all_apps, apps - favourites.toSet())
        rows.addView(TextView(this, null, 0, R.style.Heading).apply { setText(R.string.favourite_hint) })

        val target = focusKey?.let { rows.findViewWithTag<View>(it) }
            ?: (favourites.firstOrNull() ?: apps.firstOrNull())?.let { rows.findViewWithTag(it.key) }
        target?.requestFocus()
        // New tiles may only be able to take the focus once they have been laid out.
        rows.post { if (rows.findFocus() == null) target?.requestFocus() }
    }

    private fun addSection(title: Int, items: List<App>) {
        if (items.isEmpty()) return
        val heading = TextView(this, null, 0, R.style.Heading)
        heading.setText(title)
        heading.setPadding(0, dp(12), 0, dp(4))
        rows.addView(heading)
        for (chunk in items.chunked(COLUMNS)) {
            val row = LinearLayout(this)
            row.clipChildren = false
            chunk.forEach { row.addView(tile(it, row)) }
            rows.addView(row)
        }
    }

    private fun tile(app: App, parent: ViewGroup): View {
        val view = layoutInflater.inflate(R.layout.item_app, parent, false)
        view.tag = app.key
        view.findViewById<TextView>(R.id.label).text = app.label
        view.findViewById<View>(R.id.card).clipToOutline = true
        view.findViewById<ImageView>(R.id.art).apply {
            setImageDrawable(app.banner ?: app.icon)
            if (app.banner != null) scaleType = ImageView.ScaleType.CENTER_CROP
            else setPadding(0, dp(15), 0, dp(15))
        }
        view.setOnFocusChangeListener { v, focused ->
            val scale = if (focused) 1.08f else 1f
            v.animate().scaleX(scale).scaleY(scale).setDuration(120).start()
        }
        view.setOnClickListener {
            open(Intent(Intent.ACTION_MAIN).setComponent(app.component))
        }
        view.setOnLongClickListener {
            val now = store.favourites
            store.favourites = if (app.key in now) now - app.key else now + app.key
            showApps(focusKey = app.key)
            true
        }
        return view
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        } catch (e: RuntimeException) { // missing, or not allowed to be opened from outside
            Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val COLUMNS = 5
    }
}

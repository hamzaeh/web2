package tv.hometimer

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Every app on the TV, for parents. Reached only from the PIN-protected parent area. */
class AppsActivity : Activity() {
    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apps)
        store = Store.get(this)
        val rows = findViewById<LinearLayout>(R.id.rows)
        for (chunk in loadApps(this).chunked(5)) {
            val row = LinearLayout(this)
            row.clipChildren = false
            for (app in chunk) row.addView(tile(app, row))
            rows.addView(row)
        }
        SelectionKeeper(window.decorView)
        rows.post { if (rows.findFocus() == null) rows.requestFocus() }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish() // the PIN is needed to come back
    }

    private fun tile(app: App, row: LinearLayout): View {
        val view = layoutInflater.inflate(R.layout.item_app, row, false)
        view.tag = app.key
        view.findViewById<ImageView>(R.id.art).showArt(app)
        val label = view.findViewById<TextView>(R.id.label)
        fun showLabel() {
            label.text = if (app.key in store.favourites) getString(R.string.on_front_page, app.label) else app.label
        }
        showLabel()
        view.setOnFocusChangeListener { v, focused ->
            val scale = if (focused) 1.08f else 1f
            v.animate().scaleX(scale).scaleY(scale).setDuration(120).start()
        }
        view.setOnClickListener { open(app) }
        view.setOnLongClickListener {
            val now = store.favourites
            store.favourites = if (app.key in now) now - app.key else now + app.key
            showLabel()
            true
        }
        return view
    }
}

package tv.hometimer

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import android.widget.Toast

class App(val component: ComponentName, val label: String, val banner: Drawable?, val icon: Drawable) {
    val key: String get() = component.flattenToShortString()
}

/** Every app that can be opened, by name. */
fun loadApps(context: Context): List<App> {
    val pm = context.packageManager
    fun find(category: String): List<ResolveInfo> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)

    val tv = find(Intent.CATEGORY_LEANBACK_LAUNCHER)
    val tvPackages = tv.map { it.activityInfo.packageName }.toSet()
    // Phone-style apps that were installed on the TV have no TV entry, so stock launchers hide them.
    val other = find(Intent.CATEGORY_LAUNCHER).filter { it.activityInfo.packageName !in tvPackages }
    return (tv + other)
        .filter { it.activityInfo.packageName != context.packageName }
        .map {
            val info = it.activityInfo
            App(
                ComponentName(info.packageName, info.name),
                it.loadLabel(pm).toString(),
                info.loadBanner(pm) ?: info.applicationInfo.loadBanner(pm),
                it.loadIcon(pm),
            )
        }
        .distinctBy { it.key }
        .sortedBy { it.label.lowercase() }
}

fun ImageView.showArt(app: App) {
    setImageDrawable(app.banner ?: app.icon)
    if (app.banner != null) {
        scaleType = ImageView.ScaleType.CENTER_CROP
    } else {
        val space = (14 * resources.displayMetrics.density).toInt()
        setPadding(0, space, 0, space)
    }
    (parent as View).clipToOutline = true
}

fun Activity.open(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    } catch (e: RuntimeException) { // missing, or not allowed to be opened from outside
        Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_LONG).show()
    }
}

fun Activity.open(app: App) = open(Intent(Intent.ACTION_MAIN).setComponent(app.component))
